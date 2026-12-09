package com.bacarsa.inventario.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Conteos del re-cifrado de credenciales. Nunca incluye valores, solo ids y conteos. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MigracionRecifradoCredencialesResultDTO {
    private boolean dryRun;
    /** Por colección ({@code nvrs}, {@code camaras}): revisados, sinPassword, yaOk, recifrados, textoPlanoCifrado, fallidos. */
    @Builder.Default
    private Map<String, Map<String, Integer>> porColeccion = new TreeMap<>();
    /** {coleccion, id} de los documentos que ninguna clave pudo descifrar. */
    @Builder.Default
    private List<Map<String, String>> fallidos = new ArrayList<>();
}
