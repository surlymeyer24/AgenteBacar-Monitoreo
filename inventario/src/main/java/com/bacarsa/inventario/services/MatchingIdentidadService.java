package com.bacarsa.inventario.services;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.bacarsa.inventario.dto.ReporteAgenteResultadoDTO;
import com.bacarsa.inventario.models.Computadora;
import com.bacarsa.inventario.models.ConciliacionStock;
import com.bacarsa.inventario.models.DecisionConciliacion;
import com.bacarsa.inventario.models.OrigenConciliacion;
import com.bacarsa.inventario.models.PerifericoManual;
import com.bacarsa.inventario.models.EstadoOperativo;
import com.bacarsa.inventario.repository.ComputadoraRepository;
import com.bacarsa.inventario.repository.ConciliacionStockRepository;
import com.bacarsa.inventario.repository.PerifericoManualRepository;
import com.bacarsa.inventario.util.IdentidadEquipoHelper;
import com.bacarsa.inventario.util.IdentidadEquipoHelper.Fuente;
import com.bacarsa.inventario.util.IdentidadEquipoHelper.IdentidadResuelta;
import com.bacarsa.inventario.util.SerialPerifericoHelper;
import com.google.cloud.Timestamp;

/**
 * Resuelve a qué ficha va un reporte del agente (cascada de identidad).
 * Hostname nunca une solo. Sin id fuerte no hay merge ciego.
 */
@Service
public class MatchingIdentidadService {

    private static final Logger log = LoggerFactory.getLogger(MatchingIdentidadService.class);

    public enum Decision {
        ACTUALIZAR_EXISTENTE,
        ABSORBER_MANUAL,
        ALTA_NUEVA,
        CONFLICTO
    }

    public record ResolucionIdentidad(
            Decision decision,
            String targetUuid,
            IdentidadResuelta identidad,
            List<Computadora> candidatosPc,
            List<PerifericoManual> candidatosManual,
            String motivo) {
    }

    private final ComputadoraRepository computadoraRepository;
    private final PerifericoManualRepository perifericoManualRepository;
    private final ConciliacionStockRepository conciliacionStockRepository;

    public MatchingIdentidadService(ComputadoraRepository computadoraRepository,
            PerifericoManualRepository perifericoManualRepository,
            ConciliacionStockRepository conciliacionStockRepository) {
        this.computadoraRepository = computadoraRepository;
        this.perifericoManualRepository = perifericoManualRepository;
        this.conciliacionStockRepository = conciliacionStockRepository;
    }

