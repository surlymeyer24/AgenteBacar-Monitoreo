package com.bacarsa.inventario.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.google.api.core.ApiFuture;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.FieldValue;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.SetOptions;
import com.google.cloud.firestore.WriteBatch;
import com.google.cloud.firestore.WriteResult;

/**
 * Los comandos a agentes (colección {@code tareas}) deben llevar {@code fecha_comando} con el
 * timestamp del servidor; sin él el agente descarta el comando como replay.
 */
@ExtendWith(MockitoExtension.class)
class ComputadoraRepositoryComandoTest {

    @Mock
    private Firestore firestore;

    @Mock
    private CollectionReference tareas;

    @Mock
    private DocumentReference docA;

    @Mock
    private DocumentReference docB;

    @Mock
    private ApiFuture<WriteResult> futuroEscritura;

    @Mock
    private WriteBatch batch;

    @Mock
    private ApiFuture<List<WriteResult>> futuroLote;

    private ComputadoraRepository repository;

    @BeforeEach
    void setUp() {
        repository = new ComputadoraRepository(firestore, "computadoras", "programas", "historial_horario", "tareas");
        when(firestore.collection("tareas")).thenReturn(tareas);
        when(tareas.document("pc-a")).thenReturn(docA);
    }

    @Test
    @SuppressWarnings("unchecked")
    void enviarComandoEscribeComandoYFechaComandoDeServidor() throws Exception {
        when(docA.set(any(Map.class), any(SetOptions.class))).thenReturn(futuroEscritura);

        repository.enviarComando("pc-a", "ACTUALIZAR_AGENTE");

        ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
        verify(docA).set(data.capture(), eq(SetOptions.merge()));
        assertEquals("ACTUALIZAR_AGENTE", data.getValue().get("comando"));
        assertEquals(FieldValue.serverTimestamp(), data.getValue().get("fecha_comando"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void enviarComandoMasivoEscribeFechaComandoDeServidorEnCadaDocumento() throws Exception {
        when(tareas.document("pc-b")).thenReturn(docB);
        when(firestore.batch()).thenReturn(batch);
        when(batch.commit()).thenReturn(futuroLote);

        int enviados = repository.enviarComandoMasivo(List.of("pc-a", "pc-b"), "ACTUALIZAR_AGENTE");

        assertEquals(2, enviados);
        ArgumentCaptor<Map<String, Object>> data = ArgumentCaptor.forClass(Map.class);
        verify(batch).set(eq(docA), data.capture(), eq(SetOptions.merge()));
        verify(batch).set(eq(docB), data.capture(), eq(SetOptions.merge()));
        verify(batch, times(1)).commit();
        for (Map<String, Object> escrito : data.getAllValues()) {
            assertEquals("ACTUALIZAR_AGENTE", escrito.get("comando"));
            assertEquals(FieldValue.serverTimestamp(), escrito.get("fecha_comando"));
        }
    }
}
