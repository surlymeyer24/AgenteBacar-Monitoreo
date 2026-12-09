package com.bacarsa.inventario.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.bacarsa.inventario.dto.MigracionRecifradoCredencialesResultDTO;
import com.bacarsa.inventario.models.Camara;
import com.bacarsa.inventario.models.Nvr;
import com.bacarsa.inventario.repository.CamaraRepository;
import com.bacarsa.inventario.repository.NvrRepository;
import com.bacarsa.inventario.security.CredencialCryptoService;

@ExtendWith(MockitoExtension.class)
class MigracionRecifradoCredencialesServiceTest {

    @Mock
    private NvrRepository nvrRepository;

    @Mock
    private CamaraRepository camaraRepository;

    private final CredencialCryptoService vieja = new CredencialCryptoService("clave-vieja");
    private final CredencialCryptoService rotando = new CredencialCryptoService("clave-nueva", "clave-vieja");
    private final CredencialCryptoService soloNueva = new CredencialCryptoService("clave-nueva");

    private MigracionRecifradoCredencialesService service;

    @BeforeEach
    void setUp() {
        service = new MigracionRecifradoCredencialesService(nvrRepository, camaraRepository, rotando);
    }

    private static Nvr nvr(String id, String password) {
        Nvr n = new Nvr();
        n.setId(id);
        n.setPassword(password);
        return n;
    }

    private static Camara camara(String id, String password) {
        Camara c = new Camara();
        c.setId(id);
        c.setPassword(password);
        return c;
    }

    @Test
    void dryRunCuentaPeroNoEscribe() throws Exception {
        when(nvrRepository.findAllSinCache()).thenReturn(List.of(nvr("N1", vieja.cifrar("a")), nvr("N2", "plano")));
        when(camaraRepository.findAllSinCache()).thenReturn(List.of(camara("C1", vieja.cifrar("b"))));

        MigracionRecifradoCredencialesResultDTO r = service.migrar(true);

        assertTrue(r.isDryRun());
        assertEquals(1, r.getPorColeccion().get("nvrs").get("recifrados"));
        assertEquals(1, r.getPorColeccion().get("nvrs").get("textoPlanoCifrado"));
        assertEquals(1, r.getPorColeccion().get("camaras").get("recifrados"));
        verify(nvrRepository, never()).reemplazarPasswordSiIgual(anyString(), any(), anyString());
        verify(camaraRepository, never()).reemplazarPasswordSiIgual(anyString(), any(), anyString());
    }

    @Test
    void migracionRealEscribeValoresQueLaClaveNuevaDescifra() throws Exception {
        String nvrOriginal = vieja.cifrar("a");
        when(nvrRepository.findAllSinCache()).thenReturn(List.of(nvr("N1", nvrOriginal)));
        when(camaraRepository.findAllSinCache()).thenReturn(List.of(camara("C1", "plano")));
        when(nvrRepository.reemplazarPasswordSiIgual(eq("N1"), eq(nvrOriginal), anyString())).thenReturn(true);
        when(camaraRepository.reemplazarPasswordSiIgual(eq("C1"), eq("plano"), anyString())).thenReturn(true);

        service.migrar(false);

        ArgumentCaptor<String> nvrNuevo = ArgumentCaptor.forClass(String.class);
        verify(nvrRepository).reemplazarPasswordSiIgual(eq("N1"), eq(nvrOriginal), nvrNuevo.capture());
        assertEquals("a", soloNueva.descifrar(nvrNuevo.getValue()));

        ArgumentCaptor<String> camNuevo = ArgumentCaptor.forClass(String.class);
        verify(camaraRepository).reemplazarPasswordSiIgual(eq("C1"), eq("plano"), camNuevo.capture());
        assertEquals("plano", soloNueva.descifrar(camNuevo.getValue()));
    }

    @Test
    void siLaContrasenaCambioEnParaleloNoSePisaYSeInforma() throws Exception {
        String original = vieja.cifrar("a");
        when(nvrRepository.findAllSinCache()).thenReturn(List.of(nvr("N1", original)));
        when(camaraRepository.findAllSinCache()).thenReturn(List.of());
        when(nvrRepository.reemplazarPasswordSiIgual(eq("N1"), eq(original), anyString())).thenReturn(false);

        MigracionRecifradoCredencialesResultDTO r = service.migrar(false);

        assertEquals(1, r.getPorColeccion().get("nvrs").get("cambiadosDuranteMigracion"));
        assertEquals(0, r.getPorColeccion().get("nvrs").get("recifrados"));
    }

    @Test
    void esIdempotenteYNoTocaLoQueYaEstaOkNiLoVacio() throws Exception {
        when(nvrRepository.findAllSinCache()).thenReturn(List.of(nvr("N1", rotando.cifrar("a")), nvr("N2", null)));
        when(camaraRepository.findAllSinCache()).thenReturn(List.of());

        MigracionRecifradoCredencialesResultDTO r = service.migrar(false);

        assertEquals(1, r.getPorColeccion().get("nvrs").get("yaOk"));
        assertEquals(1, r.getPorColeccion().get("nvrs").get("sinPassword"));
        assertEquals(0, r.getPorColeccion().get("nvrs").get("recifrados"));
        verify(nvrRepository, never()).reemplazarPasswordSiIgual(anyString(), any(), anyString());
    }

    @Test
    void valorIrrecuperableSeInformaYNoSeModifica() throws Exception {
        String ajeno = new CredencialCryptoService("clave-ajena").cifrar("x");
        when(nvrRepository.findAllSinCache()).thenReturn(List.of(nvr("N1", ajeno), nvr("N2", vieja.cifrar("ok"))));
        when(camaraRepository.findAllSinCache()).thenReturn(List.of());

        MigracionRecifradoCredencialesResultDTO r = service.migrar(false);

        assertEquals(1, r.getPorColeccion().get("nvrs").get("fallidos"));
        assertEquals(List.of(Map.of("coleccion", "nvrs", "id", "N1")), r.getFallidos());
        verify(nvrRepository, times(1)).reemplazarPasswordSiIgual(eq("N2"), any(), anyString());
        verify(nvrRepository, never()).reemplazarPasswordSiIgual(eq("N1"), any(), anyString());
    }
}
