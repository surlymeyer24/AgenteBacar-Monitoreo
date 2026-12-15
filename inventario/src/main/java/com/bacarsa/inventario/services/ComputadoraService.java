package com.bacarsa.inventario.services;

import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.bacarsa.inventario.dto.CambiarEstadoDTO;
import com.bacarsa.inventario.dto.ComputadoraCreateDTO;
import com.bacarsa.inventario.dto.ComputadoraDTO;
import com.bacarsa.inventario.dto.ComputadoraListadoDTO;
import com.bacarsa.inventario.dto.ComputadoraStockUpdateDTO;
import com.bacarsa.inventario.dto.HorarioUsoDTO;
import com.bacarsa.inventario.dto.IngresarStockDTO;
import com.bacarsa.inventario.mapper.ComputadoraMapper;
import com.bacarsa.inventario.mapper.HorarioUsoMapper;
import com.bacarsa.inventario.models.Computadora;
import com.bacarsa.inventario.models.Estado;
import com.bacarsa.inventario.models.EstadoOperativo;
import com.bacarsa.inventario.models.DispositivoAudioFirestore;
import com.bacarsa.inventario.models.DispositivoUsbFirestore;
import com.bacarsa.inventario.models.ImpresoraFirestore;
import com.bacarsa.inventario.models.MonitorFirestore;
import com.bacarsa.inventario.models.StockFicha;
import com.bacarsa.inventario.models.Ubicacion;
import com.bacarsa.inventario.repository.ComputadoraRepository;
import com.bacarsa.inventario.repository.StockFichaRepository;
import com.bacarsa.inventario.util.UsuarioSesionHelper;
import com.google.cloud.Timestamp;

@Service
public class ComputadoraService {

    private static final Logger log = LoggerFactory.getLogger(ComputadoraService.class);

    private final ComputadoraRepository computadoraRepository;
    private final ResponsableService responsableService;
    private final ComputadoraHistorialService historialService;
    private final StockFichaRepository stockFichaRepository;
    private final StockUnidadesService stockUnidadesService;
    private final HistorialHorarioService historialHorarioService;

    public ComputadoraService(ComputadoraRepository computadoraRepository,
            ResponsableService responsableService,
            ComputadoraHistorialService historialService) {
        this(computadoraRepository, responsableService, historialService, null, null, null);
    }

    public ComputadoraService(ComputadoraRepository computadoraRepository,
            ResponsableService responsableService,
            ComputadoraHistorialService historialService,
            StockFichaRepository stockFichaRepository) {
        this(computadoraRepository, responsableService, historialService, stockFichaRepository, null, null);
    }

    public ComputadoraService(ComputadoraRepository computadoraRepository,
            ResponsableService responsableService,
            ComputadoraHistorialService historialService,
            StockFichaRepository stockFichaRepository,
            StockUnidadesService stockUnidadesService) {
        this(computadoraRepository, responsableService, historialService, stockFichaRepository, stockUnidadesService, null);
    }

    @Autowired
    public ComputadoraService(ComputadoraRepository computadoraRepository,
            ResponsableService responsableService,
            ComputadoraHistorialService historialService,
            @Autowired(required = false) StockFichaRepository stockFichaRepository,
            @Autowired(required = false) StockUnidadesService stockUnidadesService,
            @Autowired(required = false) HistorialHorarioService historialHorarioService) {
        this.computadoraRepository = computadoraRepository;
        this.responsableService = responsableService;
        this.historialService = historialService;
        this.stockFichaRepository = stockFichaRepository;
        this.stockUnidadesService = stockUnidadesService;
        this.historialHorarioService = historialHorarioService;
    }

    public List<ComputadoraListadoDTO> getAllComputadoras() throws ExecutionException, InterruptedException {
        return computadoraRepository.findAllListado();
    }

    public List<ComputadoraListadoDTO> getRecientes(int limit) throws ExecutionException, InterruptedException {
        return computadoraRepository.findAllListado().stream()
                .sorted(Comparator.comparing(
                        (ComputadoraListadoDTO d) -> d.getUltimaSincronizacion() != null
                                ? Instant.parse(d.getUltimaSincronizacion()) : Instant.EPOCH)
                        .reversed())
                .limit(limit)
                .collect(Collectors.toList());
    }

