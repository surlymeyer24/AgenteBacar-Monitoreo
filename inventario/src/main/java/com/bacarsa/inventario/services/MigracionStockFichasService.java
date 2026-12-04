package com.bacarsa.inventario.services;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.bacarsa.inventario.dto.MigracionStockFichasResultDTO;
import com.bacarsa.inventario.models.Celular;
import com.bacarsa.inventario.models.Computadora;
import com.bacarsa.inventario.models.MovimientoStock;
import com.bacarsa.inventario.models.OrigenAlta;
import com.bacarsa.inventario.models.PerifericoManual;
import com.bacarsa.inventario.models.StockFicha;
import com.bacarsa.inventario.repository.CelularRepository;
import com.bacarsa.inventario.repository.ComputadoraRepository;
import com.bacarsa.inventario.repository.MovimientoStockRepository;
import com.bacarsa.inventario.repository.PerifericoManualRepository;
import com.bacarsa.inventario.repository.StockFichaRepository;
import com.google.cloud.Timestamp;

/**
 * Migra el stock a {@code stock_fichas} (única fuente de verdad, plan 2026-12-03).
 * Lee las colecciones vivas (nunca stock_computadoras). En la corrida real crea fichas, agrega
 * ficha_codigo a movimientos_stock y, solo para PCs sin código válido, escribe en
 * computadoras.codigo_interno el código que quedó en la ficha (así un reingreso no le cambia el
 * código). Con dryRun=true no escribe nada. Es re-ejecutable: una unidad que ya tiene ficha
 * (por ref_origen) conserva su código.
 */
@Service
public class MigracionStockFichasService {

    private static final Logger log = LoggerFactory.getLogger(MigracionStockFichasService.class);
    private static final Pattern PATRON_CODIGO = Pattern.compile("^([A-Z]{2,4})-(\\d+)$");

    private final PerifericoManualRepository perifericoManualRepository;
    private final CelularRepository celularRepository;
    private final ComputadoraRepository computadoraRepository;
    private final StockFichaRepository stockFichaRepository;
    private final MovimientoStockRepository movimientoStockRepository;

    public MigracionStockFichasService(
            PerifericoManualRepository perifericoManualRepository,
            CelularRepository celularRepository,
            ComputadoraRepository computadoraRepository,
            StockFichaRepository stockFichaRepository,
            MovimientoStockRepository movimientoStockRepository) {
        this.perifericoManualRepository = perifericoManualRepository;
        this.celularRepository = celularRepository;
        this.computadoraRepository = computadoraRepository;
        this.stockFichaRepository = stockFichaRepository;
        this.movimientoStockRepository = movimientoStockRepository;
    }

    /** Unidad candidata a ficha, con el código que traía (o null si hay que generarlo). */
    private record Candidata(String coleccion, String id, String codigoOriginal, String prefijo, StockFicha ficha,
            boolean codigoSinPersistir) {
        Candidata(String coleccion, String id, String codigoOriginal, String prefijo, StockFicha ficha) {
            this(coleccion, id, codigoOriginal, prefijo, ficha, false);
        }
    }

    /** Código válido de la unidad o, si no tiene, el de la ficha que ya existe para su ref_origen. */
    private static String codigoDe(Candidata c, Map<String, String> codigoPorRef) {
        String cod = codigoValido(c.codigoOriginal());
        if (cod != null) {
            return cod;
        }
        String previo = codigoPorRef.get(c.coleccion() + "/" + c.id());
        return codigoValido(previo);
    }

