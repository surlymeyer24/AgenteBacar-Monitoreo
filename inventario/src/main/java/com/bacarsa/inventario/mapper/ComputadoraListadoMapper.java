package com.bacarsa.inventario.mapper;

import java.util.Map;

import com.bacarsa.inventario.dto.ComputadoraListadoDTO;
import com.bacarsa.inventario.models.EspecificacionStock;
import com.bacarsa.inventario.models.EstadoOperativo;
import com.bacarsa.inventario.models.EstadoPreparacion;
import com.bacarsa.inventario.models.EstadoReporteAgente;
import com.bacarsa.inventario.models.Ubicacion;
import com.bacarsa.inventario.util.UsuarioSesionHelper;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentSnapshot;

public final class ComputadoraListadoMapper {

    private ComputadoraListadoMapper() {
    }

    @SuppressWarnings("unchecked")
    public static ComputadoraListadoDTO fromSnapshot(DocumentSnapshot doc) {
        if (doc == null || !doc.exists()) {
            return null;
        }

        ComputadoraListadoDTO dto = new ComputadoraListadoDTO();
        dto.setUuid(doc.getId());
        dto.setHostname(doc.getString("hostname"));
        dto.setCodigoInterno(doc.getString("codigo_interno"));

        dto.setTipoEquipo(getStringSafe(doc, "tipo_equipo"));

        String ubicacionRaw = doc.getString("ubicacion");
        dto.setUbicacion(normalizarUbicacion(ubicacionRaw));

        dto.setSistemaOperativo(doc.getString("sistema_operativo"));
        dto.setArquitectura(doc.getString("arquitectura"));

        String estadoConexion = doc.getString("estado_conexion");
        dto.setEstadoConexion(estadoConexion);
        dto.setEstadoAgente(mapearEstadoAgente(estadoConexion));

        Timestamp ts = doc.getTimestamp("ultima_sincronizacion");
        dto.setUltimaSincronizacion(ts != null ? ts.toDate().toInstant().toString() : null);
        dto.setHorarioUso(HorarioUsoMapper.toDTO(HorarioUsoMapper.fromFirestoreMap(doc.get("horario_uso"))));

        Object procesadorObj = doc.get("procesador");
        if (procesadorObj instanceof String s) {
            dto.setProcesadorNombre(s);
        } else if (procesadorObj instanceof Map) {
            Map<String, Object> procMap = (Map<String, Object>) procesadorObj;
            Object nombreRaw = procMap.get("nombreRaw");
            if (nombreRaw == null) nombreRaw = procMap.get("nombre");
            if (nombreRaw instanceof String s) dto.setProcesadorNombre(s);
        }
        dto.setResponsableInventario(doc.getString("responsable_inventario"));
        dto.setUbicacionStock(doc.getString("ubicacion_stock"));

        Object usuariosObj = doc.get("usuarios");
        String usuarioActual = null;
        if (usuariosObj instanceof Map) {
            Map<String, Object> usuarios = (Map<String, Object>) usuariosObj;
            Object ua = usuarios.get("usuario_actual");
            if (ua instanceof String s && !s.isBlank()) {
                usuarioActual = s;
            }
        }
        if (!(usuariosObj instanceof Map)) {
            // Mismo criterio que el detalle: sin mapa "usuarios" se usa usuarioActual de la raíz.
            usuarioActual = doc.getString("usuarioActual");
        }
        usuarioActual = UsuarioSesionHelper.limpiar(usuarioActual);
        dto.setUsuarioActual(usuarioActual);

        Object estadoActualObj = doc.get("estadoActual");
        if (estadoActualObj instanceof Map) {
            Map<String, Object> estadoMap = (Map<String, Object>) estadoActualObj;
            Object nombre = estadoMap.get("nombre");
            if (nombre instanceof String s && !s.isBlank()) {
                dto.setEstadoActual(s);
            }
        }
        if (dto.getEstadoActual() == null) {
            dto.setEstadoActual(
                    EstadoOperativo.inferirAsignacionDesdeTexto(usuarioActual).getNombre());
        }

        String anydeskId = doc.getString("anydesk_id");
        if (anydeskId == null || anydeskId.isBlank()) {
            anydeskId = doc.getString("anydesk");
        }
        dto.setAnydeskId(anydeskId);

        dto.setCondicion(doc.getString("condicion"));
        dto.setOrigenAlta(doc.getString("origen_alta"));
        dto.setEnDeposito(doc.getBoolean("en_deposito"));
        dto.setEstadoConciliacion(doc.getString("estado_conciliacion"));
        dto.setEstadoPreparacion(doc.getString("estado_preparacion"));
        dto.setEstadoReporteAgente(doc.getString("estado_reporte_agente"));
        derivarDesdeEstadoConciliacionSiNulo(dto);
        dto.setComboEsperadoId(doc.getString("combo_esperado_id"));

        EspecificacionStock specEsperada = EspecificacionStockMapper.fromFirestoreMap(doc.get("especificacion_esperada"));
        dto.setEspecificacionEsperada(EspecificacionStockMapper.toDTO(specEsperada));
        dto.setDescripcionStock(doc.getString("descripcion_stock"));
        dto.setLoteOrigenId(doc.getString("lote_origen_id"));
        dto.setTieneAgente(Boolean.TRUE.equals(doc.getBoolean("tiene_agente"))
                || doc.get("primer_reporte_agente_at") != null
                || ts != null);

        String asigTipoDoc = doc.getString("asignacion_tipo");
        if (asigTipoDoc == null || asigTipoDoc.isBlank()) {
            asigTipoDoc = doc.getString("asignacionTipo");
        }
        if (asigTipoDoc != null && !asigTipoDoc.isBlank()) {
            dto.setAsignacionTipo(asigTipoDoc.trim().toUpperCase(java.util.Locale.ROOT));
        } else {
            String respInv = dto.getResponsableInventario();
            String ubi = dto.getUbicacion();
            boolean enDep = Boolean.TRUE.equals(dto.getEnDeposito());
            if (respInv != null && !respInv.isBlank() && !UsuarioSesionHelper.esUsuarioSistema(respInv)) {
                dto.setAsignacionTipo("PERSONA");
            } else if (ubi != null && !ubi.isBlank() && !"DEPOSITO".equalsIgnoreCase(ubi.trim()) && !"STOCK".equalsIgnoreCase(ubi.trim()) && !enDep) {
                dto.setAsignacionTipo("AREA");
            } else {
                dto.setAsignacionTipo("SIN_ASIGNAR");
            }
        }

        if (!esBajaOMantenimiento(dto.getEstadoActual())) {
            if ("PERSONA".equals(dto.getAsignacionTipo()) || "AREA".equals(dto.getAsignacionTipo())) {
                dto.setEstadoActual(EstadoOperativo.ASIGNADA.getNombre());
            } else if ("SIN_ASIGNAR".equals(dto.getAsignacionTipo())) {
                dto.setEstadoActual(EstadoOperativo.SIN_ASIGNAR.getNombre());
            }
        }

        return dto;
    }