    public List<ComputadoraListadoDTO> listarComputadoras(String ubicacionRaw) throws ExecutionException, InterruptedException {
        if (ubicacionRaw == null || ubicacionRaw.isBlank()) {
            return getAllComputadoras();
        }
        Ubicacion ubicacion;
        try {
            ubicacion = Ubicacion.valueOf(ubicacionRaw.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Ubicación inválida: " + ubicacionRaw, ex);
        }
        return computadoraRepository.findByUbicacionListado(ubicacion);
    }

    public ComputadoraDTO getByUuid(String uuid) throws ExecutionException, InterruptedException {
        var pc = computadoraRepository.findByUuid(uuid);
        if (pc == null) {
            pc = computadoraRepository.findByCodigoInterno(uuid);
        }
        ComputadoraDTO dto = ComputadoraMapper.toDTO(pc);
        if (dto != null && pc != null) {
            dto.setProgramas(computadoraRepository.listProgramas(pc.getUuid()));
        }
        return dto;
    }

    public ComputadoraDTO crear(ComputadoraCreateDTO dto, String uid) throws ExecutionException, InterruptedException {
        if (dto.getHostname() == null || dto.getHostname().isBlank()) {
            throw new IllegalArgumentException("El hostname es obligatorio");
        }
        validarUbicacionSiViene(dto.getUbicacion());

        String uuid = UUID.randomUUID().toString();
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("hostname", dto.getHostname().trim());
        poner(cuerpo, "usuarioActual", dto.getUsuarioActual());
        poner(cuerpo, "ubicacion", dto.getUbicacion());
        poner(cuerpo, "sistemaOperativo", dto.getSistemaOperativo());
        poner(cuerpo, "arquitectura", dto.getArquitectura());
        poner(cuerpo, "tipoEquipo", dto.getTipoEquipo());
        poner(cuerpo, "condicion", dto.getCondicion());
        historialService.altaManual(uuid, cuerpo, dto.getMotivo(), uid);
        return getByUuid(uuid);
    }

    public ComputadoraDTO agregarImpresora(String uuid, ImpresoraFirestore impresora)
            throws ExecutionException, InterruptedException {
        if (computadoraRepository.findByUuid(uuid) == null) return null;
        computadoraRepository.agregarImpresora(uuid, impresora);
        return getByUuid(uuid);
    }

    public ComputadoraDTO agregarMonitor(String uuid, MonitorFirestore monitor)
            throws ExecutionException, InterruptedException {
        if (computadoraRepository.findByUuid(uuid) == null) return null;
        computadoraRepository.agregarMonitor(uuid, monitor);
        return getByUuid(uuid);
    }

    public ComputadoraDTO agregarDispositivoUsb(String uuid, DispositivoUsbFirestore usb)
            throws ExecutionException, InterruptedException {
        if (computadoraRepository.findByUuid(uuid) == null) return null;
        computadoraRepository.agregarDispositivoUsb(uuid, usb);
        return getByUuid(uuid);
    }

    public ComputadoraDTO agregarAudioEntrada(String uuid, DispositivoAudioFirestore audio)
            throws ExecutionException, InterruptedException {
        if (computadoraRepository.findByUuid(uuid) == null) return null;
        computadoraRepository.agregarAudioEntrada(uuid, audio);
        return getByUuid(uuid);
    }

    public ComputadoraDTO agregarAudioSalida(String uuid, DispositivoAudioFirestore audio)
            throws ExecutionException, InterruptedException {
        if (computadoraRepository.findByUuid(uuid) == null) return null;
        computadoraRepository.agregarAudioSalida(uuid, audio);
        return getByUuid(uuid);
    }

    private static String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }

    /**
     * La baja no borra el documento. Solo se acepta desde reparación y con motivo,
     * para que {@code historialEstados} guarde el tramo. Si no cumple, no se escribe.
     */
    private static void exigirBajaDesdeReparacion(Computadora pc, String motivo) {
        if (estadoOperativoDe(pc.getEstadoActual()) != EstadoOperativo.EN_MANTENIMIENTO) {
            throw new IllegalArgumentException(
                    "Solo se puede dar de baja un equipo que está en mantenimiento");
        }
        if (blankToNull(motivo) == null) {
            throw new IllegalArgumentException("El motivo es obligatorio para dar de baja");
        }
    }

    private static EstadoOperativo estadoOperativoDe(Estado estado) {
        return estado == null ? null : estadoOperativoDe(estado.getNombre());
    }

    private static EstadoOperativo estadoOperativoDe(String nombreRaw) {
        if (nombreRaw == null || nombreRaw.isBlank()) {
            return null;
        }
        String nombre = nombreRaw.trim();
        for (EstadoOperativo op : EstadoOperativo.values()) {
            if (op.name().equalsIgnoreCase(nombre) || op.getNombre().equalsIgnoreCase(nombre)) {
                return op;
            }
        }
        return null;
    }