    public MigracionStockFichasResultDTO migrar(boolean sobrescribir, boolean dryRun)
            throws ExecutionException, InterruptedException {
        log.info("Migración stock_fichas: sobrescribir={} dryRun={}", sobrescribir, dryRun);
        MigracionStockFichasResultDTO r = MigracionStockFichasResultDTO.builder().dryRun(dryRun).build();

        List<Computadora> pcs = nn(computadoraRepository.findAll());
        Set<String> uuidsPc = new HashSet<>();
        for (Computadora pc : pcs) {
            if (pc != null && pc.getUuid() != null) {
                uuidsPc.add(pc.getUuid());
            }
        }

        // Fichas que ya existen (solo lectura, también en dry-run): para reutilizar códigos y no pisar.
        Map<String, StockFicha> fichaPorCodigo = new HashMap<>();
        Map<String, String> codigoPorRef = new HashMap<>();
        for (StockFicha f : nn(stockFichaRepository.findAll())) {
            if (f == null || f.getCodigoInterno() == null) continue;
            fichaPorCodigo.put(f.getCodigoInterno().trim().toUpperCase(Locale.ROOT), f);
            if (noVacio(f.getRefOrigen()) && !NormalizadorValoresStock.ESTADO_REEMPLAZADA.equals(f.getEstado())) {
                codigoPorRef.put(f.getRefOrigen(), f.getCodigoInterno().trim());
            }
        }

        List<Candidata> candidatas = new ArrayList<>();
        // Código válido del fantasma (doc de perifericos_manuales con id = uuid de PC): suele ser el impreso.
        Map<String, String> codigoFantasma = new HashMap<>();
        for (PerifericoManual p : nn(perifericoManualRepository.findAll())) {
            if (p == null || p.getId() == null) continue;
            if (uuidsPc.contains(p.getId())) {
                omitir(r, ColeccionesStock.PERIFERICOS_MANUALES, p.getId(), p.getCodigoInterno(), "fantasma_backfill");
                String cf = codigoValido(p.getCodigoInterno());
                if (cf != null) {
                    codigoFantasma.put(p.getId(), cf);
                }
                continue;
            }
            // marcarAbsorbidoPorAgente deja estadoActual "Reemplazada" (el modelo no mapea "absorbido").
            if (esEstado(p.getEstadoActual() != null ? p.getEstadoActual().getNombre() : null, "reemplazada")) {
                omitir(r, ColeccionesStock.PERIFERICOS_MANUALES, p.getId(), p.getCodigoInterno(), "absorbido");
                continue;
            }
            // Reparación manual de duplicados: el código renombrado a "XX-n-REEMPLAZADA" marca un
            // registro dado de baja porque la unidad viva es otra (ej. PC-5-REEMPLAZADA → NB-10).
            if (p.getCodigoInterno() != null
                    && p.getCodigoInterno().trim().toUpperCase(Locale.ROOT).endsWith("-REEMPLAZADA")) {
                omitir(r, ColeccionesStock.PERIFERICOS_MANUALES, p.getId(), p.getCodigoInterno(), "duplicado_reemplazado");
                continue;
            }
            candidatas.add(desdePeriferico(p, r));
        }
        for (Celular c : nn(celularRepository.findAll())) {
            if (c == null || c.getId() == null) continue;
            candidatas.add(desdeCelular(c, r));
        }
        for (Computadora pc : pcs) {
            if (pc == null || pc.getUuid() == null) continue;
            if (noVacio(pc.getFichaReemplazadaPor())) {
                // Unida a otra PC por conciliación: la ficha es la de la PC canónica.
                omitir(r, ColeccionesStock.COMPUTADORAS, pc.getUuid(), pc.getCodigoInterno(), "reemplazada");
                continue;
            }
            boolean fantasmaUsado = false;
            if (codigoValido(pc.getCodigoInterno()) == null && codigoFantasma.containsKey(pc.getUuid())) {
                pc.setCodigoInterno(codigoFantasma.get(pc.getUuid()));
                fantasmaUsado = true;
                anotar(r, ColeccionesStock.COMPUTADORAS, pc.getUuid(),
                        "usa el código del fantasma " + codigoFantasma.get(pc.getUuid()));
            }
            if (!pcEntraEnStock(pc)) {
                omitir(r, ColeccionesStock.COMPUTADORAS, pc.getUuid(), pc.getCodigoInterno(), "detectada_sin_ingresar");
                continue;
            }
            candidatas.add(desdeComputadora(pc, r, fantasmaUsado));
        }

        // Colisiones: un mismo código en más de una unidad → no se escribe ninguna.
        Map<String, List<Candidata>> porCodigo = new LinkedHashMap<>();
        Map<String, Integer> maxPorPrefijo = new HashMap<>();
        for (String cod : fichaPorCodigo.keySet()) {
            if (codigoValido(cod) != null) {
                acumularMax(maxPorPrefijo, cod);
            }
        }
        for (Candidata c : candidatas) {
            String cod = codigoDe(c, codigoPorRef);
            if (cod != null) {
                porCodigo.computeIfAbsent(cod, k -> new ArrayList<>()).add(c);
                acumularMax(maxPorPrefijo, cod);
            }
        }
        Set<String> colisionados = new HashSet<>();
        // Decisión 2026-12-04: si el código lo comparten UNA carga manual y PCs del agente, el código
        // impreso es el de la carga manual; las PCs reciben uno nuevo. Cualquier otra colisión se omite.
        Set<String> pcsARenumerar = new HashSet<>();
        for (Map.Entry<String, List<Candidata>> e : porCodigo.entrySet()) {
            if (e.getValue().size() > 1) {
                List<Candidata> manuales = new ArrayList<>();
                List<Candidata> pcsCol = new ArrayList<>();
                for (Candidata c : e.getValue()) {
                    if (ColeccionesStock.COMPUTADORAS.equals(c.coleccion())) pcsCol.add(c);
                    else if (ColeccionesStock.PERIFERICOS_MANUALES.equals(c.coleccion())) manuales.add(c);
                }
                if (manuales.size() == 1 && !pcsCol.isEmpty() && manuales.size() + pcsCol.size() == e.getValue().size()) {
                    for (Candidata pc : pcsCol) {
                        pcsARenumerar.add(pc.coleccion() + "/" + pc.id());
                        anotar(r, pc.coleccion(), pc.id(), e.getKey() + " queda para "
                                + manuales.get(0).coleccion() + "/" + manuales.get(0).id() + "; la PC recibe código nuevo");
                    }
                    continue;
                }
                colisionados.add(e.getKey());
                List<String> refs = new ArrayList<>();
                for (Candidata c : e.getValue()) refs.add(c.coleccion() + "/" + c.id());
                r.getColisiones().add(e.getKey() + " → " + String.join(", ", refs));
            }
        }

        Timestamp ahora = Timestamp.now();
        List<String[]> pcsACodificar = new ArrayList<>();
        for (Candidata c : candidatas) {
            boolean renumerar = pcsARenumerar.contains(c.coleccion() + "/" + c.id());
            // PC a renumerar: si ya tiene ficha propia (corrida anterior) se reutiliza ese código.
            String codigo = renumerar
                    ? codigoValido(codigoPorRef.get(c.coleccion() + "/" + c.id()))
                    : codigoDe(c, codigoPorRef);
            if (codigo != null && colisionados.contains(codigo)) {
                omitir(r, c.coleccion(), c.id(), codigo, "colision");
                continue;
            }
            if (codigo == null) {
                codigo = siguiente(maxPorPrefijo, c.prefijo());
                r.getCodigosGenerados().add(c.coleccion() + "/" + c.id() + " → " + codigo
                        + (noVacio(c.codigoOriginal()) ? " (tenía \"" + c.codigoOriginal().trim() + "\")" : ""));
            }
            String ref = c.coleccion() + "/" + c.id();
            StockFicha existente = fichaPorCodigo.get(codigo.toUpperCase(Locale.ROOT));
            if (existente != null && noVacio(existente.getRefOrigen()) && !ref.equals(existente.getRefOrigen())) {
                // El código ya es de otra unidad: no se pisa aunque sobrescribir=true.
                omitir(r, c.coleccion(), c.id(), codigo, "codigo_ocupado");
                continue;
            }
            if (existente != null && !sobrescribir) {
                omitir(r, c.coleccion(), c.id(), codigo, "ya_existe");
                continue;
            }
            StockFicha ficha = c.ficha();
            ficha.setCodigoInterno(codigo);
            ficha.setUpdatedAt(ahora);
            if (ficha.getCreatedAt() == null) ficha.setCreatedAt(ahora);

            sumar(r.getTotalesPorColeccion(), c.coleccion());
            sumar(r.getTotalesPorEstado(), ficha.getEstado());
            sumar(r.getTotalesPorUbicacion(), ficha.getUbicacion());

            // PC cuyo código no está en computadoras (generado, tomado de una ficha previa o del fantasma).
            boolean pcSinCodigo = ColeccionesStock.COMPUTADORAS.equals(c.coleccion())
                    && (codigoValido(c.codigoOriginal()) == null || c.codigoSinPersistir() || renumerar);
            if (dryRun) {
                r.setFichasCreadas(r.getFichasCreadas() + 1);
                continue;
            }
            try {
                if (existente != null && existente.getCreatedAt() != null) {
                    ficha.setCreatedAt(existente.getCreatedAt());
                }
                stockFichaRepository.save(ficha);
                r.setFichasCreadas(r.getFichasCreadas() + 1);
                if (pcSinCodigo) {
                    pcsACodificar.add(new String[] {c.id(), codigo});
                }
            } catch (Exception ex) {
                if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
                String err = "Error al migrar ficha codigo=" + codigo + ": " + ex.getMessage();
                log.error(err, ex);
                r.getErrores().add(err);
            }
        }

        if (!dryRun) {
            for (String[] pc : pcsACodificar) {
                try {
                    computadoraRepository.mergeUpdates(pc[0], Map.of("codigo_interno", pc[1]));
                    anotar(r, ColeccionesStock.COMPUTADORAS, pc[0], "codigo_interno escrito: " + pc[1]);
                } catch (Exception ex) {
                    if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
                    String err = "Ficha " + pc[1] + " creada pero no se pudo escribir codigo_interno en computadoras/"
                            + pc[0] + ": " + ex.getMessage();
                    log.error(err, ex);
                    r.getErrores().add(err);
                }
            }
            vincularMovimientos(r);
        }

        r.setFichasOmitidas(r.getOmitidas().size());
        r.setMensaje(String.format(
                "%s Fichas %s: %d, omitidas: %d, colisiones: %d, códigos generados: %d, movimientos vinculados: %d, errores: %d",
                dryRun ? "[DRY-RUN]" : "Migración completada.",
                dryRun ? "a crear" : "creadas",
                r.getFichasCreadas(), r.getFichasOmitidas(), r.getColisiones().size(),
                r.getCodigosGenerados().size(), r.getMovimientosVinculados(), r.getErrores().size()));
        log.info(r.getMensaje());
        return r;
    }

