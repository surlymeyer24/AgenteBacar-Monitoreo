package com.bacarsa.inventario.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CredencialCryptoServiceTest {

    private CredencialCryptoService service;

    @BeforeEach
    void setUp() {
        service = new CredencialCryptoService("test-secret-key-12345");
    }

    @Test
    void cifrarYDescifrarRecuperaTextoOriginal() {
        String original = "Admin_Password_2026!";
        String cifrado = service.cifrar(original);

        assertTrue(cifrado.startsWith("ENC:"));
        assertNotEquals(original, cifrado);

        String recuperado = service.descifrar(cifrado);
        assertEquals(original, recuperado);
    }

    @Test
    void cifrarIdempotenteNoVuelveACifrar() {
        String original = "ClaveSecreta";
        String cifrado1 = service.cifrar(original);
        String cifrado2 = service.cifrar(cifrado1);

        assertEquals(cifrado1, cifrado2);
    }

    @Test
    void descifrarTextoPlanoLegacyDevuelveTextoOriginal() {
        String legacy = "PasswordEnTextoPlano123";
        String resultado = service.descifrar(legacy);

        assertEquals(legacy, resultado);
    }

    @Test
    void nullYBlankSePreservan() {
        assertNull(service.cifrar(null));
        assertEquals("", service.cifrar(""));
        assertEquals("   ", service.cifrar("   "));

        assertNull(service.descifrar(null));
        assertEquals("", service.descifrar(""));
        assertEquals("   ", service.descifrar("   "));
    }

    @Test
    void descifrarPayloadCorruptoRetornaValorSinLanzarExcepcion() {
        String corrupto = "ENC:abc";
        String resultado = service.descifrar(corrupto);

        assertEquals(corrupto, resultado);
    }

    @Test
    void sinClaveNoSeConstruye() {
        assertThrows(IllegalStateException.class, () -> new CredencialCryptoService(null));
        assertThrows(IllegalStateException.class, () -> new CredencialCryptoService(""));
        assertThrows(IllegalStateException.class, () -> new CredencialCryptoService("   ", "otra"));
    }

    @Test
    void conClaveAnteriorDescifraLoCifradoConLaVieja() {
        CredencialCryptoService vieja = new CredencialCryptoService("clave-vieja");
        CredencialCryptoService rotando = new CredencialCryptoService("clave-nueva", "clave-vieja");

        String conVieja = vieja.cifrar("Secreta1");
        assertEquals("Secreta1", rotando.descifrar(conVieja));
        assertEquals("Secreta1", rotando.descifrar(rotando.cifrar("Secreta1")));
    }

    @Test
    void sinClaveAnteriorLoCifradoConOtraClaveQuedaSinDescifrar() {
        String conVieja = new CredencialCryptoService("clave-vieja").cifrar("Secreta1");
        assertEquals(conVieja, new CredencialCryptoService("clave-nueva").descifrar(conVieja));
    }

    @Test
    void recifrarCubreTodosLosCasos() {
        CredencialCryptoService vieja = new CredencialCryptoService("clave-vieja");
        CredencialCryptoService rotando = new CredencialCryptoService("clave-nueva", "clave-vieja");

        assertEquals(CredencialCryptoService.EstadoRecifrado.SIN_VALOR, rotando.recifrar(null).estado());
        assertEquals(CredencialCryptoService.EstadoRecifrado.SIN_VALOR, rotando.recifrar("  ").estado());

        String nuevo = rotando.cifrar("Secreta1");
        assertEquals(CredencialCryptoService.EstadoRecifrado.YA_OK, rotando.recifrar(nuevo).estado());
        assertEquals(nuevo, rotando.recifrar(nuevo).valor());

        CredencialCryptoService.Recifrado deVieja = rotando.recifrar(vieja.cifrar("Secreta1"));
        assertEquals(CredencialCryptoService.EstadoRecifrado.RECIFRADO, deVieja.estado());
        assertEquals("Secreta1", new CredencialCryptoService("clave-nueva").descifrar(deVieja.valor()));

        CredencialCryptoService.Recifrado plano = rotando.recifrar("PlanoLegacy");
        assertEquals(CredencialCryptoService.EstadoRecifrado.TEXTO_PLANO_CIFRADO, plano.estado());
        assertEquals("PlanoLegacy", new CredencialCryptoService("clave-nueva").descifrar(plano.valor()));

        String deOtraClave = new CredencialCryptoService("clave-ajena").cifrar("X");
        CredencialCryptoService.Recifrado fallido = rotando.recifrar(deOtraClave);
        assertEquals(CredencialCryptoService.EstadoRecifrado.FALLIDO, fallido.estado());
        assertEquals(deOtraClave, fallido.valor());
    }
}