    public ComputadoraDTO actualizarDatosStock(String uuid, ComputadoraStockUpdateDTO dto, String uid)
            throws ExecutionException, InterruptedException {
        if (computadoraRepository.findByUuid(uuid) == null) {
            return null;
        }
        validarUbicacionSiViene(dto.getUbicacion());
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        if (dto.getSistemaOperativo() != null) {
            cuerpo.put("sistemaOperativo", dto.getSistemaOperativo());
        }
        if (dto.getTipoEquipo() != null) {
            cuerpo.put("tipoEquipo", dto.getTipoEquipo());
        }
        if (dto.getCondicion() != null) {
            cuerpo.put("condicion", dto.getCondicion());
        }
        if (dto.getUbicacion() != null) {
            cuerpo.put("ubicacion", dto.getUbicacion());
        }
        if (dto.getUbicacionStock() != null) {
            cuerpo.put("ubicacionStock", dto.getUbicacionStock());
        }
        if (dto.getNotas() != null) {
            cuerpo.put("notas", dto.getNotas());
        }
        if (dto.getComentarios() != null) {
            cuerpo.put("comentarios", dto.getComentarios());
        }
        historialService.editarFicha(uuid, cuerpo, uid);
        sincronizarFichaDatosStock(uuid, dto);
        return getByUuid(uuid);
    }

    /**
     * Con fuente=fichas el depósito lee stock_fichas: lo editado en el modal de la PC
     * (condición, ubicación de depósito, descripción, comentarios) se replica en su ficha activa.
     */
    private void sincronizarFichaDatosStock(String uuid, ComputadoraStockUpdateDTO dto) {
        if (stockFichaRepository == null || !usaFichas()) {
            return;
        }
        try {
            Computadora pc = computadoraRepository.findByUuid(uuid);
            StockFicha ficha = buscarFichaStockActiva(uuid, pc != null ? pc.getCodigoInterno() : null);
            if (ficha == null) {
                return;
            }
            if (dto.getCondicion() != null) {
                ficha.setCondicion(dto.getCondicion().isBlank()
                        ? null
                        : NormalizadorValoresStock.condicionFicha(dto.getCondicion()));
            }
            if (dto.getUbicacionStock() != null
                    && NormalizadorValoresStock.ESTADO_EN_DEPOSITO.equals(ficha.getEstado())) {
                ficha.setUbicacion(NormalizadorValoresStock.ubicacionFicha(dto.getUbicacionStock()));
            }
            if (dto.getDescripcionStock() != null && !dto.getDescripcionStock().isBlank()) {
                ficha.setDescripcion(dto.getDescripcionStock().trim());
            }
            if (dto.getComentarios() != null) {
                ficha.setComentarios(dto.getComentarios());
            }
            if (dto.getTipoEquipo() != null) {
                ficha.setTipoEquipo(dto.getTipoEquipo().isBlank() ? null : dto.getTipoEquipo().trim());
            }
            ficha.setUpdatedAt(Timestamp.now());
            stockFichaRepository.save(ficha);
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new IllegalStateException("No se pudo actualizar la ficha de stock de la PC " + uuid
                    + ": " + ex.getMessage(), ex);
        }
    }

    public ComputadoraDTO ingresarStock(String uuid, IngresarStockDTO dto, String uid)
            throws ExecutionException, InterruptedException {
        var pc = computadoraRepository.findByUuid(uuid);
        if (pc == null) {
            return null;
        }

        String riAnterior = pc.getResponsableInventario();
        String hostname = pc.getHostname();
        String ubicacionPc = pc.getUbicacion() == null ? null : pc.getUbicacion().name();

        String motivo = blankToNull(dto.getMotivo());
        if (motivo == null) {
            motivo = "Ingreso a stock";
        }
        validarUbicacionSiViene(dto.getUbicacion());

        Map<String, Object> ficha = new LinkedHashMap<>();
        if (dto.getSistemaOperativo() != null) {
            ficha.put("sistemaOperativo", dto.getSistemaOperativo());
        }
        if (dto.getTipoEquipo() != null) {
            ficha.put("tipoEquipo", dto.getTipoEquipo());
        }
        if (dto.getCondicion() != null) {
            ficha.put("condicion", dto.getCondicion());
        }
        if (dto.getUbicacion() != null) {
            ficha.put("ubicacion", dto.getUbicacion());
        }
        if (dto.getUbicacionStock() != null) {
            ficha.put("ubicacionStock", dto.getUbicacionStock());
        }
        ficha.put("en_deposito", true);
        String desc = ProyeccionStock.descripcionDesdeSpec(pc.getEspecificacionEsperada());
        if (desc != null && !desc.isBlank()) {
            ficha.put("descripcion_completa", desc);
        }
        String tipoEquipo = dto.getTipoEquipo() != null
                ? dto.getTipoEquipo()
                : (pc.getTipoEquipo() != null ? pc.getTipoEquipo().getTipo() : null);
        String codigoStock = resolverCodigoStock(pc, tipoEquipo);
        if (codigoStock != null && !codigoStock.equals(pc.getCodigoInterno())) {
            ficha.put("codigo_interno", codigoStock);
        }
        historialService.cambiarEstado(uuid, "SIN_ASIGNAR", motivo, ficha, uid);

        if (codigoStock != null) {
            String ubicacionDeposito = blankToNull(dto.getUbicacionStock()) != null
                    ? dto.getUbicacionStock().trim()
                    : (blankToNull(dto.getUbicacion()) != null ? dto.getUbicacion().trim() : null);
            String condicion = dto.getCondicion() != null ? dto.getCondicion() : pc.getCondicion();
            registrarFichaStockIngreso(uuid, pc, codigoStock, tipoEquipo, desc, ubicacionDeposito, condicion);
        }

        ComputadoraDTO result = getByUuid(uuid);

        responsableService.sincronizarAsignacionPc(
                uuid, riAnterior,
                result != null ? result.getResponsableInventario() : null,
                hostname, ubicacionPc);

        return result;
    }

