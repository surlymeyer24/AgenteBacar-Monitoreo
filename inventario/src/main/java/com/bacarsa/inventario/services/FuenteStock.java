package com.bacarsa.inventario.services;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Fuente de verdad del stock: "legacy" (proyección desde perifericos_manuales/computadoras/celulares)
 * o "fichas" (solo stock_fichas). Property {@code app.stock.fuente}. Default legacy.
 * Reemplaza el criterio frágil "stock_fichas tiene al menos un documento".
 */
@Component
public class FuenteStock {

    public static final String LEGACY = "legacy";
    public static final String FICHAS = "fichas";

    private final String valor;

    public FuenteStock(@Value("${app.stock.fuente:legacy}") String valor) {
        this.valor = valor == null ? LEGACY : valor.trim().toLowerCase(java.util.Locale.ROOT);
    }

    public static FuenteStock legacy() {
        return new FuenteStock(LEGACY);
    }

    public static FuenteStock fichas() {
        return new FuenteStock(FICHAS);
    }

    public boolean usaFichas() {
        return FICHAS.equals(valor);
    }

    public String valor() {
        return valor;
    }
}