    public ResolucionIdentidad resolver(Map<String, Object> payload)
            throws ExecutionException, InterruptedException {
        IdentidadResuelta id = IdentidadEquipoHelper.resolver(payload);
        for (String r : id.rechazos()) {
            log.info("identidad placeholder/rechazo: {}", r);
        }
        log.info("identidad fuente={} fuerte={} valor={} hostname={}",
                id.fuente(), id.fuerte(), id.valor(), id.hostname());

        String uuidPayload = texto(payload == null ? null : payload.get("uuid"));

        // 1) Doc exacto por uuid del payload
        if (uuidPayload != null) {
            Computadora exacta = computadoraRepository.findByUuid(uuidPayload);
            // Registro marcado como reemplazado («Unir» o «Registro viejo de…»): el reporte va a la PC canónica.
            if (exacta != null && exacta.getFichaReemplazadaPor() != null && !exacta.getFichaReemplazadaPor().isBlank()
                    && !exacta.getFichaReemplazadaPor().equals(uuidPayload)) {
                Computadora canonica = computadoraRepository.findByUuid(exacta.getFichaReemplazadaPor());
                if (canonica != null) {
                    log.info("match decision=ACTUALIZAR_EXISTENTE via=reemplazada uuid={} canonica={}",
                            uuidPayload, canonica.getUuid());
                    return new ResolucionIdentidad(Decision.ACTUALIZAR_EXISTENTE, canonica.getUuid(), id,
                            List.of(canonica), List.of(), "uuid reemplazado por " + canonica.getUuid());
                }
            }
            if (exacta != null) {
                log.info("match decision=ACTUALIZAR_EXISTENTE via=uuid_doc uuid={}", uuidPayload);
                return new ResolucionIdentidad(Decision.ACTUALIZAR_EXISTENTE, uuidPayload, id,
                        List.of(exacta), List.of(), "uuid existente");
            }
        }

        // 2) Id fuerte → buscar ficha
        if (id.fuerte()) {
            List<Computadora> porId = buscarPorIdsFuertes(id);
            if (porId.size() == 1) {
                Computadora hit = porId.get(0);
                log.info("match decision=ACTUALIZAR_EXISTENTE via={} uuid={} codigo={}",
                        id.fuente(), hit.getUuid(), hit.getCodigoInterno());
                return new ResolucionIdentidad(Decision.ACTUALIZAR_EXISTENTE, hit.getUuid(), id,
                        porId, List.of(), "id fuerte " + id.fuente());
            }
            if (porId.size() > 1) {
                log.warn("match decision=CONFLICTO via=id_fuerte_ambiguo fuente={} candidatos={}",
                        id.fuente(), porId.size());
                return new ResolucionIdentidad(Decision.CONFLICTO, uuidPayload, id, porId, List.of(),
                        "Varias fichas con el mismo id fuerte");
            }
        }

        // 3) Absorb: manual / stock en depósito por serie+marca/modelo (o serie sola fuerte)
        List<Computadora> stockPc = buscarStockDeposito(id);
        List<PerifericoManual> manuals = buscarManualesDeposito(id);

        if (id.fuerte()) {
            if (stockPc.size() == 1 && manuals.isEmpty()) {
                Computadora hit = stockPc.get(0);
                log.info("match decision=ABSORBER_MANUAL via=stock_pc uuid={} codigo={}",
                        hit.getUuid(), hit.getCodigoInterno());
                return new ResolucionIdentidad(Decision.ABSORBER_MANUAL, hit.getUuid(), id,
                        stockPc, List.of(), "stock depósito por serie/marca/modelo");
            }
            if (manuals.size() == 1 && stockPc.isEmpty()) {
                PerifericoManual m = manuals.get(0);
                String target = m.getComputadoraUuid() != null && !m.getComputadoraUuid().isBlank()
                        ? m.getComputadoraUuid().trim()
                        : (uuidPayload != null ? uuidPayload : m.getId());
                log.info("match decision=ABSORBER_MANUAL via=periferico_manual id={} codigo={} target={}",
                        m.getId(), m.getCodigoInterno(), target);
                return new ResolucionIdentidad(Decision.ABSORBER_MANUAL, target, id,
                        List.of(), manuals, "manual depósito por serie/marca/modelo");
            }
            if (stockPc.size() == 1 && manuals.size() == 1) {
                Computadora hit = stockPc.get(0);
                log.info("match decision=ABSORBER_MANUAL via=stock+manual uuid={} codigo={}",
                        hit.getUuid(), hit.getCodigoInterno());
                return new ResolucionIdentidad(Decision.ABSORBER_MANUAL, hit.getUuid(), id,
                        stockPc, manuals, "stock+manual coincidentes");
            }
            if (stockPc.size() > 1 || manuals.size() > 1) {
                log.warn("match decision=CONFLICTO via=absorb_ambiguo stock={} manuals={}",
                        stockPc.size(), manuals.size());
                return new ResolucionIdentidad(Decision.CONFLICTO, uuidPayload, id, stockPc, manuals,
                        "Varios candidatos en depósito");
            }
        }

        // 4) Sin id fuerte o match débil → no merge ciego
        List<Computadora> debiles = new ArrayList<>();
        if (!id.fuerte()) {
            debiles.addAll(stockPc);
            if (id.hostname() != null) {
                Computadora porHost = computadoraRepository.findByHostname(id.hostname());
                if (porHost != null && debiles.stream().noneMatch(c -> porHost.getUuid().equals(c.getUuid()))) {
                    debiles.add(porHost);
                }
            }
            // serie parcial / serial_equipo sin otros ids
            if (id.serialEquipo() != null) {
                for (Computadora c : computadoraRepository.findByCampoIdentidad("serial_equipo", id.serialEquipo())) {
                    if (debiles.stream().noneMatch(x -> x.getUuid().equals(c.getUuid()))) {
                        debiles.add(c);
                    }
                }
            }
        }

        // 5) Id fuerte nuevo pero ya hay otra PC con el mismo hostname (p. ej. registro de un agente viejo
        // sin ids de hardware): no se une solo, se pide confirmación «¿Unir a…?».
        if (id.fuerte() && id.hostname() != null) {
            Computadora porHost = computadoraRepository.findByHostname(id.hostname());
            if (porHost != null && porHost.getUuid() != null && !porHost.getUuid().equals(uuidPayload)
                    && (porHost.getFichaReemplazadaPor() == null || porHost.getFichaReemplazadaPor().isBlank())) {
                log.warn("match decision=CONFLICTO via=hostname_con_otro_id hostname={} candidato={}",
                        id.hostname(), porHost.getUuid());
                return new ResolucionIdentidad(Decision.CONFLICTO, uuidPayload, id, List.of(porHost), List.of(),
                        "Mismo hostname que otra PC con distinto id de hardware — confirmar ¿Unir a…?");
            }
        }

        if (!debiles.isEmpty() || (!id.fuerte() && !manuals.isEmpty())) {
            log.warn("match decision=CONFLICTO via=sin_id_fuerte_o_dudoso candidatosPc={} manuals={} fuente={}",
                    debiles.size(), manuals.size(), id.fuente());
            return new ResolucionIdentidad(Decision.CONFLICTO, uuidPayload, id, debiles, manuals,
                    "Sin id fuerte o match dudoso — requiere UI ¿Unir a…?");
        }

        if (uuidPayload == null) {
            throw new IllegalArgumentException("El reporte no tiene uuid ni id de identidad usable");
        }
        log.info("match decision=ALTA_NUEVA uuid={} fuente={}", uuidPayload, id.fuente());
        return new ResolucionIdentidad(Decision.ALTA_NUEVA, uuidPayload, id, List.of(), List.of(),
                "sin ficha previa");
    }

