package com.bacarsa.inventario.models;

import lombok.Getter;

@Getter
public enum OrigenConciliacion {
    PRIMER_REPORTE("Primer reporte"),
    RETROACTIVA("Retroactiva"),
    /** Match dudoso de identidad (sin id fuerte o varios candidatos): UI «¿Unir a…?». */
    IDENTIDAD_DUDOSA("Identidad dudosa");

    private final String nombre;

    OrigenConciliacion(String nombre) {
        this.nombre = nombre;
    }
}
