package com.bacarsa.inventario.controller;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.bacarsa.inventario.dto.UnidadStockDTO;
import com.bacarsa.inventario.models.Computadora;
import com.bacarsa.inventario.services.VinculacionStockService;

import jakarta.servlet.http.HttpServletRequest;

/** Bandejas "Sin vincular" y "Detectadas sin ingresar" (stock_fichas ↔ PCs del agente). */
@RestController
public class VinculacionStockController {

    private final VinculacionStockService vinculacionStockService;

    public VinculacionStockController(VinculacionStockService vinculacionStockService) {
        this.vinculacionStockService = vinculacionStockService;
    }

    @GetMapping("/api/stock/fichas-pc-sin-agente")
    public List<UnidadStockDTO> fichasPcSinAgente() throws ExecutionException, InterruptedException {
        return vinculacionStockService.fichasPcSinAgente();
    }

    @PostMapping("/api/conciliaciones/{id}/vincular")
    public ResponseEntity<?> vincular(@PathVariable String id,
            @RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request) throws ExecutionException, InterruptedException {
        if (!esAdmin(request)) {
            return prohibido();
        }
        Object codigo = body != null ? body.get("codigo") : null;
        return ResponseEntity.ok(vinculacionStockService.vincular(id,
                codigo != null ? String.valueOf(codigo) : null, usuario(request)));
    }

    @GetMapping("/api/stock/pcs-sin-ficha")
    public List<Map<String, Object>> pcsSinFicha() throws ExecutionException, InterruptedException {
        List<Map<String, Object>> res = new ArrayList<>();
        for (Computadora pc : vinculacionStockService.pcsSinFicha()) {
            Map<String, Object> m = new HashMap<>();
            m.put("uuid", pc.getUuid());
            m.put("hostname", pc.getHostname());
            m.put("codigoInterno", pc.getCodigoInterno());
            m.put("tipoEquipo", pc.getTipoEquipo() != null ? pc.getTipoEquipo().getTipo() : null);
            m.put("usuarioActual", pc.getUsuarioActual());
            m.put("responsableInventario", pc.getResponsableInventario());
            m.put("ubicacion", pc.getUbicacion() != null ? pc.getUbicacion().name() : null);
            m.put("serialEquipo", pc.getSerialEquipo());
            m.put("enDeposito", pc.getEnDeposito());
            res.add(m);
        }
        return res;
    }

    @PostMapping("/api/stock/pcs/{uuid}/registrar")
    public ResponseEntity<?> registrarPc(@PathVariable String uuid,
            @RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request) throws ExecutionException, InterruptedException {
        if (!esAdmin(request)) {
            return prohibido();
        }
        Object estado = body != null ? body.get("estado") : null;
        return ResponseEntity.ok(vinculacionStockService.registrarPc(uuid,
                estado != null ? String.valueOf(estado) : null, usuario(request)));
    }

    /** La PC detectada es un registro viejo de la máquina de la ficha {@code codigo}. */
    @PostMapping("/api/stock/pcs/{uuid}/registro-viejo")
    public ResponseEntity<?> marcarRegistroViejo(@PathVariable String uuid,
            @RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request) throws ExecutionException, InterruptedException {
        if (!esAdmin(request)) {
            return prohibido();
        }
        Object codigo = body != null ? body.get("codigo") : null;
        return ResponseEntity.ok(vinculacionStockService.marcarRegistroViejo(uuid,
                codigo != null ? String.valueOf(codigo) : null, usuario(request)));
    }

    private static boolean esAdmin(HttpServletRequest request) {
        return "ADMINISTRADOR".equals(request.getAttribute("rol"));
    }

    private static ResponseEntity<Map<String, String>> prohibido() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Requiere rol de administrador"));
    }

    private static String usuario(HttpServletRequest request) {
        Object uid = request.getAttribute("uid");
        if (uid != null) {
            return String.valueOf(uid);
        }
        Object email = request.getAttribute("email");
        return email != null ? String.valueOf(email) : "it";
    }
}
