package com.bacarsa.inventario.services;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.bacarsa.inventario.dto.HistorialHorarioEventoDTO;
import com.bacarsa.inventario.models.Computadora;
import com.bacarsa.inventario.models.HorarioUso;
import com.bacarsa.inventario.repository.ComputadoraRepository;
import com.bacarsa.inventario.util.HorarioUsoEvaluator;
import com.google.cloud.Timestamp;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.QueryDocumentSnapshot;

@Service
public class HistorialHorarioService {

    private static final Logger log = LoggerFactory.getLogger(HistorialHorarioService.class);

    private final ComputadoraRepository computadoraRepository;

    public HistorialHorarioService(ComputadoraRepository computadoraRepository) {
        this.computadoraRepository = computadoraRepository;
    }

    /**
     * Recorre PCs con horario personalizado: abre/cierra eventos de «fuera de horario».
     * @return cantidad de altas de eventos nuevos
     */
    public int procesarParque(Instant ahora) throws ExecutionException, InterruptedException {
        Instant ref = ahora == null ? Instant.now() : ahora;
        List<Computadora> pcs = computadoraRepository.findConHorarioPersonalizado();
        int abiertos = 0;
        for (Computadora pc : pcs) {
            try {
                if (procesarPc(pc, ref)) {
                    abiertos++;
                }
            } catch (Exception ex) {
                log.warn("Historial horario uuid={}: {}", pc.getUuid(), ex.getMessage());
            }
        }
        return abiertos;
    }

    /**
     * @return true si se creó un evento nuevo
     */
    public boolean procesarPc(Computadora pc, Instant ahora) throws ExecutionException, InterruptedException {
        if (pc == null || pc.getUuid() == null || pc.getUuid().isBlank()) {
            return false;
        }
        Instant ref = ahora == null ? Instant.now() : ahora;
        HorarioUso horario = pc.getHorarioUso();
        boolean fuera = HorarioUsoEvaluator.estaFueraDeHorarioPrendida(
                horario, pc.getUltimaSincronizacion(), ref);
        DocumentSnapshot abierto = computadoraRepository.findHistorialHorarioAbierto(pc.getUuid());
        Timestamp nowTs = Timestamp.ofTimeSecondsAndNanos(ref.getEpochSecond(), ref.getNano());

        if (fuera) {
            if (abierto == null) {
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("inicio", nowTs);
                data.put("fin", null);
                data.put("ultima_visto", nowTs);
                data.put("hostname", pc.getHostname());
                data.put("resumen_horario", HorarioUsoEvaluator.resumen(horario));
                data.put("estado", "abierto");
                data.put("motivo_cierre", null);
                computadoraRepository.createHistorialHorarioEvento(pc.getUuid(), data);
                return true;
            }
            Map<String, Object> touch = new LinkedHashMap<>();
            touch.put("ultima_visto", nowTs);
            if (pc.getHostname() != null && !pc.getHostname().isBlank()) {
                touch.put("hostname", pc.getHostname());
            }
            computadoraRepository.updateHistorialHorarioEvento(pc.getUuid(), abierto.getId(), touch);
            return false;
        }

        if (abierto != null) {
            boolean sync = HorarioUsoEvaluator.esSyncActivo(pc.getUltimaSincronizacion(), ref);
            Map<String, Object> cierre = new LinkedHashMap<>();
            cierre.put("fin", nowTs);
            cierre.put("ultima_visto", nowTs);
            cierre.put("estado", "cerrado");
            cierre.put("motivo_cierre", sync ? "volvio_horario" : "sin_sync");
            computadoraRepository.updateHistorialHorarioEvento(pc.getUuid(), abierto.getId(), cierre);
        }
        return false;
    }

    /** Cierra evento abierto al pasar a 24h / borrar franja. */
    public void cerrarSiAbierto(String uuid, String motivo) throws ExecutionException, InterruptedException {
        DocumentSnapshot abierto = computadoraRepository.findHistorialHorarioAbierto(uuid);
        if (abierto == null) {
            return;
        }
        Instant ref = Instant.now();
        Timestamp nowTs = Timestamp.ofTimeSecondsAndNanos(ref.getEpochSecond(), ref.getNano());
        Map<String, Object> cierre = new LinkedHashMap<>();
        cierre.put("fin", nowTs);
        cierre.put("ultima_visto", nowTs);
        cierre.put("estado", "cerrado");
        cierre.put("motivo_cierre", motivo == null || motivo.isBlank() ? "config_cambiada" : motivo);
        computadoraRepository.updateHistorialHorarioEvento(uuid, abierto.getId(), cierre);
    }

    public List<HistorialHorarioEventoDTO> listar(String uuid, int limit)
            throws ExecutionException, InterruptedException {
        if (computadoraRepository.findByUuid(uuid) == null) {
            return null;
        }
        List<QueryDocumentSnapshot> docs = computadoraRepository.listHistorialHorario(uuid, limit);
        List<HistorialHorarioEventoDTO> out = new ArrayList<>(docs.size());
        for (QueryDocumentSnapshot doc : docs) {
            out.add(toDto(doc));
        }
        return out;
    }

    private static HistorialHorarioEventoDTO toDto(DocumentSnapshot doc) {
        HistorialHorarioEventoDTO dto = new HistorialHorarioEventoDTO();
        dto.setId(doc.getId());
        dto.setInicio(tsToIso(doc.getTimestamp("inicio")));
        dto.setFin(tsToIso(doc.getTimestamp("fin")));
        dto.setUltimaVisto(tsToIso(doc.getTimestamp("ultima_visto")));
        dto.setHostname(doc.getString("hostname"));
        dto.setResumenHorario(doc.getString("resumen_horario"));
        dto.setEstado(doc.getString("estado"));
        dto.setMotivoCierre(doc.getString("motivo_cierre"));
        return dto;
    }

    private static String tsToIso(Timestamp ts) {
        if (ts == null) {
            return null;
        }
        return ts.toDate().toInstant().toString();
    }
}
