package com.bacarsa.inventario.exception;

import java.util.List;

import com.bacarsa.inventario.dto.EquipoAsignadoDTO;

/** 409: el responsable ya tiene un equipo del mismo grupo; el cliente puede reenviar con confirmarAdicional. */
public class ResponsableConEquipoException extends ApiConflictException {

    public static final String MOTIVO = "RESPONSABLE_CON_EQUIPO";

    private final List<EquipoAsignadoDTO> equiposActuales;

    public ResponsableConEquipoException(String message, List<EquipoAsignadoDTO> equiposActuales) {
        super(message);
        this.equiposActuales = equiposActuales == null ? List.of() : List.copyOf(equiposActuales);
    }

    public List<EquipoAsignadoDTO> getEquiposActuales() {
        return equiposActuales;
    }
}
