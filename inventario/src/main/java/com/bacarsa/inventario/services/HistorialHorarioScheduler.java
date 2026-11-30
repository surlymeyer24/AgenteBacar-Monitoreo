package com.bacarsa.inventario.services;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.horario-uso.scheduler.enabled", havingValue = "true", matchIfMissing = true)
public class HistorialHorarioScheduler {

    private static final Logger log = LoggerFactory.getLogger(HistorialHorarioScheduler.class);

    private final HistorialHorarioService historialHorarioService;

    public HistorialHorarioScheduler(HistorialHorarioService historialHorarioService) {
        this.historialHorarioService = historialHorarioService;
    }

    @Scheduled(
            fixedDelayString = "${app.horario-uso.interval-ms:300000}",
            initialDelayString = "${app.horario-uso.initial-delay-ms:90000}")
    public void tick() {
        try {
            int nuevos = historialHorarioService.procesarParque(Instant.now());
            if (nuevos > 0) {
                log.info("Historial horario: {} eventos nuevos fuera de franja", nuevos);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("Scheduler historial horario interrumpido", ex);
        } catch (Exception ex) {
            log.error("Error en scheduler historial horario", ex);
        }
    }
}
