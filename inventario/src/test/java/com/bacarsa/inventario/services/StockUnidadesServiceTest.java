package com.bacarsa.inventario.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.concurrent.ExecutionException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.bacarsa.inventario.models.Celular;
import com.bacarsa.inventario.models.Estado;
import com.bacarsa.inventario.models.PerifericoManual;
import com.bacarsa.inventario.models.StockFicha;
import com.bacarsa.inventario.repository.StockFichaRepository;
import com.bacarsa.inventario.repository.CelularRepository;
import com.bacarsa.inventario.repository.ComputadoraRepository;
import com.bacarsa.inventario.repository.PerifericoManualRepository;

@ExtendWith(MockitoExtension.class)
class StockUnidadesServiceTest {

    @Mock
    private PerifericoManualRepository perifericoManualRepository;
    @Mock
    private CelularRepository celularRepository;
    @Mock
    private ComputadoraRepository computadoraRepository;
    @Mock
    private StockFichaRepository stockFichaRepository;

    private StockUnidadesService service;

    @BeforeEach
    void setUp() {
        service = new StockUnidadesService(perifericoManualRepository, celularRepository, computadoraRepository, stockFichaRepository);
    }

    @Test
    void aDto_usaTipoEquipoDeLaFichaSiExiste() {
        StockFicha mini = StockFicha.builder().codigoInterno("PC-7").tipo("DESKTOP").tipoEquipo("mini_pc").build();
        StockFicha vieja = StockFicha.builder().codigoInterno("PC-8").tipo("DESKTOP").build();

        assertEquals("desktop", StockUnidadesService.aDto(mini).getTipo());
        assertEquals("mini_pc", StockUnidadesService.aDto(mini).getTipoEquipo());
        assertEquals("desktop", StockUnidadesService.aDto(vieja).getTipoEquipo());
    }

    @Test
    void elGetNoEscribe() throws Exception {
        PerifericoManual p = item("p-1", "TEC-1", "teclado");
        when(perifericoManualRepository.findAll()).thenReturn(List.of(p));

        assertEquals(1, service.listar().size());
        assertEquals("TEC-1", service.listar().get(0).getCodigo());

        verify(perifericoManualRepository, never()).mergeCodigoInterno(anyString(), anyString());
    }

    @Test
    void listar_incluyeCelularesEnStock() throws Exception {
        Celular cel = new Celular();
        cel.setId("cel-1");
        cel.setCodigoInterno("CEL-10");
        cel.setMarca("Samsung");
        cel.setModelo("Galaxy A54");
        cel.setImei("352000000000001");
        cel.setCondicion("NUEVO");
        cel.setArea("Sistemas");
        cel.setEstado("en_stock");

        when(celularRepository.findAll()).thenReturn(List.of(cel));

        assertEquals(1, service.listar().size());
        assertEquals("CEL-10", service.listar().get(0).getCodigo());
        assertEquals("celular", service.listar().get(0).getTipo());
        assertEquals("Samsung", service.listar().get(0).getMarca());
        assertEquals("Galaxy A54", service.listar().get(0).getModelo());
        // Proyección celular no copia condicion ni area
        assertEquals("", service.listar().get(0).getCondicion());
        assertEquals("", service.listar().get(0).getUbicacion());
        assertEquals("Sin Asignar", service.listar().get(0).getEstadoDeposito());
    }

    @Test
    void listar_conStockFichas_retornaFichasDirectamente() throws Exception {
        StockFicha ficha = StockFicha.builder()
                .codigoInterno("PC-100")
                .tipo("DESKTOP")
                .descripcion("Core i5 · 16 GB RAM · 512 GB SSD")
                .estado("EN_DEPOSITO")
                .ubicacion("DEPOSITO CENTRAL")
                .condicion("USADA")
                .build();

        when(stockFichaRepository.findAll()).thenReturn(List.of(ficha));
        service.setFuente(FuenteStock.fichas());

        var items = service.listar();
        assertEquals(1, items.size());
        assertEquals("PC-100", items.get(0).getCodigo());
        assertEquals("desktop", items.get(0).getTipo());
        assertEquals("deposito", items.get(0).getUbicacion());
        assertEquals("Sin Asignar", items.get(0).getEstadoDeposito());
        assertEquals("Usado", items.get(0).getCondicion());
        assertEquals("Core i5 · 16 GB RAM · 512 GB SSD", items.get(0).getDescripcionCompleta());
    }

    @Test
    void listar_stockFicha_normalizaEstadoYCondicion() throws Exception {
        StockFicha ficha = StockFicha.builder()
                .codigoInterno("TEC-9")
                .tipo("teclado")
                .estado("EN_DEPOSITO")
                .condicion("USADA")
                .ubicacion("DEPOSITO")
                .build();
        when(stockFichaRepository.findAll()).thenReturn(List.of(ficha));
        service.setFuente(FuenteStock.fichas());

        var dto = service.listar().get(0);
        assertEquals("Sin Asignar", dto.getEstadoDeposito());
        assertEquals("Usado", dto.getCondicion());
        assertEquals("deposito", dto.getUbicacion());
    }

