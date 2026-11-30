package com.bacarsa.inventario.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ComputadoraListadoDTO {

    private String uuid;
    private String hostname;
    private String codigoInterno;
    private String tipoEquipo;
    private String usuarioActual;
    private String ubicacion;
    private String sistemaOperativo;
    private String arquitectura;
    private String estadoActual;
    private String estadoConexion;
    private String estadoAgente;
    private String ultimaSincronizacion;
    /** Horario de uso esperado (días + franja personalizada o 24h). */
    private HorarioUsoDTO horarioUso;
    private String procesadorNombre;
    private String responsableInventario;
    private String asignacionTipo;
    private String anydeskId;
    private String ubicacionStock;
    private String condicion;
    private String origenAlta;
    private Boolean enDeposito;
    private String estadoConciliacion;
    private String estadoPreparacion;
    private String estadoReporteAgente;
    private String comboEsperadoId;
    private EspecificacionStockDTO especificacionEsperada;
    private String descripcionStock;
    private String loteOrigenId;
    private Boolean tieneAgente;
}
