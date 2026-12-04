# Plan — `stock_fichas` como fuente de verdad + vinculación stock ↔ agente

- Fecha: 2026-12-03
- Estado: **IMPLEMENTADO 2026-12-04, pendiente de prueba en el emulador y del corte en prod.** PR1 `15d8be1`, PR2 `b9b165f`, PR3 `7e761c5`, PR4 `8728148`, más el commit de correcciones de la revisión. Pendientes en `docs/pendientes.md`.
- Implementa: Claude (el usuario no tenía créditos en Cursor). Revisa: Claude (`revisor`).
- Origen: auditoría `inventario/docs/auditorias/2026-11-27-auditoria.md` + decisiones del 2026-12-03.
- Rutas: `BE/` = `inventario/src/main/java/com/bacarsa/inventario/`; `TEST/` = `inventario/src/test/java/com/bacarsa/inventario/`; `FE/` = `inventario/inventario-front/src/`.

## Contexto

- En prod `stock_fichas` está **vacía**. El depósito se arma al vuelo desde `perifericos_manuales`, `computadoras` y `celulares` (`BE/services/StockUnidadesService.java:53-80`). El modo cambia solo si hay ≥1 ficha: crear una ficha suelta vacía el depósito (incidente 2026-11-13).
- `stock_computadoras` en prod es una copia de `computadoras` del 2026-10-21 (`migrado_desde`), sin código que la lea ni la escriba. Solo sirve para comparar.
- Al instalar el agente en una PC de stock, el matching solo compara serial (`BE/services/MatchingIdentidadService.java:354-403`); en clones falla → `ALTA_NUEVA` silenciosa (:172-177) y queda un duplicado.
- El backfill de códigos al arrancar escribe el código de las PCs en `perifericos_manuales` (`StockUnidadesService.java:93-99`), creando docs fantasma.

### Decisiones tomadas (2026-12-03)
1. `stock_fichas` es la única fuente de verdad del stock.
2. "Depósito Central", "Depósito Pañol", `DEPOSITO`, `stock`, `Depósito Sistemas` → se unifican en `deposito` (código de `ubicaciones_stock`).
3. El agente **no** se modifica. El vínculo ficha ↔ PC lo hace el backend (bandejas A y B).
4. Las PCs del agente sin código **no** se migran: aparecen en la bandeja "Detectadas sin ingresar" y se les da código desde ahí.
5. Un plan, 4 PRs, cada uno deployable por separado y en orden.

## Objetivo y criterios de aceptación

1. **PR1**: arrancar el backend no escribe nada en `perifericos_manuales` ni en `computadoras`. El endpoint de backfill manual queda deshabilitado salvo property.
2. **PR2**: la migración tiene dry-run que devuelve un informe (totales por colección/estado/ubicación, colisiones de código, omitidas con motivo) sin escribir. La corrida real crea una ficha por unidad con valores canónicos y `computadora_ref` en PCs. El listado lee `stock_fichas` solo cuando `app.stock.fuente=fichas`; con `legacy` se comporta igual que hoy.
3. **PR3**: con `fuente=fichas`, asignar/devolver/alta/baja/reactivar/modificar/ingresar-stock escriben siempre la ficha con valores canónicos. Devolver no escribe `ubicacion="DEPOSITO"` en `computadoras`. Un reporte del agente no cambia `en_deposito`. El cliente no puede escribir `stock_fichas` ni `movimientos_stock`. Hay un solo generador de códigos.
4. **PR4**: un agente nuevo sin match con id fuerte genera **una** sugerencia "Sin vincular" (no una por reporte). Desde la web se vincula a una ficha PC/NB sin agente. Las PCs con agente sin ficha aparecen en "Detectadas sin ingresar" y se les asigna código y ficha (estado Asignada o En depósito según la PC).
5. `cd inventario && mvnw.cmd test` pasa completo en cada PR.

## Fuera de alcance

