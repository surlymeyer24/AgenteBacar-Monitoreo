package com.bacarsa.inventario.services;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.bacarsa.inventario.dto.AltaUnidadStockDTO;
import com.bacarsa.inventario.dto.BajaUnidadStockDTO;
import com.bacarsa.inventario.dto.ModificarUnidadStockDTO;
import com.bacarsa.inventario.dto.UnidadStockDTO;
import com.bacarsa.inventario.mapper.EspecificacionStockMapper;
import com.bacarsa.inventario.models.EspecificacionStock;
import com.bacarsa.inventario.models.EstadoCelular;
import com.bacarsa.inventario.models.MovimientoStock;
import com.bacarsa.inventario.models.StockFicha;
import com.bacarsa.inventario.models.TipoMovimiento;
import com.bacarsa.inventario.repository.CelularRepository;
import com.bacarsa.inventario.repository.ComputadoraRepository;
import com.bacarsa.inventario.repository.MovimientoStockRepository;
import com.bacarsa.inventario.repository.PerifericoManualRepository;
import com.bacarsa.inventario.repository.StockFichaRepository;
import com.google.cloud.Timestamp;

@Service
public class StockAbmService {

    private static final Logger log = LoggerFactory.getLogger(StockAbmService.class);
    private static final DateTimeFormatter FORMATO_FECHA_HORA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");


    private final StockUnidadesService stockUnidadesService;
    private final PerifericoManualRepository perifericoManualRepository;
    private final CelularRepository celularRepository;
    private final ComputadoraRepository computadoraRepository;
    private final AuditStockService auditService;
    private final StockFichaRepository stockFichaRepository;
    private final MovimientoStockRepository movimientoStockRepository;

    public StockAbmService(
            StockUnidadesService stockUnidadesService,
            PerifericoManualRepository perifericoManualRepository,
            AuditStockService auditService) {
        this(stockUnidadesService, perifericoManualRepository, null, null, auditService, null, null);
    }

    public StockAbmService(
            StockUnidadesService stockUnidadesService,
            PerifericoManualRepository perifericoManualRepository,
            CelularRepository celularRepository,
            ComputadoraRepository computadoraRepository,
            AuditStockService auditService) {
        this(stockUnidadesService, perifericoManualRepository, celularRepository, computadoraRepository, auditService, null, null);
    }

    @Autowired
    public StockAbmService(
            StockUnidadesService stockUnidadesService,
            PerifericoManualRepository perifericoManualRepository,
            CelularRepository celularRepository,
            ComputadoraRepository computadoraRepository,
            AuditStockService auditService,
            StockFichaRepository stockFichaRepository,
            MovimientoStockRepository movimientoStockRepository) {
        this.stockUnidadesService = stockUnidadesService;
        this.perifericoManualRepository = perifericoManualRepository;
        this.celularRepository = celularRepository;
        this.computadoraRepository = computadoraRepository;
        this.auditService = auditService;
        this.stockFichaRepository = stockFichaRepository;
        this.movimientoStockRepository = movimientoStockRepository;
    }

