package com.bacarsa.inventario.services;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.bacarsa.inventario.dto.AsignarUnidadStockDTO;
import com.bacarsa.inventario.dto.EquipoAsignadoDTO;
import com.bacarsa.inventario.exception.ApiConflictException;
import com.bacarsa.inventario.exception.ResponsableConEquipoException;
import com.bacarsa.inventario.models.Celular;
import com.bacarsa.inventario.models.Computadora;
import com.bacarsa.inventario.models.MovimientoStock;
import com.bacarsa.inventario.models.StockFicha;
import com.bacarsa.inventario.models.TipoEquipo;
import com.bacarsa.inventario.repository.AccessPointRepository;
import com.bacarsa.inventario.repository.CelularRepository;
import com.bacarsa.inventario.repository.ComputadoraRepository;
import com.bacarsa.inventario.repository.MovimientoStockRepository;
import com.bacarsa.inventario.repository.PerifericoManualRepository;
import com.bacarsa.inventario.repository.StockFichaRepository;

/**
 * Guardas de asignar() con fuente = stock_fichas: estado de la ficha y responsable que ya tiene
 * un equipo del mismo grupo (plan 2026-12-04-stock-asignar-validaciones).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StockAsignacionesGuardasTest {

    @Mock private MovimientoStockRepository movimientoStockRepository;
    @Mock private StockUnidadesService stockUnidadesService;
    @Mock private PerifericoManualRepository perifericoManualRepository;
    @Mock private ComputadoraRepository computadoraRepository;
    @Mock private CelularRepository celularRepository;
    @Mock private AccessPointRepository accessPointRepository;
    @Mock private StockFichaRepository stockFichaRepository;

    private StockAsignacionesService service;
    private final List<StockFicha> fichas = new ArrayList<>();
    private final List<FichaLectura> lecturas = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        service = new StockAsignacionesService(movimientoStockRepository, stockUnidadesService,
                perifericoManualRepository, computadoraRepository, celularRepository,
                accessPointRepository, stockFichaRepository);
        when(stockUnidadesService.usaFichas()).thenReturn(true);
        when(stockUnidadesService.leerFichas()).thenReturn(lecturas);
        when(stockFichaRepository.findAll()).thenReturn(fichas);
        when(computadoraRepository.findAll()).thenReturn(List.of());
        when(celularRepository.findAll()).thenReturn(List.of());
        when(movimientoStockRepository.findAll()).thenReturn(List.of());
    }

    /** Unidad en stock_fichas con su lectura legacy en perifericos_manuales (camino feliz de escritura). */
    private StockFicha unidad(String codigo, String tipo, String estado) {
        StockFicha f = StockFicha.builder()
                .codigoInterno(codigo)
                .tipo(tipo)
                .estado(estado)
                .cantidad(1)
                .refOrigen(ColeccionesStock.PERIFERICOS_MANUALES + "/p-" + codigo)
                .build();
        fichas.add(f);
        lecturas.add(FichaLectura.de(ColeccionesStock.PERIFERICOS_MANUALES, "p-" + codigo, codigo, "X", null,
                tipo, "Marca", "Modelo", "SN-" + codigo, "Usado", "SIN_ASIGNAR", "2026-12-01", "deposito"));
        try {
            when(stockFichaRepository.findById(codigo)).thenReturn(f);
            when(stockFichaRepository.findByIdSinCache(codigo)).thenReturn(f);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return f;
    }

    private StockFicha fichaAsignada(String codigo, String tipo, String responsable) {
        StockFicha f = StockFicha.builder()
                .codigoInterno(codigo)
                .tipo(tipo)
                .estado("ASIGNADA")
                .responsableNombre(responsable)
                .responsableId(com.bacarsa.inventario.util.ResponsableSlugHelper.slugDeNombre(responsable))
                .descripcion("Equipo " + codigo)
                .cantidad(1)
                .build();
        fichas.add(f);
        return f;
    }

    private static AsignarUnidadStockDTO aPersona(String nombre, Boolean confirmar) {
        return AsignarUnidadStockDTO.builder()
                .asignacionTipo("PERSONA").responsable(nombre).confirmarAdicional(confirmar).build();
    }

    @Test
    void asignar_fichaAsignada_da409YNoEscribe() throws Exception {
        unidad("NB-1", "notebook", "ASIGNADA");

        ApiConflictException ex = assertThrows(ApiConflictException.class,
                () -> service.asignar("NB-1", aPersona("Ana Ruiz", null), "usr"));

        assertTrue(ex.getMessage().contains("no está en depósito"));
        verify(movimientoStockRepository, never()).save(any());
        verify(stockFichaRepository, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = { "BAJA", "REEMPLAZADA", "DEVUELTA", "EN_MANTENIMIENTO", "asignada" })
    void asignar_fichaNoEnDeposito_da409(String estado) throws Exception {
        unidad("MON-1", "monitor", estado);

        assertThrows(ApiConflictException.class,
                () -> service.asignar("MON-1", aPersona("Ana Ruiz", null), "usr"));
        verify(movimientoStockRepository, never()).save(any());
    }

    @Test
    void asignar_fichaSinEstado_seTomaComoEnDeposito() throws Exception {
        unidad("MON-2", "monitor", null);
        assertDoesNotThrow(() -> service.asignar("MON-2", aPersona("Ana Ruiz", null), "usr"));
    }

    @Test
    void asignar_personaConNotebookPorFicha_da409ConLista() throws Exception {
        unidad("PC-2", "desktop", "EN_DEPOSITO");
        fichaAsignada("NB-9", "notebook", "Juan Pérez");

        ResponsableConEquipoException ex = assertThrows(ResponsableConEquipoException.class,
                () -> service.asignar("PC-2", aPersona("juan perez", null), "usr"));

        assertEquals(1, ex.getEquiposActuales().size());
        EquipoAsignadoDTO previo = ex.getEquiposActuales().get(0);
        assertEquals("NB-9", previo.getCodigo());
        assertEquals("Notebook", previo.getTipo());
        assertEquals(StockAsignacionesService.ORIGEN_STOCK, previo.getOrigen());
        assertTrue(ex.getMessage().contains("NB-9"));
        verify(movimientoStockRepository, never()).save(any());
    }

    @Test
    void asignar_personaConPcPrevia_da409() throws Exception {
        unidad("NB-3", "notebook", "EN_DEPOSITO");
        Computadora pc = new Computadora();
        pc.setUuid("uuid-previa");
        pc.setCodigoInterno("PC-OLD");
        pc.setHostname("ADM-JPEREZ");
        pc.setResponsableInventario("Juan Pérez");
        pc.setEnDeposito(false);
        when(computadoraRepository.findAll()).thenReturn(List.of(pc));

        ResponsableConEquipoException ex = assertThrows(ResponsableConEquipoException.class,
                () -> service.asignar("NB-3", aPersona("juan perez", null), "usr"));

        assertEquals(1, ex.getEquiposActuales().size());
        assertEquals("PC-OLD", ex.getEquiposActuales().get(0).getCodigo());
        assertEquals("Computadora", ex.getEquiposActuales().get(0).getTipo());
        assertEquals(StockAsignacionesService.ORIGEN_PREVIA, ex.getEquiposActuales().get(0).getOrigen());
    }

    @Test
    void asignar_pcEnDepositoOConOtroResponsable_noAlerta() throws Exception {
        unidad("NB-4", "notebook", "EN_DEPOSITO");
        Computadora enDeposito = new Computadora();
        enDeposito.setUuid("u1");
        enDeposito.setResponsableInventario("Juan Pérez");
        enDeposito.setEnDeposito(true);
        Computadora deOtro = new Computadora();
        deOtro.setUuid("u2");
        deOtro.setResponsableInventario("Pedro Gómez");
        when(computadoraRepository.findAll()).thenReturn(List.of(enDeposito, deOtro));

        assertDoesNotThrow(() -> service.asignar("NB-4", aPersona("Juan Pérez", null), "usr"));
    }

    @Test
    void asignar_conConfirmarAdicional_asignaYMarcaMovimiento() throws Exception {
        unidad("PC-5", "desktop", "EN_DEPOSITO");
        fichaAsignada("NB-9", "notebook", "Juan Pérez");

        service.asignar("PC-5", aPersona("Juan Pérez", true), "usr");

        ArgumentCaptor<MovimientoStock> cap = ArgumentCaptor.forClass(MovimientoStock.class);
        verify(movimientoStockRepository).save(cap.capture());
        assertEquals(Boolean.TRUE, cap.getValue().getAdicionalConfirmado());
        assertEquals(List.of("NB-9"), cap.getValue().getAdicionalA());
    }

    @Test
    void asignar_sinEquiposPrevios_noMarcaAdicional() throws Exception {
        unidad("PC-6", "desktop", "EN_DEPOSITO");

        service.asignar("PC-6", aPersona("Juan Pérez", null), "usr");

        ArgumentCaptor<MovimientoStock> cap = ArgumentCaptor.forClass(MovimientoStock.class);
        verify(movimientoStockRepository).save(cap.capture());
        assertNull(cap.getValue().getAdicionalConfirmado());
        assertNull(cap.getValue().getAdicionalA());
    }

    @Test
    void asignar_aArea_noControlaDuplicado() throws Exception {
        unidad("PC-7", "desktop", "EN_DEPOSITO");
        fichaAsignada("NB-9", "notebook", "Juan Pérez");
        AsignarUnidadStockDTO dto = AsignarUnidadStockDTO.builder()
                .asignacionTipo("AREA").area("SISTEMAS").responsable("Juan Pérez").build();

        assertDoesNotThrow(() -> service.asignar("PC-7", dto, "usr"));
    }

    @Test
    void asignar_celularConNotebookPrevia_noAlerta() throws Exception {
        unidad("CEL-1", "celular", "EN_DEPOSITO");
        fichaAsignada("NB-9", "notebook", "Juan Pérez");

        assertDoesNotThrow(() -> service.asignar("CEL-1", aPersona("Juan Pérez", null), "usr"));
    }

    @Test
    void asignar_celularConCelularPrevioActivo_da409() throws Exception {
        unidad("CEL-2", "celular", "EN_DEPOSITO");
        Celular previo = new Celular();
        previo.setId("cel-viejo");
        previo.setCodigoInterno("CEL-OLD");
        previo.setResponsable("Juan Pérez");
        previo.setEstado("activo");
        when(celularRepository.findAll()).thenReturn(List.of(previo));

        ResponsableConEquipoException ex = assertThrows(ResponsableConEquipoException.class,
                () -> service.asignar("CEL-2", aPersona("Juan Perez", null), "usr"));
        assertEquals("CEL-OLD", ex.getEquiposActuales().get(0).getCodigo());
    }

    @Test
    void asignar_periferico_noControlaDuplicado() throws Exception {
        unidad("MOU-1", "mouse", "EN_DEPOSITO");
        fichaAsignada("MOU-0", "mouse", "Juan Pérez");

        assertDoesNotThrow(() -> service.asignar("MOU-1", aPersona("Juan Pérez", null), "usr"));
    }

    @Test
    void asignar_pcPreviaYaCubiertaPorFicha_noDuplicaEnLista() throws Exception {
        unidad("NB-8", "notebook", "EN_DEPOSITO");
        StockFicha f = fichaAsignada("PC-OLD", "desktop", "Juan Pérez");
        f.setRefOrigen("computadoras/uuid-previa");
        Computadora pc = new Computadora();
        pc.setUuid("uuid-previa");
        pc.setResponsableInventario("Juan Pérez");
        TipoEquipo te = new TipoEquipo();
        te.setTipo("desktop");
        pc.setTipoEquipo(te);
        when(computadoraRepository.findAll()).thenReturn(List.of(pc));

        ResponsableConEquipoException ex = assertThrows(ResponsableConEquipoException.class,
                () -> service.asignar("NB-8", aPersona("Juan Pérez", null), "usr"));
        assertEquals(1, ex.getEquiposActuales().size());
        assertEquals("PC-OLD", ex.getEquiposActuales().get(0).getCodigo());
    }

    @Test
    void asignar_conFuenteLegacy_noAplicaGuardas() throws Exception {
        when(stockUnidadesService.usaFichas()).thenReturn(false);
        unidad("NB-L", "notebook", "ASIGNADA");

        assertDoesNotThrow(() -> service.asignar("NB-L", aPersona("Juan Pérez", null), "usr"));
    }

    // --- Revisión 2026-12-07: cache por instancia (hallazgos 1 y 2) ---

    @Test
    void asignar_validaConLecturaSinCache_noConLaCacheada() throws Exception {
        unidad("NB-C", "notebook", "EN_DEPOSITO");
        // Otra instancia ya la asignó: el cache local dice EN_DEPOSITO, Firestore dice ASIGNADA.
        when(stockFichaRepository.findByIdSinCache("NB-C")).thenReturn(StockFicha.builder()
                .codigoInterno("NB-C").tipo("notebook").estado("ASIGNADA").cantidad(1).build());

        assertThrows(ApiConflictException.class,
                () -> service.asignar("NB-C", aPersona("Ana Ruiz", null), "usr"));
        verify(movimientoStockRepository, never()).save(any());
    }

    @Test
    void asignar_siFallaGuardarLaFicha_noEnsuciaLaFichaCacheada() throws Exception {
        unidad("NB-D", "notebook", "EN_DEPOSITO");
        StockFicha cacheada = StockFicha.builder()
                .codigoInterno("NB-D").tipo("notebook").estado("EN_DEPOSITO").cantidad(1)
                .refOrigen(ColeccionesStock.PERIFERICOS_MANUALES + "/p-NB-D").build();
        when(stockFichaRepository.findById("NB-D")).thenReturn(cacheada);
        // Cada lectura sin cache devuelve un objeto nuevo, como Firestore.
        when(stockFichaRepository.findByIdSinCache("NB-D")).thenAnswer(inv -> StockFicha.builder()
                .codigoInterno("NB-D").tipo("notebook").estado("EN_DEPOSITO").cantidad(1)
                .refOrigen(ColeccionesStock.PERIFERICOS_MANUALES + "/p-NB-D").build());
        org.mockito.Mockito.doThrow(new java.util.concurrent.ExecutionException("firestore caído", null))
                .when(stockFichaRepository).save(any());

        assertThrows(Exception.class, () -> service.asignar("NB-D", aPersona("Ana Ruiz", null), "usr"));
        assertEquals("EN_DEPOSITO", cacheada.getEstado());
    }

    // --- Revisión 2026-12-07: casos sin cubrir (hallazgo 3) ---

    @Test
    void asignar_loteParcialConConfirmarAdicional_marcaMovimiento() throws Exception {
        StockFicha lote = unidad("CEL-L", "celular", "EN_DEPOSITO");
        lote.setCantidad(3);
        fichaAsignada("CEL-9", "celular", "Juan Pérez");
        AsignarUnidadStockDTO dto = AsignarUnidadStockDTO.builder()
                .asignacionTipo("PERSONA").responsable("Juan Pérez").cantidad(1).confirmarAdicional(true).build();

        service.asignar("CEL-L", dto, "usr");

        ArgumentCaptor<MovimientoStock> cap = ArgumentCaptor.forClass(MovimientoStock.class);
        verify(movimientoStockRepository).save(cap.capture());
        assertEquals("CEL-L", cap.getValue().getLoteOrigen());
        assertEquals(Boolean.TRUE, cap.getValue().getAdicionalConfirmado());
        assertEquals(List.of("CEL-9"), cap.getValue().getAdicionalA());
    }

    @Test
    void asignar_loteParcialSinConfirmar_da409() throws Exception {
        StockFicha lote = unidad("CEL-M", "celular", "EN_DEPOSITO");
        lote.setCantidad(3);
        fichaAsignada("CEL-9", "celular", "Juan Pérez");
        AsignarUnidadStockDTO dto = AsignarUnidadStockDTO.builder()
                .asignacionTipo("PERSONA").responsable("Juan Pérez").cantidad(1).build();

        assertThrows(ResponsableConEquipoException.class, () -> service.asignar("CEL-M", dto, "usr"));
        verify(stockFichaRepository, never()).save(any());
    }

    @Test
    void asignar_pcCubiertaPorComputadoraRef_noDuplicaEnLista() throws Exception {
        unidad("NB-R", "notebook", "EN_DEPOSITO");
        StockFicha f = fichaAsignada("PC-R", "desktop", "Juan Pérez");
        f.setComputadoraRef("uuid-ref");
        Computadora pc = new Computadora();
        pc.setUuid("uuid-ref");
        pc.setResponsableInventario("Juan Pérez");
        when(computadoraRepository.findAll()).thenReturn(List.of(pc));

        ResponsableConEquipoException ex = assertThrows(ResponsableConEquipoException.class,
                () -> service.asignar("NB-R", aPersona("Juan Pérez", null), "usr"));
        assertEquals(1, ex.getEquiposActuales().size());
        assertEquals("PC-R", ex.getEquiposActuales().get(0).getCodigo());
    }

    @Test
    void asignar_pcPreviaEnBaja_noAlerta() throws Exception {
        unidad("NB-B", "notebook", "EN_DEPOSITO");
        Computadora pc = new Computadora();
        pc.setUuid("uuid-baja");
        pc.setResponsableInventario("Juan Pérez");
        com.bacarsa.inventario.models.Estado baja = new com.bacarsa.inventario.models.Estado();
        baja.setNombre("BAJA");
        pc.setEstadoActual(baja);
        when(computadoraRepository.findAll()).thenReturn(List.of(pc));

        assertDoesNotThrow(() -> service.asignar("NB-B", aPersona("Juan Pérez", null), "usr"));
    }

    @Test
    void asignar_celularPrevioInactivo_noAlerta() throws Exception {
        unidad("CEL-3", "celular", "EN_DEPOSITO");
        Celular previo = new Celular();
        previo.setId("cel-guardado");
        previo.setResponsable("Juan Pérez");
        previo.setEstado("en_stock");
        when(celularRepository.findAll()).thenReturn(List.of(previo));

        assertDoesNotThrow(() -> service.asignar("CEL-3", aPersona("Juan Pérez", null), "usr"));
    }

    @Test
    void asignar_siFallaLeerUnaFuente_noBloquea() throws Exception {
        unidad("NB-E", "notebook", "EN_DEPOSITO");
        when(computadoraRepository.findAll()).thenThrow(new RuntimeException("firestore caído"));

        assertDoesNotThrow(() -> service.asignar("NB-E", aPersona("Juan Pérez", null), "usr"));
    }

    @Test
    void grupoControlado_mapeaTipos() {
        assertEquals(StockAsignacionesService.GRUPO_COMPUTO, StockAsignacionesService.grupoControlado("Notebook"));
        assertEquals(StockAsignacionesService.GRUPO_COMPUTO, StockAsignacionesService.grupoControlado(" desktop "));
        assertEquals(StockAsignacionesService.GRUPO_COMPUTO, StockAsignacionesService.grupoControlado("computadora"));
        assertEquals(StockAsignacionesService.GRUPO_CELULAR, StockAsignacionesService.grupoControlado("CELULAR"));
        assertNull(StockAsignacionesService.grupoControlado("mouse"));
        assertNull(StockAsignacionesService.grupoControlado(null));
        assertNull(StockAsignacionesService.grupoControlado(""));
    }
}