    // ---------------- Armado por colección ----------------

    private Candidata desdePeriferico(PerifericoManual p, MigracionStockFichasResultDTO r) {
        FichaLectura lectura = ProyeccionStock.desdePeriferico(p);
        String estadoRaw = p.getEstadoActual() != null ? p.getEstadoActual().getNombre() : null;
        String estado = NormalizadorValoresStock.estadoFicha(estadoRaw);
        boolean enPc = noVacio(p.getComputadoraUuid()) || noVacio(p.getComputadoraHostname());
        if (enPc && !NormalizadorValoresStock.ESTADO_BAJA.equals(estado)) {
            estado = NormalizadorValoresStock.ESTADO_ASIGNADA;
        }
        StockFicha f = base(lectura, estado)
                .marca(trim(p.getFabricante()))
                .modelo(trim(p.getNombre()))
                .condicion(NormalizadorValoresStock.condicionFicha(p.getCondicion()))
                .comentarios(primero(p.getComentarios(), p.getNotas()))
                .cantidad(p.getCantidad() > 0 ? p.getCantidad() : 1)
                .createdAt(parsear(p.getFechaAlta()))
                .build();
        if (NormalizadorValoresStock.ESTADO_ASIGNADA.equals(estado)) {
            if (enPc) {
                f.setAsignacionTipo("PC");
                f.setResponsableNombre(primero(p.getComputadoraHostname(), p.getComputadoraUuid()));
                f.setUbicacion(null);
            } else if (noVacio(p.getResponsable())) {
                f.setAsignacionTipo("PERSONA");
                f.setResponsableNombre(p.getResponsable().trim());
                f.setUbicacion(null);
            } else if (noVacio(p.getUbicacion()) && !esDeposito(p.getUbicacion())) {
                f.setAsignacionTipo("AREA");
                f.setArea(NormalizadorValoresStock.ubicacionFicha(p.getUbicacion()));
                f.setUbicacion(null);
            } else {
                anotar(r, ColeccionesStock.PERIFERICOS_MANUALES, p.getId(), "asignada_sin_responsable");
            }
        } else {
            f.setUbicacion(NormalizadorValoresStock.ubicacionFicha(p.getUbicacion()));
        }
        return new Candidata(ColeccionesStock.PERIFERICOS_MANUALES, p.getId(), p.getCodigoInterno(),
                prefijoDe(lectura, "OTR"), f);
    }