    public String registrarConflicto(ResolucionIdentidad resolucion, String agenteUuid)
            throws ExecutionException, InterruptedException {
        if (resolucion == null || resolucion.decision() != Decision.CONFLICTO) {
            return null;
        }
        // Dedupe: un conflicto pendiente por agente, no uno por reporte.
        ConciliacionStock existente = conciliacionStockRepository.findPendientePorAgente(
                agenteUuid, OrigenConciliacion.IDENTIDAD_DUDOSA);
        if (existente != null) {
            return existente.getId();
        }
        List<Computadora> pcs = resolucion.candidatosPc() == null ? List.of() : resolucion.candidatosPc();
        List<PerifericoManual> mans = resolucion.candidatosManual() == null
                ? List.of() : resolucion.candidatosManual();

        String candidatoUuid = null;
        String stockHostname = null;
        String stockResumen = null;
        if (!pcs.isEmpty()) {
            Computadora c = pcs.get(0);
            candidatoUuid = c.getUuid();
            stockHostname = etiqueta(c);
            stockResumen = resumenPc(c);
        } else if (!mans.isEmpty()) {
            PerifericoManual m = mans.get(0);
            if (m.getComputadoraUuid() != null && !m.getComputadoraUuid().isBlank()) {
                candidatoUuid = m.getComputadoraUuid().trim();
            } else if (m.getCodigoInterno() != null && !m.getCodigoInterno().isBlank()) {
                Computadora porCodigo = computadoraRepository.findByCodigoInterno(m.getCodigoInterno().trim());
                if (porCodigo != null) {
                    candidatoUuid = porCodigo.getUuid();
                }
            }
            stockHostname = etiquetaManual(m);
            stockResumen = (m.getFabricante() != null ? m.getFabricante() : "") + " "
                    + (m.getNombre() != null ? m.getNombre() : "");
            if (candidatoUuid == null) {
                // Sin ficha PC aún: la UI igual muestra el código; confirmar exigirá ficha destino.
                stockResumen = (stockResumen + " [manual " + m.getId() + "]").trim();
            }
        }

        ConciliacionStock sug = new ConciliacionStock();
        sug.setAgenteUuid(agenteUuid);
        sug.setCandidatoStockUuid(candidatoUuid);
        sug.setScore(resolucion.identidad().fuerte() ? 55 : 35);
        sug.setCamposCoincidentes(List.of("identidad:" + resolucion.identidad().fuente()));
        sug.setCamposDiferentes(List.of());
        sug.setNotasMatch(List.of(resolucion.motivo() == null ? "Conflicto de identidad" : resolucion.motivo()));
        sug.setDecision(DecisionConciliacion.PENDIENTE);
        sug.setOrigen(OrigenConciliacion.IDENTIDAD_DUDOSA);
        sug.setSnapshotClave("identidad-" + agenteUuid + "-" + System.currentTimeMillis());
        sug.setFecha(Timestamp.now());
        sug.setAgenteHostname(resolucion.identidad().hostname());
        sug.setStockHostname(stockHostname);
        sug.setAgenteResumen("fuente=" + resolucion.identidad().fuente()
                + (resolucion.identidad().valor() != null ? " valor=" + resolucion.identidad().valor() : ""));
        sug.setStockResumen(stockResumen);
        String id = conciliacionStockRepository.save(sug);
        log.info("conflicto identidad conciliacionId={} agente={} candidato={}", id, agenteUuid, candidatoUuid);
        return id;
    }