- Modificar el agente (`D:\Desarrollo\HWAgente`).
- C3, C4, A7, M3 y el resto de la auditoría (quedan en `pendientes.md`).
- Borrar `stock_computadoras` y las colecciones legacy (lo hace el usuario a mano, después del corte).
- Partir lotes en unidades: un lote sigue siendo una ficha con `cantidad`.
- Tests de front (no hay framework). E2E.
- `inventario/public/assets`.

## Enfoque

- **Flag explícito en vez de "≥1 documento"**: `app.stock.fuente=legacy|fichas` (default `legacy`). Saca el comportamiento frágil actual y permite deployar el código antes de migrar. El corte en prod es: migrar → cambiar property → redeploy.
- **Migración sobre el servicio existente** (`BE/services/MigracionStockFichasService.java`), agregando dry-run e informe. Lee colecciones vivas, nunca `stock_computadoras`.
- **Ficha dueña del estado de stock, `computadoras` dueña del hardware.** El listado cruza por `computadora_ref` en memoria (una lectura de `computadoras`, que ya se hace hoy).
- **Vinculación reutilizando conciliación** (`conciliaciones_stock`, `ConciliacionStockService`, `FE/pages/ConciliacionesList.jsx`) con un origen nuevo, en vez de una bandeja aparte.
- Descartadas: parámetro `--codigo` en el agente (requiere tipeo y tocar el agente); duplicar hostname/`tiene_agente` en la ficha (se desactualiza, como `stock_computadoras`); migrar desde `stock_computadoras` (datos del 21/10).

## Esquema de `stock_fichas/{codigo_interno}`

| Campo (Firestore) | Valores |
|---|---|
| `codigo_interno` (doc id) | `PC-64`, `TEC-1`, … |
| `tipo` | código de `tipos_stock` (`DESKTOP`, `NOTEBOOK`, …) |
| `marca`, `modelo`, `serie_o_imei`, `descripcion` | crudos, sin fallback "PC Clon" |
| `estado` | `EN_DEPOSITO` · `ASIGNADA` · `BAJA` · `REEMPLAZADA` |
| `condicion` | `NUEVO` · `USADO` · `REACONDICIONADO` · `PARA_REPUESTO` · null |
| `ubicacion` | código de `ubicaciones_stock` (`deposito`) |
| `cantidad`, `lote_origen` | como hoy |
| `asignacion_tipo` | `PERSONA` · `AREA` · null — **nuevo** |
| `responsable_id`, `responsable_nombre`, `area` | null si `EN_DEPOSITO` |
| `computadora_ref` | uuid de `computadoras` (solo PC/NB) — **nuevo** |
| `ref_origen` | `<coleccion>/<id>` (trazabilidad, ya existe) |
| `reemplazada_por` | como hoy |
| `comentarios` | **reemplaza** `notas` (prod vacía: sin migración de campo) |
| `created_at`, `updated_at` | como hoy |

---

## PR1 — Frenar el backfill de códigos (rama `fix/stock-backfill-codigos`)

**1.1** `inventario/src/main/resources/application.properties`: agregar `app.stock.codigo-interno.backfill=false`.
- Verificar: `mvnw.cmd test -Dtest=InventarioApplicationTests`.

**1.2** `BE/services/StockUnidadesService.java:93-99` (`escribir`): rama `COMPUTADORAS` → `computadoraRepository.mergeUpdates(id, Map.of("codigo_interno", codigo))`. `PERIFERICOS` sigue en `perifericoManualRepository`, `CELULARES` en `celularRepository`.
- Test en `TEST/services/StockUnidadesServiceTest.java`: backfill de una PC sin código → verifica `computadoraRepository.mergeUpdates(uuid, {codigo_interno})` y `never()` sobre `perifericoManualRepository.mergeCodigoInterno`.
- Verificar: `mvnw.cmd test -Dtest=StockUnidadesServiceTest`.

**1.3** `BE/controller/AdminNormalizacionController.java:39-43` (`backfill-codigos`): responder 409 si `app.stock.codigo-interno.backfill` no es `true` (inyectar con `@Value`, default `false`).
- Verificar: `mvnw.cmd compile`.

