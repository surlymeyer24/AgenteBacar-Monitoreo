package com.bacarsa.inventario.util;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import com.bacarsa.inventario.mapper.HorarioUsoMapper;
import com.bacarsa.inventario.models.HorarioUso;
import com.google.cloud.Timestamp;

/**
 * Evalúa franja de uso y sync activo (mismo umbral que {@code DashboardService}: ~11,5 min).
 */
public final class HorarioUsoEvaluator {

    /** 2× ciclo agente 5 min + margen 90 s — alineado al front {@code syncActividad.js}. */
    public static final long SYNC_UMBRAL_ACTIVO_MS = 10L * 60 * 1000 + 90_000;

    private HorarioUsoEvaluator() {
    }

    public static boolean esSyncActivo(Timestamp ultimaSync, Instant ahora) {
        if (ultimaSync == null || ahora == null) {
            return false;
        }
        long age = ahora.toEpochMilli() - ultimaSync.toDate().toInstant().toEpochMilli();
        return age >= 0 && age < SYNC_UMBRAL_ACTIVO_MS;
    }

    /**
     * true si cae en un día permitido y dentro de [horaInicio, horaFin).
     * Sin config / 24h / inválido → true (nunca “fuera”).
     */
    public static boolean estaDentroDeHorario(HorarioUso config, Instant ahora) {
        if (config == null || ahora == null) {
            return true;
        }
        String modo = HorarioUsoMapper.normalizarModo(config.getModo());
        if (!"personalizado".equals(modo)) {
            return true;
        }
        List<Integer> dias = config.getDias();
        if (dias == null || dias.isEmpty()) {
            return true;
        }
        Integer desdeMin = parseHhMm(config.getHoraInicio());
        Integer hastaMin = parseHhMm(config.getHoraFin());
        if (desdeMin == null || hastaMin == null || desdeMin >= hastaMin) {
            return true;
        }
        ZoneId zona = zonaOf(config.getZona());
        ZonedDateTime zdt = ahora.atZone(zona);
        int dia = zdt.getDayOfWeek().getValue();
        if (!dias.contains(dia)) {
            return false;
        }
        int minutos = zdt.getHour() * 60 + zdt.getMinute();
        return minutos >= desdeMin && minutos < hastaMin;
    }

    /** Sync activo + personalizado + fuera de franja. */
    public static boolean estaFueraDeHorarioPrendida(HorarioUso config, Timestamp ultimaSync, Instant ahora) {
        if (!esSyncActivo(ultimaSync, ahora)) {
            return false;
        }
        if (config == null) {
            return false;
        }
        String modo = HorarioUsoMapper.normalizarModo(config.getModo());
        if (!"personalizado".equals(modo)) {
            return false;
        }
        return !estaDentroDeHorario(config, ahora);
    }

    public static String resumen(HorarioUso config) {
        if (config == null) {
            return "Sin horario";
        }
        String modo = HorarioUsoMapper.normalizarModo(config.getModo());
        if ("24h".equals(modo)) {
            return "24h";
        }
        if (!"personalizado".equals(modo)) {
            return "Sin horario";
        }
        List<Integer> dias = config.getDias() == null ? List.of() : config.getDias();
        return "días " + dias + " " + nullToDash(config.getHoraInicio()) + "–" + nullToDash(config.getHoraFin());
    }

    public static Integer parseHhMm(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String s = raw.trim();
        if (!s.matches("^([01]\\d|2[0-3]):[0-5]\\d$")) {
            return null;
        }
        int h = Integer.parseInt(s.substring(0, 2));
        int m = Integer.parseInt(s.substring(3, 5));
        return h * 60 + m;
    }

    private static ZoneId zonaOf(String raw) {
        String z = raw == null || raw.isBlank() ? HorarioUsoMapper.ZONA_DEFAULT : raw.trim();
        try {
            return ZoneId.of(z);
        } catch (Exception ex) {
            return ZoneId.of(HorarioUsoMapper.ZONA_DEFAULT);
        }
    }

    private static String nullToDash(String s) {
        return s == null || s.isBlank() ? "??" : s;
    }
}
