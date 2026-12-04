package com.bacarsa.inventario.services;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.bacarsa.inventario.dto.MigracionHistorialResultDTO;
import com.bacarsa.inventario.dto.ReporteAgenteResultadoDTO;
import com.bacarsa.inventario.historial.ActorHistorial;
import com.bacarsa.inventario.historial.ComputadoraHistorialReglas;
import com.bacarsa.inventario.historial.EscrituraHistorial;
import com.bacarsa.inventario.models.Computadora;
import com.bacarsa.inventario.models.PerifericoManual;
import com.bacarsa.inventario.models.Usuario;
import com.bacarsa.inventario.repository.ComputadoraRepository;
import com.bacarsa.inventario.repository.UsuarioRepository;
import com.bacarsa.inventario.services.MatchingIdentidadService.Decision;
import com.bacarsa.inventario.services.MatchingIdentidadService.ResolucionIdentidad;
import com.bacarsa.inventario.util.IdentidadEquipoHelper;
import com.google.cloud.Timestamp;

@Service
public class ComputadoraHistorialService {

    private static final Logger log = LoggerFactory.getLogger(ComputadoraHistorialService.class);

    private final ComputadoraRepository computadoraRepository;
    private final UsuarioRepository usuarioRepository;
    private final MatchingIdentidadService matchingIdentidadService;

    public ComputadoraHistorialService(ComputadoraRepository computadoraRepository,
            UsuarioRepository usuarioRepository,
            MatchingIdentidadService matchingIdentidadService) {
        this.computadoraRepository = computadoraRepository;
        this.usuarioRepository = usuarioRepository;
        this.matchingIdentidadService = matchingIdentidadService;
    }

    /** Opcional (setter) para no tocar los constructores usados en tests. */
    private VinculacionStockService vinculacionStockService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setVinculacionStockService(VinculacionStockService vinculacionStockService) {
        this.vinculacionStockService = vinculacionStockService;
    }

    public void altaManual(String uuid, Map<String, Object> cuerpo, String motivo, String uid)
            throws ExecutionException, InterruptedException {
        ActorHistorial actor = actorDe(uid);
        computadoraRepository.aplicarHistorial(uuid, (doc, ahora) -> {
            if (doc != null) {
                throw new IllegalArgumentException("Ya existe una computadora con ese uuid");
            }
            return ComputadoraHistorialReglas.altaManual(uuid, cuerpo, motivo, actor, ahora);
        });
    }

    public void editarFicha(String uuid, Map<String, Object> cuerpo, String uid)
            throws ExecutionException, InterruptedException {
        ActorHistorial actor = actorDe(uid);
        computadoraRepository.aplicarHistorial(uuid,
                (doc, ahora) -> ComputadoraHistorialReglas.editarFicha(doc, cuerpo, actor, ahora));
    }

    public void cambiarEstado(String uuid, String estado, String motivo, Map<String, Object> ficha, String uid)
            throws ExecutionException, InterruptedException {
        ActorHistorial actor = actorDe(uid);
        computadoraRepository.aplicarHistorial(uuid,
                (doc, ahora) -> ComputadoraHistorialReglas.cambiarEstado(doc, estado, motivo, ficha, actor, ahora));
    }

