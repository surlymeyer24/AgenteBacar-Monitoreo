package com.bacarsa.inventario.services;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class NormalizadorValoresStockTest {

    @Test
    void estado_sinonimosDepositoYVacíoASinAsignar() {
        assertEquals("Sin Asignar", NormalizadorValoresStock.estado(null));
        assertEquals("Sin Asignar", NormalizadorValoresStock.estado(""));
        assertEquals("Sin Asignar", NormalizadorValoresStock.estado("SIN_ASIGNAR"));
        assertEquals("Sin Asignar", NormalizadorValoresStock.estado("sin asignar"));
        assertEquals("Sin Asignar", NormalizadorValoresStock.estado("Sin Asignar"));
        assertEquals("Sin Asignar", NormalizadorValoresStock.estado("EN_DEPOSITO"));
        assertEquals("Sin Asignar", NormalizadorValoresStock.estado("En depósito"));
        assertEquals("Sin Asignar", NormalizadorValoresStock.estado("en_stock"));
        assertEquals("Sin Asignar", NormalizadorValoresStock.estado("DISPONIBLE"));
    }

    @Test
    void estado_valoresConocidosYDesconocido() {
        assertEquals("Asignada", NormalizadorValoresStock.estado("ASIGNADA"));
        assertEquals("Asignada", NormalizadorValoresStock.estado("Asignada"));
        assertEquals("Baja", NormalizadorValoresStock.estado("BAJA"));
        assertEquals("En mantenimiento", NormalizadorValoresStock.estado("EN_MANTENIMIENTO"));
        assertEquals("Activa", NormalizadorValoresStock.estado("Activa"));
    }

    @Test
    void condicion_sinonimosYVacío() {
        assertEquals("", NormalizadorValoresStock.condicion(null));
        assertEquals("", NormalizadorValoresStock.condicion("  "));
        assertEquals("Usado", NormalizadorValoresStock.condicion("USADA"));
        assertEquals("Usado", NormalizadorValoresStock.condicion("usado"));
        assertEquals("Usado", NormalizadorValoresStock.condicion("Usado"));
        assertEquals("Nuevo", NormalizadorValoresStock.condicion("NUEVA"));
        assertEquals("Nuevo", NormalizadorValoresStock.condicion("NUEVO"));
        assertEquals("Nuevo", NormalizadorValoresStock.condicion("nueva"));
        assertEquals("Reacondicionado", NormalizadorValoresStock.condicion("REACONDICIONADO"));
        assertEquals("Reacondicionado", NormalizadorValoresStock.condicion("reacondicionada"));
        assertEquals("Para repuesto", NormalizadorValoresStock.condicion("PARA REPUESTO"));
        assertEquals("Para repuesto", NormalizadorValoresStock.condicion("para_repuesto"));
        assertEquals("extraña", NormalizadorValoresStock.condicion("extraña"));
    }

    @Test
    void ubicacionCodigo_depositoYLegacyExacto() {
        assertEquals("", NormalizadorValoresStock.ubicacionCodigo(null));
        assertEquals("", NormalizadorValoresStock.ubicacionCodigo(""));
        assertEquals("deposito", NormalizadorValoresStock.ubicacionCodigo("DEPOSITO"));
        assertEquals("deposito", NormalizadorValoresStock.ubicacionCodigo("Depósito"));
        assertEquals("deposito", NormalizadorValoresStock.ubicacionCodigo("deposito"));
        assertEquals("Depósito Central", NormalizadorValoresStock.ubicacionCodigo("Depósito Central"));
        assertEquals("Depósito Pañol", NormalizadorValoresStock.ubicacionCodigo("Depósito Pañol"));
        assertEquals("SISTEMAS", NormalizadorValoresStock.ubicacionCodigo("SISTEMAS"));
    }
}
