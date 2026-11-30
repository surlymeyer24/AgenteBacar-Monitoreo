package com.bacarsa.inventario.controller;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.bacarsa.inventario.dto.CambiarEstadoDTO;
import com.bacarsa.inventario.dto.ComandoDTO;
import com.bacarsa.inventario.dto.ComandoMasivoDTO;
import com.bacarsa.inventario.dto.ArmarComboDTO;
import com.bacarsa.inventario.dto.ComputadoraCreateDTO;
import com.bacarsa.inventario.dto.ComputadoraDTO;
import com.bacarsa.inventario.dto.ComputadoraListadoDTO;
import com.bacarsa.inventario.dto.ComputadoraStockUpdateDTO;
import com.bacarsa.inventario.dto.ComputadoraTimelineItemDTO;
import com.bacarsa.inventario.dto.HistorialHorarioEventoDTO;
import com.bacarsa.inventario.dto.HorarioUsoDTO;
import com.bacarsa.inventario.dto.HorarioUsoMasivoDTO;
import com.bacarsa.inventario.dto.IngresarStockDTO;
import com.bacarsa.inventario.dto.MigracionHistorialResultDTO;
import com.bacarsa.inventario.dto.PerifericoManualDTO;
import com.bacarsa.inventario.dto.ResponsableInventarioDTO;
import com.bacarsa.inventario.dto.UbicacionUpdateDTO;
import com.bacarsa.inventario.models.DispositivoAudioFirestore;
import com.bacarsa.inventario.models.DispositivoUsbFirestore;
import com.bacarsa.inventario.models.ImpresoraFirestore;
import com.bacarsa.inventario.models.MonitorFirestore;
import com.bacarsa.inventario.services.ArmadoComboService;
import com.bacarsa.inventario.services.ComputadoraHistorialService;
import com.bacarsa.inventario.services.ComputadoraService;
import com.bacarsa.inventario.services.ComputadoraTimelineService;
import com.bacarsa.inventario.services.HistorialHorarioService;
import com.bacarsa.inventario.services.PerifericoManualService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/computadoras")
public class ComputadoraController {

    private final ComputadoraService computadoraService;
    private final ArmadoComboService armadoComboService;
    private final PerifericoManualService perifericoManualService;
    private final ComputadoraHistorialService historialService;
    private final ComputadoraTimelineService computadoraTimelineService;
    private final HistorialHorarioService historialHorarioService;

    public ComputadoraController(ComputadoraService computadoraService,
                                 ArmadoComboService armadoComboService,
                                 PerifericoManualService perifericoManualService,
                                 ComputadoraHistorialService historialService,
                                 ComputadoraTimelineService computadoraTimelineService,
                                 HistorialHorarioService historialHorarioService) {
        this.computadoraService = computadoraService;
        this.armadoComboService = armadoComboService;
        this.perifericoManualService = perifericoManualService;
        this.historialService = historialService;
        this.computadoraTimelineService = computadoraTimelineService;
        this.historialHorarioService = historialHorarioService;
    }

    @GetMapping("/recientes")
    public ResponseEntity<List<ComputadoraListadoDTO>> listarRecientes(
            @RequestParam(name = "limit", defaultValue = "8") int limit)
            throws ExecutionException, InterruptedException {
        return ResponseEntity.ok(computadoraService.getRecientes(Math.min(limit, 50)));
    }

    @GetMapping
    public ResponseEntity<List<ComputadoraListadoDTO>> listarTodas(
            @RequestParam(name = "ubicacion", required = false) String ubicacion)
            throws ExecutionException, InterruptedException {
        return ResponseEntity.ok(computadoraService.listarComputadoras(ubicacion));
    }

    @PostMapping
    public ResponseEntity<ComputadoraDTO> crear(@Valid @RequestBody ComputadoraCreateDTO body,
            HttpServletRequest request)
            throws ExecutionException, InterruptedException {
        ComputadoraDTO creada = computadoraService.crear(body, uid(request));
        return ResponseEntity.status(org.springframework.http.HttpStatus.CREATED).body(creada);
    }

