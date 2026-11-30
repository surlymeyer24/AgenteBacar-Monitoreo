package com.bacarsa.inventario.util;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.bacarsa.inventario.mapper.HorarioUsoMapper;
import com.bacarsa.inventario.models.HorarioUso;
import com.google.cloud.Timestamp;

class HorarioUsoEvaluatorTest {

    private static final ZoneId ZONA = ZoneId.of(HorarioUsoMapper.ZONA_DEFAULT);

    private HorarioUso lunVie() {
        HorarioUso h = new HorarioUso();
        h.setModo("personalizado");
        h.setDias(List.of(1, 2, 3, 4, 5));
        h.setHoraInicio("08:00");
        h.setHoraFin("18:00");
        h.setZona(HorarioUsoMapper.ZONA_DEFAULT);
        return h;
    }

    private Instant local(int y, int m, int d, int hour, int min) {
        return LocalDateTime.of(y, m, d, hour, min).atZone(ZONA).toInstant();
    }

    private Timestamp syncReciente(Instant ahora) {
        return Timestamp.ofTimeSecondsAndNanos(ahora.minusSeconds(60).getEpochSecond(), 0);
    }

    @Test
    void sabadoFueraAunqueEnFranjaHoraria() {
        // 2026-11-28 fue sábado
        Instant sabado = local(2026, 11, 28, 10, 0);
        assertFalse(HorarioUsoEvaluator.estaDentroDeHorario(lunVie(), sabado));
        assertTrue(HorarioUsoEvaluator.estaFueraDeHorarioPrendida(
                lunVie(), syncReciente(sabado), sabado));
    }

    @Test
    void lunesDentroDeFranja() {
        // 2026-11-30 lunes
        Instant lunes = local(2026, 11, 30, 10, 0);
        assertTrue(HorarioUsoEvaluator.estaDentroDeHorario(lunVie(), lunes));
        assertFalse(HorarioUsoEvaluator.estaFueraDeHorarioPrendida(
                lunVie(), syncReciente(lunes), lunes));
    }

    @Test
    void lunesFueraDeFranjaPorHora() {
        Instant lunesNoche = local(2026, 11, 30, 20, 0);
        assertFalse(HorarioUsoEvaluator.estaDentroDeHorario(lunVie(), lunesNoche));
        assertTrue(HorarioUsoEvaluator.estaFueraDeHorarioPrendida(
                lunVie(), syncReciente(lunesNoche), lunesNoche));
    }

    @Test
    void sinSyncNoAlerta() {
        Instant sabado = local(2026, 11, 28, 10, 0);
        Timestamp viejo = Timestamp.ofTimeSecondsAndNanos(sabado.minusSeconds(3600).getEpochSecond(), 0);
        assertFalse(HorarioUsoEvaluator.estaFueraDeHorarioPrendida(lunVie(), viejo, sabado));
    }

    @Test
    void modo24hNuncaFuera() {
        HorarioUso h = new HorarioUso();
        h.setModo("24h");
        Instant sabado = local(2026, 11, 28, 10, 0);
        assertTrue(HorarioUsoEvaluator.estaDentroDeHorario(h, sabado));
        assertFalse(HorarioUsoEvaluator.estaFueraDeHorarioPrendida(
                h, syncReciente(sabado), sabado));
    }
}
