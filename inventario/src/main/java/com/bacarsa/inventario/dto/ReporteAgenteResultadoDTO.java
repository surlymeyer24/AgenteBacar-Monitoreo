package com.bacarsa.inventario.dto;

import java.util.ArrayList;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReporteAgenteResultadoDTO {

    /** ACTUALIZADA | ALTA_NUEVA | ABSORBIDA_MANUAL | CONFLICTO */
    private String decision;
    private String uuid;
    private String codigoInterno;
    private String identidadFuente;
    private boolean identidadFuerte;
    private String conciliacionId;
    @Builder.Default
    private List<CandidatoUnirDTO> candidatosUnir = new ArrayList<>();
    private ComputadoraDTO computadora;
    private String mensaje;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class CandidatoUnirDTO {
        private String uuid;
        private String codigoInterno;
        private String hostname;
        private String motivo;
    }
}
