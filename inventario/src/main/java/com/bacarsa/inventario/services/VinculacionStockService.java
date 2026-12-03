package com.bacarsa.inventario.services;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.bacarsa.inventario.dto.ConciliacionStockDTO;
import com.bacarsa.inventario.dto.UnidadStockDTO;
import com.bacarsa.inventario.exception.ApiConflictException;
import com.bacarsa.inventario.models.Computadora;
import com.bacarsa.inventario.models.ConciliacionStock;
import com.bacarsa.inventario.models.DecisionConciliacion;
import com.bacarsa.inventario.models.MovimientoStock;
import com.bacarsa.inventario.models.OrigenConciliacion;
import com.bacarsa.inventario.models.StockFicha;
import com.bacarsa.inventario.repository.ComputadoraRepository;
import com.bacarsa.inventario.repository.ConciliacionStockRepository;
import com.bacarsa.inventario.repository.MovimientoStockRepository;
import com.bacarsa.inventario.repository.PerifericoManualRepository;
import com.bacarsa.inventario.repository.StockFichaRepository;
import com.google.cloud.Timestamp;

/**
 * Cruce entre stock_fichas (dueña del estado de stock) y las PCs que reporta el agente.
 * <ul>
 *   <li>"Sin vincular": agente nuevo sin match → sugerencia para elegir una ficha PC/NB libre.</li>
 *   <li>"Detectadas sin ingresar": PC con agente que no está en ninguna ficha → se le da código y ficha.</li>
 * </ul>
 * Todo exige app.stock.fuente=fichas: con legacy no se crean fichas sueltas.
 */
@Service
public class VinculacionStockService {

    private static final Logger log = LoggerFactory.getLogger(VinculacionStockService.class);
    private static final DateTimeFormatter FORMATO_FECHA_HORA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String REF_PERIFERICOS = ColeccionesStock.PERIFERICOS_MANUALES + "/";

    private final StockFichaRepository stockFichaRepository;
    private final ComputadoraRepository computadoraRepository;
    private final ConciliacionStockRepository conciliacionStockRepository;
    private final ConciliacionStockService conciliacionStockService;
    private final PerifericoManualRepository perifericoManualRepository;
    private final MovimientoStockRepository movimientoStockRepository;
    private final StockUnidadesService stockUnidadesService;

    public VinculacionStockService(StockFichaRepository stockFichaRepository,
            ComputadoraRepository computadoraRepository,
            ConciliacionStockRepository conciliacionStockRepository,
            ConciliacionStockService conciliacionStockService,
            PerifericoManualRepository perifericoManualRepository,
            MovimientoStockRepository movimientoStockRepository,
            StockUnidadesService stockUnidadesService) {
        this.stockFichaRepository = stockFichaRepository;
        this.computadoraRepository = computadoraRepository;
        this.conciliacionStockRepository = conciliacionStockRepository;
        this.conciliacionStockService = conciliacionStockService;
        this.perifericoManualRepository = perifericoManualRepository;
        this.movimientoStockRepository = movimientoStockRepository;
        this.stockUnidadesService = stockUnidadesService;
    }

    // ------------------------------------------------------------------ Sin vincular

    /**
     * Tras el ALTA_NUEVA de un agente: si hay fichas PC/NB libres, deja una sugerencia
     * SIN_VINCULAR (una sola por agente). Devuelve el id o null si no corresponde.
     */
    public String sugerirSinVincular(String agenteUuid) throws ExecutionException, InterruptedException {
        if (!usaFichas() || agenteUuid == null || agenteUuid.isBlank()) {
            return null;
        }
        ConciliacionStock existente = conciliacionStockRepository.findPendientePorAgente(
                agenteUuid, OrigenConciliacion.SIN_VINCULAR);
        if (existente != null) {
            return existente.getId();
        }
        if (fichasLibres().isEmpty()) {
            return null;
        }
        Computadora agente = computadoraRepository.findByUuid(agenteUuid);
        ConciliacionStock sug = new ConciliacionStock();
        sug.setAgenteUuid(agenteUuid);
        sug.setCandidatoStockUuid(null);
        sug.setScore(0);
        sug.setNotasMatch(List.of("Agente nuevo sin ficha de stock: elegí la ficha PC/NB que corresponde"));
        sug.setDecision(DecisionConciliacion.PENDIENTE);
        sug.setOrigen(OrigenConciliacion.SIN_VINCULAR);
        sug.setSnapshotClave("sin-vincular-" + agenteUuid);
        sug.setFecha(Timestamp.now());
        sug.setAgenteHostname(agente != null ? agente.getHostname() : null);
        sug.setAgenteResumen(agente != null ? resumenAgente(agente) : null);
        String id = conciliacionStockRepository.save(sug);
        log.info("sugerencia SIN_VINCULAR id={} agente={}", id, agenteUuid);
        return id;
    }

