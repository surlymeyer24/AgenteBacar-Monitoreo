package com.bacarsa.inventario.services;

import com.bacarsa.inventario.models.Computadora;
import com.bacarsa.inventario.models.StockFicha;
import com.bacarsa.inventario.repository.ComputadoraRepository;
import com.bacarsa.inventario.repository.StockFichaRepository;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CodigoStockServiceTest {

    @Test
    void tomaElMaximoEntreFichasYComputadoras() throws Exception {
        StockFichaRepository fichas = mock(StockFichaRepository.class);
        StockUnidadesService unidades = mock(StockUnidadesService.class);
        ComputadoraRepository computadoras = mock(ComputadoraRepository.class);
        when(fichas.findAll()).thenReturn(List.of(StockFicha.builder().codigoInterno("PC-10").build()));
        // PC-64 solo existe en computadoras.codigo_interno (llega por leerFichas)
        FichaLectura pc64 = FichaLectura.de(
                ColeccionesStock.COMPUTADORAS, "uuid-64", "PC-64", "PC", null, "desktop",
                "Dell", "OptiPlex", "SN", "Usado", "ASIGNADA", "2026-01-01", "MONITOREO");
        when(unidades.leerFichas()).thenReturn(List.of(pc64));

        String codigo = new CodigoStockService(fichas, unidades, computadoras).siguiente("PC");

        assertEquals("PC-65", codigo);
    }

    @Test
    void saltaCodigosOcupadosEnComputadoras() throws Exception {
        StockFichaRepository fichas = mock(StockFichaRepository.class);
        ComputadoraRepository computadoras = mock(ComputadoraRepository.class);
        when(fichas.findAll()).thenReturn(List.of(StockFicha.builder().codigoInterno("NB-3").build()));
        when(computadoras.findByCodigoInterno(anyString())).thenReturn(null);
        when(computadoras.findByCodigoInterno("NB-4")).thenReturn(new Computadora());

        assertEquals("NB-5", new CodigoStockService(fichas, null, computadoras).siguiente("NB"));
    }

    @Test
    void prefijosDeTresLetrasYOtrosPrefijosNoSeMezclan() {
        assertEquals("MON-8", CodigoStockService.siguiente("MON", List.of("MON-7", "PC-99", "MONITOR-1"), null));
    }

    @Test
    void siNoPuedeLeerStockFichasFalla() throws Exception {
        StockFichaRepository fichas = mock(StockFichaRepository.class);
        when(fichas.findAll()).thenThrow(new java.util.concurrent.ExecutionException("caído", null));

        assertThrows(IllegalStateException.class,
                () -> new CodigoStockService(fichas, null, null).siguiente("PC"));
    }
}
