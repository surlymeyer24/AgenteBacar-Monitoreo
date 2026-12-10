package com.bacarsa.inventario.services;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.bacarsa.inventario.dto.MigracionRecifradoCredencialesResultDTO;
import com.bacarsa.inventario.models.Camara;
import com.bacarsa.inventario.models.Nvr;
import com.bacarsa.inventario.repository.CamaraRepository;
import com.bacarsa.inventario.repository.NvrRepository;
import com.bacarsa.inventario.security.CredencialCryptoService;
import com.bacarsa.inventario.security.CredencialCryptoService.EstadoRecifrado;
import com.bacarsa.inventario.security.CredencialCryptoService.Recifrado;

/**
 * Re-cifra con la clave actual las contraseñas de {@code nvrs} y {@code camaras}
 * (rotación de la clave AES). Descifra con la clave actual o, si no sirve, con la anterior
 * ({@code app.security.crypto.old-secret-key}); los valores en texto plano legacy también se cifran.
 * Idempotente: una segunda corrida no modifica nada. En dry-run no escribe.
 * No agrega renglones al historial: no es un cambio de datos del usuario.
 */
@Service
public class MigracionRecifradoCredencialesService {

    private static final Logger log = LoggerFactory.getLogger(MigracionRecifradoCredencialesService.class);

    private final NvrRepository nvrRepository;
    private final CamaraRepository camaraRepository;
    private final CredencialCryptoService cryptoService;

    public MigracionRecifradoCredencialesService(NvrRepository nvrRepository, CamaraRepository camaraRepository,
                                                 CredencialCryptoService cryptoService) {
        this.nvrRepository = nvrRepository;
        this.camaraRepository = camaraRepository;
        this.cryptoService = cryptoService;
    }

    public MigracionRecifradoCredencialesResultDTO migrar(boolean dryRun) throws ExecutionException, InterruptedException {
        MigracionRecifradoCredencialesResultDTO res = MigracionRecifradoCredencialesResultDTO.builder()
                .dryRun(dryRun).build();

        // Lectura directa de Firestore (no la caché por instancia) y escritura condicional:
        // si alguien cambió la contraseña mientras corre la migración, no se pisa.
        procesar("nvrs", nvrRepository.findAllSinCache(), Nvr::getId, Nvr::getPassword,
                (id, esperado, nuevo) -> nvrRepository.reemplazarPasswordSiIgual(id, esperado, nuevo),
                dryRun, res);
        procesar("camaras", camaraRepository.findAllSinCache(), Camara::getId, Camara::getPassword,
                (id, esperado, nuevo) -> camaraRepository.reemplazarPasswordSiIgual(id, esperado, nuevo),
                dryRun, res);

        log.info("Re-cifrado de credenciales (dryRun={}): {}", dryRun, res.getPorColeccion());
        return res;
    }

    @FunctionalInterface
    private interface Escritor {
        /** @return false si el valor guardado ya no es {@code esperado} (cambió mientras tanto). */
        boolean escribir(String id, String esperado, String nuevoValor)
                throws ExecutionException, InterruptedException;
    }

    private <T> void procesar(String coleccion, List<T> docs, Function<T, String> idDe,
                              Function<T, String> passwordDe, Escritor escritor, boolean dryRun,
                              MigracionRecifradoCredencialesResultDTO res)
            throws ExecutionException, InterruptedException {
        Map<String, Integer> c = new LinkedHashMap<>();
        for (String k : List.of("revisados", "sinPassword", "yaOk", "recifrados", "textoPlanoCifrado", "fallidos", "cambiadosDuranteMigracion")) {
            c.put(k, 0);
        }
        for (T doc : docs) {
            c.merge("revisados", 1, Integer::sum);
            Recifrado r = cryptoService.recifrar(passwordDe.apply(doc));
            switch (r.estado()) {
                case SIN_VALOR -> c.merge("sinPassword", 1, Integer::sum);
                case YA_OK -> c.merge("yaOk", 1, Integer::sum);
                case FALLIDO -> {
                    c.merge("fallidos", 1, Integer::sum);
                    res.getFallidos().add(Map.of("coleccion", coleccion, "id", String.valueOf(idDe.apply(doc))));
                }
                case RECIFRADO, TEXTO_PLANO_CIFRADO -> {
                    c.merge(r.estado() == EstadoRecifrado.RECIFRADO ? "recifrados" : "textoPlanoCifrado",
                            1, Integer::sum);
                    if (!dryRun && !escritor.escribir(idDe.apply(doc), passwordDe.apply(doc), r.valor())) {
                        // Se cambió la contraseña en paralelo: se deja la nueva y se vuelve a correr.
                        c.merge("cambiadosDuranteMigracion", 1, Integer::sum);
                        c.merge(r.estado() == EstadoRecifrado.RECIFRADO ? "recifrados" : "textoPlanoCifrado",
                                -1, Integer::sum);
                    }
                }
            }
        }
        res.getPorColeccion().put(coleccion, c);
    }
}