    /** Fichas PC/NB activas sin agente vinculado (para el select de "Sin vincular"). */
    public List<UnidadStockDTO> fichasPcSinAgente() throws ExecutionException, InterruptedException {
        List<UnidadStockDTO> res = new ArrayList<>();
        for (StockFicha f : fichasLibres()) {
            res.add(StockUnidadesService.aDto(f));
        }
        return res;
    }

    /**
     * Vincula el agente de la sugerencia a la ficha {@code codigo}.
     * Ficha con PC de stock sin agente → se unen las dos PCs (lógica de confirmar).
     * Ficha sin PC (venía de periféricos manuales) → la ficha pasa a apuntar a la PC del agente.
     */
    public ConciliacionStockDTO vincular(String conciliacionId, String codigo, String usuario)
            throws ExecutionException, InterruptedException {
        requiereFichas();
        if (codigo == null || codigo.isBlank()) {
            throw new IllegalArgumentException("El código de la ficha es obligatorio");
        }
        ConciliacionStock sug = conciliacionStockRepository.findById(conciliacionId);
        if (sug == null) {
            throw new IllegalArgumentException("Sugerencia no encontrada: " + conciliacionId);
        }
        if (sug.getDecision() != DecisionConciliacion.PENDIENTE) {
            throw new ApiConflictException("La sugerencia ya fue procesada");
        }
        String agenteUuid = sug.getAgenteUuid();
        Computadora agente = computadoraRepository.findByUuid(agenteUuid);
        if (agente == null) {
            throw new IllegalArgumentException("PC del agente no encontrada: " + agenteUuid);
        }
        StockFicha ficha = stockFichaRepository.findById(codigo.trim());
        if (ficha == null) {
            throw new IllegalArgumentException("Ficha no encontrada: " + codigo);
        }
        if (!esPcActiva(ficha)) {
            throw new ApiConflictException("La ficha " + codigo + " no es una PC/NB activa");
        }
        String ref = ficha.getComputadoraRef();
        Computadora pcFicha = ref != null && !ref.isBlank() ? computadoraRepository.findByUuid(ref) : null;
        if (pcFicha != null && Boolean.TRUE.equals(pcFicha.getTieneAgente()) && !ref.equals(agenteUuid)) {
            throw new ApiConflictException("La ficha " + codigo + " ya está vinculada a una PC con agente");
        }

        String usuarioSeguro = usuario == null || usuario.isBlank() ? "SISTEMA" : usuario.trim();
        ConciliacionStockDTO resultado;
        if (pcFicha != null && !ref.equals(agenteUuid)) {
            // Rama 1: la PC de stock queda canónica; la del agente queda con ficha_reemplazada_por.
            conciliacionStockRepository.updateDecision(conciliacionId, DecisionConciliacion.PENDIENTE, usuarioSeguro,
                    Map.of("candidato_stock_uuid", ref, "stock_hostname", nvl(pcFicha.getHostname())));
            resultado = conciliacionStockService.confirmar(conciliacionId, usuarioSeguro, "Vinculada a ficha " + codigo);
        } else {
            // Rama 2: ficha sin PC (o con una que ya no existe) → apunta a la PC del agente.
            computadoraRepository.mergeUpdates(agenteUuid, Map.of("codigo_interno", ficha.getCodigoInterno()));
            ficha.setComputadoraRef(agenteUuid);
            ficha.setUpdatedAt(Timestamp.now());
            stockFichaRepository.save(ficha);
            String refOrigen = ficha.getRefOrigen();
            if (refOrigen != null && refOrigen.startsWith(REF_PERIFERICOS)) {
                perifericoManualRepository.marcarAbsorbidoPorAgente(
                        refOrigen.substring(REF_PERIFERICOS.length()), agenteUuid, agente.getHostname());
            }
            conciliacionStockRepository.updateDecision(conciliacionId, DecisionConciliacion.CONFIRMADA, usuarioSeguro,
                    Map.of("candidato_stock_uuid", agenteUuid));
            resultado = conciliacionStockService.obtenerDetalle(conciliacionId);
        }
        registrarMovimiento(ficha, "VINCULACION", agenteUuid, usuarioSeguro,
                "Vinculada al agente " + nvl(agente.getHostname()));
        return resultado;
    }