    public UnidadStockDTO alta(AltaUnidadStockDTO dto, String uid) throws Exception {
        if (dto == null) {
            throw new IllegalArgumentException("El cuerpo no puede ser nulo");
        }
        if (dto.getTipo() == null || dto.getTipo().isBlank()) {
            throw new IllegalArgumentException("El tipo es obligatorio");
        }
        String tipoNormLower = dto.getTipo().trim().toLowerCase(Locale.ROOT);
        boolean esPc = esTipoPcStock(tipoNormLower);
        if (esPc) {
            validarSpecPcObligatoria(dto.getCpuModelo(), dto.getRamTotalGb(), dto.getDiscoResumen());
        }
        String prefijo = prefijoParaTipo(dto.getTipo());
        String codigo = siguienteCodigo(prefijo);
        String actorUid = (uid == null || uid.isBlank()) ? "SISTEMA" : uid.trim();

        log.info("Stock ABM: alta coleccion={} codigo={} por actor={}", ColeccionesStock.PERIFERICOS_MANUALES, codigo, actorUid);

        String id = UUID.randomUUID().toString();
        Map<String, Object> campos = new HashMap<>();
        campos.put("codigo_interno", codigo);
        campos.put("tipo", tipoNormLower);
        campos.put("cantidad", dto.getCantidad() != null && dto.getCantidad() > 0 ? dto.getCantidad() : 1);

        String marca = dto.getMarca() != null ? dto.getMarca().trim() : "";
        String modelo = dto.getModelo() != null && !dto.getModelo().isBlank()
                ? dto.getModelo().trim()
                : (dto.getHostname() != null ? dto.getHostname().trim() : "");
        String serie = dto.getSerieOImei() != null ? dto.getSerieOImei().trim() : "";
        String descSpec = esPc
                ? ProyeccionStock.descripcionDesdeSpec(armarSpec(dto.getCpuModelo(), dto.getRamTotalGb(), dto.getDiscoResumen()))
                : "";

        campos.put("fabricante", marca);
        campos.put("nombre", modelo);
        if (!serie.isBlank()) {
            campos.put("numero_serie", serie);
        }
        if (dto.getCondicion() != null && !dto.getCondicion().isBlank()) {
            campos.put("condicion", dto.getCondicion().trim());
        }
        campos.put("ubicacion", dto.getUbicacion() != null && !dto.getUbicacion().isBlank() ? dto.getUbicacion().trim() : "deposito");
        campos.put("fechaAlta", LocalDate.now().toString());
        campos.put("estadoActual", mapaEstado("SIN_ASIGNAR", "STOCK", "Alta en stock"));
        if (dto.getNotas() != null && !dto.getNotas().isBlank()) {
            campos.put("notas", dto.getNotas().trim());
        }
        if (dto.getComentarios() != null && !dto.getComentarios().isBlank()) {
            campos.put("comentarios", dto.getComentarios().trim());
        }
        if (esPc) {
            campos.put("especificacion_stock", EspecificacionStockMapper.toFirestoreMap(
                    armarSpec(dto.getCpuModelo(), dto.getRamTotalGb(), dto.getDiscoResumen())));
        }

        if (perifericoManualRepository != null) {
            perifericoManualRepository.actualizar(id, campos);
        }

        // stock_fichas solo con app.stock.fuente=fichas (antes: "si la colección no está vacía").
        if (stockFichaRepository != null) {
            if (usaFichas()) {
                String tipoNorm = dto.getTipo().trim().toUpperCase(Locale.ROOT);
                String desc = !descSpec.isBlank()
                        ? descSpec
                        : (!modelo.isBlank() ? (marca + " " + modelo).trim() : tipoNorm);
                Timestamp now = Timestamp.now();
                StockFicha ficha = StockFicha.builder()
                        .codigoInterno(codigo)
                        .tipo(tipoNorm)
                        .descripcion(desc)
                        .marca(marca)
                        .modelo(modelo)
                        .serieOImei(serie)
                        .estado(NormalizadorValoresStock.ESTADO_EN_DEPOSITO)
                        .responsableId(null)
                        .responsableNombre(null)
                        .area(null)
                        .ubicacion(NormalizadorValoresStock.ubicacionFicha(dto.getUbicacion()))
                        .condicion(NormalizadorValoresStock.condicionFicha(dto.getCondicion()))
                        .refOrigen("perifericos_manuales/" + id)
                        .cantidad(dto.getCantidad() != null && dto.getCantidad() > 0 ? dto.getCantidad() : 1)
                        .createdAt(now)
                        .updatedAt(now)
                        .comentarios(dto.getComentarios() != null ? dto.getComentarios().trim() : "")
                        .build();
                stockFichaRepository.save(ficha);
            }
        }

        if (movimientoStockRepository != null) {
            MovimientoStock mov = new MovimientoStock();
            mov.setId(UUID.randomUUID().toString());
            mov.setCodigo(codigo);
            mov.setFichaCodigo(codigo);
            mov.setTipo(dto.getTipo());
            mov.setMarca(marca);
            mov.setModelo(modelo);
            mov.setSerieOImei(serie);
            mov.setAccion("Alta en stock");
            mov.setEstado("Activa");
            mov.setFecha(LocalDateTime.now().format(FORMATO_FECHA_HORA));
            mov.setMotivo("Alta en stock");
            mov.setActorUid(actorUid);
            mov.setTipoMovimiento(TipoMovimiento.ALTA.name());
            mov.setEstadoNuevo("EN_DEPOSITO");
            movimientoStockRepository.save(mov);
        }

        if (auditService != null) {
            auditService.registrar(AuditStockService.RegistroAudit.builder(TipoMovimiento.ALTA, id)
                    .codigoInterno(codigo)
                    .tipoEquipo(dto.getTipo().trim().toLowerCase(Locale.ROOT))
                    .marca(marca)
                    .modelo(modelo)
                    .serieOImei(serie)
                    .motivo("Alta en stock")
                    .actorUid(actorUid)
                    .estadoNuevo("Sin Asignar")
                    .ubicacionDestino((String) campos.get("ubicacion"))
                    .build());
        }

        return stockUnidadesService.obtenerPorCodigo(codigo);
    }