    @PostMapping("/reporte-agente")
    public ResponseEntity<?> reporteAgente(@RequestBody Map<String, Object> body)
            throws ExecutionException, InterruptedException {
        boolean sinUuid = body == null || body.get("uuid") == null
                || String.valueOf(body.get("uuid")).isBlank();
        boolean sinIdentidad = body == null
                || (blank(body.get("bios_uuid")) && blank(body.get("biosUuid"))
                && blank(body.get("motherboard_serial")) && blank(body.get("motherboardSerial"))
                && blank(body.get("machine_guid")) && blank(body.get("machineGuid"))
                && blank(body.get("agente_local_id")) && blank(body.get("agenteLocalId"))
                && blank(body.get("disco_sistema_serial")) && blank(body.get("discoSistemaSerial")));
        if (sinUuid && sinIdentidad) {
            return ResponseEntity.badRequest().body(Map.of("error", "uuid o identidad fuerte requerida"));
        }
        com.bacarsa.inventario.dto.ReporteAgenteResultadoDTO resultado = historialService.registrarReporteAgente(body);
        ComputadoraDTO dto = computadoraService.getByUuid(resultado.getUuid());
        resultado.setComputadora(dto);
        if ("CONFLICTO".equals(resultado.getDecision())) {
            return ResponseEntity.status(org.springframework.http.HttpStatus.CONFLICT).body(resultado);
        }
        return dto == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(resultado);
    }

    private static boolean blank(Object v) {
        return v == null || String.valueOf(v).trim().isEmpty();
    }

