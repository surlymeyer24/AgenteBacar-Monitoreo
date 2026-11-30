package com.bacarsa.inventario.util;

import java.util.Set;
import java.util.regex.Pattern;

public final class SerialPerifericoHelper {

    private static final Set<String> PLACEHOLDERS = Set.of(
            "n/a", "na", "unknown", "default string", "default", "none", "not available",
            "not specified", "to be filled", "to be filled by o.e.m.", "to be filled by oem",
            "to be set by oem", "system serial number", "base board serial number", "xxxxxxxx");

    private static final Pattern SOLO_CEROS = Pattern.compile("^0+$");
    private static final Pattern SOLO_F = Pattern.compile("^[fF]+$");
    private static final Pattern SOLO_X = Pattern.compile("^[xX]+$");
    private static final Pattern UUID_CEROS = Pattern.compile("^0{8}-?0{4}-?0{4}-?0{4}-?0{12}$");
    private static final Pattern UUID_EFES = Pattern.compile("^[fF]{8}-?[fF]{4}-?[fF]{4}-?[fF]{4}-?[fF]{12}$");

    private SerialPerifericoHelper() {
    }

    public static boolean esSerialValido(String serial) {
        if (serial == null || serial.isBlank()) {
            return false;
        }
        String norm = serial.trim().toLowerCase();
        if (norm.length() < 4) {
            return false;
        }
        if (PLACEHOLDERS.contains(norm)) {
            return false;
        }
        if (norm.contains("to be filled") || norm.contains("o.e.m.")) {
            return false;
        }
        String compact = norm.replace("-", "").replace(" ", "");
        if (SOLO_CEROS.matcher(compact).matches() || SOLO_X.matcher(compact).matches()
                || SOLO_F.matcher(compact).matches()) {
            return false;
        }
        if (UUID_CEROS.matcher(norm).matches() || UUID_EFES.matcher(norm).matches()) {
            return false;
        }
        return true;
    }

    public static String normalizarSerial(String serial) {
        if (!esSerialValido(serial)) {
            return null;
        }
        return serial.trim().toLowerCase();
    }

    /** Identidad fuerte (MAC, BIOS, serial equipo) — misma heurística que periféricos. */
    public static boolean esIdentidadFuerteValida(String valor) {
        return esSerialValido(valor);
    }
}
