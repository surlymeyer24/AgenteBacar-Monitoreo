package com.bacarsa.inventario.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class HistorialHorarioEventoDTO {

    private String id;
    private String inicio;
    private String fin;
    private String ultimaVisto;
    private String hostname;
    private String resumenHorario;
    /** {@code abierto} | {@code cerrado} */
    private String estado;
    /** {@code volvio_horario} | {@code sin_sync} | null */
    private String motivoCierre;
}
