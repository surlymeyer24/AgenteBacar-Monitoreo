package com.bacarsa.inventario.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.bacarsa.inventario.dto.HorarioUsoDTO;
import com.bacarsa.inventario.mapper.HorarioUsoMapper;

class HorarioUsoValidationTest {

    @Test
    void modo24hLimpiaDiasYHoras() {
        HorarioUsoDTO body = new HorarioUsoDTO();
        body.setModo("24h");
        body.setDias(List.of(1, 2));
        body.setHoraInicio("08:00");
        body.setHoraFin("18:00");

        HorarioUsoDTO out = ComputadoraService.validarYNormalizarHorarioUso(body);

        assertEquals("24h", out.getModo());
        assertTrue(out.getDias().isEmpty());
        assertNull(out.getHoraInicio());
        assertNull(out.getHoraFin());
        assertEquals(HorarioUsoMapper.ZONA_DEFAULT, out.getZona());
    }

    @Test
    void personalizadoValidoNormalizaDias() {
        HorarioUsoDTO body = new HorarioUsoDTO();
        body.setModo("personalizado");
        body.setDias(List.of(5, 1, 1, 3));
        body.setHoraInicio("08:00");
        body.setHoraFin("18:00");

        HorarioUsoDTO out = ComputadoraService.validarYNormalizarHorarioUso(body);

        assertEquals("personalizado", out.getModo());
        assertEquals(List.of(1, 3, 5), out.getDias());
        assertEquals("08:00", out.getHoraInicio());
        assertEquals("18:00", out.getHoraFin());
    }

    @Test
    void aliasFranjaSeNormalizaAPersonalizado() {
        HorarioUsoDTO body = new HorarioUsoDTO();
        body.setModo("franja");
        body.setDias(List.of(1, 2, 3, 4, 5));
        body.setHoraInicio("09:00");
        body.setHoraFin("17:00");

        HorarioUsoDTO out = ComputadoraService.validarYNormalizarHorarioUso(body);
        assertEquals("personalizado", out.getModo());
    }

    @Test
    void inicioNoAnteriorAFinEsRechazado() {
        HorarioUsoDTO body = new HorarioUsoDTO();
        body.setModo("personalizado");
        body.setDias(List.of(1));
        body.setHoraInicio("18:00");
        body.setHoraFin("08:00");

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> ComputadoraService.validarYNormalizarHorarioUso(body));
        assertTrue(ex.getMessage().contains("horaInicio"));
    }

    @Test
    void personalizadoSinDiasEsRechazado() {
        HorarioUsoDTO body = new HorarioUsoDTO();
        body.setModo("personalizado");
        body.setDias(List.of());
        body.setHoraInicio("08:00");
        body.setHoraFin("18:00");

        assertThrows(IllegalArgumentException.class,
                () -> ComputadoraService.validarYNormalizarHorarioUso(body));
    }
}