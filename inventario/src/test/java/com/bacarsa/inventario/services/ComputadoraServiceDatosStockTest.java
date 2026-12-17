package com.bacarsa.inventario.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.bacarsa.inventario.dto.ComputadoraStockUpdateDTO;
import com.bacarsa.inventario.models.Computadora;
import com.bacarsa.inventario.models.StockFicha;
import com.bacarsa.inventario.repository.ComputadoraRepository;
import com.bacarsa.inventario.repository.StockFichaRepository;

/** Editar una PC desde el depósito (POST /api/computadoras/{uuid}/datos-stock) con fuente=fichas. */
class ComputadoraServiceDatosStockTest {

    private final ComputadoraRepository repo = mock(ComputadoraRepository.class);
    private final ResponsableService responsables = mock(ResponsableService.class);
    private final ComputadoraHistorialService historial = mock(ComputadoraHistorialService.class);
    private final StockFichaRepository fichas = mock(StockFichaRepository.class);
    private final StockUnidadesService unidades = mock(StockUnidadesService.class);
    private final ComputadoraService service =
            new ComputadoraService(repo, responsables, historial, fichas, unidades);

    private StockFicha ficha;

    @BeforeEach
    void setUp() throws Exception {
        Computadora pc = new Computadora();
        pc.setUuid("ag-15");
        pc.setHostname("PC-SUPERV");
        pc.setCodigoInterno("PC-15");
        when(repo.findByUuid("ag-15")).thenReturn(pc);
        ficha = StockFicha.builder().codigoInterno("PC-15").tipo("DESKTOP").estado("EN_DEPOSITO")
                .ubicacion("deposito").condicion(null).computadoraRef("ag-15").marca("Dell").build();
        when(fichas.findById("PC-15")).thenReturn(ficha);
        when(fichas.findAll()).thenReturn(List.of(ficha));
    }

    private static ComputadoraStockUpdateDTO edicion() {
        ComputadoraStockUpdateDTO dto = new ComputadoraStockUpdateDTO();
        dto.setCondicion("USADA");
        dto.setUbicacionStock("mezon_transportista");
        dto.setComentarios("le falta la fuente");
        dto.setDescripcionStock("i5-1240P · 16 GB");
        return dto;
    }

    @Test
    void conFuenteFichas_laEdicionSeReplicaEnLaFicha() throws Exception {
        when(unidades.usaFichas()).thenReturn(true);

        service.actualizarDatosStock("ag-15", edicion(), "uid");

        ArgumentCaptor<StockFicha> cap = ArgumentCaptor.forClass(StockFicha.class);
        verify(fichas).save(cap.capture());
        StockFicha guardada = cap.getValue();
        assertEquals("USADO", guardada.getCondicion());
        assertEquals("mezon_transportista", guardada.getUbicacion());
        assertEquals("le falta la fuente", guardada.getComentarios());
        assertEquals("i5-1240P · 16 GB", guardada.getDescripcion());
        assertEquals("Dell", guardada.getMarca());
        assertEquals("EN_DEPOSITO", guardada.getEstado());
    }

    @Test
    void cambiarTipoEquipoAMiniPc_seReplicaEnLaFicha() throws Exception {
        when(unidades.usaFichas()).thenReturn(true);
        ComputadoraStockUpdateDTO dto = new ComputadoraStockUpdateDTO();
        dto.setTipoEquipo("mini_pc");

        service.actualizarDatosStock("ag-15", dto, "uid");

        ArgumentCaptor<StockFicha> cap = ArgumentCaptor.forClass(StockFicha.class);
        verify(fichas).save(cap.capture());
        assertEquals("mini_pc", cap.getValue().getTipoEquipo());
        assertEquals("DESKTOP", cap.getValue().getTipo());
    }

    @Test
    void cambiarTipoEquipoDesdeElDetalleDeLaPc_seReplicaEnLaFicha() throws Exception {
        ficha.setTipoEquipo("mini_pc");

        service.editarFicha("ag-15", java.util.Map.of("tipoEquipo", "desktop"), "uid");

        ArgumentCaptor<StockFicha> cap = ArgumentCaptor.forClass(StockFicha.class);
        verify(fichas).save(cap.capture());
        assertEquals("desktop", cap.getValue().getTipoEquipo());
    }

    @Test
    void editarDetalleSinTipoEquipo_noTocaElTipoDeLaFicha() throws Exception {
        ficha.setTipoEquipo("mini_pc");

        service.editarFicha("ag-15", java.util.Map.of("condicion", "USADA"), "uid");

        ArgumentCaptor<StockFicha> cap = ArgumentCaptor.forClass(StockFicha.class);
        verify(fichas).save(cap.capture());
        assertEquals("mini_pc", cap.getValue().getTipoEquipo());
    }

    @Test
    void ubicacionStockDefaultDelModal_quedaComoDeposito() throws Exception {
        when(unidades.usaFichas()).thenReturn(true);
        ficha.setUbicacion("mezon_transportista");
        ComputadoraStockUpdateDTO dto = new ComputadoraStockUpdateDTO();
        dto.setUbicacionStock("stock");
        dto.setCondicion("");

        service.actualizarDatosStock("ag-15", dto, "uid");

        ArgumentCaptor<StockFicha> cap = ArgumentCaptor.forClass(StockFicha.class);
        verify(fichas).save(cap.capture());
        assertEquals("deposito", cap.getValue().getUbicacion());
        assertNull(cap.getValue().getCondicion());
    }

    @Test
    void fichaAsignada_noRecibeUbicacionDeDeposito() throws Exception {
        when(unidades.usaFichas()).thenReturn(true);
        ficha.setEstado("ASIGNADA");
        ficha.setUbicacion(null);

        service.actualizarDatosStock("ag-15", edicion(), "uid");

        ArgumentCaptor<StockFicha> cap = ArgumentCaptor.forClass(StockFicha.class);
        verify(fichas).save(cap.capture());
        assertNull(cap.getValue().getUbicacion());
        assertEquals("USADO", cap.getValue().getCondicion());
    }

    @Test
    void conFuenteLegacy_noTocaStockFichas() throws Exception {
        when(unidades.usaFichas()).thenReturn(false);

        service.actualizarDatosStock("ag-15", edicion(), "uid");

        verify(fichas, never()).save(any());
    }

    @Test
    void siFallaGuardarLaFicha_elErrorSePropaga() throws Exception {
        when(unidades.usaFichas()).thenReturn(true);
        doThrow(new java.util.concurrent.ExecutionException("firestore caído", null)).when(fichas).save(any());

        assertThrows(IllegalStateException.class, () -> service.actualizarDatosStock("ag-15", edicion(), "uid"));
    }
}
