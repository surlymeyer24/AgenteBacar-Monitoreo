# Plan — Endurecer `StockAsignacionesService.asignar()` (estado de ficha + responsable con equipo)

- Fecha: 2026-12-04
- Estado: IMPLEMENTADO 2026-12-07 (Claude, sin commit, en `chore/env-prod-stock-fichas`). Pasos 1–5 hechos; paso 6 (opcional) no incluido. Tests en `StockAsignacionesGuardasTest` + `ApiExceptionHandlerTest`. Revisión: hallazgos 1–3 corregidos (lectura sin cache en `asignar()`, tests faltantes). Falta prueba manual en emulador.
- Rama sugerida: `fix/stock-asignar-validaciones` (desde `main`)
- Destino del plan: `inventario/docs/planes/2026-12-04-stock-asignar-validaciones.md`

## Contexto

Desde el 2026-12-04, en prod, la fuente de verdad del stock es `stock_fichas` (`APP_STOCK_FUENTE=fichas`). Cada asignación escribe un movimiento en `movimientos_stock` (Pendiente → Activa). Hay dos huecos confirmados en `asignar()` (`inventario/src/main/java/com/bacarsa/inventario/services/StockAsignacionesService.java:81`):

1. **No valida el estado de la ficha.** Una unidad ASIGNADA, BAJA, REEMPLAZADA o una hija DEVUELTA se puede volver a asignar. Queda un segundo movimiento Activa y el anterior no se cierra.
2. **No mira si la persona ya tiene un equipo del mismo grupo.** Ni el back ni el front avisan cuando se asigna una PC a alguien que ya tiene PC o notebook (lo mismo pasa con celulares).

Decisiones del usuario (2026-12-04):
- Si hay duplicado, **avisar y pedir confirmación**: 409 con la lista de equipos actuales; el front reenvía con `confirmarAdicional=true`.
- **Sin "reemplazo"** en esta fase. Para reemplazar se usa Devolver y después Asignar.
- **Identidad de la persona**: `responsableId` (slug) contra `stock_fichas` ASIGNADA, y slug de `responsableInventario` en `computadoras` (cubre PCs PREVIA sin ficha activa).
- **Grupos controlados**: PC y notebook juntos (grupo `COMPUTO`), celular aparte (`CELULAR`). Los periféricos no se controlan.

## Objetivo y criterios de aceptación

Con `usaFichas()==true`:
- A1. Asignar una unidad cuya ficha no está `EN_DEPOSITO` (o con estado vacío) responde **409** con un mensaje claro. No escribe ningún movimiento ni toca ninguna colección.
- A2. Asignar a PERSONA una unidad de grupo COMPUTO o CELULAR cuando la persona ya tiene otro equipo activo del mismo grupo, sin `confirmarAdicional`, responde **409** con cuerpo `{error, motivo:"RESPONSABLE_CON_EQUIPO", equiposActuales:[{codigo,tipo,descripcion,origen}]}`. No escribe nada.
- A3. El mismo pedido con `confirmarAdicional=true` asigna normalmente. El movimiento guarda `adicional_confirmado=true` y `adicional_a=[códigos previos]`.
- A4. No hay control de duplicado en asignaciones a ÁREA, de periféricos ni entre grupos distintos (tener celular no frena la asignación de una notebook).
- A5. En el front (`ModalAsignar`), el 409 de A2 muestra dentro del modal la lista de equipos actuales y dos botones: "Asignar igual" (reenvía con `confirmarAdicional:true`) y "Cancelar". El 409 de A1 y otros errores se muestran como texto legible, no como JSON crudo.
- A6. Pasan los tests unitarios nuevos de `StockAsignacionesServiceTest`.

## Fuera de alcance