**1.4** Diagnóstico de fantasmas (sin borrar): endpoint `GET /api/admin/normalizacion/fantasmas-codigo` en el mismo controller que lista los docs de `perifericos_manuales` cuyo id existe también en `computadoras`, con su `codigo_interno`. Solo lectura.
- Test unitario del método de servicio con repos mockeados.
- Verificar: `mvnw.cmd test`.

---

## PR2 — Modelo, flag y migración con dry-run (rama `feat/stock-fichas-migracion`)

**2.1 Baseline.** `cd inventario && mvnw.cmd test`. Anotar en el PR cuántos fallan y cuáles (la auditoría reportó `StockProyeccionTest:42` y `StockUnidadesServiceTest:78`; `13520e1` los tocó). Si fallan, frenar y avisar antes de seguir.

**2.2 Modelo.** `BE/models/StockFicha.java`: agregar `computadoraRef` (`@PropertyName("computadora_ref")`) y `asignacionTipo` (`@PropertyName("asignacion_tipo")`); renombrar `notas` → `comentarios` (`@PropertyName("comentarios")`). Ajustar usos (`StockUnidadesService.aDto` :159-180 expone `comentarios` desde el campo nuevo; `StockAbmService.modificar` guarda `dto.comentarios` → cierra A5).
- Verificar: `mvnw.cmd compile` y `mvnw.cmd test -Dtest=StockUnidadesServiceTest,StockAbmServiceTest`.

**2.3 Valores canónicos.** En `BE/services/NormalizadorValoresStock.java` agregar métodos de **escritura**: `estadoFicha(String)` → `EN_DEPOSITO|ASIGNADA|BAJA|REEMPLAZADA` (`sin_asignar`, `en_stock`, `disponible`, `devuelta`, `reparada` → `EN_DEPOSITO`; `asignada`, `activo`, `activa` → `ASIGNADA`); `condicionFicha(String)` → `NUEVO|USADO|REACONDICIONADO|PARA_REPUESTO|null`; `ubicacionFicha(String)` → `deposito` para `deposito`, `DEPOSITO`, `stock`, `stock - usado`, `stock - nuevo`, `depósito sistemas`, `depósito central`, `depósito pañol`, vacío; cualquier otro valor: código en minúscula vía `clave()`.
- Test en `TEST/services/NormalizadorValoresStockTest.java` con cada alias.
- Verificar: `mvnw.cmd test -Dtest=NormalizadorValoresStockTest`.

**2.4 Flag de fuente.** `application.properties`: `app.stock.fuente=legacy`. `StockUnidadesService.listar` (:53-80): leer `stock_fichas` **solo** si la property es `fichas` (no por cantidad de docs). Quitar el fallback silencioso a legacy ante excepción cuando `fuente=fichas` (propagar el error).
- Test: con `legacy` y fichas existentes → usa proyección; con `fichas` → usa fichas.
- Verificar: `mvnw.cmd test -Dtest=StockUnidadesServiceTest`.

**2.5 Cruce con computadoras en el listado.** `BE/dto/UnidadStockDTO.java`: agregar `hostname`, `tieneAgente`. En `listar` con `fuente=fichas`: un `computadoraRepository.findAll()`, mapa por uuid, completar los dos campos para fichas con `computadora_ref`.
- Test: ficha con `computadora_ref` → DTO con hostname de la PC.
- Verificar: `mvnw.cmd test -Dtest=StockUnidadesServiceTest`.

**2.6 Migración: qué entra.** `BE/services/MigracionStockFichasService.java` (`migrar` :40-121, `construirFicha` :123-165):
- `perifericos_manuales` y `celulares`: todos (incluidas bajas, como `BAJA`). Omitir periféricos con `computadoraUuid` (absorbidos) → motivo `absorbido`.
- `computadoras`: solo si tiene `codigo_interno` válido (`CodigoStockPc.esCodigoValido` o prefijo conocido), o `origen_alta=STOCK`, o `en_deposito=true`. Resto → omitida con motivo `detectada_sin_ingresar` (irán a la bandeja de PR4). Omitir las que tengan `ficha_reemplazada_por`.
- Colisión de código entre colecciones: **no** se omite en silencio; va al informe como `colision` y no se escribe ninguna de las dos (se resuelve a mano).

