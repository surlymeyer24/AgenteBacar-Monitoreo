package com.bacarsa.inventario.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Cascada de identidad del agente. Hostname nunca es id fuerte.
 * El servidor nunca inventa un BIOS UUID.
 */
public final class IdentidadEquipoHelper {

    public enum Fuente {
        BIOS_UUID,
        PLACA_SERIAL,
        DISCO_SISTEMA,
        MACHINE_GUID,
        AGENTE_LOCAL,
        HOSTNAME_DEBIL,
        NINGUNA
    }

    public record IdentidadResuelta(
            Fuente fuente,
            String valor,
            boolean fuerte,
            String biosUuid,
            String motherboardSerial,
            String discoSistemaSerial,
            String machineGuid,
            String agenteLocalId,
            String hostname,
            String serialEquipo,
            String marca,
            String modelo,
            List<String> rechazos) {

        public Map<String, Object> camposPersistibles() {
            Map<String, Object> out = new LinkedHashMap<>();
            if (usable(biosUuid)) {
                out.put("bios_uuid", biosUuid.trim());
            }
            if (usableSerial(motherboardSerial)) {
                out.put("motherboard_serial", motherboardSerial.trim());
            }
            if (usableSerial(discoSistemaSerial)) {
                out.put("disco_sistema_serial", discoSistemaSerial.trim());
            }
            if (usableGuid(machineGuid)) {
                out.put("machine_guid", machineGuid.trim());
            }
            if (usableGuid(agenteLocalId)) {
                out.put("agente_local_id", agenteLocalId.trim());
            }
            if (usableSerial(serialEquipo)) {
                out.put("serial_equipo", serialEquipo.trim());
            }
            if (fuente != null && fuente != Fuente.NINGUNA) {
                out.put("identidad_fuente", fuente.name());
            }
            if (hostname != null && !hostname.isBlank()) {
                out.put("hostname", hostname.trim());
            }
            return out;
        }
    }

    private static final Set<String> PLACEHOLDERS = Set.of(
            "n/a", "na", "none", "null", "unknown", "undefined",
            "default string", "default", "not available", "not specified",
            "not present", "not applicable", "to be filled",
            "to be filled by o.e.m.", "to be filled by oem",
            "to be set by oem", "system serial number",
            "base board serial number", "chassis serial number",
            "enter serial", "xxxxxxxx");

    private static final Pattern SOLO_CEROS = Pattern.compile("^0+$");
    private static final Pattern SOLO_F = Pattern.compile("^[fF]+$");
    private static final Pattern SOLO_X = Pattern.compile("^[xX]+$");
    private static final Pattern UUID_CEROS = Pattern.compile(
            "^0{8}-?0{4}-?0{4}-?0{4}-?0{12}$");
    private static final Pattern UUID_EFES = Pattern.compile(
            "^[fF]{8}-?[fF]{4}-?[fF]{4}-?[fF]{4}-?[fF]{12}$");
    /** Placeholder conocido de placas/clones (signageOS / SMBIOS basura). */
    private static final String UUID_OEM_BASURA = "03000200-0400-0500-0006-000700080009";

    private IdentidadEquipoHelper() {
    }

    public static IdentidadResuelta resolver(Map<String, Object> payload) {
        Map<String, Object> src = payload == null ? Map.of() : payload;
        List<String> rechazos = new ArrayList<>();

        String biosRaw = primero(src, "bios_uuid", "biosUuid", "uuid_bios");
        String bios = normalizarBios(biosRaw, rechazos);

        String placaRaw = primero(src, "motherboard_serial", "motherboardSerial", "serial_placa", "placa_serial");
        String placa = normalizarSerialCampo(placaRaw, "placa", rechazos);

        String discoRaw = primero(src, "disco_sistema_serial", "discoSistemaSerial",
                "system_disk_serial", "serial_disco_sistema");
        String disco = normalizarSerialCampo(discoRaw, "disco", rechazos);

        String machineRaw = primero(src, "machine_guid", "machineGuid", "windows_machine_guid");
        String machine = normalizarGuidCampo(machineRaw, "MachineGuid", rechazos);

        String localRaw = primero(src, "agente_local_id", "agenteLocalId", "agent_local_id", "local_id");
        // uuid del payload puede ser el id local del agente si ya cascadió del lado cliente
        String uuidPayload = primero(src, "uuid");
        String local = normalizarGuidCampo(localRaw, "agente_local", rechazos);
        if (local == null && uuidPayload != null && pareceUuidEstable(uuidPayload)
                && !igualIgnoreCase(uuidPayload, primero(src, "hostname"))) {
            // Solo aceptar uuid payload como local si no es el hostname (legacy).
            local = uuidPayload.trim();
        }

        String hostname = texto(primero(src, "hostname"));
        String serialEquipo = normalizarSerialCampo(
                primero(src, "serial_equipo", "serialEquipo", "serie"), "serial_equipo", rechazos);
        String marca = texto(primero(src, "marca", "fabricante", "manufacturer"));
        String modelo = texto(primero(src, "modelo", "model", "product"));

        if (bios != null) {
            return new IdentidadResuelta(Fuente.BIOS_UUID, bios, true, bios, placa, disco, machine, local,
                    hostname, serialEquipo, marca, modelo, List.copyOf(rechazos));
        }
        if (placa != null) {
            return new IdentidadResuelta(Fuente.PLACA_SERIAL, placa, true, null, placa, disco, machine, local,
                    hostname, serialEquipo, marca, modelo, List.copyOf(rechazos));
        }
        if (disco != null) {
            return new IdentidadResuelta(Fuente.DISCO_SISTEMA, disco, true, null, null, disco, machine, local,
                    hostname, serialEquipo, marca, modelo, List.copyOf(rechazos));
        }
        if (machine != null) {
            return new IdentidadResuelta(Fuente.MACHINE_GUID, machine, true, null, null, null, machine, local,
                    hostname, serialEquipo, marca, modelo, List.copyOf(rechazos));
        }
        if (local != null) {
            return new IdentidadResuelta(Fuente.AGENTE_LOCAL, local, true, null, null, null, null, local,
                    hostname, serialEquipo, marca, modelo, List.copyOf(rechazos));
        }
        if (hostname != null) {
            return new IdentidadResuelta(Fuente.HOSTNAME_DEBIL, hostname, false, null, null, null, null, null,
                    hostname, serialEquipo, marca, modelo, List.copyOf(rechazos));
        }
        return new IdentidadResuelta(Fuente.NINGUNA, null, false, null, null, null, null, null,
                null, serialEquipo, marca, modelo, List.copyOf(rechazos));
    }