    /**
     * Reporte del agente con cascada de identidad.
     * Si matchea ficha existente → actualiza esa (no crea otra).
     * Si absorb manual → actualiza/crea target y marca manual REEMPLAZADA.
     * Si conflicto → alta del reporte + sugerencia UI «¿Unir a…?».
     */
    public ReporteAgenteResultadoDTO registrarReporteAgente(Map<String, Object> camposAgente)
            throws ExecutionException, InterruptedException {
        Object uuidRaw = camposAgente == null ? null : camposAgente.get("uuid");
        String uuidPayload = uuidRaw == null ? "" : String.valueOf(uuidRaw).trim();
        if (uuidPayload.isEmpty()) {
            // Permitir reporte sin uuid solo si hay id fuerte en cascada
            var previa = IdentidadEquipoHelper.resolver(camposAgente);
            if (!previa.fuerte() || previa.valor() == null) {
                throw new IllegalArgumentException("El reporte no tiene uuid");
            }
            uuidPayload = previa.valor();
        }

        Map<String, Object> camposBase = traducirReporte(camposAgente);
        if (!camposBase.containsKey("uuid")) {
            camposBase.put("uuid", uuidPayload);
        }

        ResolucionIdentidad resolucion = matchingIdentidadService.resolver(camposAgente);
        Map<String, Object> campos = MatchingIdentidadService.enriquecerCamposAgente(camposBase, resolucion.identidad());
        // Conservar uuid del agente como agente_uuid / agente_local_id si el target es otra ficha
        if (resolucion.targetUuid() != null && !resolucion.targetUuid().equals(uuidPayload)) {
            campos.put("agente_uuid", uuidPayload);
            if (campos.get("agente_local_id") == null) {
                campos.put("agente_local_id", uuidPayload);
            }
        }

        String targetUuid = resolucion.targetUuid() != null ? resolucion.targetUuid() : uuidPayload;
        Decision decision = resolucion.decision();

        if (decision == Decision.ABSORBER_MANUAL) {
            asegurarFichaParaAbsorb(targetUuid, campos, resolucion);
            computadoraRepository.aplicarHistorial(targetUuid,
                    (doc, ahora) -> ComputadoraHistorialReglas.reporteAgente(doc, campos, ahora));
            String host = resolucion.identidad().hostname() != null
                    ? resolucion.identidad().hostname()
                    : texto(campos.get("hostname"));
            matchingIdentidadService.absorberManualSiCorresponde(resolucion, targetUuid, host);
            // Si el manual traía codigo_interno y la ficha no, copiarlo
            copiarCodigoDesdeManual(resolucion, targetUuid);
            log.info("reporte absorbido target={} fuente={}", targetUuid, resolucion.identidad().fuente());
            return resultado("ABSORBIDA_MANUAL", targetUuid, resolucion, null, null);
        }

        if (decision == Decision.ACTUALIZAR_EXISTENTE) {
            computadoraRepository.aplicarHistorial(targetUuid,
                    (doc, ahora) -> ComputadoraHistorialReglas.reporteAgente(doc, campos, ahora));
            log.info("reporte actualiza existente target={} fuente={}", targetUuid, resolucion.identidad().fuente());
            return resultado("ACTUALIZADA", targetUuid, resolucion, null, null);
        }

        if (decision == Decision.CONFLICTO) {
            // Alta del lado agente para no perder el reporte; UI decide unir
            String altaUuid = uuidPayload;
            campos.put("uuid", altaUuid);
            computadoraRepository.aplicarHistorial(altaUuid,
                    (doc, ahora) -> ComputadoraHistorialReglas.reporteAgente(doc, campos, ahora));
            String conciliacionId = matchingIdentidadService.registrarConflicto(resolucion, altaUuid);
            List<ReporteAgenteResultadoDTO.CandidatoUnirDTO> candidatos = new ArrayList<>();
            for (Computadora c : resolucion.candidatosPc()) {
                candidatos.add(MatchingIdentidadService.aCandidato(c, resolucion.motivo()));
            }
            for (PerifericoManual m : resolucion.candidatosManual()) {
                candidatos.add(MatchingIdentidadService.aCandidatoManual(m, resolucion.motivo()));
            }
            log.warn("reporte CONFLICTO altaUuid={} conciliacionId={} candidatos={}",
                    altaUuid, conciliacionId, candidatos.size());
            return resultado("CONFLICTO", altaUuid, resolucion, conciliacionId, candidatos);
        }

        // ALTA_NUEVA
        computadoraRepository.aplicarHistorial(targetUuid,
                (doc, ahora) -> ComputadoraHistorialReglas.reporteAgente(doc, campos, ahora));
        log.info("reporte ALTA_NUEVA uuid={} fuente={}", targetUuid, resolucion.identidad().fuente());
        String sugerenciaId = null;
        if (vinculacionStockService != null) {
            try {
                // Si hay fichas PC/NB libres, queda una sugerencia "Sin vincular" (una por agente).
                sugerenciaId = vinculacionStockService.sugerirSinVincular(targetUuid);
            } catch (Exception ex) {
                if (ex instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                // El reporte del agente no falla por la sugerencia.
                log.warn("no se pudo crear sugerencia SIN_VINCULAR uuid={}: {}", targetUuid, ex.getMessage());
            }
        }
        return resultado("ALTA_NUEVA", targetUuid, resolucion, sugerenciaId, null);
    }

    /**
     * El documento ya está en Firestore (lo escribió el agente). Agrega ALTA_AUTOMATICA
     * solo si esta ficha todavía no tiene alta ni migración.
     */
    public void registrarLlegadaDeReporte(String uuid) throws ExecutionException, InterruptedException {
        computadoraRepository.aplicarHistorial(uuid,
                (doc, ahora) -> ComputadoraHistorialReglas.reporteAgente(doc, Map.of("uuid", uuid), ahora));
    }

    public MigracionHistorialResultDTO migrarLote(int limite) throws ExecutionException, InterruptedException {
        int tope = Math.min(Math.max(limite, 1), 50);
        List<String> ids = computadoraRepository.listarUuidsSinMigrar(tope);
        MigracionHistorialResultDTO result = new MigracionHistorialResultDTO();
        result.setRevisadas(ids.size());
        for (String uuid : ids) {
            try {
                boolean escribio = migrarUna(uuid);
                if (escribio) {
                    result.setMigradas(result.getMigradas() + 1);
                    result.getMigradasIds().add(uuid);
                } else {
                    result.setYaMigradas(result.getYaMigradas() + 1);
                }
            } catch (RuntimeException ex) {
                result.setFallidas(result.getFallidas() + 1);
                result.getFallidasIds().add(uuid);
            }
        }
        return result;
    }

    private boolean migrarUna(String uuid) throws ExecutionException, InterruptedException {
        boolean[] escribio = { false };
        computadoraRepository.aplicarHistorial(uuid, (doc, ahora) -> {
            EscrituraHistorial escritura = ComputadoraHistorialReglas.migrar(doc, ahora);
            escribio[0] = escritura.modo() != EscrituraHistorial.Modo.NADA;
            return escritura;
        });
        return escribio[0];
    }

    private void asegurarFichaParaAbsorb(String targetUuid, Map<String, Object> campos, ResolucionIdentidad resolucion)
            throws ExecutionException, InterruptedException {
        Computadora existente = computadoraRepository.findByUuid(targetUuid);
        if (existente != null) {
            return;
        }
        // Target es id de manual sin PC aún: crear ficha con ese uuid y codigo del manual
        Map<String, Object> alta = new LinkedHashMap<>(campos);
        alta.put("uuid", targetUuid);
        if (resolucion.candidatosManual() != null && !resolucion.candidatosManual().isEmpty()) {
            PerifericoManual m = resolucion.candidatosManual().get(0);
            if (m.getCodigoInterno() != null && !m.getCodigoInterno().isBlank()) {
                alta.put("codigo_interno", m.getCodigoInterno().trim());
            }
            if (m.getNumeroSerie() != null && alta.get("serial_equipo") == null) {
                alta.put("serial_equipo", m.getNumeroSerie());
            }
        }
        computadoraRepository.aplicarHistorial(targetUuid,
                (doc, ahora) -> ComputadoraHistorialReglas.reporteAgente(doc, alta, ahora));
    }

    private void copiarCodigoDesdeManual(ResolucionIdentidad resolucion, String targetUuid)
            throws ExecutionException, InterruptedException {
        if (resolucion.candidatosManual() == null || resolucion.candidatosManual().isEmpty()) {
            return;
        }
        PerifericoManual m = resolucion.candidatosManual().get(0);
        if (m.getCodigoInterno() == null || m.getCodigoInterno().isBlank()) {
            return;
        }
        Computadora pc = computadoraRepository.findByUuid(targetUuid);
        if (pc != null && (pc.getCodigoInterno() == null || pc.getCodigoInterno().isBlank())) {
            Map<String, Object> upd = new LinkedHashMap<>();
            upd.put("codigo_interno", m.getCodigoInterno().trim());
            computadoraRepository.mergeUpdates(targetUuid, upd);
        }
    }

    private ReporteAgenteResultadoDTO resultado(String decision, String uuid, ResolucionIdentidad resolucion,
            String conciliacionId, List<ReporteAgenteResultadoDTO.CandidatoUnirDTO> candidatos)
            throws ExecutionException, InterruptedException {
        Computadora pc = computadoraRepository.findByUuid(uuid);
        return ReporteAgenteResultadoDTO.builder()
                .decision(decision)
                .uuid(uuid)
                .codigoInterno(pc != null ? pc.getCodigoInterno() : null)
                .identidadFuente(resolucion.identidad().fuente() != null
                        ? resolucion.identidad().fuente().name() : null)
                .identidadFuerte(resolucion.identidad().fuerte())
                .conciliacionId(conciliacionId)
                .candidatosUnir(candidatos != null ? candidatos : List.of())
                .mensaje(resolucion.motivo())
                .build();
    }

    private ActorHistorial actorDe(String uid) throws ExecutionException, InterruptedException {
        if (uid == null || uid.isBlank()) {
            throw new IllegalArgumentException("No hay usuario de Firebase en la sesión");
        }
        String limpio = uid.trim();
        return usuarioRepository.findById(limpio)
                .map(usuario -> new ActorHistorial(limpio, nombreVisible(usuario)))
                .orElse(new ActorHistorial(limpio, limpio));
    }

    private static String nombreVisible(Usuario usuario) {
        if (usuario.getNombre() != null && !usuario.getNombre().isBlank()) {
            return usuario.getNombre().trim();
        }
        if (usuario.getEmail() != null && !usuario.getEmail().isBlank()) {
            return usuario.getEmail().trim();
        }
        return usuario.getId();
    }

    private static Map<String, Object> traducirReporte(Map<String, Object> cuerpo) {
        Map<String, Object> out = new LinkedHashMap<>();
        copiar(out, cuerpo, "uuid", "uuid");
        copiar(out, cuerpo, "hostname", "hostname");
        copiar(out, cuerpo, "ultimaSincronizacion", "ultima_sincronizacion");
        copiar(out, cuerpo, "ultima_sincronizacion", "ultima_sincronizacion");
        copiar(out, cuerpo, "estadoConexion", "estado_conexion");
        copiar(out, cuerpo, "estado_conexion", "estado_conexion");
        copiar(out, cuerpo, "cpuUsoPorcentaje", "cpu_uso_porcentaje");
        copiar(out, cuerpo, "ramUsoPorcentaje", "ram_uso_porcentaje");
        copiar(out, cuerpo, "ramTotalGb", "ram_total_gb");
        copiar(out, cuerpo, "sistemaOperativo", "sistema_operativo");
        copiar(out, cuerpo, "arquitectura", "arquitectura");
        copiar(out, cuerpo, "usuarioActual", "usuarioActual");
        copiar(out, cuerpo, "perifericos", "perifericos");
        copiar(out, cuerpo, "discos", "discos");
        copiar(out, cuerpo, "modulosRam", "modulos_ram");
        copiar(out, cuerpo, "modulos_ram", "modulos_ram");
        // Identidad (contrato agente)
        copiar(out, cuerpo, "biosUuid", "bios_uuid");
        copiar(out, cuerpo, "bios_uuid", "bios_uuid");
        copiar(out, cuerpo, "motherboardSerial", "motherboard_serial");
        copiar(out, cuerpo, "motherboard_serial", "motherboard_serial");
        copiar(out, cuerpo, "serialEquipo", "serial_equipo");
        copiar(out, cuerpo, "serial_equipo", "serial_equipo");
        copiar(out, cuerpo, "machineGuid", "machine_guid");
        copiar(out, cuerpo, "machine_guid", "machine_guid");
        copiar(out, cuerpo, "discoSistemaSerial", "disco_sistema_serial");
        copiar(out, cuerpo, "disco_sistema_serial", "disco_sistema_serial");
        copiar(out, cuerpo, "agenteLocalId", "agente_local_id");
        copiar(out, cuerpo, "agente_local_id", "agente_local_id");
        copiar(out, cuerpo, "macPrincipal", "mac_principal");
        copiar(out, cuerpo, "mac_principal", "mac_principal");
        copiar(out, cuerpo, "marca", "marca");
        copiar(out, cuerpo, "modelo", "modelo");
        Object sync = out.get("ultima_sincronizacion");
        if (sync instanceof String s && !s.isBlank()) {
            try {
                out.put("ultima_sincronizacion", Timestamp.parseTimestamp(s));
            } catch (RuntimeException ignored) {
                out.put("ultima_sincronizacion", Timestamp.now());
            }
        }
        return out;
    }

    private static void copiar(Map<String, Object> destino, Map<String, Object> origen, String desde, String hacia) {
        if (origen != null && origen.containsKey(desde) && origen.get(desde) != null) {
            destino.put(hacia, origen.get(desde));
        }
    }

    private static String texto(Object v) {
        if (v == null) {
            return null;
        }
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? null : s;
    }
}