    public void absorberManualSiCorresponde(ResolucionIdentidad resolucion, String pcUuid, String hostname)
            throws ExecutionException, InterruptedException {
        if (resolucion == null || resolucion.candidatosManual() == null) {
            return;
        }
        for (PerifericoManual m : resolucion.candidatosManual()) {
            if (m == null || m.getId() == null) {
                continue;
            }
            perifericoManualRepository.marcarAbsorbidoPorAgente(m.getId(), pcUuid, hostname);
            log.info("manual absorbido id={} codigo={} porPc={}", m.getId(), m.getCodigoInterno(), pcUuid);
        }
    }

    public static ReporteAgenteResultadoDTO.CandidatoUnirDTO aCandidato(Computadora c, String motivo) {
        return ReporteAgenteResultadoDTO.CandidatoUnirDTO.builder()
                .uuid(c.getUuid())
                .codigoInterno(c.getCodigoInterno())
                .hostname(c.getHostname())
                .motivo(motivo)
                .build();
    }

    public static ReporteAgenteResultadoDTO.CandidatoUnirDTO aCandidatoManual(PerifericoManual m, String motivo) {
        return ReporteAgenteResultadoDTO.CandidatoUnirDTO.builder()
                .uuid(m.getComputadoraUuid())
                .codigoInterno(m.getCodigoInterno())
                .hostname(m.getNombre())
                .motivo(motivo)
                .build();
    }

    private List<Computadora> buscarPorIdsFuertes(IdentidadResuelta id)
            throws ExecutionException, InterruptedException {
        Set<String> vistos = new LinkedHashSet<>();
        List<Computadora> out = new ArrayList<>();
        agregarPorCampo(out, vistos, "bios_uuid", id.biosUuid());
        agregarPorCampo(out, vistos, "motherboard_serial", id.motherboardSerial());
        agregarPorCampo(out, vistos, "disco_sistema_serial", id.discoSistemaSerial());
        agregarPorCampo(out, vistos, "machine_guid", id.machineGuid());
        agregarPorCampo(out, vistos, "agente_local_id", id.agenteLocalId());
        // uuid doc == valor de identidad (MachineGuid / local como doc id)
        if (id.valor() != null) {
            Computadora porUuid = computadoraRepository.findByUuid(id.valor());
            if (porUuid != null && vistos.add(porUuid.getUuid())) {
                out.add(porUuid);
            }
            agregarPorCampo(out, vistos, "agente_uuid", id.valor());
        }
        return out;
    }

    private void agregarPorCampo(List<Computadora> out, Set<String> vistos, String campo, String valor)
            throws ExecutionException, InterruptedException {
        if (valor == null || valor.isBlank()) {
            return;
        }
        for (Computadora c : computadoraRepository.findByCampoIdentidad(campo, valor)) {
            if (c != null && c.getUuid() != null && vistos.add(c.getUuid())) {
                out.add(c);
            }
        }
    }

    private List<Computadora> buscarStockDeposito(IdentidadResuelta id)
            throws ExecutionException, InterruptedException {
        List<Computadora> candidatas = computadoraRepository.findCandidatasDepositoSinAgente();
        List<Computadora> hits = new ArrayList<>();
        for (Computadora pc : candidatas) {
            if (coincideStock(pc, id)) {
                hits.add(pc);
            }
        }
        return hits;
    }

    private List<PerifericoManual> buscarManualesDeposito(IdentidadResuelta id)
            throws ExecutionException, InterruptedException {
        List<PerifericoManual> hits = new ArrayList<>();
        for (PerifericoManual m : perifericoManualRepository.findAll()) {
            if (!esManualPcLibre(m)) {
                continue;
            }
            if (coincideManual(m, id)) {
                hits.add(m);
            }
        }
        return hits;
    }

    private static boolean esManualPcLibre(PerifericoManual m) {
        if (m == null || m.getTipo() == null) {
            return false;
        }
        String tipo = m.getTipo().trim().toLowerCase(Locale.ROOT);
        if (!"computadora".equals(tipo) && !"pc".equals(tipo) && !"laptop".equals(tipo)
                && !"notebook".equals(tipo) && !"desktop".equals(tipo)) {
            return false;
        }
        if (m.getComputadoraUuid() != null && !m.getComputadoraUuid().isBlank()) {
            return false;
        }
        if (m.getCantidad() <= 0) {
            return false;
        }
        if (m.getEstadoActual() != null && m.getEstadoActual().getNombre() != null) {
            String est = m.getEstadoActual().getNombre();
            if ("Reemplazada".equalsIgnoreCase(est) || "REEMPLAZADA".equalsIgnoreCase(est)) {
                return false;
            }
            if (EstadoOperativo.BAJA.getNombre().equalsIgnoreCase(est)) {
                return false;
            }
        }
        return true;
    }

