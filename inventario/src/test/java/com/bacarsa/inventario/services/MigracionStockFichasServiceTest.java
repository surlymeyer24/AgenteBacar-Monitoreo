package com.bacarsa.inventario.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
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
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.bacarsa.inventario.dto.MigracionStockFichasResultDTO;
import com.bacarsa.inventario.models.Celular;
import com.bacarsa.inventario.models.Computadora;
import com.bacarsa.inventario.models.Estado;
import com.bacarsa.inventario.models.MovimientoStock;
import com.bacarsa.inventario.models.OrigenAlta;
import com.bacarsa.inventario.models.PerifericoManual;
import com.bacarsa.inventario.models.StockFicha;
import com.bacarsa.inventario.models.TipoEquipo;
import com.bacarsa.inventario.models.Ubicacion;
import com.bacarsa.inventario.repository.CelularRepository;
import com.bacarsa.inventario.repository.ComputadoraRepository;
import com.bacarsa.inventario.repository.MovimientoStockRepository;
import com.bacarsa.inventario.repository.PerifericoManualRepository;
import com.bacarsa.inventario.repository.StockFichaRepository;
import com.google.cloud.Timestamp;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MigracionStockFichasServiceTest {

    @Mock private PerifericoManualRepository perifericoManualRepository;
    @Mock private CelularRepository celularRepository;
    @Mock private ComputadoraRepository computadoraRepository;
    @Mock private StockFichaRepository stockFichaRepository;
    @Mock private MovimientoStockRepository movimientoStockRepository;

    private MigracionStockFichasService service;

    @BeforeEach
    void setUp() throws Exception {
        service = new MigracionStockFichasService(perifericoManualRepository, celularRepository,
                computadoraRepository, stockFichaRepository, movimientoStockRepository);
        when(perifericoManualRepository.findAll()).thenReturn(List.of());
        when(celularRepository.findAll()).thenReturn(List.of());
        when(computadoraRepository.findAll()).thenReturn(List.of());
        when(movimientoStockRepository.findAll()).thenReturn(List.of());
    }

    @Test
    void dryRun_noEscribeNada() throws Exception {
        when(perifericoManualRepository.findAll()).thenReturn(List.of(periferico("pm-1", "TEC-1", "teclado", "Sin Asignar", "DEPOSITO")));
        MovimientoStock mov = new MovimientoStock();
        mov.setId("mov-1");
        mov.setCodigo("TEC-1");
        when(movimientoStockRepository.findAll()).thenReturn(List.of(mov));

        MigracionStockFichasResultDTO r = service.migrar(false, true);

        assertTrue(r.isDryRun());
        assertEquals(1, r.getFichasCreadas());
        verify(stockFichaRepository, never()).save(any());
        verify(stockFichaRepository, never()).findById(anyString());
        verify(movimientoStockRepository, never()).update(anyString(), anyMap());
    }

    @Test
    void pcAsignada_conComputadoraRefResponsableYTipo() throws Exception {
        Computadora pc = pc("uuid-5", "PC-5", "desktop", "Asignada");
        pc.setResponsableInventario("Juan Pérez");
        pc.setUbicacion(Ubicacion.SEGURIDAD_PRIVADA);
        pc.setAsignacionTipo("AREA");
        when(computadoraRepository.findAll()).thenReturn(List.of(pc));

        StockFicha f = migrarUna();

        assertEquals("PC-5", f.getCodigoInterno());
        assertEquals("ASIGNADA", f.getEstado());
        assertEquals("uuid-5", f.getComputadoraRef());
        assertEquals("computadoras/uuid-5", f.getRefOrigen());
        assertEquals("Juan Pérez", f.getResponsableNombre());
        assertEquals("seguridad_privada", f.getArea());
        assertEquals("AREA", f.getAsignacionTipo());
        assertNull(f.getUbicacion());
    }

    @Test
    void pcDetectadaPorAgenteSinCodigo_seOmite() throws Exception {
        Computadora pc = pc("uuid-ag", null, "desktop", "Asignada");
        pc.setOrigenAlta(OrigenAlta.DETECTADA_POR_AGENTE);
        when(computadoraRepository.findAll()).thenReturn(List.of(pc));

        MigracionStockFichasResultDTO r = service.migrar(false, false);

        assertEquals(0, r.getFichasCreadas());
        assertEquals("detectada_sin_ingresar", r.getOmitidas().get(0).get("motivo"));
        verify(stockFichaRepository, never()).save(any());
    }

    @Test
    void depositoPanol_seUnificaEnDeposito() throws Exception {
        when(perifericoManualRepository.findAll()).thenReturn(List.of(
                periferico("pm-3", "OTR-3", "otro", "Sin Asignar", "Depósito Pañol")));

        StockFicha f = migrarUna();

        assertEquals("EN_DEPOSITO", f.getEstado());
        assertEquals("deposito", f.getUbicacion());
    }

    @Test
    void celularActivo_quedaAsignado() throws Exception {
        Celular c = new Celular();
        c.setId("cel-1");
        c.setCodigoInterno("CEL-1");
        c.setMarca("Samsung");
        c.setEstado("activo");
        c.setResponsable("Ana");
        when(celularRepository.findAll()).thenReturn(List.of(c));

        StockFicha f = migrarUna();

        assertEquals("ASIGNADA", f.getEstado());
        assertEquals("PERSONA", f.getAsignacionTipo());
        assertEquals("Ana", f.getResponsableNombre());
    }

    @Test
    void colisionEntreDosPcs_noEscribeNingunaYSeInforma() throws Exception {
        when(computadoraRepository.findAll()).thenReturn(List.of(
                pc("uuid-64", "PC-64", "desktop", "Sin Asignar"),
                pc("uuid-64b", "PC-64", "desktop", "Sin Asignar")));

        MigracionStockFichasResultDTO r = service.migrar(false, false);

        assertEquals(0, r.getFichasCreadas());
        assertEquals(1, r.getColisiones().size());
        assertTrue(r.getColisiones().get(0).startsWith("PC-64"));
        verify(stockFichaRepository, never()).save(any());
    }

    @Test
    void lote_esUnaFichaConCantidad() throws Exception {
        PerifericoManual p = periferico("pm-l", "MOU-1", "mouse", "Sin Asignar", "DEPOSITO");
        p.setCantidad(5);
        when(perifericoManualRepository.findAll()).thenReturn(List.of(p));

        StockFicha f = migrarUna();

        assertEquals(5, f.getCantidad());
    }

    @Test
    void sobrescribir_conservaCreatedAtExistente() throws Exception {
        when(perifericoManualRepository.findAll()).thenReturn(List.of(periferico("pm-1", "TEC-1", "teclado", "Sin Asignar", "DEPOSITO")));
        Timestamp original = Timestamp.ofTimeSecondsAndNanos(1_700_000_000L, 0);
        when(stockFichaRepository.findAll()).thenReturn(List.of(
                StockFicha.builder().codigoInterno("TEC-1").refOrigen("perifericos_manuales/pm-1")
                        .createdAt(original).build()));

        service.migrar(true, false);

        ArgumentCaptor<StockFicha> cap = ArgumentCaptor.forClass(StockFicha.class);
        verify(stockFichaRepository).save(cap.capture());
        assertEquals(original, cap.getValue().getCreatedAt());
    }

    @Test
    void sinSobrescribir_omiteExistente() throws Exception {
        when(perifericoManualRepository.findAll()).thenReturn(List.of(periferico("pm-1", "TEC-1", "teclado", "Sin Asignar", "DEPOSITO")));
        when(stockFichaRepository.findAll()).thenReturn(List.of(
                StockFicha.builder().codigoInterno("TEC-1").refOrigen("perifericos_manuales/pm-1").build()));

        MigracionStockFichasResultDTO r = service.migrar(false, false);

        assertEquals(0, r.getFichasCreadas());
        assertEquals("ya_existe", r.getOmitidas().get(0).get("motivo"));
        verify(stockFichaRepository, never()).save(any());
    }

    @Test
    void fantasmaDelBackfillYAbsorbido_seOmiten() throws Exception {
        when(computadoraRepository.findAll()).thenReturn(List.of(pc("uuid-1", "PC-1", "desktop", "Asignada")));
        PerifericoManual fantasma = periferico("uuid-1", "PC-70", null, null, null);
        PerifericoManual absorbido = periferico("pm-abs", "PC-2", "desktop", "Reemplazada", "DEPOSITO");
        when(perifericoManualRepository.findAll()).thenReturn(List.of(fantasma, absorbido));

        MigracionStockFichasResultDTO r = service.migrar(false, true);

        assertEquals(1, r.getFichasCreadas());
        List<String> motivos = r.getOmitidas().stream().map(m -> m.get("motivo")).toList();
        assertTrue(motivos.contains("fantasma_backfill"));
        assertTrue(motivos.contains("absorbido"));
    }

    @Test
    void sinCodigo_generaSiguienteDelPrefijo() throws Exception {
        when(perifericoManualRepository.findAll()).thenReturn(List.of(
                periferico("pm-1", "TEC-7", "teclado", "Sin Asignar", "DEPOSITO"),
                periferico("pm-2", null, "teclado", "Sin Asignar", "DEPOSITO")));

        MigracionStockFichasResultDTO r = service.migrar(false, true);

        assertEquals(2, r.getFichasCreadas());
        assertEquals("perifericos_manuales/pm-2 → TEC-8", r.getCodigosGenerados().get(0));
    }

    @Test
    void vinculaMovimientosEnCorridaReal() throws Exception {
        MovimientoStock mov = new MovimientoStock();
        mov.setId("mov-1");
        mov.setCodigo("TEC-1");

        when(movimientoStockRepository.findAll()).thenReturn(List.of(mov));

        MigracionStockFichasResultDTO r = service.migrar(false, false);

        assertEquals(1, r.getMovimientosVinculados());
        verify(movimientoStockRepository).update(eq("mov-1"), eq(Map.of("ficha_codigo", "TEC-1")));
    }

    // ---------- helpers ----------

    private StockFicha migrarUna() throws Exception {
        service.migrar(false, false);
        ArgumentCaptor<StockFicha> cap = ArgumentCaptor.forClass(StockFicha.class);
        verify(stockFichaRepository).save(cap.capture());
        return cap.getValue();
    }

    @Test
    void codigoCompartidoEntreCargaManualYPc_laManualLoConservaYLaPcRecibeUnoNuevo() throws Exception {
        when(perifericoManualRepository.findAll()).thenReturn(
                List.of(periferico("pm-2", "PC-2", "computadora", "Sin Asignar", "DEPOSITO")));
        Computadora c = pc("uuid-rec", "PC-2", "desktop", "Asignada");
        when(computadoraRepository.findAll()).thenReturn(List.of(c));

        MigracionStockFichasResultDTO r = service.migrar(false, false);

        assertTrue(r.getColisiones().isEmpty());
        ArgumentCaptor<StockFicha> cap = ArgumentCaptor.forClass(StockFicha.class);
        verify(stockFichaRepository, org.mockito.Mockito.times(2)).save(cap.capture());
        Map<String, String> codigoPorRef = new java.util.HashMap<>();
        for (StockFicha f : cap.getAllValues()) codigoPorRef.put(f.getRefOrigen(), f.getCodigoInterno());
        assertEquals("PC-2", codigoPorRef.get("perifericos_manuales/pm-2"));
        assertEquals("PC-3", codigoPorRef.get("computadoras/uuid-rec"));
        verify(computadoraRepository).mergeUpdates("uuid-rec", Map.of("codigo_interno", "PC-3"));
    }

    @Test
    void cargaManualConCodigoReemplazada_seOmiteYNoGeneraCodigo() throws Exception {
        when(perifericoManualRepository.findAll()).thenReturn(List.of(
                periferico("pm-5", "PC-5-REEMPLAZADA", "computadora", "Baja", "BAJA")));

        MigracionStockFichasResultDTO r = service.migrar(false, false);

        assertEquals(1, r.getOmitidas().size());
        assertEquals("duplicado_reemplazado", r.getOmitidas().get(0).get("motivo"));
        assertTrue(r.getCodigosGenerados().isEmpty());
        verify(stockFichaRepository, never()).save(any());
    }

    @Test
    void codigoCompartidoEntreDosCargasManuales_sigueSiendoColision() throws Exception {
        when(perifericoManualRepository.findAll()).thenReturn(List.of(
                periferico("pm-a", "TEC-4", "teclado", "Sin Asignar", "DEPOSITO"),
                periferico("pm-b", "TEC-4", "teclado", "Sin Asignar", "DEPOSITO")));

        MigracionStockFichasResultDTO r = service.migrar(false, false);

        assertEquals(1, r.getColisiones().size());
        verify(stockFichaRepository, never()).save(any());
    }

    @Test
    void pcEnDepositoDadaDeBaja_quedaBajaYNoDisponible() throws Exception {
        Computadora c = pc("uuid-baja", "PC-12", "desktop", "BAJA");
        c.setEnDeposito(true);
        when(computadoraRepository.findAll()).thenReturn(List.of(c));

        StockFicha f = migrarUna();

        assertEquals(NormalizadorValoresStock.ESTADO_BAJA, f.getEstado());
    }

    @Test
    void pcSinCodigo_seLeEscribeElCodigoGeneradoEnComputadoras() throws Exception {
        Computadora c = pc("uuid-sin", null, "desktop", "Sin Asignar");
        c.setEnDeposito(true);
        when(computadoraRepository.findAll()).thenReturn(List.of(c));

        StockFicha f = migrarUna();

        assertEquals("PC-1", f.getCodigoInterno());
        verify(computadoraRepository).mergeUpdates("uuid-sin", java.util.Map.of("codigo_interno", "PC-1"));
    }

    @Test
    void pcSinCodigoConFantasma_usaElCodigoDelFantasma() throws Exception {
        Computadora c = pc("uuid-f", null, "desktop", "Sin Asignar");
        c.setEnDeposito(true);
        when(computadoraRepository.findAll()).thenReturn(List.of(c));
        when(perifericoManualRepository.findAll()).thenReturn(
                List.of(periferico("uuid-f", "PC-80", "desktop", "Sin Asignar", "DEPOSITO")));

        StockFicha f = migrarUna();

        assertEquals("PC-80", f.getCodigoInterno());
        verify(computadoraRepository).mergeUpdates("uuid-f", java.util.Map.of("codigo_interno", "PC-80"));
    }

    @Test
    void reEjecutar_reutilizaElCodigoDeLaFichaPorRefOrigen() throws Exception {
        PerifericoManual sinCodigo = periferico("pm-9", null, "teclado", "Sin Asignar", "DEPOSITO");
        when(perifericoManualRepository.findAll()).thenReturn(List.of(sinCodigo));
        when(stockFichaRepository.findAll()).thenReturn(List.of(
                StockFicha.builder().codigoInterno("TEC-7").refOrigen("perifericos_manuales/pm-9").build()));

        MigracionStockFichasResultDTO r = service.migrar(false, true);

        assertEquals(0, r.getFichasCreadas());
        assertEquals("ya_existe", r.getOmitidas().get(0).get("motivo"));
        assertEquals("TEC-7", r.getOmitidas().get(0).get("codigo"));
        assertTrue(r.getCodigosGenerados().isEmpty());
    }

    @Test
    void codigoDeOtraUnidad_noSePisaNiConSobrescribir() throws Exception {
        when(perifericoManualRepository.findAll()).thenReturn(
                List.of(periferico("pm-1", "TEC-1", "teclado", "Sin Asignar", "DEPOSITO")));
        when(stockFichaRepository.findAll()).thenReturn(List.of(
                StockFicha.builder().codigoInterno("TEC-1").refOrigen("perifericos_manuales/otro").build()));

        MigracionStockFichasResultDTO r = service.migrar(true, false);

        assertEquals("codigo_ocupado", r.getOmitidas().get(0).get("motivo"));
        verify(stockFichaRepository, never()).save(any());
    }

    @Test
    void codigoGenerado_noRepiteUnoQueYaExisteEnStockFichas() throws Exception {
        when(perifericoManualRepository.findAll()).thenReturn(
                List.of(periferico("pm-2", null, "teclado", "Sin Asignar", "DEPOSITO")));
        when(stockFichaRepository.findAll()).thenReturn(List.of(
                StockFicha.builder().codigoInterno("TEC-30").refOrigen("perifericos_manuales/otro").build()));

        StockFicha f = migrarUna();

        assertEquals("TEC-31", f.getCodigoInterno());
    }

    @Test
    void pcReemplazadaPorConciliacion_seOmite() throws Exception {
        Computadora c = pc("uuid-vieja", "PC-5", "desktop", "Sin Asignar");
        c.setFichaReemplazadaPor("uuid-canonica");
        when(computadoraRepository.findAll()).thenReturn(List.of(c));

        MigracionStockFichasResultDTO r = service.migrar(false, false);

        assertEquals(0, r.getFichasCreadas());
        assertEquals("reemplazada", r.getOmitidas().get(0).get("motivo"));
    }

    private static Estado estado(String nombre) {
        if (nombre == null) return null;
        Estado e = new Estado();
        e.setNombre(nombre);
        return e;
    }

    private static PerifericoManual periferico(String id, String codigo, String tipo, String estado, String ubicacion) {
        PerifericoManual p = new PerifericoManual();
        p.setId(id);
        p.setCodigoInterno(codigo);
        p.setTipo(tipo);
        p.setCantidad(1);
        p.setEstadoActual(estado(estado));
        p.setUbicacion(ubicacion);
        return p;
    }

    private static Computadora pc(String uuid, String codigo, String tipo, String estado) {
        Computadora pc = new Computadora();
        pc.setUuid(uuid);
        pc.setCodigoInterno(codigo);
        TipoEquipo t = new TipoEquipo();
        t.setTipo(tipo);
        pc.setTipoEquipo(t);
        pc.setEstadoActual(estado(estado));
        return pc;
    }
}