- "Reemplazo" en un solo acto (devolver la anterior y asignar la nueva con movimientos enlazados): queda como pendiente.
- Selector de personas en el modal (hoy el responsable es texto libre); el `responsableId` se sigue derivando del slug.
- Modo legacy (`usaFichas()==false`): los controles nuevos no corren ahí.
- `devolver()`: no se cambia (ya valida en `devolverALote`; el camino de unidad entera queda igual).
- Controles en otros flujos de asignación (`ComputadoraService.cambiarEstado`, `PerifericoManualController`).
- `inventario/public/` (build) y fix depósito (PR #9/#10).
- `asignacion_tipo`/`areaEnumValida` (pendientes :420 y :465 de `docs/pendientes.md`).

## Enfoque

**Guardas al principio de `asignar()`**, antes de cualquier rama (lote parcial, legacy o unidad entera) y antes de escribir el movimiento. Así un 409 nunca deja nada a medias. Las dos guardas corren solo si `usaFichas()` y la ficha existe. Prod ya está en ese modo, y en legacy las fichas pueden estar desactualizadas.

- **Guarda de estado**: se compara el `estado` crudo (trim + upper) de la ficha. Pasa si es `EN_DEPOSITO` o vacío/null; cualquier otro valor da 409. No se usa `NormalizadorValoresStock.estadoFicha`, porque mapea valores desconocidos (como `DEVUELTA`, que escribe `devolverALote` en :1105) a `EN_DEPOSITO`.
- **Guarda de duplicado**: si es PERSONA, el grupo de `ficha.getTipo()` no es null y `confirmarAdicional != true`, se buscan los equipos actuales de la persona en tres fuentes:
  1. `stockFichaRepository.findAll()` (cacheado): `estado==ASIGNADA`, mismo grupo, `codigo != actual` y (`responsableId == idObjetivo` o `ResponsableSlugHelper.mismoResponsable(responsableNombre, responsable)`). Origen `"STOCK"`.
  2. `computadoraRepository.findAll()` (solo grupo COMPUTO): `responsableInventario` no vacío y `mismoResponsable` con el nombre, `enDeposito != true`, estado distinto de BAJA. Se descartan las que ya aparecen por ficha (mismo `codigoInterno` o `refOrigen/computadoraRef == "computadoras/"+uuid`) y la PC que se está asignando. Origen `"PREVIA"`.
  3. `celularRepository.findAll()` (solo grupo CELULAR): `responsable` coincide y `estado` es `activo`, con la misma deduplicación contra fichas. Origen `"PREVIA"`.
  
  Si la lista no está vacía, se lanza `ResponsableConEquipoException`.
- **409 con datos**: `ResponsableConEquipoException extends ApiConflictException` lleva la lista. Se agrega un handler específico en `ApiExceptionHandler`, que Spring prefiere sobre el de `ApiConflictException` por ser más específico, y devuelve `Map<String,Object>`. Precedente: `HistorialNoGuardadoException` (:54-61).
- **Trazabilidad del adicional**: dos campos opcionales en `MovimientoStock` (`adicional_confirmado`, `adicional_a`). Así se puede ver después que fue a sabiendas.

Alternativas descartadas:
- Usar `ResponsableRepository.findAsignaciones` (índice `responsables`): es un índice derivado, puede estar desfasado y no cubre celulares.
- Bloquear sin opción: frena casos legítimos (PC + notebook, equipo temporal).
- Validar solo en el front: una llamada directa a la API no se frena.
- Meter la info del adicional en el texto de `motivo`: no se puede consultar y ensucia el texto del usuario.

## Pasos

### 1. DTOs y modelo
- `inventario/src/main/java/com/bacarsa/inventario/dto/AsignarUnidadStockDTO.java`: agregar `Boolean confirmarAdicional;` (null = false).
- Nuevo `inventario/src/main/java/com/bacarsa/inventario/dto/EquipoAsignadoDTO.java` (`@Data @Builder @NoArgsConstructor @AllArgsConstructor`): `String codigo, tipo, descripcion, origen`.
- `inventario/src/main/java/com/bacarsa/inventario/models/MovimientoStock.java`: agregar `Boolean adicionalConfirmado` con `@PropertyName("adicional_confirmado")` y `List<String> adicionalA` con `@PropertyName("adicional_a")`, siguiendo el patrón getter/setter de los otros campos anotados del modelo.
- Verificar: `cd inventario && ./mvnw.cmd -q compile`.

### 2. Excepción y handler
- Nuevo `inventario/src/main/java/com/bacarsa/inventario/exception/ResponsableConEquipoException.java`: `extends ApiConflictException`, constructor `(String mensaje, List<EquipoAsignadoDTO> equipos)` y getter `getEquiposActuales()`.
- `inventario/src/main/java/com/bacarsa/inventario/config/ApiExceptionHandler.java`: nuevo `@ExceptionHandler(ResponsableConEquipoException.class)` que devuelve `409` con `Map<String,Object>`: `error` (mensaje), `motivo` = `"RESPONSABLE_CON_EQUIPO"`, `equiposActuales` (lista).
- Verificar: compila y pasa el test del paso 5 (caso handler).

### 3. Guardas en `StockAsignacionesService.asignar()`
Archivo: `inventario/src/main/java/com/bacarsa/inventario/services/StockAsignacionesService.java`.
- Justo después de `StockFicha fichaLote = buscarFichaStock(codigo);` (:102) y **antes** del `if (fichaLote != null)` de cantidades, agregar:
  ```java
  if (fichaLote != null && usaFichas()) {
      validarEstadoAsignable(fichaLote);
      if (!esArea && !Boolean.TRUE.equals(dto.getConfirmarAdicional())) {
          validarResponsableSinEquipo(fichaLote, dto);
      }
  }
  ```
- `validarEstadoAsignable(StockFicha f)` (private): si `estado` no es vacío y no es `EN_DEPOSITO`, lanzar `ApiConflictException("La unidad " + cod + " no está en depósito (estado: " + estado + "). Devolvela antes de reasignarla.")`.
- `static String grupoControlado(String tipo)` (package-private para testear): normaliza con lower + trim. `computadora`, `desktop`, `notebook`, `pc`, `laptop`, `all_in_one` y `all-in-one` → `"COMPUTO"`; `celular` → `"CELULAR"`; el resto → `null`.
- `List<EquipoAsignadoDTO> buscarEquiposDelResponsable(StockFicha unidad, AsignarUnidadStockDTO dto)` (private): las tres fuentes del Enfoque. `idObjetivo` = `dto.getResponsableId()` si no está vacío, si no `ResponsableSlugHelper.slugDeNombre(dto.getResponsable())`. Antes de llamar a `mismoResponsable`, chequear que ningún lado sea null, porque `mismoResponsable(null,null)` da true. Cada fuente va en su propio try/catch con `log.warn`: un error de lectura no debe bloquear la asignación.
- `validarResponsableSinEquipo(...)`: si `grupoControlado(unidad.getTipo())` es null, retorna. Si la lista no está vacía, lanza `ResponsableConEquipoException("<responsable> ya tiene asignado: COD1 (Notebook), COD2 (...). Confirmá para asignar un equipo adicional.", lista)`.
- Trazabilidad cuando `confirmarAdicional == true` y es PERSONA de grupo controlado: calcular igual la lista y, si no está vacía, setear `adicionalConfirmado=true` y `adicionalA=[códigos]` en el movimiento. Hay que hacerlo en los dos lugares donde se arma un `MovimientoStock` de asignación: `asignar` (:146-168) y `asignarDesdeLote` (:996-1018). Pasar la lista como parámetro a `asignarDesdeLote`, o setearla con un helper `marcarAdicional(mov, lista)`.
- Verificar: `cd inventario && ./mvnw.cmd -q test -Dtest=StockAsignacionesServiceTest`.

### 4. Front: API y modal
- `inventario/inventario-front/src/api/stockApi.js`, `asignarUnidadStock` (:70-81): en `!res.ok`, leer el texto e intentar `JSON.parse`. Armar `const err = new Error(body?.error || texto || fallback)` con `err.status = res.status`, `err.motivo = body?.motivo` y `err.equiposActuales = body?.equiposActuales`, y lanzarlo. Agregar el parámetro `confirmarAdicional` al body. Reutilizar `mensajeErrorApi` (:4-13) si su firma lo permite; si no, parsear inline.
- `inventario/inventario-front/src/components/stock/StockModals.jsx`, `ModalAsignar` (:765):
  - Nuevo estado `equiposPrevios` (null | array).
  - En el catch (:825): si `err.motivo === 'RESPONSABLE_CON_EQUIPO'`, `setEquiposPrevios(err.equiposActuales)`; si no, `setError(err.message ...)` como hoy.
  - Si `equiposPrevios` tiene elementos, mostrar sobre el botón de confirmar un bloque de advertencia: "«{responsable}» ya tiene asignado:" con la lista `codigo · tipo · descripcion (origen)`, y dos botones: **Asignar igual** (repite el submit con `confirmarAdicional: true`) y **Cancelar** (cierra el modal). Usar las clases de alerta que ya usa el modal para errores.
  - Limpiar `equiposPrevios` cuando cambia `responsable`, `tipoAsignacion` o al abrir o cerrar el modal.
- Verificar: `cd inventario/inventario-front && npm run build` (sin errores nuevos). `npm run lint` ya tiene unos 100 errores previos (pendiente :479): solo revisar que no aparezcan errores nuevos en `StockModals.jsx` ni en `stockApi.js`.

### 5. Tests unitarios
Archivo: `inventario/src/test/java/com/bacarsa/inventario/services/StockAsignacionesServiceTest.java`. Agregar un `@Nested` o un bloque de tests que arme el servicio con el **constructor de 7 argumentos** y un `@Mock StockFichaRepository`, con `when(stockUnidadesService.usaFichas()).thenReturn(true)`. Con `MockitoExtension` en modo estricto, stubbear solo lo que usa cada caso (o usar `lenient()` en los stubs compartidos).

Casos:
1. `asignar_fichaAsignada_da409YNoEscribe`: ficha `ASIGNADA` → `ApiConflictException`; `verify(movimientoStockRepository, never()).save(any())`.
2. `asignar_fichaBaja_da409` y `asignar_fichaReemplazada_da409` y `asignar_hijaDevuelta_da409` (pueden ir como `@ParameterizedTest` con `@ValueSource` `BAJA`, `REEMPLAZADA`, `DEVUELTA`, `EN_MANTENIMIENTO`).
3. `asignar_personaConNotebookPorFicha_da409ConLista`: otra ficha notebook `ASIGNADA` con el mismo `responsableId` → `ResponsableConEquipoException` con un elemento (codigo correcto, origen `STOCK`); `never().save`.
4. `asignar_personaConPcPrevia_da409`: sin fichas previas; `computadoraRepository.findAll()` devuelve una PC con `responsableInventario="Juan Pérez"` y `enDeposito=false`; asignar a `"juan perez"` → excepción con origen `PREVIA`.
5. `asignar_conConfirmarAdicional_asignaYMarcaMovimiento`: caso 3 con `confirmarAdicional=true` → no lanza; `ArgumentCaptor<MovimientoStock>` muestra `adicionalConfirmado=true` y `adicionalA` con el código previo.
6. `asignar_aArea_noControlaDuplicado`: AREA con la persona ya equipada → no lanza.
7. `asignar_celularConNotebookPrevia_noAlerta`: grupos distintos → no lanza.
8. `asignar_periferico_noControlaDuplicado`: tipo `mouse` → no lanza.
9. `asignar_pcPreviaYaCubiertaPorFicha_noDuplicaEnLista`: misma PC en ficha y en `computadoras` → la lista trae un solo elemento.
10. `grupoControlado_mapeaTipos`: unitario del helper estático.
11. En un test nuevo `inventario/src/test/java/com/bacarsa/inventario/config/ApiExceptionHandlerTest.java` (o el existente, si hay): instanciar el handler y llamar al método nuevo con una `ResponsableConEquipoException` → status 409; el body tiene `motivo` y `equiposActuales`.

Para los casos que llegan a escribir (5 a 8), stubbear lo mínimo del camino feliz: `stockUnidadesService.leerFichas()` con una `FichaLectura` de la colección correspondiente, el repo de destino, y `stockFichaRepository.findById` para la ficha. Copiar el patrón de los tests existentes del mismo archivo (por ejemplo, el de :282).

- Verificar: `cd inventario && ./mvnw.cmd -q test -Dtest=StockAsignacionesServiceTest+ApiExceptionHandlerTest`.

### 6. (Opcional, a confirmar) 400 sin cuerpo en asignar y devolver
`inventario/src/main/java/com/bacarsa/inventario/controller/StockController.java`: hoy `asignar` (:111-112) y `devolver` (:136-137) capturan `IllegalArgumentException` y devuelven `badRequest().build()` **sin cuerpo**, así que el front no puede mostrar "La cantidad solicitada supera la disponible". El cambio propuesto es quitar esos catch y dejar que actúe el handler global, que devuelve `{"error": ...}`. Es barato y va bien con el paso 4. Solo se incluye si el usuario lo aprueba.
- Verificar: test de controller con `MockMvc` si ya existe alguno para `StockController`; si no, prueba manual (asignar con cantidad mayor a la disponible → el modal muestra el mensaje).

## Verificación final

1. `cd inventario && ./mvnw.cmd -q test -Dtest=StockAsignacionesServiceTest+ApiExceptionHandlerTest` → todo verde.
2. `cd inventario && ./mvnw.cmd -q test` → sin fallas nuevas. Ojo: la línea base ya tiene fallas previas (`StockProyeccionTest:42`, `StockUnidadesServiceTest:78`, pendiente :398). Comparar contra `main` antes de concluir.
3. `cd inventario/inventario-front && npm run build` → OK.
4. Prueba manual en el emulador, con `APP_STOCK_FUENTE=fichas` (el front no tiene tests):
   - a. Asignar una notebook en depósito a "Persona X", que no tiene nada → OK.
   - b. Asignar una segunda PC a "persona x" (otra capitalización) → aparece el aviso con la notebook de (a). Con "Cancelar" no se crea nada en `movimientos_stock`. Con "Asignar igual" se asigna, y el movimiento en Firestore tiene `adicional_confirmado: true` y `adicional_a: [cod notebook]`.
   - c. Intentar asignar de nuevo la unidad de (a) (por API, p. ej. desde la consola del navegador, porque el front no la ofrece) → 409 "no está en depósito", y sin movimientos nuevos.
   - d. Asignar un celular a "Persona X" → sin aviso.
   - e. Asignar la PC a un ÁREA → sin aviso.
   - f. Buscar una persona con PC PREVIA (con `responsableInventario` cargado en `computadoras` y sin ficha ASIGNADA) y asignarle una notebook → aviso con origen PREVIA.

## Riesgos y mitigación

- **Valores reales de `tipo` en `stock_fichas`**: no están verificados en prod (`computadora`, `desktop`, `notebook`…). Si un tipo de PC no entra en `grupoControlado`, ese caso no avisa, pero tampoco rompe nada. Mitigación: antes de implementar, Cursor lista los `tipo` distintos que hay en `stock_fichas` del emulador y ajusta el mapa.
- **Falsos positivos por nombre libre**: con el slug, "Juan Perez" y "Juan Pérez" coinciden (es lo buscado). Dos personas homónimas también, pero eso solo genera un aviso que se puede confirmar, no un bloqueo.
- **Falsos negativos**: si el nombre está escrito distinto (por ejemplo "J. Pérez"), no hay aviso. Es aceptable hasta tener un selector de personas (pendiente).
- **Fichas con estado sucio en prod** (ASIGNADA por error): ahora bloquean. Mitigación: el mensaje dice que hay que devolverlas primero, y `devolver()` funciona sobre esas fichas.
- **Costo**: `asignar` hace `findAll` de `computadoras` y `celulares`. Es una operación manual y poco frecuente, y `listar()` ya hace lo mismo. Aceptable.
- **Error de lectura en una fuente**: se loguea y no bloquea la asignación; la guarda falla abierta. Es intencional, para no frenar la operación por un problema de lectura.

## Pendientes relacionados

- **Bloquea o condiciona**: ninguno. El plan `2026-12-03-stock-fichas-fuente-de-verdad.md` está implementado y su pendiente de prueba en emulador no choca con este cambio (conviene correr esa prueba primero o en la misma sesión).
- **Relacionado y barato (opcional)**: paso 6, el 400 sin cuerpo en `StockController` asignar/devolver.
- **Quedan afuera**:
  - :398 línea base de tests rota: afecta la verificación, pero es otra tarea.
  - :465 área fuera del enum y :420 `asignacion_tipo`: tocan `asignar`, pero no la validación.
  - :476 `listar()` sin flag: no afecta a prod.
- **Nuevos para agregar a `docs/pendientes.md` al cerrar**: "Reemplazo en un acto (devolver la anterior y asignar la nueva con movimientos enlazados)" y "Selector de personas en ModalAsignar (responsableId real en lugar del slug del texto libre)".
- Dato suelto: `inventario/CLAUDE.local.md` describe otra tarea y otra rama que el `CLAUDE.local.md` de la raíz. Revisarlo cuando convenga.

## Preguntas abiertas

Ninguna. Las decisiones de diseño ya se tomaron. El paso 6 queda opcional y se incluye solo si se aprueba.
