package com.bacarsa.inventario.dto;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class HorarioUsoMasivoDTO {

    @NotNull
    @NotEmpty
    private List<String> uuids;

    @NotNull
    @Valid
    private HorarioUsoDTO horario;
}