    @PostMapping("/migracion-historial")
    public ResponseEntity<?> migrarHistorial(
            @RequestParam(name = "limite", defaultValue = "5") int limite,
            HttpServletRequest request) throws ExecutionException, InterruptedException {
        if (!"ADMINISTRADOR".equals(request.getAttribute("rol"))) {
            return ResponseEntity.status(org.springframework.http.HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Requiere rol de administrador"));
        }
        MigracionHistorialResultDTO result = historialService.migrarLote(limite);
        return ResponseEntity.ok(result);
    }

    @GetMapping("/{uuid}")
    public ResponseEntity<ComputadoraDTO> obtenerPorUuid(@PathVariable String uuid) throws ExecutionException, InterruptedException {
        ComputadoraDTO dto = computadoraService.getByUuid(uuid);
        if (dto == null) {
            
            return ResponseEntity.notFound().build();
            
        }
        return ResponseEntity.ok(dto);
    }

    @GetMapping("/{uuid}/timeline")
    public ResponseEntity<List<ComputadoraTimelineItemDTO>> timeline(
            @PathVariable String uuid,
            @RequestParam(name = "limit", required = false) Integer limit)
            throws ExecutionException, InterruptedException {
        List<ComputadoraTimelineItemDTO> items = computadoraTimelineService.timeline(uuid, limit);
        if (items == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(items);
    }

    @PostMapping("/{uuid}/perifericos/impresoras")
    public ResponseEntity<ComputadoraDTO> agregarImpresora(
            @PathVariable String uuid,
            @RequestBody ImpresoraFirestore body) throws ExecutionException, InterruptedException {
        ComputadoraDTO dto = computadoraService.agregarImpresora(uuid, body);
        return dto == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(dto);
    }

    @PostMapping("/{uuid}/perifericos/monitores")
    public ResponseEntity<ComputadoraDTO> agregarMonitor(
            @PathVariable String uuid,
            @RequestBody MonitorFirestore body) throws ExecutionException, InterruptedException {
        ComputadoraDTO dto = computadoraService.agregarMonitor(uuid, body);
        return dto == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(dto);
    }

    @PostMapping("/{uuid}/perifericos/usb")
    public ResponseEntity<ComputadoraDTO> agregarDispositivoUsb(
            @PathVariable String uuid,
            @RequestBody DispositivoUsbFirestore body) throws ExecutionException, InterruptedException {
        ComputadoraDTO dto = computadoraService.agregarDispositivoUsb(uuid, body);
        return dto == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(dto);
    }

    @PostMapping("/{uuid}/perifericos/audio/entrada")
    public ResponseEntity<ComputadoraDTO> agregarAudioEntrada(
            @PathVariable String uuid,
            @RequestBody DispositivoAudioFirestore body) throws ExecutionException, InterruptedException {
        ComputadoraDTO dto = computadoraService.agregarAudioEntrada(uuid, body);
        return dto == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(dto);
    }

    @PostMapping("/{uuid}/perifericos/audio/salida")
    public ResponseEntity<ComputadoraDTO> agregarAudioSalida(
            @PathVariable String uuid,
            @RequestBody DispositivoAudioFirestore body) throws ExecutionException, InterruptedException {
        ComputadoraDTO dto = computadoraService.agregarAudioSalida(uuid, body);
        return dto == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(dto);
    }

    @PostMapping("/{uuid}/datos-stock")
    public ResponseEntity<ComputadoraDTO> actualizarDatosStock(
            @PathVariable String uuid,
            @RequestBody ComputadoraStockUpdateDTO body,
            HttpServletRequest request) throws ExecutionException, InterruptedException {
        ComputadoraDTO dto = computadoraService.actualizarDatosStock(uuid, body, uid(request));
        if (dto == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(dto);
    }

    @PostMapping("/{uuid}/sacar-de-pipeline")
    public ResponseEntity<Map<String, Object>> sacarDePipeline(@PathVariable String uuid)
            throws ExecutionException, InterruptedException {
        PerifericoManualDTO lote = perifericoManualService.devolverUnidadALote(uuid);
        if (lote == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(Map.of("ok", true, "loteId", lote.getId() != null ? lote.getId() : ""));
    }

    @PostMapping("/{uuid}/ingresar-stock")
    public ResponseEntity<ComputadoraDTO> ingresarStock(
            @PathVariable String uuid,
            @Valid @RequestBody IngresarStockDTO body,
            HttpServletRequest request) throws ExecutionException, InterruptedException {
        ComputadoraDTO dto = computadoraService.ingresarStock(uuid, body, uid(request));
        if (dto == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(dto);
    }

    @PostMapping("/{uuid}/ficha")
    public ResponseEntity<ComputadoraDTO> editarFicha(
            @PathVariable String uuid,
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) throws ExecutionException, InterruptedException {
        ComputadoraDTO dto = computadoraService.editarFicha(uuid, body, uid(request));
        if (dto == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(dto);
    }

    @PostMapping("/{uuid}/ubicacion")
    public ResponseEntity<ComputadoraDTO> actualizarUbicacion(
            @PathVariable String uuid,
            @Valid @RequestBody UbicacionUpdateDTO body,
            HttpServletRequest request) throws ExecutionException, InterruptedException {
        ComputadoraDTO dto = computadoraService.actualizarUbicacion(uuid, body.getUbicacion(), uid(request));
        if (dto == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(dto);
    }

    @PostMapping("/{uuid}/estado")
    public ResponseEntity<ComputadoraDTO> actualizarEstado(
            @PathVariable String uuid,
            @Valid @RequestBody CambiarEstadoDTO body,
            HttpServletRequest request) throws ExecutionException, InterruptedException {
        ComputadoraDTO dto = computadoraService.cambiarEstado(uuid, body, uid(request));
        if (dto == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(dto);
    }

    @DeleteMapping("/{uuid}")
    public ResponseEntity<Void> eliminar(@PathVariable String uuid) throws ExecutionException, InterruptedException {
        boolean ok = computadoraService.eliminar(uuid);
        return ok ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    @PostMapping("/{uuid}/responsable-inventario")
    public ResponseEntity<ComputadoraDTO> actualizarResponsableInventario(
        @PathVariable String uuid,
        @Valid @RequestBody ResponsableInventarioDTO body,
        HttpServletRequest request)
        throws ExecutionException, InterruptedException {
        ComputadoraDTO dto = computadoraService.actualizarResponsableInventario(
                uuid,
                body != null ? body.getResponsableInventario() : null,
                uid(request)
        );
        if (dto == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(dto);
    }

    /** POST /api/computadoras/horario-uso-masivo — mismo horario a varias PCs (selección del listado). */
    @PostMapping("/horario-uso-masivo")
    public ResponseEntity<Map<String, Integer>> actualizarHorarioUsoMasivo(
            @Valid @RequestBody HorarioUsoMasivoDTO body)
            throws ExecutionException, InterruptedException {
        Map<String, Integer> result = computadoraService.actualizarHorarioUsoMasivo(
                body.getUuids(), body.getHorario());
        return ResponseEntity.ok(result);
    }

    /** POST /api/computadoras/{uuid}/horario-uso — configura franja o 24h (sin renglón FICHA). */
    @PostMapping("/{uuid}/horario-uso")
    public ResponseEntity<ComputadoraDTO> actualizarHorarioUso(
            @PathVariable String uuid,
            @RequestBody HorarioUsoDTO body)
            throws ExecutionException, InterruptedException {
        ComputadoraDTO dto = computadoraService.actualizarHorarioUso(uuid, body);
        if (dto == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(dto);
    }

    /** GET /api/computadoras/{uuid}/historial-horario — tramos fuera de franja (append-only). */
    @GetMapping("/{uuid}/historial-horario")
    public ResponseEntity<List<HistorialHorarioEventoDTO>> historialHorario(
            @PathVariable String uuid,
            @RequestParam(name = "limit", defaultValue = "50") int limit)
            throws ExecutionException, InterruptedException {
        List<HistorialHorarioEventoDTO> items = historialHorarioService.listar(uuid, Math.min(limit, 200));
        if (items == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(items);
    }

    @PostMapping("/{uuid}/comando")
    public ResponseEntity<Void> enviarComando(
            @PathVariable String uuid,
            @Valid @RequestBody ComandoDTO body)
            throws ExecutionException, InterruptedException {
        boolean existe = computadoraService.enviarComando(uuid, body.getComando());
        return existe ? ResponseEntity.ok().build() : ResponseEntity.notFound().build();
    }

    @PostMapping("/comando-masivo")
    public ResponseEntity<java.util.Map<String, Integer>> enviarComandoMasivo(
            @Valid @RequestBody ComandoMasivoDTO body)
            throws ExecutionException, InterruptedException {
        int enviados = computadoraService.enviarComandoMasivo(body.getUuids(), body.getComando());
        return ResponseEntity.ok(java.util.Map.of("enviados", enviados));
    }

    @PostMapping("/{uuid}/armar-combo")
    public ResponseEntity<ComputadoraDTO> armarCombo(
            @PathVariable String uuid,
            @Valid @RequestBody ArmarComboDTO body)
            throws ExecutionException, InterruptedException {
        ComputadoraDTO dto = armadoComboService.armarCombo(uuid, body);
        if (dto == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(dto);
    }

    @GetMapping("/{uuid}/perifericos-stock-disponibles")
    public ResponseEntity<List<PerifericoManualDTO>> perifericosStockDisponibles(
            @PathVariable String uuid,
            @RequestParam(name = "tipos", required = false) List<String> tipos)
            throws ExecutionException, InterruptedException {
        if (computadoraService.getByUuid(uuid) == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(armadoComboService.listarPerifericosStockDisponibles(tipos));
    }

    @GetMapping("/{uuid}/perifericos-manuales")
    public ResponseEntity<List<PerifericoManualDTO>> perifericosManuales(@PathVariable String uuid)
            throws ExecutionException, InterruptedException {
        if (computadoraService.getByUuid(uuid) == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(perifericoManualService.listarPorComputadoraUuid(uuid));
    }

    private static String uid(HttpServletRequest request) {
        Object uid = request.getAttribute("uid");
        return uid == null ? null : String.valueOf(uid);
    }

}