    // ------------------------------------------------------------------ Detectadas sin ingresar

    /** PCs con agente que no están en ninguna ficha (por computadora_ref). */
    public List<Computadora> pcsSinFicha() throws ExecutionException, InterruptedException {
        requiereFichas();
        Set<String> vinculadas = uuidsConFicha();
        List<Computadora> res = new ArrayList<>();
        for (Computadora pc : computadoraRepository.findAll()) {
            if (pc != null && Boolean.TRUE.equals(pc.getTieneAgente()) && pc.getUuid() != null
                    && !vinculadas.contains(pc.getUuid())) {
                res.add(pc);
            }
        }
        return res;
    }

    /** Da código y ficha a una PC con agente. {@code estado}: EN_DEPOSITO o ASIGNADA. */
    public UnidadStockDTO registrarPc(String uuid, String estado, String usuario)
            throws ExecutionException, InterruptedException {
        requiereFichas();
        String estadoRaw = estado != null ? estado.trim().toUpperCase(Locale.ROOT) : "";
        String estadoFicha = estadoRaw.equals(NormalizadorValoresStock.ESTADO_EN_DEPOSITO)
                || estadoRaw.equals(NormalizadorValoresStock.ESTADO_ASIGNADA) ? estadoRaw : null;
        if (estadoFicha == null) {
            throw new IllegalArgumentException("Estado inválido: usar EN_DEPOSITO o ASIGNADA");
        }
        Computadora pc = computadoraRepository.findByUuid(uuid);
        if (pc == null) {
            throw new IllegalArgumentException("PC no encontrada: " + uuid);
        }
        if (uuidsConFicha().contains(uuid)) {
            throw new ApiConflictException("La PC ya tiene ficha de stock");
        }
        String tipoEquipo = pc.getTipoEquipo() != null ? pc.getTipoEquipo().getTipo() : null;
        String codigo = pc.getCodigoInterno() != null ? pc.getCodigoInterno().trim() : null;
        if (!CodigoStockPc.esCodigoValido(codigo) || stockFichaRepository.findById(codigo) != null) {
            codigo = new CodigoStockService(stockFichaRepository, stockUnidadesService, computadoraRepository)
                    .siguiente(CodigoStockPc.prefijo(tipoEquipo));
        }
        Timestamp ahora = Timestamp.now();
        StockFicha ficha = StockFicha.builder()
                .codigoInterno(codigo)
                .tipo("NB".equals(CodigoStockPc.prefijo(tipoEquipo)) ? "NOTEBOOK" : "DESKTOP")
                .descripcion(nvl(pc.getHostname()))
                .marca("")
                .modelo("")
                .serieOImei(nvl(pc.getSerialEquipo()))
                .estado(estadoFicha)
                .refOrigen("computadoras/" + uuid)
                .computadoraRef(uuid)
                .cantidad(1)
                .createdAt(ahora)
                .updatedAt(ahora)
                .comentarios("")
                .build();
        Map<String, Object> pcUpdates = new HashMap<>();
        pcUpdates.put("codigo_interno", codigo);
        if (NormalizadorValoresStock.ESTADO_ASIGNADA.equals(estadoFicha)) {
            String responsable = primeroNoVacio(pc.getResponsableInventario(), pc.getUsuarioActual());
            ficha.setResponsableNombre(responsable);
            ficha.setAsignacionTipo(responsable != null ? "PERSONA" : "AREA");
            ficha.setArea(pc.getUbicacion() != null
                    ? NormalizadorValoresStock.ubicacionFicha(pc.getUbicacion().name()) : null);
        } else {
            ficha.setUbicacion(NormalizadorValoresStock.UBICACION_DEPOSITO);
            pcUpdates.put("en_deposito", true);
            pcUpdates.put("ubicacion_stock", NormalizadorValoresStock.UBICACION_DEPOSITO);
        }
        stockFichaRepository.save(ficha);
        computadoraRepository.mergeUpdates(uuid, pcUpdates);
        registrarMovimiento(ficha, "ALTA", uuid, usuario == null || usuario.isBlank() ? "SISTEMA" : usuario.trim(),
                "Alta desde Detectadas sin ingresar (" + estadoFicha + ")");
        return StockUnidadesService.aDto(ficha);
    }