    public ComputadoraDTO actualizarUbicacion(String uuid, String ubicacionRaw, String uid)
            throws ExecutionException, InterruptedException {
        validarUbicacionSiViene(ubicacionRaw);
        if (ubicacionRaw == null || ubicacionRaw.isBlank()) {
            throw new IllegalArgumentException("La ubicación es obligatoria");
        }
        if (computadoraRepository.findByUuid(uuid) == null) {
            return null;
        }
        historialService.editarFicha(uuid, Map.of("ubicacion", ubicacionRaw.trim()), uid);
        return getByUuid(uuid);
    }

    public ComputadoraDTO editarFicha(String uuid, Map<String, Object> cuerpo, String uid)
            throws ExecutionException, InterruptedException {
        var pc = computadoraRepository.findByUuid(uuid);
        if (pc == null) {
            return null;
        }
        if (cuerpo != null && cuerpo.containsKey("hostname")) {
            Object hostname = cuerpo.get("hostname");
            if (hostname == null || String.valueOf(hostname).isBlank()) {
                throw new IllegalArgumentException("El hostname es obligatorio");
            }
        }
        if (cuerpo != null && cuerpo.get("ubicacion") != null) {
            validarUbicacionSiViene(String.valueOf(cuerpo.get("ubicacion")));
        }
        String riAnterior = pc.getResponsableInventario();
        String hostname = pc.getHostname();
        String ubicacionPc = pc.getUbicacion() == null ? null : pc.getUbicacion().name();
        sincronizarStockFicha(uuid, pc.getCodigoInterno(), cuerpo);

        String estadoActualNombre = pc.getEstadoActual() != null ? pc.getEstadoActual().getNombre() : null;
        boolean estadoBloqueado = esBajaOMantenimiento(estadoActualNombre);

        if (!estadoBloqueado) {
            String nuevoResp = cuerpo != null && cuerpo.containsKey("responsableInventario")
                    ? blankToNull(String.valueOf(cuerpo.get("responsableInventario")))
                    : pc.getResponsableInventario();
            String nuevaUbi = cuerpo != null && cuerpo.containsKey("ubicacion")
                    ? blankToNull(String.valueOf(cuerpo.get("ubicacion")))
                    : (pc.getUbicacion() != null ? pc.getUbicacion().name() : null);
            String tipoAsig = cuerpo != null && cuerpo.containsKey("asignacionTipo")
                    ? blankToNull(String.valueOf(cuerpo.get("asignacionTipo")))
                    : pc.getAsignacionTipo();
            String userActual = UsuarioSesionHelper.limpiar(pc.getUsuarioActual());
            boolean enDep = Boolean.TRUE.equals(pc.getEnDeposito());

            boolean tieneResp = nuevoResp != null && !nuevoResp.isBlank() && !UsuarioSesionHelper.esUsuarioSistema(nuevoResp);
            boolean ubicacionValida = nuevaUbi != null && !nuevaUbi.isBlank()
                    && !"DEPOSITO".equalsIgnoreCase(nuevaUbi.trim())
                    && !"STOCK".equalsIgnoreCase(nuevaUbi.trim())
                    && !enDep;
            boolean tieneUserSesionValido = userActual != null && !userActual.isBlank() && !UsuarioSesionHelper.esUsuarioSistema(userActual);

            boolean deberiaEstarAsignada = tieneResp
                    || ("AREA".equalsIgnoreCase(tipoAsig) && ubicacionValida)
                    || (ubicacionValida && (tieneResp || tieneUserSesionValido || tipoAsig == null || "AREA".equalsIgnoreCase(tipoAsig)));

            boolean esActualmenteAsignada = EstadoOperativo.ASIGNADA.getNombre().equalsIgnoreCase(estadoActualNombre);

            if (deberiaEstarAsignada && !esActualmenteAsignada) {
                historialService.cambiarEstado(uuid, "ASIGNADA", "Asignación automática por actualización de ficha", cuerpo, uid);
            } else if (!deberiaEstarAsignada && esActualmenteAsignada) {
                historialService.cambiarEstado(uuid, "SIN_ASIGNAR", "Pase a stock por actualización de ficha", cuerpo, uid);
            } else {
                historialService.editarFicha(uuid, cuerpo, uid);
            }
        } else {
            historialService.editarFicha(uuid, cuerpo, uid);
        }

        ComputadoraDTO result = getByUuid(uuid);
        if (cuerpo != null && cuerpo.containsKey("responsableInventario")) {
            responsableService.sincronizarAsignacionPc(
                    uuid,
                    riAnterior,
                    result != null ? result.getResponsableInventario() : null,
                    hostname,
                    ubicacionPc);
        }
        return result;
    }