    @Test
    void elBackfillEscribeSoloElCampoCodigoEnLaFichaSinCodigo() throws Exception {
        PerifericoManual yaTiene = item("p-vieja", "TEC-7", "teclado");
        PerifericoManual falta = item("p-nueva", null, "teclado");
        when(perifericoManualRepository.findAll()).thenReturn(List.of(yaTiene, falta));

        service.backfill();

        verify(perifericoManualRepository, times(1)).mergeCodigoInterno("p-nueva", "TEC-8");
        verify(perifericoManualRepository, never()).mergeCodigoInterno("p-vieja", "TEC-7");
    }

    @Test
    void elBackfillDePcEscribeEnComputadorasYNoCreaFantasmaEnPerifericos() throws Exception {
        com.bacarsa.inventario.models.Computadora pc = new com.bacarsa.inventario.models.Computadora();
        pc.setUuid("uuid-pc-1");
        com.bacarsa.inventario.models.TipoEquipo tipo = new com.bacarsa.inventario.models.TipoEquipo();
        tipo.setTipo("desktop");
        pc.setTipoEquipo(tipo);
        pc.setEstadoActual(crearEstado("Sin Asignar"));
        when(computadoraRepository.findAll()).thenReturn(List.of(pc));

        service.backfill();

        verify(computadoraRepository, times(1)).mergeUpdates(
                org.mockito.ArgumentMatchers.eq("uuid-pc-1"),
                org.mockito.ArgumentMatchers.argThat(m -> m.size() == 1
                        && String.valueOf(m.get("codigo_interno")).startsWith("PC-")));
        verify(perifericoManualRepository, never()).mergeCodigoInterno(anyString(), anyString());
    }

    @Test
    void listarFantasmasCodigo_devuelveSoloPerifericosConIdDeComputadora() throws Exception {
        com.bacarsa.inventario.models.Computadora pc = new com.bacarsa.inventario.models.Computadora();
        pc.setUuid("uuid-pc-1");
        when(computadoraRepository.findAll()).thenReturn(List.of(pc));
        when(perifericoManualRepository.findAll()).thenReturn(List.of(
                item("uuid-pc-1", "PC-70", null),
                item("p-real", "TEC-1", "teclado")));

        var fantasmas = service.listarFantasmasCodigo();

        assertEquals(1, fantasmas.size());
        assertEquals("uuid-pc-1", fantasmas.get(0).get("id"));
        assertEquals("PC-70", fantasmas.get(0).get("codigo_interno"));
    }

    @Test
    void listar_conFuenteLegacy_noLeeStockFichasAunqueExistan() throws Exception {
        when(perifericoManualRepository.findAll()).thenReturn(List.of(item("p-1", "TEC-1", "teclado")));

        var items = service.listar();

        assertEquals(1, items.size());
        assertEquals("TEC-1", items.get(0).getCodigo());
        verify(stockFichaRepository, never()).findAll();
    }

    @Test
    void listar_conFuenteFichas_cruzaHostnameYAgenteDesdeComputadoras() throws Exception {
        StockFicha ficha = StockFicha.builder()
                .codigoInterno("PC-64").tipo("DESKTOP").estado("ASIGNADA")
                .computadoraRef("uuid-64").asignacionTipo("PERSONA").responsableNombre("Juan")
                .build();
        StockFicha reemplazada = StockFicha.builder().codigoInterno("PC-9").estado("REEMPLAZADA").build();
        com.bacarsa.inventario.models.Computadora pc = new com.bacarsa.inventario.models.Computadora();
        pc.setUuid("uuid-64");
        pc.setHostname("PC-SUPERV-SP1");
        pc.setTieneAgente(true);
        when(stockFichaRepository.findAll()).thenReturn(List.of(ficha, reemplazada));
        when(computadoraRepository.findAll()).thenReturn(List.of(pc));
        service.setFuente(FuenteStock.fichas());

        var items = service.listar();

        assertEquals(1, items.size());
        assertEquals("PC-SUPERV-SP1", items.get(0).getHostname());
        assertEquals(Boolean.TRUE, items.get(0).getTieneAgente());
        assertEquals("uuid-64", items.get(0).getComputadoraRef());
        assertEquals("PERSONA", items.get(0).getAsignacionTipo());
        assertEquals("Asignada", items.get(0).getEstadoDeposito());
    }

    @Test
    void siFallaLecturaRetornaVacio() throws Exception {
        when(perifericoManualRepository.findAll()).thenThrow(new ExecutionException("caida", null));

        assertTrue(service.listar().isEmpty());
    }

    private static Estado crearEstado(String nombre) {
        Estado e = new Estado();
        e.setNombre(nombre);
        return e;
    }

    private static PerifericoManual item(String id, String codigo, String tipo) {
        PerifericoManual p = new PerifericoManual();
        p.setId(id);
        p.setCodigoInterno(codigo);
        p.setTipo(tipo);
        p.setCantidad(1);
        return p;
    }
}