    private Candidata desdeCelular(Celular c, MigracionStockFichasResultDTO r) {
        FichaLectura lectura = ProyeccionStock.desdeCelular(c);
        String estado = NormalizadorValoresStock.estadoFicha(c.getEstado());
        StockFicha f = base(lectura, estado)
                .marca(trim(c.getMarca()))
                .modelo(trim(c.getModelo()))
                .condicion(NormalizadorValoresStock.condicionFicha(c.getCondicion()))
                .build();
        if (NormalizadorValoresStock.ESTADO_ASIGNADA.equals(estado)) {
            if (noVacio(c.getResponsable())) {
                f.setAsignacionTipo("PERSONA");
                f.setResponsableNombre(c.getResponsable().trim());
            } else if (noVacio(c.getArea())) {
                f.setAsignacionTipo("AREA");
            } else {
                anotar(r, ColeccionesStock.CELULARES, c.getId(), "asignada_sin_responsable");
            }
            if (noVacio(c.getArea())) {
                f.setArea(NormalizadorValoresStock.ubicacionFicha(c.getArea()));
            }
            f.setUbicacion(null);
        } else {
            f.setUbicacion(NormalizadorValoresStock.UBICACION_DEPOSITO);
        }
        return new Candidata(ColeccionesStock.CELULARES, c.getId(), c.getCodigoInterno(), "CEL", f);
    }