**2.7 Migración: cómo se arma la ficha.** En `construirFicha`:
- `estado`, `condicion`, `ubicacion` con los métodos de 2.3. Quitar el default `"Depósito Sistemas"` (:135-138).
- PCs: `computadora_ref = uuid`; si estado `ASIGNADA`: `responsable_id/nombre` desde `responsable_inventario`/`usuarioActual`, `area` desde `ubicacion` (en minúscula), `asignacion_tipo` desde `asignacion_tipo` del doc o `PERSONA` si hay responsable, si no `AREA`.
- Periféricos/celulares asignados: responsable/área desde el doc de origen si existe; si no, null (anotar en informe `asignada_sin_responsable`).
- `comentarios` desde comentarios/notas del origen. `created_at` desde la fecha de alta del origen si existe; con `sobrescribir=true` **no** pisar `created_at` existente.

**2.8 Dry-run.** Firma `migrar(boolean sobrescribir, boolean dryRun)`. `MigracionStockFichasResultDTO`: agregar `dryRun`, `totalesPorColeccion`, `totalesPorEstado`, `totalesPorUbicacion`, `omitidas` (lista `{coleccion, id, codigo, motivo}`), `colisiones`. Con `dryRun=true` no llama a `save` ni a `update`. Controller `BE/controller/AdminMigracionController.java:128-139`: parámetro `dryRun` con **default `true`**.
- Tests en `TEST/services/MigracionStockFichasServiceTest.java`: (a) dry-run no escribe; (b) PC asignada → `ASIGNADA` + `computadora_ref` + responsable + `asignacion_tipo`; (c) PC detectada sin código → omitida `detectada_sin_ingresar`; (d) "Depósito Pañol" → `deposito`; (e) celular `activo` → `ASIGNADA`; (f) colisión de código → ninguna escrita, aparece en `colisiones`; (g) lote cantidad 5 → una ficha cantidad 5; (h) `sobrescribir=true` conserva `created_at`.
- Verificar: `mvnw.cmd test -Dtest=MigracionStockFichasServiceTest`.

**2.9** Verificación final del PR: `mvnw.cmd test`.

---

## PR3 — Los escritores apuntan a la ficha (rama `feat/stock-fichas-escritores`)

Todas las guardas de esta sección se activan con `app.stock.fuente=fichas`; con `legacy` el comportamiento no cambia.

**3.1 Quitar guardas "si está vacía no escribir"**, reemplazándolas por el flag: `BE/services/ComputadoraService.java:663-669` (`registrarFichaStockIngreso`) y `BE/services/StockAbmService.java:148-150` (`alta`). Con `fichas`, si la ficha no existe en `asignar` (`StockAsignacionesService.java:215-216`), `devolver` (:354-355), `darDeBaja` (`StockAbmService.java:343-344`), `reactivar` (:420-421), `modificar` (:241-242) → error 409 "unidad sin ficha", no seguir en silencio.
- Tests en `StockAbmServiceTest`, `StockAsignacionesServiceTest`, `ComputadoraServiceIngresoStockTest`: con `fichas` y colección vacía → crea ficha; sin ficha en asignar → 409.

**3.2 Valores canónicos al escribir.** Todos los `save` de fichas listados en la auditoría usan `estadoFicha`/`condicionFicha`/`ubicacionFicha`. `devolver` (:357-361) → `ubicacion="deposito"`, `asignacion_tipo=null`. `asignar` (:210-229) → `asignacion_tipo` `PERSONA|AREA`.
- Tests: devolver deja `EN_DEPOSITO` + `deposito` + responsable/área/asignacion_tipo null.

