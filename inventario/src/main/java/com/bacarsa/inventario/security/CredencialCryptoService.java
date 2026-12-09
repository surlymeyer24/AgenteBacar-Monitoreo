package com.bacarsa.inventario.security;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Servicio de cifrado y descifrado simétrico reversible (AES-256-GCM)
 * para credenciales de red y video (cámaras, NVRs) en reposo.
 */
@Service
public class CredencialCryptoService {

    private static final Logger log = LoggerFactory.getLogger(CredencialCryptoService.class);
    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final String PREFIX = "ENC:";
    private static final int GCM_IV_LENGTH = 12;
    private static final int GCM_TAG_LENGTH = 128;

    private final SecretKey secretKey;
    /** Clave anterior, solo para descifrar y re-cifrar durante una rotación. Null si no hay rotación en curso. */
    private final SecretKey claveAnterior;
    private final SecureRandom secureRandom = new SecureRandom();

    /** Resultado de {@link #recifrar(String)} sobre un valor guardado. */
    public enum EstadoRecifrado {
        /** Null o vacío: no hay nada que hacer. */
        SIN_VALOR,
        /** Ya está cifrado con la clave actual. */
        YA_OK,
        /** Estaba cifrado con la clave anterior y se cifró con la actual. */
        RECIFRADO,
        /** Estaba en texto plano (legacy) y se cifró con la actual. */
        TEXTO_PLANO_CIFRADO,
        /** Está cifrado pero ninguna de las claves lo descifra. No se modifica. */
        FALLIDO
    }

    public record Recifrado(EstadoRecifrado estado, String valor) {}

    @Autowired
    public CredencialCryptoService(
            @Value("${app.security.crypto.secret-key}") String rawSecretKey,
            @Value("${app.security.crypto.old-secret-key:}") String rawOldSecretKey) {
        if (rawSecretKey == null || rawSecretKey.isBlank()) {
            throw new IllegalStateException(
                    "Falta la clave de cifrado de credenciales: definí la variable de entorno APP_CRYPTO_SECRET_KEY.");
        }
        this.secretKey = derivarClave(rawSecretKey);
        this.claveAnterior = (rawOldSecretKey == null || rawOldSecretKey.isBlank())
                ? null
                : derivarClave(rawOldSecretKey);
    }

    public CredencialCryptoService(String rawSecretKey) {
        this(rawSecretKey, null);
    }

    private static SecretKey derivarClave(String rawKey) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            byte[] keyBytes = sha.digest(rawKey.getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(keyBytes, "AES");
        } catch (Exception e) {
            throw new IllegalStateException("Error al derivar clave criptográfica AES", e);
        }
    }

    /**
     * Cifra un texto en claro devolviendo formato ENC:<base64(iv + ciphertext + tag)>.
     * Si ya está cifrado o es nulo/vacío, lo retorna tal cual.
     */
    public String cifrar(String textoPlano) {
        if (textoPlano == null || textoPlano.isBlank()) {
            return textoPlano;
        }
        if (textoPlano.startsWith(PREFIX)) {
            return textoPlano;
        }

        try {
            byte[] iv = new byte[GCM_IV_LENGTH];
            secureRandom.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            GCMParameterSpec parameterSpec = new GCMParameterSpec(GCM_TAG_LENGTH, iv);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, parameterSpec);

            byte[] cipherText = cipher.doFinal(textoPlano.getBytes(StandardCharsets.UTF_8));
            byte[] combined = new byte[iv.length + cipherText.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(cipherText, 0, combined, iv.length, cipherText.length);

            return PREFIX + Base64.getEncoder().encodeToString(combined);
        } catch (GeneralSecurityException e) {
            log.error("Error al cifrar credencial", e);
            throw new IllegalStateException("No se pudo cifrar la credencial", e);
        }
    }

    /**
     * Descifra una credencial que comienza con ENC:.
     * Si no comienza con ENC: (registro legacy en texto plano) o es nulo/vacío,
     * retorna el texto original de forma retrocompatible.
     * Si hay clave anterior configurada (rotación), la prueba cuando la actual no descifra.
     * Si ninguna sirve, devuelve el valor original.
     */
    public String descifrar(String textoCifrado) {
        if (textoCifrado == null || textoCifrado.isBlank()) {
            return textoCifrado;
        }
        if (!textoCifrado.startsWith(PREFIX)) {
            return textoCifrado; // Legacy en texto plano
        }
        String claro = intentarDescifrar(textoCifrado, secretKey);
        if (claro == null && claveAnterior != null) {
            claro = intentarDescifrar(textoCifrado, claveAnterior);
        }
        if (claro == null) {
            log.warn("No se pudo descifrar una credencial con las claves configuradas, retornando valor original");
            return textoCifrado;
        }
        return claro;
    }

    /** true si el valor se puede leer: vacío, texto plano legacy o cifrado con alguna de las claves configuradas. */
    public boolean esDescifrable(String valorGuardado) {
        if (valorGuardado == null || valorGuardado.isBlank() || !valorGuardado.startsWith(PREFIX)) {
            return true;
        }
        return intentarDescifrar(valorGuardado, secretKey) != null
                || (claveAnterior != null && intentarDescifrar(valorGuardado, claveAnterior) != null);
    }

    /**
     * Deja el valor cifrado con la clave actual. No modifica nada: devuelve qué hacer con el valor guardado.
     * Lo usa la migración de re-cifrado al rotar la clave.
     */
    public Recifrado recifrar(String valorGuardado) {
        if (valorGuardado == null || valorGuardado.isBlank()) {
            return new Recifrado(EstadoRecifrado.SIN_VALOR, valorGuardado);
        }
        if (!valorGuardado.startsWith(PREFIX)) {
            return new Recifrado(EstadoRecifrado.TEXTO_PLANO_CIFRADO, cifrar(valorGuardado));
        }
        if (intentarDescifrar(valorGuardado, secretKey) != null) {
            return new Recifrado(EstadoRecifrado.YA_OK, valorGuardado);
        }
        String claro = claveAnterior == null ? null : intentarDescifrar(valorGuardado, claveAnterior);
        if (claro == null) {
            return new Recifrado(EstadoRecifrado.FALLIDO, valorGuardado);
        }
        return new Recifrado(EstadoRecifrado.RECIFRADO, cifrar(claro));
    }

    /** Devuelve el texto en claro, o null si el payload no se puede descifrar con esa clave. */
    private static String intentarDescifrar(String textoCifrado, SecretKey clave) {
        try {
            byte[] combined = Base64.getDecoder().decode(textoCifrado.substring(PREFIX.length()));
            if (combined.length <= GCM_IV_LENGTH) {
                return null;
            }
            byte[] iv = new byte[GCM_IV_LENGTH];
            byte[] cipherText = new byte[combined.length - GCM_IV_LENGTH];
            System.arraycopy(combined, 0, iv, 0, GCM_IV_LENGTH);
            System.arraycopy(combined, GCM_IV_LENGTH, cipherText, 0, cipherText.length);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, clave, new GCMParameterSpec(GCM_TAG_LENGTH, iv));
            return new String(cipher.doFinal(cipherText), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return null;
        }
    }
}
