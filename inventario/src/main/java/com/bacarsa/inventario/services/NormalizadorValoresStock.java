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
        // Decisión 2026-12-03: todas las variantes de depósito se unifican en "deposito".
        if (k.equals("deposito") || k.startsWith("deposito_") || k.equals("stock") || k.startsWith("stock_")) {
            return UBICACION_DEPOSITO;
        }
        return trimmed;
    }

    // ---- Valores canónicos de ESCRITURA en stock_fichas ----

    public static final String ESTADO_EN_DEPOSITO = "EN_DEPOSITO";
    public static final String ESTADO_ASIGNADA = "ASIGNADA";
    public static final String ESTADO_BAJA = "BAJA";
    public static final String ESTADO_REEMPLAZADA = "REEMPLAZADA";
    public static final String ESTADO_EN_MANTENIMIENTO = "EN_MANTENIMIENTO";
    public static final String UBICACION_DEPOSITO = "deposito";

    /** EN_DEPOSITO | ASIGNADA | BAJA | REEMPLAZADA. Vacío o desconocido → EN_DEPOSITO. */
    public static String estadoFicha(String raw) {
        if (raw == null || raw.isBlank()) {
            return ESTADO_EN_DEPOSITO;
        }
        String k = clave(raw);
        return switch (k) {
            case "asignada", "asignado", "activo", "activa", "en_uso" -> ESTADO_ASIGNADA;
            case "baja", "dada_de_baja" -> ESTADO_BAJA;
            // No disponible para asignar: no se aplana a EN_DEPOSITO.
            case "en_mantenimiento", "enmantenimiento", "mantenimiento", "en_reparacion" -> ESTADO_EN_MANTENIMIENTO;
            case "reemplazada" -> ESTADO_REEMPLAZADA;
            default -> ESTADO_EN_DEPOSITO;
        };
    }

    /** NUEVO | USADO | REACONDICIONADO | PARA_REPUESTO | null. */
    public static String condicionFicha(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String k = clave(raw);
        return switch (k) {
            case "nueva", "nuevo" -> "NUEVO";
            case "usada", "usado" -> "USADO";
            case "reacondicionado", "reacondicionada", "reparada", "reparado" -> "REACONDICIONADO";
            case "para_repuesto", "pararepuesto", "repuesto" -> "PARA_REPUESTO";
            default -> raw.trim().toUpperCase(Locale.ROOT);
        };
    }

    /** Código de ubicaciones_stock. Todas las variantes de depósito (y vacío) → "deposito". */
    public static String ubicacionFicha(String raw) {
        if (raw == null || raw.isBlank()) {
            return UBICACION_DEPOSITO;
        }
        String k = clave(raw);
        if (k.equals("deposito") || k.startsWith("deposito_") || k.equals("stock") || k.startsWith("stock_")) {
            return UBICACION_DEPOSITO;
        }
        return k;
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