**3.3 C2 resto — devolver no escribe el enum.** `BE/services/StockAsignacionesService.java:274-281` (PC): quitar `ubicacion="DEPOSITO"`; escribir `en_deposito=true`, `asignacion_tipo=null`, `ubicacion_stock="deposito"`. Asignar a área (:174-180): solo escribir `computadoras.ubicacion` si el valor existe en `BE/models/Ubicacion.java` (`Ubicacion.valueOf` en try); si no, no escribirlo (el área queda en la ficha). Ajustar `BE/mapper/ComputadoraMapper.java:128-135` y `BE/mapper/ComputadoraListadoMapper.java:120-127` para clasificar "en depósito" por `en_deposito==true` en vez de `ubicacion=="DEPOSITO"`.
- Tests: `StockAsignacionesServiceTest` (devolver PC no pone `ubicacion`); test de mapper: PC con `en_deposito=true` y `ubicacion` de área previa → no se clasifica `AREA`.

**3.4 El agente no toca el estado de stock.** `BE/historial/ComputadoraHistorialReglas.java:186-188`: no poner `en_deposito=false` en el reporte del agente.
- Test en `TEST/historial/ComputadoraHistorialReglasTest.java`: reporte sobre PC con `en_deposito=true` lo conserva.

**3.5 Un solo generador de códigos.** Nuevo `BE/services/CodigoStockService.java` con `siguiente(String prefijo)`: máximo sobre `stock_fichas` + `computadoras.codigo_interno` + `perifericos_manuales.codigo_interno`, y salta ocupados (reusar `CodigoStockPc.siguiente` generalizando el regex a cualquier prefijo `[A-Z]{2,4}-\d+`). Reemplazar `StockAbmService.siguienteCodigo` (:489-532) y `ComputadoraService.resolverCodigoStock` (:612-650, conserva "si ya tiene código, devolverlo"). Cierra A6.
- Test `TEST/services/CodigoStockServiceTest.java`: máximo entre fuentes; PC-64 en computadoras y PC-10 en fichas → `PC-65`.

**3.6 Reglas (A8).** `inventario/firestore.rules:191-199`: `stock_fichas` y `movimientos_stock` → `allow write: if false;` (lectura igual).
- Verificar: el front no escribe esas colecciones directo: `rg -n "stock_fichas|movimientos_stock" inventario/inventario-front/src` sin escrituras de SDK.

**3.7** Verificación final del PR: `mvnw.cmd test`.

---

## PR4 — Bandejas de vinculación (rama `feat/stock-vinculacion-agente`)

**4.1 Modelo de sugerencia.** `BE/models/OrigenConciliacion.java`: agregar `SIN_VINCULAR`. Para ese origen `candidato_stock_uuid` puede ser null.

**4.2 ALTA_NUEVA con sugerencia.** `BE/services/ComputadoraHistorialService.java:147-151`: después de `aplicarHistorial` de la alta nueva, si `fuente=fichas` y existe al menos una ficha `tipo` DESKTOP/NOTEBOOK, `estado != BAJA/REEMPLAZADA`, sin agente vinculado (`computadora_ref` null o apuntando a una PC con `tiene_agente != true`) → crear `ConciliacionStock` `origen=SIN_VINCULAR`, `decision=PENDIENTE`, `agente_uuid`, `agente_hostname`, `agente_resumen` (marca, modelo, CPU, RAM). **Dedupe**: no crear si ya hay una `PENDIENTE` con el mismo `agente_uuid` (`ConciliacionStockRepository` nuevo `existePendientePorAgente(uuid)`). Aplicar el mismo dedupe a `MatchingIdentidadService.registrarConflicto` (:180-235).
- Tests nuevos `TEST/services/ComputadoraHistorialServiceReporteTest.java`: (a) alta nueva + ficha libre → 1 sugerencia; (b) segundo reporte → sigue 1; (c) sin fichas libres → 0.

**4.3 Endpoint de fichas libres.** `GET /api/stock/fichas-pc-sin-agente` en `BE/controller/StockController.java`: fichas DESKTOP/NOTEBOOK con el criterio de 4.2, con código, marca, modelo, descripción, estado, responsable.

