package com.bacarsa.inventario.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MigracionStockFichasResultDTO {
    private boolean dryRun;
    private int fichasCreadas;
    private int fichasOmitidas;
    private int movimientosVinculados;
    @Builder.Default
    private Map<String, Integer> totalesPorColeccion = new TreeMap<>();
    @Builder.Default
    private Map<String, Integer> totalesPorEstado = new TreeMap<>();
    @Builder.Default
    private Map<String, Integer> totalesPorUbicacion = new TreeMap<>();
    /** {coleccion, id, codigo, motivo}: fantasma_backfill, absorbido, detectada_sin_ingresar, colision, ya_existe. */
    @Builder.Default
    private List<Map<String, String>> omitidas = new ArrayList<>();
    /** "PC-5 → computadoras/uuid, perifericos_manuales/id": ninguna de las dos se escribe. */
    @Builder.Default
    private List<String> colisiones = new ArrayList<>();
    /** Unidades sin código que reciben uno nuevo en la ficha. */
    @Builder.Default
    private List<String> codigosGenerados = new ArrayList<>();
    /** Ej: asignada_sin_responsable. */
    @Builder.Default
    private List<String> advertencias = new ArrayList<>();
    @Builder.Default
    private List<String> errores = new ArrayList<>();
    private String mensaje;
}
