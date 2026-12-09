package com.bacarsa.inventario.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Equipo que un responsable ya tiene asignado (aviso de asignación adicional). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EquipoAsignadoDTO {

    private String codigo;
    private String tipo;
    private String descripcion;

    /** "STOCK" (ficha ASIGNADA en stock_fichas) o "PREVIA" (asignación anterior a Stock). */
    private String origen;
}