    public UnidadStockDTO modificar(String codigo, ModificarUnidadStockDTO dto, String uid) throws Exception {
        if (codigo == null || codigo.isBlank()) {
            throw new IllegalArgumentException("El código no puede estar vacío");
        }
        if (dto == null) {
            throw new IllegalArgumentException("El cuerpo no puede ser nulo");
        }

        FichaLectura fichaExistente = null;
        try {
            fichaExistente = buscarFicha(codigo);
        } catch (IllegalArgumentException ignored) {
            // Puede existir solo en stock_fichas.
        }

        boolean esPc = fichaExistente != null && esTipoPcStock(fichaExistente.getTipo());
        boolean traeSpec = dto.getCpuModelo() != null || dto.getRamTotalGb() != null || dto.getDiscoResumen() != null;
        EspecificacionStock specNueva = null;
        if (esPc && traeSpec) {
            validarSpecPcObligatoria(dto.getCpuModelo(), dto.getRamTotalGb(), dto.getDiscoResumen());
            specNueva = armarSpec(dto.getCpuModelo(), dto.getRamTotalGb(), dto.getDiscoResumen());
        }
        String descSpec = specNueva != null ? ProyeccionStock.descripcionDesdeSpec(specNueva) : "";

        // 1. Actualizar fuente de verdad: stock_fichas
        if (stockFichaRepository != null) {
            StockFicha fichaStock = fichaRequerida(codigo);
            if (fichaStock != null) {
                if (dto.getMarca() != null) fichaStock.setMarca(dto.getMarca().trim());
                if (dto.getModelo() != null) fichaStock.setModelo(dto.getModelo().trim());
                if (dto.getSerieOImei() != null) fichaStock.setSerieOImei(dto.getSerieOImei().trim());
                if (dto.getCondicion() != null) fichaStock.setCondicion(NormalizadorValoresStock.condicionFicha(dto.getCondicion()));
                if (dto.getUbicacion() != null && !NormalizadorValoresStock.ESTADO_ASIGNADA.equals(fichaStock.getEstado())) {
                    fichaStock.setUbicacion(NormalizadorValoresStock.ubicacionFicha(dto.getUbicacion()));
                }
                // aDto expone notas como comentarios; no pisar con dto.notas vacío/ausente
                if (dto.getComentarios() != null) {
                    fichaStock.setComentarios(dto.getComentarios().trim());
                }
                if (dto.getCantidad() != null && dto.getCantidad() > 0) fichaStock.setCantidad(dto.getCantidad());
                if (!descSpec.isBlank()) {
                    fichaStock.setDescripcion(descSpec);
                } else {
                    String desc = ((fichaStock.getMarca() != null ? fichaStock.getMarca() : "") + " " +
                                   (fichaStock.getModelo() != null ? fichaStock.getModelo() : "")).trim();
                    if (!desc.isBlank()) {
                        fichaStock.setDescripcion(desc);
                    }
                }
                fichaStock.setUpdatedAt(Timestamp.now());
                stockFichaRepository.save(fichaStock);
            }
        }

        // 2. Actualización secundaria en colecciones legacy
        try {
            FichaLectura ficha = fichaExistente != null ? fichaExistente : buscarFicha(codigo);
            String coleccion = ficha.getColeccion();
            String id = ficha.getId();

            if (ColeccionesStock.COMPUTADORAS.equals(coleccion) && computadoraRepository != null) {
                Map<String, Object> updates = new HashMap<>();
                if (dto.getHostname() != null && !dto.getHostname().isBlank()) updates.put("hostname", dto.getHostname().trim());
                else if (dto.getModelo() != null && !dto.getModelo().isBlank()) updates.put("hostname", dto.getModelo().trim());
                if (dto.getSerieOImei() != null) updates.put("serialEquipo", dto.getSerieOImei().trim());
                // Ubicación de depósito va a ubicacion_stock; no escribir el enum computadoras.ubicacion
                if (dto.getUbicacion() != null) {
                    updates.put("ubicacion_stock", NormalizadorValoresStock.ubicacionCodigo(dto.getUbicacion()));
                }
                if (dto.getCondicion() != null) updates.put("condicion", dto.getCondicion().trim());
                if (dto.getNotas() != null) updates.put("notas", dto.getNotas().trim());
                if (dto.getComentarios() != null) updates.put("comentarios", dto.getComentarios().trim());
                if (specNueva != null) {
                    updates.put("especificacion_esperada", EspecificacionStockMapper.toFirestoreMap(specNueva));
                }
                if (!updates.isEmpty()) {
                    computadoraRepository.mergeUpdates(id, updates);
                }
            } else if (ColeccionesStock.CELULARES.equals(coleccion) && celularRepository != null) {
                Map<String, Object> updates = new HashMap<>();
                if (dto.getMarca() != null) updates.put("marca", dto.getMarca().trim());
                if (dto.getModelo() != null) updates.put("modelo", dto.getModelo().trim());
                if (dto.getSerieOImei() != null) updates.put("imei", dto.getSerieOImei().trim());
                if (dto.getCondicion() != null) updates.put("condicion", dto.getCondicion().trim());
                if (dto.getUbicacion() != null) updates.put("area", dto.getUbicacion().trim());
                if (!updates.isEmpty()) {
                    celularRepository.actualizar(id, updates);
                }
            } else if (perifericoManualRepository != null) {
                Map<String, Object> updates = new HashMap<>();
                if (dto.getMarca() != null) updates.put("fabricante", dto.getMarca().trim());
                if (dto.getModelo() != null) updates.put("nombre", dto.getModelo().trim());
                else if (dto.getHostname() != null) updates.put("nombre", dto.getHostname().trim());
                if (dto.getSerieOImei() != null) updates.put("numero_serie", dto.getSerieOImei().trim());
                if (dto.getCondicion() != null) updates.put("condicion", dto.getCondicion().trim());
                if (dto.getUbicacion() != null) {
                    updates.put("ubicacion", NormalizadorValoresStock.ubicacionCodigo(dto.getUbicacion()));
                }
                if (dto.getNotas() != null) updates.put("notas", dto.getNotas().trim());
                if (dto.getComentarios() != null) updates.put("comentarios", dto.getComentarios().trim());
                if (dto.getCantidad() != null && dto.getCantidad() > 0) updates.put("cantidad", dto.getCantidad());
                if (specNueva != null) {
                    updates.put("especificacion_stock", EspecificacionStockMapper.toFirestoreMap(specNueva));
                }

                if (!updates.isEmpty()) {
                    perifericoManualRepository.actualizar(id, updates);
                }
            }
        } catch (Exception ex) {
            log.warn("Stock ABM: advertencia al actualizar colección legacy para codigo={}: {}", codigo, ex.getMessage());
        }

        return stockUnidadesService.obtenerPorCodigo(codigo);
    }

