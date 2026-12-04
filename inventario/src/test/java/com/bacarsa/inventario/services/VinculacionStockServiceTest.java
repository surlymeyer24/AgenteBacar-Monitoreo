package com.bacarsa.inventario.services;

import com.bacarsa.inventario.exception.ApiConflictException;
import com.bacarsa.inventario.models.Computadora;
import com.bacarsa.inventario.models.ConciliacionStock;
import com.bacarsa.inventario.models.DecisionConciliacion;
import com.bacarsa.inventario.models.OrigenConciliacion;
import com.bacarsa.inventario.models.StockFicha;
import com.bacarsa.inventario.repository.ComputadoraRepository;
import com.bacarsa.inventario.repository.ConciliacionStockRepository;
import com.bacarsa.inventario.repository.MovimientoStockRepository;
import com.bacarsa.inventario.repository.PerifericoManualRepository;
import com.bacarsa.inventario.repository.StockFichaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import com.bacarsa.inventario.models.MovimientoStock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class VinculacionStockServiceTest {

    @Mock StockFichaRepository fichas;
    @Mock ComputadoraRepository computadoras;
    @Mock ConciliacionStockRepository conciliaciones;
    @Mock ConciliacionStockService conciliacionService;
    @Mock PerifericoManualRepository perifericos;
    @Mock MovimientoStockRepository movimientos;
    @Mock StockUnidadesService unidades;
    @Mock ComputadoraService computadoraService;

    VinculacionStockService service;

    @BeforeEach
    void setUp() {
        service = new VinculacionStockService(fichas, computadoras, conciliaciones, conciliacionService,
                perifericos, movimientos, unidades, computadoraService);
        when(unidades.usaFichas()).thenReturn(true);
    }

    private static Computadora pc(String uuid, String hostname, Boolean tieneAgente) {
        Computadora c = new Computadora();
        c.setUuid(uuid);
        c.setHostname(hostname);
        c.setTieneAgente(tieneAgente);
        return c;
    }

    private static StockFicha fichaPc(String codigo, String ref, String refOrigen) {
        return StockFicha.builder().codigoInterno(codigo).tipo("DESKTOP")
                .estado(NormalizadorValoresStock.ESTADO_EN_DEPOSITO)
                .computadoraRef(ref).refOrigen(refOrigen).cantidad(1).build();
    }

    // ---------------------------------------------------------------- sugerencia

    @Test
    void altaNuevaConFichaLibre_creaUnaSugerenciaSinVincular() throws Exception {
        when(fichas.findAll()).thenReturn(List.of(fichaPc("PC-5", null, "perifericos_manuales/m1")));
        when(computadoras.findAll()).thenReturn(List.of(pc("ag-1", "HOST-1", true)));
        when(computadoras.findByUuid("ag-1")).thenReturn(pc("ag-1", "HOST-1", true));
        when(conciliaciones.save(any())).thenReturn("sug-1");

        assertEquals("sug-1", service.sugerirSinVincular("ag-1"));

        ArgumentCaptor<ConciliacionStock> cap = ArgumentCaptor.forClass(ConciliacionStock.class);
        verify(conciliaciones).save(cap.capture());
        assertEquals(OrigenConciliacion.SIN_VINCULAR, cap.getValue().getOrigen());
        assertEquals(DecisionConciliacion.PENDIENTE, cap.getValue().getDecision());
        assertNull(cap.getValue().getCandidatoStockUuid());
        assertEquals("HOST-1", cap.getValue().getAgenteHostname());
    }

    @Test
    void segundoReporteDelMismoAgente_noDuplicaLaSugerencia() throws Exception {
        ConciliacionStock existente = new ConciliacionStock();
        existente.setId("sug-1");
        when(conciliaciones.findPendientePorAgente("ag-1", OrigenConciliacion.SIN_VINCULAR)).thenReturn(existente);

        assertEquals("sug-1", service.sugerirSinVincular("ag-1"));
        verify(conciliaciones, never()).save(any());
    }

    @Test
    void sinFichasLibres_noCreaSugerencia() throws Exception {
        // La única ficha PC ya está vinculada a una PC con agente.
        when(fichas.findAll()).thenReturn(List.of(fichaPc("PC-5", "pc-ok", "computadoras/pc-ok")));
        when(computadoras.findAll()).thenReturn(List.of(pc("pc-ok", "OK", true)));

        assertNull(service.sugerirSinVincular("ag-1"));
        verify(conciliaciones, never()).save(any());
    }

    @Test
    void conFuenteLegacy_noCreaSugerencia() throws Exception {
        when(unidades.usaFichas()).thenReturn(false);
        assertNull(service.sugerirSinVincular("ag-1"));
        verify(conciliaciones, never()).save(any());
    }

    // ---------------------------------------------------------------- vincular

    private ConciliacionStock pendiente() {
        ConciliacionStock c = new ConciliacionStock();
        c.setId("sug-1");
        c.setAgenteUuid("ag-1");
        c.setDecision(DecisionConciliacion.PENDIENTE);
        c.setOrigen(OrigenConciliacion.SIN_VINCULAR);
        return c;
    }

    @Test
    void vincularFichaConPcDeStockSinAgente_uneLasPcs() throws Exception {
        when(conciliaciones.findById("sug-1")).thenReturn(pendiente());
        when(computadoras.findByUuid("ag-1")).thenReturn(pc("ag-1", "HOST-1", true));
        when(computadoras.findByUuid("pc-stock")).thenReturn(pc("pc-stock", "STOCK-1", null));
        when(fichas.findById("PC-7")).thenReturn(fichaPc("PC-7", "pc-stock", "computadoras/pc-stock"));

        service.vincular("sug-1", "PC-7", "admin");

        verify(conciliaciones).updateDecision(eq("sug-1"), eq(DecisionConciliacion.PENDIENTE), eq("admin"),
                eq(Map.of("candidato_stock_uuid", "pc-stock", "stock_hostname", "STOCK-1")));
        verify(conciliacionService).confirmar(eq("sug-1"), eq("admin"), anyString());
        verify(fichas, never()).save(any());
        verify(movimientos).save(any());
    }

    @Test
    void vincularFichaSinPc_apuntaLaFichaAlAgenteYAbsorbeElPeriferico() throws Exception {
        when(conciliaciones.findById("sug-1")).thenReturn(pendiente());
        when(computadoras.findByUuid("ag-1")).thenReturn(pc("ag-1", "HOST-1", true));
        when(fichas.findById("PC-8")).thenReturn(fichaPc("PC-8", null, "perifericos_manuales/m9"));

        service.vincular("sug-1", "PC-8", "admin");

        ArgumentCaptor<StockFicha> cap = ArgumentCaptor.forClass(StockFicha.class);
        verify(fichas).save(cap.capture());
        assertEquals("ag-1", cap.getValue().getComputadoraRef());
        assertEquals("computadoras/ag-1", cap.getValue().getRefOrigen());
        verify(computadoras).mergeUpdates("ag-1", Map.of("codigo_interno", "PC-8"));
        verify(perifericos).marcarAbsorbidoPorAgente("m9", "ag-1", "HOST-1");
        verify(conciliaciones).updateDecision(eq("sug-1"), eq(DecisionConciliacion.CONFIRMADA), eq("admin"), anyMap());
        verify(conciliacionService, never()).confirmar(anyString(), anyString(), anyString());
    }

    @Test
    void vincularFichaYaVinculadaAPcConAgente_da409() throws Exception {
        when(conciliaciones.findById("sug-1")).thenReturn(pendiente());
        when(computadoras.findByUuid("ag-1")).thenReturn(pc("ag-1", "HOST-1", true));
        when(computadoras.findByUuid("otra")).thenReturn(pc("otra", "OTRA", true));
        when(fichas.findById("PC-9")).thenReturn(fichaPc("PC-9", "otra", "computadoras/otra"));

        assertThrows(ApiConflictException.class, () -> service.vincular("sug-1", "PC-9", "admin"));
        verify(fichas, never()).save(any());
        verify(conciliaciones, never()).updateDecision(anyString(), any(), anyString(), anyMap());
    }

    @Test
    void vincularAgenteQueYaTieneOtraFicha_da409() throws Exception {
        when(conciliaciones.findById("sug-1")).thenReturn(pendiente());
        when(computadoras.findByUuid("ag-1")).thenReturn(pc("ag-1", "HOST-1", true));
        when(fichas.findById("PC-12")).thenReturn(fichaPc("PC-12", null, "perifericos_manuales/m1"));
        when(fichas.findAll()).thenReturn(List.of(fichaPc("PC-70", "ag-1", "computadoras/ag-1")));

        assertThrows(ApiConflictException.class, () -> service.vincular("sug-1", "PC-12", "admin"));
        verify(fichas, never()).save(any());
        verify(computadoras, never()).mergeUpdates(anyString(), anyMap());
    }

    @Test
    void registrarPcEnDeposito_pasaPorIngresarStockYCierraLaSugerencia() throws Exception {
        Computadora agente = pc("ag-5", "HOST-5", true);
        agente.setResponsableInventario("Ana");
        when(computadoras.findByUuid("ag-5")).thenReturn(agente);
        when(fichas.findAll()).thenReturn(List.of(), List.of(fichaPc("PC-40", "ag-5", "computadoras/ag-5")));
        ConciliacionStock sug = pendiente();
        sug.setAgenteUuid("ag-5");
        when(conciliaciones.findPendientePorAgente("ag-5", OrigenConciliacion.SIN_VINCULAR)).thenReturn(sug);

        var dto = service.registrarPc("ag-5", "EN_DEPOSITO", "admin");

        verify(computadoraService).ingresarStock(eq("ag-5"), any(), eq("admin"));
        verify(fichas, never()).save(any());
        assertEquals("PC-40", dto.getCodigo());
        verify(conciliaciones).updateDecision(eq("sug-1"), eq(DecisionConciliacion.CONFIRMADA), eq("admin"), anyMap());
    }

    @Test
    void pcsSinFicha_excluyeLasReemplazadasPorConciliacion() throws Exception {
        Computadora vieja = pc("ag-6", "VIEJA", true);
        vieja.setFichaReemplazadaPor("pc-canonica");
        when(fichas.findAll()).thenReturn(List.of());
        when(computadoras.findAll()).thenReturn(List.of(vieja));

        assertTrue(service.pcsSinFicha().isEmpty());
    }

    // ---------------------------------------------------------------- detectadas sin ingresar

    @Test
    void registrarPcAsignada_creaFichaConResponsableYCodigo() throws Exception {
        Computadora agente = pc("ag-2", "HOST-2", true);
        agente.setResponsableInventario("Ana Pérez");
        when(computadoras.findByUuid("ag-2")).thenReturn(agente);
        when(fichas.findAll()).thenReturn(new ArrayList<>(List.of(StockFicha.builder().codigoInterno("PC-20").build())));
        when(unidades.leerFichas()).thenReturn(List.of());

        var dto = service.registrarPc("ag-2", "ASIGNADA", "admin");

        ArgumentCaptor<StockFicha> cap = ArgumentCaptor.forClass(StockFicha.class);
        verify(fichas).save(cap.capture());
        StockFicha f = cap.getValue();
        assertEquals("PC-21", f.getCodigoInterno());
        assertEquals(NormalizadorValoresStock.ESTADO_ASIGNADA, f.getEstado());
        assertEquals("Ana Pérez", f.getResponsableNombre());
        assertEquals("PERSONA", f.getAsignacionTipo());
        assertEquals("ag-2", f.getComputadoraRef());
        assertEquals("PC-21", dto.getCodigo());
        verify(computadoras).mergeUpdates("ag-2", Map.of("codigo_interno", "PC-21"));
        verify(movimientos, times(1)).save(any());
    }

    @Test
    void registrarPcYaVinculada_da409() throws Exception {
        when(computadoras.findByUuid("ag-3")).thenReturn(pc("ag-3", "HOST-3", true));
        when(fichas.findAll()).thenReturn(List.of(fichaPc("PC-3", "ag-3", "computadoras/ag-3")));

        assertThrows(ApiConflictException.class, () -> service.registrarPc("ag-3", "EN_DEPOSITO", "admin"));
        verify(fichas, never()).save(any());
    }

    @Test
    void registrarPcConEstadoInvalido_da400() {
        assertThrows(IllegalArgumentException.class, () -> service.registrarPc("ag-3", "BAJA", "admin"));
    }

    @Test
    void pcsSinFicha_soloConAgenteYSinFicha() throws Exception {
        when(fichas.findAll()).thenReturn(List.of(fichaPc("PC-3", "ag-3", "computadoras/ag-3")));
        when(computadoras.findAll()).thenReturn(List.of(
                pc("ag-3", "VINCULADA", true), pc("ag-4", "SUELTA", true), pc("st-1", "SIN-AGENTE", null)));

        List<Computadora> res = service.pcsSinFicha();

        assertEquals(1, res.size());
        assertEquals("ag-4", res.get(0).getUuid());
    }

    @Test
    void pcsSinFicha_tieneAgenteNullPeroElAgenteReporto_cuentaComoConAgente() throws Exception {
        when(fichas.findAll()).thenReturn(List.of());
        Computadora vieja = pc("ag-7", "VIEJA-CON-AGENTE", null);
        vieja.setUltimaSincronizacion(com.google.cloud.Timestamp.now());
        when(computadoras.findAll()).thenReturn(List.of(vieja, pc("st-2", "SIN-AGENTE", null)));

        List<Computadora> res = service.pcsSinFicha();

        assertEquals(1, res.size());
        assertEquals("ag-7", res.get(0).getUuid());
    }

    @Test
    void fichasPcSinAgente_noOfreceFichasDePcsQueReportan() throws Exception {
        when(fichas.findAll()).thenReturn(List.of(
                fichaPc("NB-2", "ag-8", "computadoras/ag-8"), fichaPc("PC-4", null, "perifericos_manuales/m4")));
        Computadora conReporte = pc("ag-8", "NB-MAURO", null);
        conReporte.setUltimaSincronizacion(com.google.cloud.Timestamp.now());
        when(computadoras.findAll()).thenReturn(List.of(conReporte));

        List<String> libres = service.fichasPcSinAgente().stream().map(f -> f.getCodigo()).toList();

        assertEquals(List.of("PC-4"), libres);
    }

    // ---------------------------------------------------------------- registro viejo

    private static StockFicha fichaNbAsignada(String codigo, String ref) {
        return StockFicha.builder().codigoInterno(codigo).tipo("NOTEBOOK")
                .estado(NormalizadorValoresStock.ESTADO_ASIGNADA)
                .computadoraRef(ref).refOrigen("computadoras/" + ref).cantidad(1).build();
    }

    @Test
    @SuppressWarnings("unchecked")
    void registroViejo_marcaReemplazadaPorLaPcDeLaFichaYDejaMovimiento() throws Exception {
        when(computadoras.findByUuid("MARIANO-CASTIL")).thenReturn(pc("MARIANO-CASTIL", "MARIANO-CASTIL", null));
        when(computadoras.findByUuid("ag-nb10")).thenReturn(pc("ag-nb10", "PLABOMAGININ", true));
        when(fichas.findAll()).thenReturn(List.of(fichaNbAsignada("NB-10", "ag-nb10")));
        when(fichas.findById("NB-10")).thenReturn(fichaNbAsignada("NB-10", "ag-nb10"));

        service.marcarRegistroViejo("MARIANO-CASTIL", "NB-10", "admin");

        ArgumentCaptor<Map<String, Object>> cap = ArgumentCaptor.forClass(Map.class);
        verify(computadoras).mergeUpdates(eq("MARIANO-CASTIL"), cap.capture());
        assertEquals("ag-nb10", cap.getValue().get("ficha_reemplazada_por"));
        assertEquals("NB-10", cap.getValue().get("reemplazada_por_codigo"));
        assertEquals("Registro viejo de NB-10 (PLABOMAGININ)", cap.getValue().get("reemplazada_motivo"));
        assertEquals(false, cap.getValue().get("en_deposito"));
        verify(computadoras, never()).mergeUpdates(eq("ag-nb10"), anyMap());

        ArgumentCaptor<MovimientoStock> mov = ArgumentCaptor.forClass(MovimientoStock.class);
        verify(movimientos).save(mov.capture());
        assertEquals("NB-10", mov.getValue().getFichaCodigo());
        assertEquals("UNIFICACION", mov.getValue().getTipoMovimiento());
        assertEquals("MARIANO-CASTIL", mov.getValue().getComputadoraUuid());
    }

    @Test
    void registroViejo_rechazaSiLaPcYaTieneFichaOLaFichaNoTienePc() throws Exception {
        when(computadoras.findByUuid("ag-1")).thenReturn(pc("ag-1", "HOST-1", true));
        when(fichas.findAll()).thenReturn(List.of(fichaNbAsignada("NB-1", "ag-1")));
        assertThrows(ApiConflictException.class, () -> service.marcarRegistroViejo("ag-1", "NB-1", "admin"));

        when(computadoras.findByUuid("viejo")).thenReturn(pc("viejo", "VIEJO", null));
        when(fichas.findById("PC-5")).thenReturn(fichaPc("PC-5", null, "perifericos_manuales/m1"));
        assertThrows(ApiConflictException.class, () -> service.marcarRegistroViejo("viejo", "PC-5", "admin"));
        verify(computadoras, never()).mergeUpdates(anyString(), anyMap());
    }
}