    // ------------------------------------------------------------------ helpers

    private List<StockFicha> fichasLibres() throws ExecutionException, InterruptedException {
        List<StockFicha> todas = stockFichaRepository.findAll();
        Map<String, Computadora> pcs = new HashMap<>();
        for (Computadora pc : computadoraRepository.findAll()) {
            if (pc != null && pc.getUuid() != null) {
                pcs.put(pc.getUuid(), pc);
            }
        }
        List<StockFicha> libres = new ArrayList<>();
        for (StockFicha f : todas) {
            if (f == null || !esPcActiva(f)) {
                continue;
            }
            String ref = f.getComputadoraRef();
            Computadora pc = ref != null ? pcs.get(ref) : null;
            if (pc == null || !Boolean.TRUE.equals(pc.getTieneAgente())) {
                libres.add(f);
            }
        }
        return libres;
    }

    private Set<String> uuidsConFicha() throws ExecutionException, InterruptedException {
        Set<String> res = new HashSet<>();
        for (StockFicha f : stockFichaRepository.findAll()) {
            if (f != null && f.getComputadoraRef() != null
                    && !NormalizadorValoresStock.ESTADO_REEMPLAZADA.equals(f.getEstado())) {
                res.add(f.getComputadoraRef());
            }
        }
        return res;
    }

    /** PC o notebook en un estado que admite vincular (no BAJA ni REEMPLAZADA). */
    static boolean esPcActiva(StockFicha f) {
        String estado = f.getEstado();
        if (NormalizadorValoresStock.ESTADO_BAJA.equals(estado)
                || NormalizadorValoresStock.ESTADO_REEMPLAZADA.equals(estado)) {
            return false;
        }
        String tipo = f.getTipo() != null ? f.getTipo().trim().toLowerCase(Locale.ROOT) : "";
        return tipo.equals("desktop") || tipo.equals("notebook") || tipo.equals("pc") || tipo.equals("laptop")
                || CodigoStockPc.esCodigoValido(f.getCodigoInterno());
    }

    private void registrarMovimiento(StockFicha ficha, String tipo, String computadoraUuid, String actor, String motivo) {
        try {
            MovimientoStock m = new MovimientoStock();
            m.setCodigo(ficha.getCodigoInterno());
            m.setFichaCodigo(ficha.getCodigoInterno());
            m.setTipo(ficha.getTipo());
            m.setTipoMovimiento(tipo);
            m.setAccion(tipo);
            m.setEstado("Finalizada");
            m.setEstadoNuevo(ficha.getEstado());
            m.setComputadoraUuid(computadoraUuid);
            m.setActorUid(actor);
            m.setMotivo(motivo);
            m.setFecha(LocalDateTime.now().format(FORMATO_FECHA_HORA));
            movimientoStockRepository.save(m);
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("No se pudo registrar el movimiento {} de {}: {}", tipo, ficha.getCodigoInterno(), ex.getMessage());
        }
    }

    private void requiereFichas() {
        if (!usaFichas()) {
            throw new ApiConflictException("Disponible solo con app.stock.fuente=fichas");
        }
    }

    private boolean usaFichas() {
        return stockUnidadesService != null && stockUnidadesService.usaFichas();
    }

    private static String resumenAgente(Computadora pc) {
        List<String> partes = new ArrayList<>();
        if (pc.getTipoEquipo() != null && pc.getTipoEquipo().getTipo() != null) {
            partes.add(pc.getTipoEquipo().getTipo());
        }
        if (pc.getUsuarioActual() != null && !pc.getUsuarioActual().isBlank()) {
            partes.add("usuario " + pc.getUsuarioActual());
        }
        if (pc.getSerialEquipo() != null && !pc.getSerialEquipo().isBlank()) {
            partes.add("serie " + pc.getSerialEquipo());
        }
        return String.join(" · ", partes);
    }

    private static String primeroNoVacio(String a, String b) {
        if (a != null && !a.isBlank()) return a.trim();
        if (b != null && !b.isBlank()) return b.trim();
        return null;
    }

    private static String nvl(String s) {
        return s != null ? s : "";
    }
}