    public ComputadoraDTO cambiarEstado(String uuid, CambiarEstadoDTO dto, String uid)
            throws ExecutionException, InterruptedException {
        var pc = computadoraRepository.findByUuid(uuid);
        if (pc == null) {
            return null;
        }
        String riAnterior = pc.getResponsableInventario();
        String hostname = pc.getHostname();
        String ubicacionPc = pc.getUbicacion() == null ? null : pc.getUbicacion().name();

        String motivo = dto.getMotivo();
        if (estadoOperativoDe(dto.getEstado()) == EstadoOperativo.BAJA) {
            exigirBajaDesdeReparacion(pc, motivo);
            motivo = blankToNull(motivo);
        }

        Map<String, Object> ficha = new LinkedHashMap<>();
        if (dto.getUbicacionStock() != null) {
            ficha.put("ubicacionStock", dto.getUbicacionStock());
        }
        if (dto.getResponsableInventario() != null) {
            ficha.put("responsableInventario", dto.getResponsableInventario());
        }
        EstadoOperativo destino = estadoOperativoDe(dto.getEstado());
        if (destino == EstadoOperativo.ASIGNADA) {
            ficha.put("en_deposito", false);
        } else if (destino == EstadoOperativo.SIN_ASIGNAR) {
            ficha.put("en_deposito", true);
        }
        historialService.cambiarEstado(uuid, dto.getEstado(), motivo, ficha, uid);
        if (destino == EstadoOperativo.ASIGNADA || destino == EstadoOperativo.SIN_ASIGNAR) {
            Map<String, Object> syncStock = new LinkedHashMap<>();
            if (destino == EstadoOperativo.ASIGNADA) {
                syncStock.put("asignacionTipo", "PERSONA");
                if (dto.getResponsableInventario() != null) {
                    syncStock.put("responsableInventario", dto.getResponsableInventario());
                }
            } else {
                syncStock.put("asignacionTipo", "SIN_ASIGNAR");
            }
            sincronizarStockFichaEstado(uuid, pc.getCodigoInterno(), destino, syncStock);
        }
        ComputadoraDTO result = getByUuid(uuid);
        responsableService.sincronizarAsignacionPc(
                uuid,
                riAnterior,
                result != null ? result.getResponsableInventario() : null,
                hostname,
                ubicacionPc);
        return result;
    }

    public boolean eliminar(String uuid) throws ExecutionException, InterruptedException {
        Computadora pc = computadoraRepository.findByUuid(uuid);
        if (pc == null) {
            return false;
        }
        String riAnterior = pc.getResponsableInventario();
        boolean ok = computadoraRepository.deleteByUuid(uuid);
        if (ok) {
            responsableService.quitarPcDeIndice(uuid, riAnterior);
        }
        return ok;
    }

    public ComputadoraDTO actualizarResponsableInventario(String uuid, String nuevoRIRaw, String uid)
            throws ExecutionException, InterruptedException {
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("responsableInventario", nuevoRIRaw);
        return editarFicha(uuid, cuerpo, uid);
    }

    /**
     * Guarda {@code horario_uso} con merge (sin renglón de historial FICHA).
     * @return null si la PC no existe
     */
    public ComputadoraDTO actualizarHorarioUso(String uuid, HorarioUsoDTO body)
            throws ExecutionException, InterruptedException {
        if (computadoraRepository.findByUuid(uuid) == null) {
            return null;
        }
        HorarioUsoDTO normalizado = validarYNormalizarHorarioUso(body);
        Map<String, Object> updates = new LinkedHashMap<>();
        updates.put("horario_uso", HorarioUsoMapper.toFirestoreMap(normalizado));
        computadoraRepository.mergeUpdates(uuid, updates);
        if ("24h".equals(normalizado.getModo()) && historialHorarioService != null) {
            historialHorarioService.cerrarSiAbierto(uuid, "config_24h");
        }
        return getByUuid(uuid);
    }