    private Candidata desdeComputadora(Computadora pc, MigracionStockFichasResultDTO r, boolean codigoDesdeFantasma) {
        FichaLectura lectura = ProyeccionStock.desdeComputadora(pc);
        String estadoRaw = pc.getEstadoActual() != null ? pc.getEstadoActual().getNombre() : null;
        // en_deposito solo decide entre "en depósito" y "asignada": nunca pisa Baja, Mantenimiento ni Reemplazada.
        String estado = NormalizadorValoresStock.estadoFicha(estadoRaw);
        if (Boolean.TRUE.equals(pc.getEnDeposito()) && NormalizadorValoresStock.ESTADO_ASIGNADA.equals(estado)) {
            estado = NormalizadorValoresStock.ESTADO_EN_DEPOSITO;
        }
        StockFicha f = base(lectura, estado)
                .computadoraRef(pc.getUuid())
                .condicion(NormalizadorValoresStock.condicionFicha(pc.getCondicion()))
                .comentarios(trim(pc.getNotas()))
                .build();
        if (NormalizadorValoresStock.ESTADO_ASIGNADA.equals(estado)) {
            String responsable = primero(pc.getResponsableInventario(), pc.getUsuarioActual());
            String area = pc.getUbicacion() != null ? pc.getUbicacion().name() : null;
            if (noVacio(area)) {
                f.setArea(NormalizadorValoresStock.ubicacionFicha(area));
            }
            String tipoAsig = pc.getAsignacionTipo() != null ? pc.getAsignacionTipo().trim().toUpperCase(Locale.ROOT) : "";
            if ("PERSONA".equals(tipoAsig) || "AREA".equals(tipoAsig)) {
                f.setAsignacionTipo(tipoAsig);
            } else if (noVacio(responsable)) {
                f.setAsignacionTipo("PERSONA");
            } else if (noVacio(area)) {
                f.setAsignacionTipo("AREA");
            } else {
                anotar(r, ColeccionesStock.COMPUTADORAS, pc.getUuid(), "asignada_sin_responsable");
            }
            if (noVacio(responsable)) {
                f.setResponsableNombre(responsable.trim());
            }
            f.setUbicacion(null);
        } else {
            f.setUbicacion(NormalizadorValoresStock.ubicacionFicha(pc.getUbicacionStock()));
        }
        String prefijo = lectura.getPrefijo() != null ? lectura.getPrefijo() : CodigoStockPc.prefijo(
                pc.getTipoEquipo() != null ? pc.getTipoEquipo().getTipo() : null);
        return new Candidata(ColeccionesStock.COMPUTADORAS, pc.getUuid(), pc.getCodigoInterno(), prefijo, f,
                codigoDesdeFantasma);
    }

