package com.google.cloud.firestore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.bacarsa.inventario.models.StockFicha;

/**
 * El esquema de stock_fichas es snake_case (plan 2026-12-03). Vive en este paquete para usar el
 * mapper real del SDK (CustomClassMapper es package-private).
 */
class StockFichaMapeoFirestoreTest {

    @Test
    @SuppressWarnings("unchecked")
    void seSerializaEnSnakeCase() {
        StockFicha ficha = StockFicha.builder().codigoInterno("PC-1").tipo("DESKTOP")
                .serieOImei("SN-1").refOrigen("computadoras/ag-1").computadoraRef("ag-1")
                .responsableNombre("Ana").asignacionTipo("PERSONA").estado("ASIGNADA").build();

        Map<String, Object> doc = (Map<String, Object>) CustomClassMapper.convertToPlainJavaTypes(ficha);

        assertEquals("SN-1", doc.get("serie_o_imei"));
        assertEquals("computadoras/ag-1", doc.get("ref_origen"));
        assertEquals("ag-1", doc.get("computadora_ref"));
        assertEquals("Ana", doc.get("responsable_nombre"));
        assertEquals("PERSONA", doc.get("asignacion_tipo"));
        for (String camel : new String[] {"serieOImei", "refOrigen", "computadoraRef", "responsableNombre",
                "asignacionTipo", "codigoInterno", "createdAt", "updatedAt", "loteOrigen", "reemplazadaPor"}) {
            assertFalse(doc.containsKey(camel), "no debe escribirse " + camel);
        }
    }

    @Test
    void seLeeDesdeSnakeCase() {
        Map<String, Object> doc = new HashMap<>();
        doc.put("tipo", "NOTEBOOK");
        doc.put("ref_origen", "perifericos_manuales/m1");
        doc.put("computadora_ref", "ag-9");
        doc.put("reemplazada_por", "NB-2");

        StockFicha ficha = CustomClassMapper.convertToCustomClass(doc, StockFicha.class, null);

        assertEquals("perifericos_manuales/m1", ficha.getRefOrigen());
        assertEquals("ag-9", ficha.getComputadoraRef());
        assertEquals("NB-2", ficha.getReemplazadaPor());
    }
}
