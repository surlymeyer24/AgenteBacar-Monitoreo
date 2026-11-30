package com.bacarsa.inventario.dto;

import java.util.ArrayList;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class HorarioUsoDTO {

    /** {@code 24h} o {@code personalizado}. */
    private String modo;

    /** 1=lunes … 7=domingo. */
    private List<Integer> dias = new ArrayList<>();

    /** HH:mm */
    private String horaInicio;

    /** HH:mm */
    private String horaFin;

    private String zona;
}