    /** PCs que pasan a ficha: con código válido, alta desde stock o en depósito. El resto va a la bandeja. */
    static boolean pcEntraEnStock(Computadora pc) {
        return codigoValido(pc.getCodigoInterno()) != null
                || pc.getOrigenAlta() == OrigenAlta.STOCK
                || Boolean.TRUE.equals(pc.getEnDeposito());
    }

    private StockFicha.StockFichaBuilder base(FichaLectura lectura, String estado) {
        String tipo = normalizarTipo(lectura.getTipo());
        String descripcion = lectura.getDescripcionCompleta();
        if (descripcion == null || descripcion.isBlank()) {
            String mm = ((lectura.getMarca() != null ? lectura.getMarca() : "") + " "
                    + (lectura.getModelo() != null ? lectura.getModelo() : "")).trim();
            descripcion = !mm.isBlank() ? mm : tipo;
        }
        return StockFicha.builder()
                .tipo(tipo)
                .descripcion(descripcion)
                .serieOImei(lectura.getSerieOImei() != null ? lectura.getSerieOImei() : "")
                .estado(estado)
                .refOrigen(lectura.getColeccion() + "/" + lectura.getId())
                .cantidad(1);
    }

    // ---------------- Movimientos ----------------

    private void vincularMovimientos(MigracionStockFichasResultDTO r) {
        try {
            for (MovimientoStock mov : nn(movimientoStockRepository.findAll())) {
                if (mov.getId() == null || mov.getId().isBlank()) continue;
                if (noVacio(mov.getFichaCodigo())) continue;
                if (noVacio(mov.getCodigo())) {
                    movimientoStockRepository.update(mov.getId(), Map.of("ficha_codigo", mov.getCodigo().trim()));
                    r.setMovimientosVinculados(r.getMovimientosVinculados() + 1);
                }
            }
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
            String err = "Error al actualizar movimientos_stock con ficha_codigo: " + ex.getMessage();
            log.error(err, ex);
            r.getErrores().add(err);
        }
    }

    // ---------------- Códigos ----------------

    static String codigoValido(String raw) {
        if (raw == null) return null;
        String c = raw.trim().toUpperCase(Locale.ROOT);
        return PATRON_CODIGO.matcher(c).matches() ? c : null;
    }

