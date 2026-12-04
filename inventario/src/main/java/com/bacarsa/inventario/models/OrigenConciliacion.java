package com.bacarsa.inventario.models;

import lombok.Getter;

@Getter
public enum OrigenConciliacion {
    PRIMER_REPORTE("Primer reporte"),
    RETROACTIVA("Retroactiva"),
    /** Match dudoso de identidad (sin id fuerte o varios candidatos): UI «¿Unir a…?». */
    IDENTIDAD_DUDOSA("Identidad dudosa"),
    /** Agente nuevo sin match: la UI lo vincula a una ficha PC/NB de stock_fichas sin agente. */
    SIN_VINCULAR("Sin vincular");

    private final String nombre;

    OrigenConciliacion(String nombre) {
        this.nombre = nombre;
    }
}