    private static boolean esBajaOMantenimiento(String estado) {
        if (estado == null || estado.isBlank()) {
            return false;
        }
        String u = estado.trim().toUpperCase(java.util.Locale.ROOT);
        return u.contains("BAJA") || u.contains("MANTENIMIENTO");
    }

    private static String normalizarUbicacion(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Ubicacion.normalizar(Ubicacion.valueOf(raw.trim())).name();
        } catch (IllegalArgumentException e) {
            return raw.trim();
        }
    }

    private static String getStringSafe(DocumentSnapshot doc, String field) {
        Object val = doc.get(field);
        if (val instanceof String s) return s;
        if (val instanceof Map<?, ?> map) {
            Object tipo = map.get("tipo");
            if (tipo instanceof String s && !s.isBlank()) return s;
            Object nombre = map.get("nombre");
            if (nombre instanceof String s && !s.isBlank()) return s;
        }
        return null;
    }

    private static String mapearEstadoAgente(String estadoConexion) {
        if (estadoConexion == null || estadoConexion.isBlank()) {
            return "Desconectado";
        }
        return "ONLINE".equalsIgnoreCase(estadoConexion.trim()) ? "Activo" : "Desconectado";
    }

    private static void derivarDesdeEstadoConciliacionSiNulo(ComputadoraListadoDTO dto) {
        if (dto.getEstadoPreparacion() != null && dto.getEstadoReporteAgente() != null) return;
        String ec = dto.getEstadoConciliacion();
        if (ec == null) return;
        if (dto.getEstadoPreparacion() == null) {
            dto.setEstadoPreparacion(switch (ec) {
                case "SIN_BASELINE" -> EstadoPreparacion.SIN_ARMAR.name();
                case "NO_APLICA" -> EstadoPreparacion.NO_APLICA.name();
                default -> EstadoPreparacion.ARMADO.name();
            });
        }
        if (dto.getEstadoReporteAgente() == null) {
            dto.setEstadoReporteAgente(switch (ec) {
                case "SIN_BASELINE", "BASELINE_LISTO" -> EstadoReporteAgente.SIN_REPORTE.name();
                case "PENDIENTE" -> EstadoReporteAgente.MATCH_SUGERIDO.name();
                case "COINCIDE" -> EstadoReporteAgente.CONFIRMADA.name();
                case "DISCREPANCIA" -> EstadoReporteAgente.DISCREPANCIA.name();
                default -> EstadoReporteAgente.NO_APLICA.name();
            });
        }
    }
}
