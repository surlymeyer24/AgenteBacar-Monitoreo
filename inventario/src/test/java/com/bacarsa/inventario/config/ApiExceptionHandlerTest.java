package com.bacarsa.inventario.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.bacarsa.inventario.dto.EquipoAsignadoDTO;
import com.bacarsa.inventario.exception.ResponsableConEquipoException;

class ApiExceptionHandlerTest {

    @Test
    void responsableConEquipo_devuelve409ConLista() {
        EquipoAsignadoDTO previo = EquipoAsignadoDTO.builder()
                .codigo("NB-9").tipo("Notebook").descripcion("ThinkPad").origen("STOCK").build();
        ResponsableConEquipoException ex = new ResponsableConEquipoException("Juan ya tiene asignado: NB-9", List.of(previo));

        ResponseEntity<Map<String, Object>> resp = new ApiExceptionHandler().onResponsableConEquipo(ex);

        assertEquals(HttpStatus.CONFLICT, resp.getStatusCode());
        assertEquals("Juan ya tiene asignado: NB-9", resp.getBody().get("error"));
        assertEquals("RESPONSABLE_CON_EQUIPO", resp.getBody().get("motivo"));
        assertEquals(List.of(previo), resp.getBody().get("equiposActuales"));
    }
}