    /**
     * Aplica el mismo horario a varias PCs. Valida una sola vez; cuenta ok/fail.
     */
    public Map<String, Integer> actualizarHorarioUsoMasivo(List<String> uuids, HorarioUsoDTO body)
            throws ExecutionException, InterruptedException {
        HorarioUsoDTO normalizado = validarYNormalizarHorarioUso(body);
        Map<String, Object> horarioMap = HorarioUsoMapper.toFirestoreMap(normalizado);
        boolean cerrarAbiertos = "24h".equals(normalizado.getModo()) && historialHorarioService != null;
        int ok = 0;
        int fail = 0;
        if (uuids == null) {
            return Map.of("ok", 0, "fail", 0);
        }
        for (String uuid : uuids) {
            if (uuid == null || uuid.isBlank()) {
                fail++;
                continue;
            }
            try {
                if (computadoraRepository.findByUuid(uuid) == null) {
                    fail++;
                    continue;
                }
                Map<String, Object> updates = new LinkedHashMap<>();
                updates.put("horario_uso", new LinkedHashMap<>(horarioMap));
                computadoraRepository.mergeUpdates(uuid, updates);
                if (cerrarAbiertos) {
                    historialHorarioService.cerrarSiAbierto(uuid, "config_24h");
                }
                ok++;
            } catch (Exception ex) {
                log.warn("Horario masivo falló uuid={}: {}", uuid, ex.getMessage());
                fail++;
            }
        }
        return Map.of("ok", ok, "fail", fail);
    }

    static HorarioUsoDTO validarYNormalizarHorarioUso(HorarioUsoDTO body) {
        if (body == null) {
            throw new IllegalArgumentException("El cuerpo de horario de uso es obligatorio");
        }
        String modo = HorarioUsoMapper.normalizarModo(body.getModo());
        if (!"personalizado".equals(modo) && !"24h".equals(modo)) {
            throw new IllegalArgumentException("modo debe ser \"personalizado\" o \"24h\"");
        }
        HorarioUsoDTO out = new HorarioUsoDTO();
        out.setModo(modo);
        String zona = body.getZona() == null || body.getZona().isBlank()
                ? HorarioUsoMapper.ZONA_DEFAULT
                : body.getZona().trim();
        out.setZona(zona);

        if ("24h".equals(modo)) {
            out.setDias(List.of());
            out.setHoraInicio(null);
            out.setHoraFin(null);
            return out;
        }

        List<Integer> dias = body.getDias() == null ? List.of() : body.getDias().stream()
                .filter(d -> d != null && d >= 1 && d <= 7)
                .distinct()
                .sorted()
                .toList();
        if (dias.isEmpty()) {
            throw new IllegalArgumentException("En modo personalizado hay que indicar al menos un día (1=lun … 7=dom)");
        }
        String horaInicio = normalizarHoraHhMm(body.getHoraInicio(), "horaInicio");
        String horaFin = normalizarHoraHhMm(body.getHoraFin(), "horaFin");
        if (horaInicio.compareTo(horaFin) >= 0) {
            throw new IllegalArgumentException("horaInicio debe ser anterior a horaFin");
        }
        out.setDias(dias);
        out.setHoraInicio(horaInicio);
        out.setHoraFin(horaFin);
        return out;
    }