    public UnidadStockDTO darDeBaja(String codigo, BajaUnidadStockDTO dto, String uid) throws Exception {
        if (codigo == null || codigo.isBlank()) {
            throw new IllegalArgumentException("El código no puede estar vacío");
        }
        if (dto == null || dto.getMotivo() == null || dto.getMotivo().isBlank()) {
            throw new IllegalArgumentException("El motivo de la baja es obligatorio");
        }
        String actorUid = (uid == null || uid.isBlank()) ? "SISTEMA" : uid.trim();
        String motivo = dto.getMotivo().trim();

        // 1. Actualizar fuente de verdad: stock_fichas
        if (stockFichaRepository != null) {
            StockFicha fichaStock = fichaRequerida(codigo);
            if (fichaStock != null) {
                fichaStock.setEstado(NormalizadorValoresStock.ESTADO_BAJA);
                fichaStock.setComentarios((fichaStock.getComentarios() != null ? fichaStock.getComentarios() + " | " : "") + "Baja: " + motivo);
                fichaStock.setUpdatedAt(Timestamp.now());
                stockFichaRepository.save(fichaStock);
            }
        }

        if (movimientoStockRepository != null) {
            MovimientoStock mov = new MovimientoStock();
            mov.setId(UUID.randomUUID().toString());
            mov.setCodigo(codigo);
            mov.setFichaCodigo(codigo);
            mov.setAccion("Baja");
            mov.setEstado("Finalizada");
            mov.setFecha(LocalDateTime.now().format(FORMATO_FECHA_HORA));
            mov.setMotivo(motivo);
            mov.setActorUid(actorUid);
            mov.setTipoMovimiento(TipoMovimiento.BAJA.name());
            mov.setEstadoNuevo("BAJA");
            movimientoStockRepository.save(mov);
        }

        // 2. Actualización secundaria en colecciones legacy
        try {
            FichaLectura ficha = buscarFicha(codigo);
            String coleccion = ficha.getColeccion();
            String id = ficha.getId();

            Map<String, Object> updates = new HashMap<>();
            updates.put("motivo_baja", motivo);
            updates.put("fecha_baja", LocalDate.now().toString());
            updates.put("usuario_baja", actorUid);

            if (ColeccionesStock.COMPUTADORAS.equals(coleccion) && computadoraRepository != null) {
                updates.put("estadoActual", mapaEstado("BAJA", "COMPUTADORA", motivo));
                computadoraRepository.mergeUpdates(id, updates);
            } else if (ColeccionesStock.CELULARES.equals(coleccion) && celularRepository != null) {
                updates.put("estado", EstadoCelular.baja.name());
                celularRepository.actualizar(id, updates);
            } else if (perifericoManualRepository != null) {
                updates.put("estadoActual", mapaEstado("BAJA", "STOCK", motivo));
                perifericoManualRepository.actualizar(id, updates);
            }

            if (auditService != null) {
                String codigoAudit = (ficha.getCodigoInterno() != null && !ficha.getCodigoInterno().isBlank())
                        ? ficha.getCodigoInterno()
                        : id;
                auditService.registrar(AuditStockService.RegistroAudit.builder(TipoMovimiento.BAJA, id)
                        .codigoInterno(codigoAudit)
                        .tipoEquipo(ficha.getTipo())
                        .marca(ficha.getMarca())
                        .modelo(ficha.getModelo())
                        .serieOImei(ficha.getSerieOImei())
                        .motivo(motivo)
                        .actorUid(actorUid)
                        .estadoAnterior(ficha.getEstadoDeposito())
                        .estadoNuevo("Baja")
                        .build());
            }
        } catch (Exception ex) {
            log.warn("Stock ABM: advertencia al dar de baja en colección legacy para codigo={}: {}", codigo, ex.getMessage());
        }

        return stockUnidadesService.obtenerPorCodigo(codigo);
    }