    public static boolean esBiosUuidUsable(String raw) {
        return normalizarBios(raw, null) != null;
    }

    public static boolean esIdentidadFuerteUsable(String raw) {
        return SerialPerifericoHelper.esIdentidadFuerteValida(raw) && !esPlaceholderBios(raw);
    }

    static String normalizarBios(String raw, List<String> rechazos) {
        String t = texto(raw);
        if (t == null) {
            return null;
        }
        if (esPlaceholderBios(t)) {
            if (rechazos != null) {
                rechazos.add("bios_uuid rechazado (placeholder): " + t);
            }
            return null;
        }
        if (!SerialPerifericoHelper.esIdentidadFuerteValida(t) && t.length() < 8) {
            if (rechazos != null) {
                rechazos.add("bios_uuid rechazado (corto/inválido): " + t);
            }
            return null;
        }
        return t;
    }

    static boolean esPlaceholderBios(String raw) {
        String t = texto(raw);
        if (t == null) {
            return true;
        }
        String compact = t.replace("-", "").replace(" ", "");
        if (UUID_CEROS.matcher(t).matches() || SOLO_CEROS.matcher(compact).matches()) {
            return true;
        }
        if (UUID_EFES.matcher(t).matches() || SOLO_F.matcher(compact).matches()) {
            return true;
        }
        if (UUID_OEM_BASURA.equalsIgnoreCase(t)) {
            return true;
        }
        String lower = t.toLowerCase(Locale.ROOT);
        if (PLACEHOLDERS.contains(lower)) {
            return true;
        }
        for (String p : PLACEHOLDERS) {
            if (lower.contains(p) && p.length() >= 8) {
                return true;
            }
        }
        return false;
    }

    private static String normalizarSerialCampo(String raw, String etiqueta, List<String> rechazos) {
        String t = texto(raw);
        if (t == null) {
            return null;
        }
        if (esPlaceholderBios(t) || !SerialPerifericoHelper.esSerialValido(t)) {
            if (rechazos != null) {
                rechazos.add(etiqueta + " rechazado (vacío/OEM/placeholder): " + t);
            }
            return null;
        }
        return t;
    }

    private static String normalizarGuidCampo(String raw, String etiqueta, List<String> rechazos) {
        String t = texto(raw);
        if (t == null) {
            return null;
        }
        if (esPlaceholderBios(t) || SOLO_X.matcher(t.replace("-", "")).matches()) {
            if (rechazos != null) {
                rechazos.add(etiqueta + " rechazado (placeholder): " + t);
            }
            return null;
        }
        if (t.length() < 8) {
            if (rechazos != null) {
                rechazos.add(etiqueta + " rechazado (corto): " + t);
            }
            return null;
        }
        return t;
    }

    private static boolean usable(String v) {
        return normalizarBios(v, null) != null;
    }

    private static boolean usableSerial(String v) {
        return v != null && SerialPerifericoHelper.esSerialValido(v) && !esPlaceholderBios(v);
    }

    private static boolean usableGuid(String v) {
        return v != null && v.trim().length() >= 8 && !esPlaceholderBios(v);
    }

    private static boolean pareceUuidEstable(String raw) {
        String t = texto(raw);
        if (t == null || t.length() < 8) {
            return false;
        }
        return !esPlaceholderBios(t);
    }

    private static boolean igualIgnoreCase(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return a.trim().equalsIgnoreCase(b.trim());
    }

    private static String primero(Map<String, Object> src, String... claves) {
        for (String clave : claves) {
            if (src.containsKey(clave) && src.get(clave) != null) {
                String t = texto(src.get(clave));
                if (t != null) {
                    return t;
                }
            }
        }
        return null;
    }

    private static String texto(Object valor) {
        if (valor == null) {
            return null;
        }
        String s = String.valueOf(valor).trim();
        return s.isEmpty() ? null : s;
    }
}
