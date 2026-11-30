package com.bacarsa.inventario.services;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Normaliza estado / condición / ubicación de stock al armar el DTO de lectura.
 * No migra datos en Firestore: solo unifica el vocabulario expuesto a la UI.
 */
public final class NormalizadorValoresStock {

    private NormalizadorValoresStock() {
    }

    public static String estado(String raw) {
        if (raw == null || raw.isBlank()) {
            return "Sin Asignar";
        }
        String k = clave(raw);
        return switch (k) {
            case "sin_asignar", "sinasignar",
                    "en_deposito", "endeposito",
                    "en_stock", "enstock",
                    "disponible" -> "Sin Asignar";
            case "asignada" -> "Asignada";
            case "baja" -> "Baja";
            case "en_mantenimiento", "enmantenimiento", "mantenimiento" -> "En mantenimiento";
            default -> raw.trim();
        };
    }

    public static String condicion(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String k = clave(raw);
        return switch (k) {
            case "usada", "usado" -> "Usado";
            case "nueva", "nuevo" -> "Nuevo";
            case "reacondicionado", "reacondicionada" -> "Reacondicionado";
            case "para_repuesto", "pararepuesto" -> "Para repuesto";
            default -> raw.trim();
        };
    }

    /**
     * Código de catálogo {@code ubicaciones_stock} cuando hay alias conocido;
     * si no, el valor original (p. ej. "Depósito Central" / "Depósito Pañol").
     */
    public static String ubicacionCodigo(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String trimmed = raw.trim();
        String k = clave(trimmed);
        if ("deposito".equals(k)) {
            return "deposito";
        }
        return trimmed;
    }

    static String clave(String raw) {
        String s = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
        s = s.toLowerCase(Locale.ROOT);
        s = s.replace('-', '_').replace(' ', '_');
        while (s.contains("__")) {
            s = s.replace("__", "_");
        }
        return s;
    }
}