    public UnidadStockDTO reactivar(String codigo, String uid) throws Exception {
        if (codigo == null || codigo.isBlank()) {
            throw new IllegalArgumentException("El código no puede estar vacío");
        }
        String actorUid = (uid == null || uid.isBlank()) ? "SISTEMA" : uid.trim();

        // 1. Actualizar fuente de verdad: stock_fichas
        if (stockFichaRepository != null) {
            StockFicha fichaStock = fichaRequerida(codigo);
            if (fichaStock != null) {
                fichaStock.setEstado(NormalizadorValoresStock.ESTADO_EN_DEPOSITO);
                fichaStock.setUbicacion(NormalizadorValoresStock.UBICACION_DEPOSITO);
                fichaStock.setAsignacionTipo(null);
                fichaStock.setResponsableId(null);
                fichaStock.setResponsableNombre(null);
                fichaStock.setArea(null);
                fichaStock.setUpdatedAt(Timestamp.now());
                stockFichaRepository.save(fichaStock);
            }
        }

        if (movimientoStockRepository != null) {
            MovimientoStock mov = new MovimientoStock();
            mov.setId(UUID.randomUUID().toString());
            mov.setCodigo(codigo);
            mov.setFichaCodigo(codigo);
            mov.setAccion("Reactivación");
            mov.setEstado("Finalizada");
            mov.setFecha(LocalDateTime.now().format(FORMATO_FECHA_HORA));
            mov.setMotivo("Reactivación desde baja");
            mov.setActorUid(actorUid);
            mov.setTipoMovimiento(TipoMovimiento.REACTIVACION.name());
            mov.setEstadoNuevo("EN_DEPOSITO");
            movimientoStockRepository.save(mov);
        }

        // 2. Actualización secundaria en colecciones legacy
        try {
            FichaLectura ficha = buscarFicha(codigo);
            String coleccion = ficha.getColeccion();
            String id = ficha.getId();

            Map<String, Object> updates = new HashMap<>();
            updates.put("motivo_baja", null);
            updates.put("fecha_baja", null);
            updates.put("usuario_baja", null);

            if (ColeccionesStock.COMPUTADORAS.equals(coleccion) && computadoraRepository != null) {
                updates.put("estadoActual", mapaEstado("Sin Asignar", "COMPUTADORA", "Reactivada desde baja"));
                updates.put("en_deposito", true);
                computadoraRepository.mergeUpdates(id, updates);
            } else if (ColeccionesStock.CELULARES.equals(coleccion) && celularRepository != null) {
                updates.put("estado", EstadoCelular.en_stock.name());
                celularRepository.actualizar(id, updates);
            } else if (perifericoManualRepository != null) {
                updates.put("estadoActual", mapaEstado("Sin Asignar", "STOCK", "Reactivada desde baja"));
                perifericoManualRepository.actualizar(id, updates);
            }

            if (auditService != null) {
                String codigoAudit = (ficha.getCodigoInterno() != null && !ficha.getCodigoInterno().isBlank())
                        ? ficha.getCodigoInterno()
                        : id;
                auditService.registrar(AuditStockService.RegistroAudit.builder(TipoMovimiento.REACTIVACION, id)
                        .codigoInterno(codigoAudit)
                        .tipoEquipo(ficha.getTipo())
                        .marca(ficha.getMarca())
                        .modelo(ficha.getModelo())
                        .serieOImei(ficha.getSerieOImei())
                        .motivo("Reactivación desde baja")
                        .actorUid(actorUid)
                        .estadoAnterior("Baja")
                        .estadoNuevo("Sin Asignar")
                        .build());
            }
        } catch (Exception ex) {
            log.warn("Stock ABM: advertencia al reactivar en colección legacy para codigo={}: {}", codigo, ex.getMessage());
        }

        return stockUnidadesService.obtenerPorCodigo(codigo);
    }

