package com.bacarsa.inventario.mapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.bacarsa.inventario.dto.HorarioUsoDTO;
import com.bacarsa.inventario.models.HorarioUso;

public final class HorarioUsoMapper {

    public static final String ZONA_DEFAULT = "America/Argentina/Buenos_Aires";

    private HorarioUsoMapper() {
    }

    public static HorarioUsoDTO toDTO(HorarioUso model) {
        if (model == null) {
            return null;
        }
        HorarioUsoDTO dto = new HorarioUsoDTO();
        dto.setModo(normalizarModo(model.getModo()));
        dto.setDias(model.getDias() == null ? List.of() : List.copyOf(model.getDias()));
        dto.setHoraInicio(model.getHoraInicio());
        dto.setHoraFin(model.getHoraFin());
        dto.setZona(model.getZona() == null || model.getZona().isBlank() ? ZONA_DEFAULT : model.getZona());
        return dto;
    }

    public static HorarioUso fromFirestoreMap(Object raw) {
        if (!(raw instanceof Map<?, ?> map)) {
            return null;
        }
        HorarioUso h = new HorarioUso();
        Object modo = map.get("modo");
        if (modo != null) {
            h.setModo(normalizarModo(String.valueOf(modo)));
        }
        Object diasRaw = map.get("dias");
        List<Integer> dias = new ArrayList<>();
        if (diasRaw instanceof List<?> list) {
            for (Object item : list) {
                Integer n = toInt(item);
                if (n != null) {
                    dias.add(n);
                }
            }
        }
        h.setDias(dias);
        h.setHoraInicio(leerHora(map, "hora_inicio", "horaInicio", "desde"));
        h.setHoraFin(leerHora(map, "hora_fin", "horaFin", "hasta"));
        Object zona = map.get("zona");
        if (zona != null && !String.valueOf(zona).isBlank()) {
            h.setZona(String.valueOf(zona).trim());
        } else {
            h.setZona(ZONA_DEFAULT);
        }
        return h;
    }

    public static HorarioUso fromDTO(HorarioUsoDTO dto) {
        if (dto == null) {
            return null;
        }
        HorarioUso h = new HorarioUso();
        h.setModo(dto.getModo());
        h.setDias(dto.getDias() == null ? new ArrayList<>() : new ArrayList<>(dto.getDias()));
        h.setHoraInicio(dto.getHoraInicio());
        h.setHoraFin(dto.getHoraFin());
        h.setZona(dto.getZona());
        return h;
    }

    /** Mapa listo para merge en Firestore ({@code horario_uso}). */
    public static Map<String, Object> toFirestoreMap(HorarioUsoDTO dto) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("modo", dto.getModo());
        out.put("dias", dto.getDias() == null ? List.of() : new ArrayList<>(dto.getDias()));
        out.put("hora_inicio", dto.getHoraInicio());
        out.put("hora_fin", dto.getHoraFin());
        String zona = dto.getZona() == null || dto.getZona().isBlank() ? ZONA_DEFAULT : dto.getZona().trim();
        out.put("zona", zona);
        return out;
    }

    /** Acepta alias legacy {@code franja} → {@code personalizado}. */
    public static String normalizarModo(String raw) {
        String m = raw == null ? "" : raw.trim().toLowerCase();
        if ("franja".equals(m)) {
            return "personalizado";
        }
        return m;
    }

    private static String leerHora(Map<?, ?> map, String... keys) {
        for (String key : keys) {
            Object v = map.get(key);
            if (v != null && !String.valueOf(v).isBlank()) {
                return String.valueOf(v).trim();
            }
        }
        return null;
    }

    private static Integer toInt(Object raw) {
        if (raw instanceof Number n) {
            return n.intValue();
        }
        if (raw instanceof String s && !s.isBlank()) {
            try {
                return Integer.parseInt(s.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}