**4.4 Vincular.** `POST /api/conciliaciones/{id}/vincular` body `{ codigo }` en `BE/controller/ConciliacionStockController.java`, método `vincular(id, codigo, usuario)` en `BE/services/ConciliacionStockService.java`:
- Si la ficha tiene `computadora_ref` a una PC sin agente → reutilizar la lógica de `confirmar` (:79-138) con stock = esa PC y agente = `agente_uuid` (la PC de stock queda canónica; la del agente con `ficha_reemplazada_por`).
- Si no tiene `computadora_ref` (venía de `perifericos_manuales`) → ficha `computadora_ref = agente_uuid`; `computadoras/{agente_uuid}.codigo_interno = codigo`; periférico de `ref_origen` marcado absorbido (`PerifericoManualRepository.marcarAbsorbidoPorAgente`).
- Registrar movimiento en `movimientos_stock` (`tipo=VINCULACION`). Marcar sugerencia `CONFIRMADA`.
- Solo ADMINISTRADOR (patrón `ComputadoraController.java:126-129`).
- Tests nuevos `TEST/services/ConciliacionStockServiceVincularTest.java`: las dos ramas + ficha ya vinculada a PC con agente → 409.

**4.5 Detectadas sin ingresar.** `GET /api/stock/pcs-sin-ficha`: `computadoras` con `tiene_agente=true`, sin `ficha_reemplazada_por`, cuyo uuid no está en ningún `computadora_ref` de `stock_fichas`. `POST /api/stock/pcs/{uuid}/registrar` body `{ estado: EN_DEPOSITO|ASIGNADA }` (admin): genera código con `CodigoStockService` (prefijo por `tipo_equipo`), crea ficha con `computadora_ref`, datos de la PC y responsable/área actuales si `ASIGNADA`; escribe `codigo_interno` en la PC; movimiento `tipo=ALTA`. Si la PC ya tiene código válido y libre, usarlo.
- Tests: registra asignada con responsable; PC ya vinculada → 409.

**4.6 Front.** `FE/api/conciliacionApi.js`: `vincularConciliacion(id, codigo)`, `fetchFichasPcSinAgente()`. `FE/api/stockApi.js`: `fetchPcsSinFicha()`, `registrarPcEnStock(uuid, estado)`. `FE/pages/ConciliacionesList.jsx`: pestañas nuevas **"Sin vincular"** (tarjeta con datos del agente + select de fichas libres + botón "Vincular") y **"Detectadas sin ingresar"** (tabla: hostname, marca/modelo, usuario, botón "Dar código" con elección En depósito/Asignada). Invalidar `['conciliaciones']` y `['stock']`. Corregir el fallback `?? 3` del badge en `FE/components/SidebarNav.jsx:38-39` a `?? 0`.
- Verificar: `cd inventario/inventario-front && npm run lint && npm run build`.

**4.7** Verificación final del PR: `mvnw.cmd test`.

---

## Verificación final y corte en prod

1. Por PR: `cd inventario && mvnw.cmd test` en verde.
2. Emulador (no prod): exportar prod (`gcloud firestore export`), importar en el emulador (puerto 8180, `.claude/launch.json` → `firestore-emu-inventario`, `backend-emulador`, `frontend-5174`).
3. `POST /api/admin/migracion/stock-fichas?dryRun=true` con `app.migration.stock-fichas.enabled=true`. Revisar informe: colisiones, omitidas, totales por ubicación (no debe quedar "Depósito …" fuera de `deposito`). Comparar contra `stock_computadoras` (códigos que cambiaron = efecto del backfill).
4. Corrida real en el emulador → `app.stock.fuente=fichas` → probar a mano:
   - Depósito muestra las mismas unidades que antes (contar por tipo).
   - Asignar PC-N a persona → devolver → reasignar a otra: la ficha refleja cada paso y la PC sigue apareciendo.
   - Simular reporte de agente nuevo (POST `/api/computadoras/reporte-agente` con bios nuevo) → aparece en "Sin vincular" una sola vez → vincular a una ficha → queda con código y hostname.
   - PC con agente sin código → "Detectadas sin ingresar" → "Dar código" → aparece en stock.
