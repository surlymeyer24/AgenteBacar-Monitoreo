package com.bacarsa.inventario.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.bacarsa.inventario.util.IdentidadEquipoHelper.Fuente;
import com.bacarsa.inventario.util.IdentidadEquipoHelper.IdentidadResuelta;

class IdentidadEquipoHelperTest {

    @Test
    void biosPlaceholderNoEsIdentidad() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("uuid", "local-abc-12345");
        payload.put("bios_uuid", "00000000-0000-0000-0000-000000000000");
        payload.put("motherboard_serial", "To Be Filled By O.E.M.");
        payload.put("machine_guid", "5a8f2c10-1111-4a22-8333-123456789abc");
        payload.put("hostname", "PC-RENAME");

        IdentidadResuelta id = IdentidadEquipoHelper.resolver(payload);
        assertEquals(Fuente.MACHINE_GUID, id.fuente());
        assertTrue(id.fuerte());
        assertNull(id.biosUuid());
        assertNull(id.motherboardSerial());
        assertFalse(id.rechazos().isEmpty());
        assertFalse(id.camposPersistibles().containsKey("bios_uuid"));
    }

    @Test
    void biosRealGanaLaCascada() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("bios_uuid", "4C4C4544-1234-5678-9ABC-0123456789AB");
        payload.put("machine_guid", "5a8f2c10-1111-4a22-8333-123456789abc");
        IdentidadResuelta id = IdentidadEquipoHelper.resolver(payload);
        assertEquals(Fuente.BIOS_UUID, id.fuente());
        assertEquals("4C4C4544-1234-5678-9ABC-0123456789AB", id.valor());
    }

    @Test
    void hostnameSoloEsDebil() {
        Map<String, Object> payload = Map.of("hostname", "NB-MARIANO");
        IdentidadResuelta id = IdentidadEquipoHelper.resolver(payload);
        assertEquals(Fuente.HOSTNAME_DEBIL, id.fuente());
        assertFalse(id.fuerte());
    }

    @Test
    void uuidIgualHostnameNoSeTomaComoLocal() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("uuid", "NB-MARIANO");
        payload.put("hostname", "NB-MARIANO");
        IdentidadResuelta id = IdentidadEquipoHelper.resolver(payload);
        assertEquals(Fuente.HOSTNAME_DEBIL, id.fuente());
        assertFalse(id.fuerte());
    }

    @Test
    void nuncaInventaBiosEnCamposPersistibles() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("bios_uuid", "FFFFFFFF-FFFF-FFFF-FFFF-FFFFFFFFFFFF");
        payload.put("agente_local_id", "agente-file-uuid-001");
        IdentidadResuelta id = IdentidadEquipoHelper.resolver(payload);
        assertEquals(Fuente.AGENTE_LOCAL, id.fuente());
        assertFalse(id.camposPersistibles().containsKey("bios_uuid"));
        assertEquals("agente-file-uuid-001", id.camposPersistibles().get("agente_local_id"));
    }
}
