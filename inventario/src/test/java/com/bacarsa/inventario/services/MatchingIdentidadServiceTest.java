package com.bacarsa.inventario.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.bacarsa.inventario.models.Computadora;
import com.bacarsa.inventario.repository.ComputadoraRepository;
import com.bacarsa.inventario.repository.ConciliacionStockRepository;
import com.bacarsa.inventario.repository.PerifericoManualRepository;
import com.bacarsa.inventario.services.MatchingIdentidadService.Decision;
import com.bacarsa.inventario.services.MatchingIdentidadService.ResolucionIdentidad;

/** Registros reemplazados y PCs con el mismo hostname pero otro id de hardware. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MatchingIdentidadServiceTest {

    private static final String BIOS = "4C4C4544-0035-4810-8031-B4C04F4A4B32";

    @Mock ComputadoraRepository computadoras;
    @Mock PerifericoManualRepository perifericos;
    @Mock ConciliacionStockRepository conciliaciones;

    MatchingIdentidadService service;

    @BeforeEach
    void setUp() {
        service = new MatchingIdentidadService(computadoras, perifericos, conciliaciones);
    }

    private static Computadora pc(String uuid, String hostname, String reemplazadaPor) {
        Computadora c = new Computadora();
        c.setUuid(uuid);
        c.setHostname(hostname);
        c.setFichaReemplazadaPor(reemplazadaPor);
        return c;
    }

    private static Map<String, Object> reporte(String uuid, String hostname) {
        Map<String, Object> m = new HashMap<>();
        m.put("uuid", uuid);
        m.put("bios_uuid", BIOS);
        m.put("hostname", hostname);
        return m;
    }

    @Test
    void reporteDeUnRegistroReemplazado_vaALaPcCanonica() throws Exception {
        when(computadoras.findByUuid("ag-nuevo")).thenReturn(pc("ag-nuevo", "NB-X", "ag-canon"));
        when(computadoras.findByUuid("ag-canon")).thenReturn(pc("ag-canon", "NB-X", null));

        ResolucionIdentidad r = service.resolver(reporte("ag-nuevo", "NB-X"));

        assertEquals(Decision.ACTUALIZAR_EXISTENTE, r.decision());
        assertEquals("ag-canon", r.targetUuid());
    }

    @Test
    void idFuerteNuevoConHostnameDeOtraPc_pideConfirmarEnVezDeAltaSilenciosa() throws Exception {
        when(computadoras.findByHostname("PLABOMAGININ")).thenReturn(pc("ag-viejo", "PLABOMAGININ", null));

        ResolucionIdentidad r = service.resolver(reporte("ag-nuevo", "PLABOMAGININ"));

        assertEquals(Decision.CONFLICTO, r.decision());
        assertEquals("ag-nuevo", r.targetUuid());
        assertEquals("ag-viejo", r.candidatosPc().get(0).getUuid());
    }

    @Test
    void hostnameDeUnRegistroYaReemplazado_noGeneraConflicto() throws Exception {
        when(computadoras.findByHostname("PLABOMAGININ")).thenReturn(pc("ag-viejo", "PLABOMAGININ", "ag-otro"));

        ResolucionIdentidad r = service.resolver(reporte("ag-nuevo", "PLABOMAGININ"));

        assertEquals(Decision.ALTA_NUEVA, r.decision());
    }
}