    private static String normalizarHoraHhMm(String raw, String campo) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("El campo \"" + campo + "\" es obligatorio en modo personalizado (HH:mm)");
        }
        String s = raw.trim();
        if (!s.matches("^([01]\\d|2[0-3]):[0-5]\\d$")) {
            throw new IllegalArgumentException("El campo \"" + campo + "\" debe ser HH:mm (00:00–23:59)");
        }
        return s;
    }

    private static void validarUbicacionSiViene(String ubicacionRaw) {
        if (ubicacionRaw == null || ubicacionRaw.isBlank()) {
            return;
        }
        try {
            Ubicacion.valueOf(ubicacionRaw.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Ubicación inválida: " + ubicacionRaw, ex);
        }
    }

    private static void poner(Map<String, Object> cuerpo, String clave, String valor) {
        if (valor != null && !valor.isBlank()) {
            cuerpo.put(clave, valor.trim());
        }
    }

    /**
     * Envía un comando a una PC por su UUID. Retorna false si la PC no existe.
     */
    public boolean enviarComando(String uuid, String comando) throws ExecutionException, InterruptedException {
        if (computadoraRepository.findByUuid(uuid) == null) {
            return false;
        }
        computadoraRepository.enviarComando(uuid, comando);
        return true;
    }

    /**
     * Código de stock para una PC que entra a depósito, en este orden:
     * el que ya tiene; el de su ficha activa (computadora_ref / ref_origen), para que un reingreso
     * no le cambie el código; si no, el siguiente libre. Null si no hay de dónde numerar.
     */
    String resolverCodigoStock(Computadora pc, String tipoEquipo) {
        String actual = pc.getCodigoInterno();
        if (CodigoStockPc.esCodigoValido(actual)) {
            return actual.trim();
        }
        if (stockFichaRepository == null && stockUnidadesService == null) {
            return actual != null && !actual.isBlank() ? actual.trim() : null;
        }
        if (stockFichaRepository != null && pc.getUuid() != null) {
            StockFicha previa;
            try {
                previa = buscarFichaStockActiva(pc.getUuid(), null);
            } catch (Exception ex) {
                if (ex instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                throw new IllegalStateException("No se pudo leer stock_fichas para la PC " + pc.getUuid(), ex);
            }
            if (previa != null && CodigoStockPc.esCodigoValido(previa.getCodigoInterno())) {
                return previa.getCodigoInterno().trim();
            }
        }
        return new CodigoStockService(stockFichaRepository, stockUnidadesService, computadoraRepository)
                .siguiente(CodigoStockPc.prefijo(tipoEquipo));
    }

    /**
     * Deja la ficha de stock de la PC en depósito bajo su código. Si existía una ficha
     * vieja con el uuid/hostname como código, pasa sus datos a la nueva y la marca REEMPLAZADA
     * (no se borra: hay movimientos que la referencian).
     */
    private void registrarFichaStockIngreso(String uuid, Computadora pc, String codigo, String tipoEquipo,
            String desc, String ubicacionDeposito, String condicion) {
        if (stockFichaRepository == null || !usaFichas()) {
            // Con fuente=legacy el listado se arma desde las colecciones y la PC aparece
            // con el codigo_interno guardado en computadoras: no se crean fichas sueltas.
            return;
        }
        try {
            List<StockFicha> todas = stockFichaRepository.findAll();
            if (todas == null) {
                todas = List.of();
            }
            String refOrigen = "computadoras/" + uuid;
            StockFicha vieja = null;
            for (StockFicha f : todas) {
                if (f == null || codigo.equalsIgnoreCase(f.getCodigoInterno())
                        || "REEMPLAZADA".equalsIgnoreCase(f.getEstado())) {
                    continue;
                }
                if (uuid.equalsIgnoreCase(f.getCodigoInterno()) || refOrigen.equalsIgnoreCase(f.getRefOrigen())) {
                    vieja = f;
                    break;
                }
            }

            Timestamp ahora = Timestamp.now();
            StockFicha ficha = stockFichaRepository.findById(codigo);
            if (ficha == null) {
                String descripcion = desc != null && !desc.isBlank() ? desc
                        : (vieja != null && vieja.getDescripcion() != null && !vieja.getDescripcion().isBlank()
                                ? vieja.getDescripcion()
                                : pc.getHostname());
                ficha = StockFicha.builder()
                        .codigoInterno(codigo)
                        .tipo("NB".equals(CodigoStockPc.prefijo(tipoEquipo)) ? "NOTEBOOK" : "DESKTOP")
                        .descripcion(descripcion)
                        .marca(vieja != null && vieja.getMarca() != null ? vieja.getMarca() : "")
                        .modelo(vieja != null && vieja.getModelo() != null ? vieja.getModelo() : "")
                        .serieOImei(pc.getSerialEquipo() != null ? pc.getSerialEquipo() : "")
                        .refOrigen(refOrigen)
                        .cantidad(1)
                        .createdAt(vieja != null && vieja.getCreatedAt() != null ? vieja.getCreatedAt() : ahora)
                        .comentarios(vieja != null && vieja.getComentarios() != null ? vieja.getComentarios() : "")
                        .build();
            }
            ficha.setTipoEquipo(blankToNull(tipoEquipo) != null ? tipoEquipo.trim() : null);
            ficha.setEstado(NormalizadorValoresStock.ESTADO_EN_DEPOSITO);
            ficha.setResponsableId(null);
            ficha.setResponsableNombre(null);
            ficha.setArea(null);
            ficha.setAsignacionTipo(null);
            ficha.setRefOrigen(refOrigen);
            ficha.setComputadoraRef(uuid);
            ficha.setUbicacion(NormalizadorValoresStock.ubicacionFicha(ubicacionDeposito));
            ficha.setCondicion(condicion != null && !condicion.isBlank()
                    ? NormalizadorValoresStock.condicionFicha(condicion)
                    : NormalizadorValoresStock.condicionFicha(ficha.getCondicion()));
            ficha.setUpdatedAt(ahora);
            stockFichaRepository.save(ficha);

            if (vieja != null) {
                vieja.setEstado("REEMPLAZADA");
                vieja.setReemplazadaPor(codigo);
                vieja.setUpdatedAt(ahora);
                stockFichaRepository.save(vieja);
            }
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            // Con fuente=fichas la ficha es la verdad: si no se guarda, la PC no aparecería en depósito.
            throw new IllegalStateException("No se pudo registrar la ficha de stock " + codigo
                    + " para la PC " + uuid + ": " + ex.getMessage(), ex);
        }
    }

    private void sincronizarStockFicha(String uuid, String codigoInterno, Map<String, Object> cuerpo) {
        if (cuerpo == null || stockFichaRepository == null) return;
        try {
            StockFicha ficha = buscarFichaStockActiva(uuid, codigoInterno);
            if (ficha != null) {
                if (cuerpo.containsKey("condicion") && cuerpo.get("condicion") != null) {
                    ficha.setCondicion(NormalizadorValoresStock.condicionFicha(String.valueOf(cuerpo.get("condicion"))));
                }
                if (cuerpo.containsKey("tipoEquipo")) {
                    String te = blankToNull(cuerpo.get("tipoEquipo") != null ? String.valueOf(cuerpo.get("tipoEquipo")) : null);
                    ficha.setTipoEquipo(te != null ? te.trim() : null);
                }
                // cuerpo.ubicacion es el área operativa (enum) de la PC, no la ubicación de depósito:
                // va a ficha.area cuando la PC está asignada.

                String asignacionTipo = null;
                if (cuerpo.containsKey("asignacionTipo") && cuerpo.get("asignacionTipo") != null) {
                    asignacionTipo = String.valueOf(cuerpo.get("asignacionTipo")).trim().toUpperCase();
                }

                if ("AREA".equals(asignacionTipo) || "PERSONA".equals(asignacionTipo)) {
                    ficha.setEstado(NormalizadorValoresStock.ESTADO_ASIGNADA);
                    ficha.setAsignacionTipo(asignacionTipo);
                    ficha.setUbicacion(null);
                    if (cuerpo.get("ubicacion") != null) {
                        ficha.setArea(NormalizadorValoresStock.ubicacionFicha(String.valueOf(cuerpo.get("ubicacion"))));
                    }
                    if ("AREA".equals(asignacionTipo)) {
                        ficha.setResponsableNombre(null);
                        ficha.setResponsableId(null);
                    } else {
                        Object ri = cuerpo.get("responsableInventario");
                        ficha.setResponsableNombre(ri != null ? String.valueOf(ri).trim() : null);
                    }
                }
                ficha.setUpdatedAt(Timestamp.now());
                stockFichaRepository.save(ficha);
            }
        } catch (Exception ex) {
            log.warn("Stock Ficha: no se pudo sincronizar ficha para uuid={}: {}", uuid, ex.getMessage());
        }
    }

    /** Alinea stock_fichas al salir/entrar de depósito por cambio de estado operativo. */
    private void sincronizarStockFichaEstado(String uuid, String codigoInterno, EstadoOperativo destino,
            Map<String, Object> cuerpo) {
        if (stockFichaRepository == null || destino == null) return;
        try {
            StockFicha ficha = buscarFichaStockActiva(uuid, codigoInterno);
            if (ficha == null) return;
            if (destino == EstadoOperativo.ASIGNADA) {
                ficha.setEstado(NormalizadorValoresStock.ESTADO_ASIGNADA);
                Object ri = cuerpo != null ? cuerpo.get("responsableInventario") : null;
                ficha.setResponsableNombre(ri != null ? String.valueOf(ri).trim() : null);
                ficha.setAsignacionTipo(ri != null ? "PERSONA" : "AREA");
                ficha.setUbicacion(null);
                ficha.setArea(null);
            } else if (destino == EstadoOperativo.SIN_ASIGNAR) {
                ficha.setEstado(NormalizadorValoresStock.ESTADO_EN_DEPOSITO);
                ficha.setResponsableId(null);
                ficha.setResponsableNombre(null);
                ficha.setArea(null);
                ficha.setAsignacionTipo(null);
                ficha.setUbicacion(NormalizadorValoresStock.UBICACION_DEPOSITO);
            }
            ficha.setUpdatedAt(Timestamp.now());
            stockFichaRepository.save(ficha);
        } catch (Exception ex) {
            log.warn("Stock Ficha: no se pudo sincronizar estado {} para uuid={}: {}", destino, uuid, ex.getMessage());
        }
    }

    private StockFicha buscarFichaStockActiva(String uuid, String codigoInterno) throws Exception {
        StockFicha ficha = codigoInterno != null && !codigoInterno.isBlank()
                ? stockFichaRepository.findById(codigoInterno)
                : null;
        if (ficha == null || "REEMPLAZADA".equalsIgnoreCase(ficha.getEstado())) {
            ficha = stockFichaRepository.findById(uuid);
        }
        if (ficha != null && "REEMPLAZADA".equalsIgnoreCase(ficha.getEstado())) {
            ficha = null;
        }
        if (ficha == null) {
            for (StockFicha f : stockFichaRepository.findAll()) {
                if (f != null && !"REEMPLAZADA".equalsIgnoreCase(f.getEstado())
                        && (uuid.equals(f.getComputadoraRef())
                            || ("computadoras/" + uuid).equalsIgnoreCase(f.getRefOrigen()))) {
                    return f;
                }
            }
        }
        return ficha;
    }

    private boolean usaFichas() {
        return stockUnidadesService != null && stockUnidadesService.usaFichas();
    }

    public int enviarComandoMasivo(List<String> uuids, String comando) throws ExecutionException, InterruptedException {
        return computadoraRepository.enviarComandoMasivo(uuids, comando);
    }
    private static boolean esBajaOMantenimiento(String estadoNombre) {
        if (estadoNombre == null || estadoNombre.isBlank()) {
            return false;
        }
        String u = estadoNombre.trim().toUpperCase(java.util.Locale.ROOT);
        return u.contains("BAJA") || u.contains("MANTENIMIENTO");
    }

}