    public String siguienteCodigo(String prefijo) {
        return new CodigoStockService(stockFichaRepository, stockUnidadesService, computadoraRepository)
                .siguiente(prefijo);
    }

    public static String prefijoParaTipo(String tipoRaw) {
        if (tipoRaw == null || tipoRaw.isBlank()) {
            throw new IllegalArgumentException("El tipo es obligatorio");
        }
        String tipo = tipoRaw.trim().toLowerCase(Locale.ROOT);
        return switch (tipo) {
            case "desktop", "computadora", "pc" -> "PC";
            case "notebook", "laptop" -> "NB";
            case "monitor" -> "MON";
            case "teclado" -> "TEC";
            case "mouse" -> "MOU";
            case "impresora" -> "IMP";
            case "webcam" -> "WEB";
            case "parlante" -> "PAR";
            case "microfono", "micrófono" -> "MIC";
            case "celular" -> "CEL";
            case "camara", "cámara", "camara_ip", "cámara_ip" -> "CAM";
            case "televisor" -> "TV";
            case "router" -> "RTR";
            case "switch" -> "SW";
            case "access_point", "accesspoint", "ap" -> "AP";
            case "telefono_ip", "telefono" -> "TEL";
            case "otro" -> "OTR";
            // Tipos del catálogo aún no mapeados (p.ej. tablet): no bloquear el alta.
            default -> "OTR";
        };
    }

    public static String coleccionParaPrefijo(String prefijo) {
        return ColeccionesStock.PERIFERICOS_MANUALES;
    }