5. **Backup de prod (lo hace el usuario, obligatorio antes de la corrida real):**
   - Export completo a un bucket de GCS del mismo proyecto:
     `gcloud firestore export gs://<BUCKET>/backup-pre-stock-fichas-AAAAMMDD --project=<PROYECTO_PROD>`
   - Verificar que terminó: `gcloud firestore operations list --project=<PROYECTO_PROD>` (estado `SUCCESSFUL`) y que la carpeta existe en el bucket.
   - Este mismo export sirve para el ensayo del punto 2. No borrarlo hasta 30 días después del corte.
   - Requiere plan Blaze y rol `Cloud Datastore Import Export Admin` + escritura en el bucket.
6. Prod (lo hace el usuario): deploy PR1-PR4 con `fuente=legacy` → backup (punto 5) → dry-run → resolver colisiones → corrida real → `fuente=fichas` → redeploy backend → smoke test del punto 4.

### Rollback
- **Rápido (sin restaurar nada):** volver `app.stock.fuente=legacy` y redeployar el backend. La migración no modifica `perifericos_manuales`, `computadoras` ni `celulares`; solo crea `stock_fichas` y agrega `ficha_codigo` a `movimientos_stock`.
- **Completo:** borrar `stock_fichas` y restaurar con `gcloud firestore import gs://<BUCKET>/backup-pre-stock-fichas-AAAAMMDD --project=<PROYECTO_PROD>`. Ojo: el import sobrescribe los docs con el mismo id pero **no borra** los creados después del backup; por eso primero se borra `stock_fichas`.
- Después del PR3 con `fuente=fichas`, los escritores sí cambian `computadoras` (por ejemplo, `en_deposito` al devolver). Pasados unos días de operación, el rollback completo pierde esos cambios; preferir el rápido.

## Riesgos y mitigación

| Riesgo | Mitigación |
|---|---|
| Corte parcial vacía el depósito | Flag `app.stock.fuente`; migrar antes de cambiarlo; con `legacy` nada cambia |
| Migración pisa o pierde datos | Backup obligatorio en GCS antes de la corrida real; dry-run por defecto; colisiones no se escriben; rollback rápido por flag |
| Fichas mal clasificadas (celular `activo`, PC asignada sin responsable) | Informe de dry-run con `asignada_sin_responsable`; tests 2.8 |
| Cambiar mappers de asignacion_tipo rompe Computadoras | Tests de mapper en 3.3; probar listado de PCs en el emulador |
| Sugerencias duplicadas por reporte (hoy pasa) | Dedupe por `agente_uuid` en 4.2 |
| Fantasmas del backfill en `perifericos_manuales` entran a la migración | PR1 los lista; la migración omite periféricos cuyo id existe en `computadoras` (agregar al filtro de 2.6) |

## Pendientes relacionados

- **Incluidos**: backfill a colección equivocada, A5 (comentarios), A6 (códigos), A8 (reglas), C2 resto, M1/M5 (valores de depósito), dedupe de `registrarConflicto`, fallback `?? 3` del badge.
- **Quedan**: C3, C4, A7, M3, M2 (`NormalizacionStockService` — no correrlo; queda obsoleto tras el corte), infraestructura/seguridad (I-C1, I-C2, M6/M7), borrar `stock_computadoras` y fantasmas (manual, post-corte).
- **Actualizar `inventario/docs/pendientes.md`** al cerrar: marcar hecho "Mergear `feature/computadoras-reasignar-desde-deposito`" (ya en `main` por PR #9/#10) y "Decidir fuente de verdad"; `inventario/docs/planes/2026-11-27-fix-stock.md` dice "PROPUESTO" pero se implementó en `13520e1` → corregir estado.

## Preguntas abiertas

Ninguna.
