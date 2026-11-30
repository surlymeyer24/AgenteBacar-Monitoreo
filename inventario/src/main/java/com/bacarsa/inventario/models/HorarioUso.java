package com.bacarsa.inventario.models;

import java.util.ArrayList;
import java.util.List;

import com.google.cloud.firestore.annotation.PropertyName;

import lombok.Getter;
import lombok.Setter;

/**
 * Horario de uso esperado de una PC.
 * {@code dias}: 1=lunes … 7=domingo (ISO).
 */
@Getter
@Setter
public class HorarioUso {

    /** {@code 24h} o {@code personalizado}. */
    private String modo;

    private List<Integer> dias = new ArrayList<>();

    /** HH:mm local a la zona. */
    @Getter(onMethod_ = @PropertyName("hora_inicio"))
    @Setter(onMethod_ = @PropertyName("hora_inicio"))
    private String horaInicio;

    /** HH:mm local a la zona. */
    @Getter(onMethod_ = @PropertyName("hora_fin"))
    @Setter(onMethod_ = @PropertyName("hora_fin"))
    private String horaFin;

    /** IANA, p. ej. America/Argentina/Buenos_Aires. */
    private String zona;
}