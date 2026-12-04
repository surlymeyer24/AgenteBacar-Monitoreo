package com.bacarsa.inventario.services;

import com.bacarsa.inventario.models.StockFicha;
import com.bacarsa.inventario.repository.ComputadoraRepository;
import com.bacarsa.inventario.repository.StockFichaRepository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Único generador de códigos internos de stock (PREFIJO-N).
 * <p>
 * El siguiente número es max + 1 sobre stock_fichas y las colecciones de origen
 * (periféricos manuales, celulares y computadoras.codigo_interno), saltando los que ya
 * estén ocupados en computadoras o stock_fichas. Antes había dos generadores y el de
 * StockAbmService cortaba en stock_fichas, así que podía repetir un código que solo
 * existía en computadoras (A6).
 */
public final class CodigoStockService {

    private static final Pattern PATRON = Pattern.compile("^([A-Z]{2,4})-(\\d+)$");

    private final StockFichaRepository stockFichaRepository;
    private final StockUnidadesService stockUnidadesService;
    private final ComputadoraRepository computadoraRepository;

    public CodigoStockService(StockFichaRepository stockFichaRepository,
                              StockUnidadesService stockUnidadesService,
                              ComputadoraRepository computadoraRepository) {
        this.stockFichaRepository = stockFichaRepository;
        this.stockUnidadesService = stockUnidadesService;
        this.computadoraRepository = computadoraRepository;
    }

    public String siguiente(String prefijo) {
        List<String> existentes = new ArrayList<>();
        if (stockFichaRepository != null) {
            try {
                for (StockFicha f : stockFichaRepository.findAll()) {
                    if (f != null && f.getCodigoInterno() != null) {
                        existentes.add(f.getCodigoInterno());
                    }
                }
            } catch (Exception ex) {
                if (ex instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                // Sin leer stock_fichas no hay garantía de no repetir: mejor fallar.
                throw new IllegalStateException("No se pudo leer stock_fichas para calcular el código " + prefijo, ex);
            }
        }
        if (stockUnidadesService != null) {
            for (FichaLectura f : stockUnidadesService.leerFichas()) {
                if (f != null && f.getCodigoInterno() != null) {
                    existentes.add(f.getCodigoInterno());
                }
            }
        }
        return siguiente(prefijo, existentes, this::ocupado);
    }

    private boolean ocupado(String candidato) {
        try {
            if (computadoraRepository != null && computadoraRepository.findByCodigoInterno(candidato) != null) {
                return true;
            }
            return stockFichaRepository != null && stockFichaRepository.findById(candidato) != null;
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new IllegalStateException("No se pudo verificar el código " + candidato, ex);
        }
    }

    /** max(existentes del prefijo) + 1, saltando los que {@code ocupado} reporte como usados. */
    static String siguiente(String prefijo, Collection<String> existentes, Predicate<String> ocupado) {
        int max = 0;
        if (existentes != null) {
            for (String cod : existentes) {
                if (cod == null) {
                    continue;
                }
                Matcher m = PATRON.matcher(cod.trim());
                if (m.matches() && m.group(1).equals(prefijo)) {
                    try {
                        max = Math.max(max, Integer.parseInt(m.group(2)));
                    } catch (NumberFormatException ignored) {
                        // número fuera de rango: se ignora
                    }
                }
            }
        }
        int n = max + 1;
        String candidato = prefijo + "-" + n;
        while (ocupado != null && ocupado.test(candidato)) {
            n++;
            candidato = prefijo + "-" + n;
        }
        return candidato;
    }
}
