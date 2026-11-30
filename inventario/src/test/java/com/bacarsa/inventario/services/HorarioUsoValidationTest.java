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
        body.setDesde("08:00");
        body.setHasta("18:00");

        HorarioUsoDTO out = ComputadoraService.validarYNormalizarHorarioUso(body);

        assertEquals("24h", out.getModo());
        assertTrue(out.getDias().isEmpty());
        assertNull(out.getDesde());
        assertNull(out.getHasta());
        assertEquals(HorarioUsoMapper.ZONA_DEFAULT, out.getZona());
    }

    @Test
    void franjaValidaNormalizaDias() {
        HorarioUsoDTO body = new HorarioUsoDTO();
        body.setModo("franja");
        body.setDias(List.of(5, 1, 1, 3));
        body.setDesde("08:00");
        body.setHasta("18:00");

        HorarioUsoDTO out = ComputadoraService.validarYNormalizarHorarioUso(body);

        assertEquals("franja", out.getModo());
        assertEquals(List.of(1, 3, 5), out.getDias());
        assertEquals("08:00", out.getDesde());
        assertEquals("18:00", out.getHasta());
    }

    @Test
    void aliasPersonalizadoSeNormalizaAFranja() {
        HorarioUsoDTO body = new HorarioUsoDTO();
        body.setModo("personalizado");
        body.setDias(List.of(1, 2, 3, 4, 5));
        body.setDesde("09:00");
        body.setHasta("17:00");

        HorarioUsoDTO out = ComputadoraService.validarYNormalizarHorarioUso(body);
        assertEquals("franja", out.getModo());
    }

    @Test
    void horaInvalidaEsRechazada() {
        HorarioUsoDTO body = new HorarioUsoDTO();
        body.setModo("franja");
        body.setDias(List.of(1));
        body.setDesde("8:00");
        body.setHasta("18:00");

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> ComputadoraService.validarYNormalizarHorarioUso(body));
        assertTrue(ex.getMessage().contains("desde"));
    }

    @Test
    void franjaSinDiasEsRechazada() {
        HorarioUsoDTO body = new HorarioUsoDTO();
        body.setModo("franja");
        body.setDias(List.of());
        body.setDesde("08:00");
        body.setHasta("18:00");

        assertThrows(IllegalArgumentException.class,
                () -> ComputadoraService.validarYNormalizarHorarioUso(body));
    }
}