    /** desktop / notebook / computadora / pc / laptop. */
    public static boolean esTipoPcStock(String tipoRaw) {
        if (tipoRaw == null || tipoRaw.isBlank()) {
            return false;
        }
        String tipo = tipoRaw.trim().toLowerCase(Locale.ROOT);
        return "desktop".equals(tipo)
                || "notebook".equals(tipo)
                || "computadora".equals(tipo)
                || "pc".equals(tipo)
                || "laptop".equals(tipo);
    }

    static void validarSpecPcObligatoria(String cpuModelo, Integer ramTotalGb, String discoResumen) {
        if (cpuModelo == null || cpuModelo.isBlank()) {
            throw new IllegalArgumentException("CPU es obligatoria para desktop/notebook");
        }
        if (ramTotalGb == null || ramTotalGb <= 0) {
            throw new IllegalArgumentException("RAM (GB) es obligatoria y debe ser mayor a 0 para desktop/notebook");
        }
        if (discoResumen == null || discoResumen.isBlank()) {
            throw new IllegalArgumentException("Disco es obligatorio para desktop/notebook");
        }
    }

    private static EspecificacionStock armarSpec(String cpuModelo, Integer ramTotalGb, String discoResumen) {
        EspecificacionStock spec = new EspecificacionStock();
        if (cpuModelo != null && !cpuModelo.isBlank()) {
            spec.setCpuModelo(cpuModelo.trim());
        }
        if (ramTotalGb != null) {
            spec.setRamTotalGb(ramTotalGb);
        }
        if (discoResumen != null && !discoResumen.isBlank()) {
            spec.setDiscoResumen(discoResumen.trim());
        }
        return spec;
    }

    private FichaLectura buscarFicha(String codigo) {
        String codigoLimpio = codigo.trim();
        List<FichaLectura> lecturas = stockUnidadesService.leerFichas();
        // Con fuente=fichas manda el ref_origen de la ficha: un periférico absorbido puede conservar
        // el mismo codigo_interno que la PC a la que se vinculó.
        String refFicha = usaFichas() ? refOrigenDe(codigoLimpio) : null;
        if (refFicha != null) {
            for (FichaLectura ficha : lecturas) {
                if (refFicha.equals(ficha.getColeccion() + "/" + ficha.getId())) {
                    return ficha;
                }
            }
        }
        for (FichaLectura ficha : lecturas) {
            if (codigoLimpio.equalsIgnoreCase(ficha.getCodigoInterno())
                    || codigoLimpio.equalsIgnoreCase(ficha.getId())) {
                return ficha;
            }
        }
        // Fichas con código generado en la migración: el origen no tiene ese código; se ubica por ref_origen.
        String ref = refOrigenDe(codigoLimpio);
        if (ref != null) {
            for (FichaLectura ficha : lecturas) {
                if (ref.equals(ficha.getColeccion() + "/" + ficha.getId())) {
                    return ficha;
                }
            }
        }
        throw new IllegalArgumentException("Unidad de stock no encontrada con código: " + codigo);
    }

    private String refOrigenDe(String codigo) {
        if (stockFichaRepository == null) {
            return null;
        }
        try {
            StockFicha f = stockFichaRepository.findById(codigo);
            return f != null ? f.getRefOrigen() : null;
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return null;
        }
    }

    private boolean usaFichas() {
        return stockUnidadesService != null && stockUnidadesService.usaFichas();
    }

    /**
     * Ficha del código. Con fuente=fichas la ficha es obligatoria (409 si falta):
     * no se sigue escribiendo solo en las colecciones legacy en silencio.
     */
    private StockFicha fichaRequerida(String codigo) throws Exception {
        StockFicha f = stockFichaRepository.findById(codigo);
        if (f == null && usaFichas()) {
            throw new com.bacarsa.inventario.exception.ApiConflictException(
                    "La unidad " + codigo + " no tiene ficha en stock_fichas");
        }
        return f;
    }

    private static Map<String, Object> mapaEstado(String nombre, String ambito, String descripcion) {
        Map<String, Object> mapa = new HashMap<>();
        mapa.put("nombre", nombre);
        if (ambito != null) mapa.put("ambito", ambito);
        if (descripcion != null) mapa.put("descripcion", descripcion);
        return mapa;
    }
}
