package com.bacarsa.inventario.services;

import com.bacarsa.inventario.dto.AsignarUnidadStockDTO;
import com.bacarsa.inventario.dto.MovimientoStockDTO;
import com.bacarsa.inventario.models.MovimientoStock;
import com.bacarsa.inventario.models.StockFicha;
import com.bacarsa.inventario.repository.AccessPointRepository;
import com.bacarsa.inventario.repository.CelularRepository;
import com.bacarsa.inventario.repository.ComputadoraRepository;
import com.bacarsa.inventario.repository.MovimientoStockRepository;
import com.bacarsa.inventario.repository.PerifericoManualRepository;
import com.bacarsa.inventario.repository.StockFichaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Asignar con app.stock.fuente=fichas (hallazgos 5 y 8 de la revisión del 2026-12-03). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StockAsignacionesFuenteFichasTest {

    @Mock MovimientoStockRepository movimientos;
    @Mock StockUnidadesService unidades;
    @Mock PerifericoManualRepository perifericos;
    @Mock ComputadoraRepository computadoras;
    @Mock CelularRepository celulares;
    @Mock AccessPointRepository accessPoints;
    @Mock StockFichaRepository fichas;

    StockAsignacionesService service;

    @BeforeEach
    void setUp() throws Exception {
        service = new StockAsignacionesService(movimientos, unidades, perifericos, computadoras, celulares,
                accessPoints, fichas);
        when(unidades.usaFichas()).thenReturn(true);
        // PC-12 venía de un periférico manual que quedó absorbido con el mismo código; la ficha ya apunta a la PC.
        FichaLectura absorbido = FichaLectura.de(
                ColeccionesStock.PERIFERICOS_MANUALES, "m9", "PC-12", "PC", null, "desktop",
                "Clon", "PC Clon", "", "Usado", "SIN_ASIGNAR", "2026-01-01", "deposito");
        FichaLectura pc = FichaLectura.de(
                ColeccionesStock.COMPUTADORAS, "ag-1", "PC-12", "PC", null, "desktop",
                "Dell", "OptiPlex", "SN-1", "Usado", "SIN_ASIGNAR", "2026-01-01", "deposito");
        when(unidades.leerFichas()).thenReturn(List.of(absorbido, pc));
        when(fichas.findById("PC-12")).thenReturn(StockFicha.builder().codigoInterno("PC-12").tipo("DESKTOP")
                .estado(NormalizadorValoresStock.ESTADO_EN_DEPOSITO).refOrigen("computadoras/ag-1")
                .computadoraRef("ag-1").cantidad(1).build());
        // asignar() lee sin cache para validar y para modificar un objeto propio.
        when(fichas.findByIdSinCache("PC-12")).thenAnswer(inv -> StockFicha.builder().codigoInterno("PC-12")
                .tipo("DESKTOP").estado(NormalizadorValoresStock.ESTADO_EN_DEPOSITO).refOrigen("computadoras/ag-1")
                .computadoraRef("ag-1").cantidad(1).build());
    }

    private static AsignarUnidadStockDTO aPersona() {
        return AsignarUnidadStockDTO.builder().asignacionTipo("PERSONA").responsable("Ana").motivo("Entrega").build();
    }

    @Test
    void asignarDespuesDeVincular_escribeEnLaPcYNoEnElPerifericoAbsorbido() throws Exception {
        service.asignar("PC-12", aPersona(), "admin");

        verify(computadoras).aplicarHistorial(eq("ag-1"), any());
        verify(perifericos, never()).actualizar(anyString(), anyMap());
    }

    @Test
    void siFallaGuardarLaFicha_elErrorSePropagaYElMovimientoNoQuedaActivo() throws Exception {
        doThrow(new java.util.concurrent.ExecutionException("firestore caído", null)).when(fichas).save(any());

        assertThrows(Exception.class, () -> service.asignar("PC-12", aPersona(), "admin"));
        verify(movimientos, never()).update(anyString(), eq(Map.of("estado", "Activa")));
    }

    @Test
    void listar_marcaOrigenStockSoloSiHayAsignacionActivaEnStock() throws Exception {
        StockFicha desdeStock = StockFicha.builder().codigoInterno("NB-3").tipo("NOTEBOOK").estado("ASIGNADA")
                .responsableNombre("Ana").build();
        StockFicha previa = StockFicha.builder().codigoInterno("PC-20").tipo("DESKTOP").estado("ASIGNADA")
                .responsableNombre("Beto").build();
        StockFicha devueltaAntes = StockFicha.builder().codigoInterno("PC-21").tipo("DESKTOP").estado("ASIGNADA")
                .responsableNombre("Caro").build();
        when(fichas.findAll()).thenReturn(List.of(desdeStock, previa, devueltaAntes));

        MovimientoStock activa = new MovimientoStock();
        activa.setFichaCodigo("nb-3");
        activa.setAccion("Asignación");
        activa.setEstado("Activa");
        activa.setTipoMovimiento("ASIGNACION");
        MovimientoStock finalizada = new MovimientoStock();
        finalizada.setCodigo("PC-21");
        finalizada.setAccion("Asignación");
        finalizada.setEstado("Finalizada");
        finalizada.setTipoMovimiento("ASIGNACION");
        when(movimientos.findAll()).thenReturn(List.of(activa, finalizada));

        Map<String, String> origen = new java.util.HashMap<>();
        for (MovimientoStockDTO dto : service.listar()) {
            origen.put(dto.getCodigo(), dto.getOrigen());
        }

        assertEquals(Map.of("NB-3", "STOCK", "PC-20", "PREVIA", "PC-21", "PREVIA"), origen);
    }
}
