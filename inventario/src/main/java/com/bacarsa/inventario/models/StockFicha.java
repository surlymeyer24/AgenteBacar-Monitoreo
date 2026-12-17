package com.bacarsa.inventario.models;

import com.google.cloud.Timestamp;
import com.google.cloud.firestore.annotation.DocumentId;
import com.google.cloud.firestore.annotation.PropertyName;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Entidad central y única fuente de verdad para el stock (colección 'stock_fichas').
 * Cada unidad física tiene un único documento identificado por su código interno.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StockFicha {

    @DocumentId
    @Getter(onMethod_ = @PropertyName("codigo_interno"))
    @Setter(onMethod_ = @PropertyName("codigo_interno"))
    private String codigoInterno;

    private String tipo;

    /** Subtipo de PC tal como viene del catálogo tipos_equipo (ej. mini_pc). Null fuera de PCs. */
    @Getter(onMethod_ = @PropertyName("tipo_equipo"))
    @Setter(onMethod_ = @PropertyName("tipo_equipo"))
    private String tipoEquipo;

    private String descripcion;

    private String marca;

    private String modelo;

    @Getter(onMethod_ = @PropertyName("serie_o_imei"))
    @Setter(onMethod_ = @PropertyName("serie_o_imei"))
    private String serieOImei;

    private String estado; // EN_DEPOSITO, ASIGNADA, EN_MANTENIMIENTO, BAJA, REEMPLAZADA

    /** Código de la ficha que reemplaza a esta (fichas viejas de PC identificadas por hostname). */
    @Getter(onMethod_ = @PropertyName("reemplazada_por"))
    @Setter(onMethod_ = @PropertyName("reemplazada_por"))
    private String reemplazadaPor;

    @Getter(onMethod_ = @PropertyName("responsable_id"))
    @Setter(onMethod_ = @PropertyName("responsable_id"))
    private String responsableId;

    @Getter(onMethod_ = @PropertyName("responsable_nombre"))
    @Setter(onMethod_ = @PropertyName("responsable_nombre"))
    private String responsableNombre;

    private String area;

    private String ubicacion;

    private String condicion; // NUEVA, USADA, REPARADA

    @Getter(onMethod_ = @PropertyName("ref_origen"))
    @Setter(onMethod_ = @PropertyName("ref_origen"))
    private String refOrigen; // ej: "perifericos_manuales/xxx", "computadoras/uuid"

    /** uuid del documento en 'computadoras' (solo PC/notebook). Vínculo explícito ficha ↔ PC. */
    @Getter(onMethod_ = @PropertyName("computadora_ref"))
    @Setter(onMethod_ = @PropertyName("computadora_ref"))
    private String computadoraRef;

    /** PERSONA | AREA cuando estado = ASIGNADA; null en depósito. */
    @Getter(onMethod_ = @PropertyName("asignacion_tipo"))
    @Setter(onMethod_ = @PropertyName("asignacion_tipo"))
    private String asignacionTipo;

    /** Unidades que representa la ficha. 1 = unidad individual, > 1 = lote. */
    private Integer cantidad;

    /** Código del lote del que se descontó esta ficha (solo fichas hijas de una asignación parcial). */
    @Getter(onMethod_ = @PropertyName("lote_origen"))
    @Setter(onMethod_ = @PropertyName("lote_origen"))
    private String loteOrigen;

    @Getter(onMethod_ = @PropertyName("created_at"))
    @Setter(onMethod_ = @PropertyName("created_at"))
    private Timestamp createdAt;

    @Getter(onMethod_ = @PropertyName("updated_at"))
    @Setter(onMethod_ = @PropertyName("updated_at"))
    private Timestamp updatedAt;

    private String comentarios;
}