    private static void acumularMax(Map<String, Integer> max, String codigo) {
        Matcher m = PATRON_CODIGO.matcher(codigo);
        if (m.matches()) {
            max.merge(m.group(1), Integer.parseInt(m.group(2)), Math::max);
        }
    }

    private static String siguiente(Map<String, Integer> max, String prefijo) {
        String p = prefijo == null || prefijo.isBlank() ? "OTR" : prefijo.trim().toUpperCase(Locale.ROOT);
        int n = max.getOrDefault(p, 0) + 1;
        max.put(p, n);
        return p + "-" + n;
    }

    private static String prefijoDe(FichaLectura lectura, String porDefecto) {
        return lectura.getPrefijo() != null && !lectura.getPrefijo().isBlank() ? lectura.getPrefijo() : porDefecto;
    }

    // ---------------- Helpers ----------------

    private static void omitir(MigracionStockFichasResultDTO r, String coleccion, String id, String codigo, String motivo) {
        Map<String, String> fila = new TreeMap<>();
        fila.put("coleccion", coleccion);
        fila.put("id", id);
        fila.put("codigo", codigo == null ? "" : codigo);
        fila.put("motivo", motivo);
        r.getOmitidas().add(fila);
    }

    private static void anotar(MigracionStockFichasResultDTO r, String coleccion, String id, String nota) {
        r.getAdvertencias().add(coleccion + "/" + id + ": " + nota);
    }

    private static void sumar(Map<String, Integer> m, String clave) {
        m.merge(clave == null || clave.isBlank() ? "(vacío)" : clave, 1, Integer::sum);
    }

    private static boolean esEstado(String raw, String esperado) {
        return raw != null && NormalizadorValoresStock.clave(raw).equals(esperado);
    }

    private static boolean esDeposito(String ubicacion) {
        return NormalizadorValoresStock.UBICACION_DEPOSITO.equals(NormalizadorValoresStock.ubicacionFicha(ubicacion));
    }

    private static Timestamp parsear(String fecha) {
        if (fecha == null || fecha.isBlank()) return null;
        try {
            String f = fecha.trim();
            return Timestamp.parseTimestamp(f.length() == 10 ? f + "T00:00:00Z" : f);
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean noVacio(String s) {
        return s != null && !s.isBlank();
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static String primero(String a, String b) {
        return noVacio(a) ? a.trim() : (noVacio(b) ? b.trim() : "");
    }

    private static <T> List<T> nn(List<T> l) {
        return l == null ? List.of() : l;
    }

    private String normalizarTipo(String tipoRaw) {
        if (tipoRaw == null || tipoRaw.isBlank()) {
            return "PERIFERICO";
        }
        String t = tipoRaw.trim().toUpperCase(Locale.ROOT);
        return switch (t) {
            case "NOTEBOOK", "LAPTOP" -> "NOTEBOOK";
            case "DESKTOP", "PC", "COMPUTADORA" -> "DESKTOP";
            case "MONITOR" -> "MONITOR";
            case "TECLADO" -> "TECLADO";
            case "MOUSE" -> "MOUSE";
            case "IMPRESORA" -> "IMPRESORA";
            case "WEBCAM" -> "WEBCAM";
            case "PARLANTE" -> "PARLANTE";
            case "MICROFONO", "MICRÓFONO" -> "MICROFONO";
            case "CELULAR" -> "CELULAR";
            case "CAMARA", "CÁMARA", "CAMARA_IP", "CÁMARA_IP" -> "CAMARA";
            case "TELEVISOR", "TV" -> "TV";
            case "ROUTER" -> "ROUTER";
            case "SWITCH" -> "SWITCH";
            case "ACCESS_POINT", "ACCESSPOINT", "AP" -> "AP";
            case "TELEFONO_IP", "TELEFONO" -> "TELEFONO_IP";
            default -> t;
        };
    }
}