    private static boolean coincideStock(Computadora pc, IdentidadResuelta id) {
        if (pc == null || id == null) {
            return false;
        }
        String seriePc = pc.getSerialEquipo();
        if (SerialPerifericoHelper.esSerialValido(seriePc) && SerialPerifericoHelper.esSerialValido(id.serialEquipo())
                && seriePc.trim().equalsIgnoreCase(id.serialEquipo().trim())) {
            return marcaModeloCompatible(pc, id) || id.marca() == null;
        }
        // match explícito por codigo_interno en payload (serialEquipo a veces trae PC-5)
        if (pc.getCodigoInterno() != null && id.serialEquipo() != null
                && pc.getCodigoInterno().trim().equalsIgnoreCase(id.serialEquipo().trim())) {
            return true;
        }
        return false;
    }

    private static boolean marcaModeloCompatible(Computadora pc, IdentidadResuelta id) {
        // Computadora no siempre tiene marca/modelo; si el reporte no manda, la serie basta
        if (id.marca() == null && id.modelo() == null) {
            return true;
        }
        String desc = pc.getDescripcionStock() != null ? pc.getDescripcionStock().toLowerCase(Locale.ROOT) : "";
        if (id.marca() != null && !desc.isBlank() && !desc.contains(id.marca().toLowerCase(Locale.ROOT))) {
            return false;
        }
        if (id.modelo() != null && !desc.isBlank() && !desc.contains(id.modelo().toLowerCase(Locale.ROOT))) {
            return false;
        }
        return true;
    }

    private static boolean coincideManual(PerifericoManual m, IdentidadResuelta id) {
        String serie = m.getNumeroSerie();
        if (SerialPerifericoHelper.esSerialValido(serie) && SerialPerifericoHelper.esSerialValido(id.serialEquipo())
                && serie.trim().equalsIgnoreCase(id.serialEquipo().trim())) {
            boolean marcaOk = id.marca() == null || m.getFabricante() == null
                    || m.getFabricante().trim().equalsIgnoreCase(id.marca().trim())
                    || contieneNorm(m.getFabricante(), id.marca());
            boolean modeloOk = id.modelo() == null || m.getNombre() == null
                    || contieneNorm(m.getNombre(), id.modelo())
                    || contieneNorm(id.modelo(), m.getNombre());
            return marcaOk && modeloOk;
        }
        if (m.getCodigoInterno() != null && id.serialEquipo() != null
                && m.getCodigoInterno().trim().equalsIgnoreCase(id.serialEquipo().trim())) {
            return true;
        }
        return false;
    }

    private static boolean contieneNorm(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        return a.trim().toLowerCase(Locale.ROOT).contains(b.trim().toLowerCase(Locale.ROOT));
    }

    private static String etiqueta(Computadora c) {
        if (c.getCodigoInterno() != null && !c.getCodigoInterno().isBlank()) {
            return c.getCodigoInterno();
        }
        return c.getHostname();
    }

    private static String etiquetaManual(PerifericoManual m) {
        if (m.getCodigoInterno() != null && !m.getCodigoInterno().isBlank()) {
            return m.getCodigoInterno();
        }
        return m.getNombre();
    }

    private static String resumenPc(Computadora c) {
        return (c.getSerialEquipo() != null ? "serie=" + c.getSerialEquipo() : "")
                + (c.getCodigoInterno() != null ? " codigo=" + c.getCodigoInterno() : "");
    }

    private static String texto(Object v) {
        if (v == null) {
            return null;
        }
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? null : s;
    }

    /** Enriquece el mapa del reporte con campos de identidad ya validados (nunca inventa BIOS). */
    public static Map<String, Object> enriquecerCamposAgente(Map<String, Object> campos, IdentidadResuelta id) {
        Map<String, Object> out = new LinkedHashMap<>(campos == null ? Map.of() : campos);
        if (id == null) {
            return out;
        }
        out.putAll(id.camposPersistibles());
        // Nunca persistir bios placeholder aunque venga en el payload crudo
        if (out.containsKey("bios_uuid") && !IdentidadEquipoHelper.esBiosUuidUsable(String.valueOf(out.get("bios_uuid")))) {
            out.remove("bios_uuid");
        }
        return out;
    }
}
