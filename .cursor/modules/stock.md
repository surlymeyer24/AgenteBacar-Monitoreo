# Módulo: Stock (proyección)

Slug: `stock`

## Qué es

Lista única de unidades de depósito: lee cada colección, proyecta los campos que la ficha ya tiene y completa `codigo_interno` con un merge de un solo campo.

## Dónde buscar

Colecciones (`inventario/src/main/resources/application.properties`):

- `computadoras`, `perifericos_manuales`, `celulares`, `camaras`, `televisores`, `routers`, `switches`, `access_points`

Modelos y `findAll`:

- `inventario/src/main/java/com/bacarsa/inventario/models/Computadora.java` — id de documento `uuid`, `tipo_equipo`, `serial_equipo`, `condicion`, `estadoActual`, `ubicacion`. Sin marca, sin modelo, sin fecha de ingreso.
- `inventario/src/main/java/com/bacarsa/inventario/models/PerifericoManual.java` — `tipo`, `cantidad`, `fabricante`, `numero_serie`, `fechaAlta`, `ubicacion`, `estadoActual`. Sin modelo.
- `inventario/src/main/java/com/bacarsa/inventario/models/Celular.java` — `marca`, `modelo`, `imei`, `estado`. Sin ubicación ni fecha.
- `inventario/src/main/java/com/bacarsa/inventario/models/Camara.java` — el campo `tipo` es el modelo. `marca`, `fechaAlta`, `ubicacion`, `estadoActual`. Sin serie.
- `inventario/src/main/java/com/bacarsa/inventario/models/Televisor.java` — `marca`, `modelo`, `numero_serie`, `estado`, `area`. Sin ubicación ni fecha.
- `inventario/src/main/java/com/bacarsa/inventario/models/Router.java` y `SwitchRed.java` — `marca`, `modelo`, `numero_serie`, `fechaAlta`, `ubicacion`, `estadoActual` y string `estado`. En el switch, `tipo` es managed/unmanaged.
- `inventario/src/main/java/com/bacarsa/inventario/models/AccessPoint.java` — `marca`, `modelo`, `estado`, `ubicacion`, `mac`. Sin serie ni fecha.
- `inventario/src/main/java/com/bacarsa/inventario/models/TipoEquipo.java` — `tipo` (`desktop` / `notebook`).
- `inventario/src/main/java/com/bacarsa/inventario/models/Estado.java` — `nombre`.
- `inventario/src/main/java/com/bacarsa/inventario/models/PerifericosFirestore.java` y `MonitorFirestore.java` — monitor anidado del agente. No entra.
- Repositorios `*Repository.findAll` de esas ocho colecciones.
- Patrón de escritura: `ComputadoraRepository.mergeUpdates` (`set` + `SetOptions.merge`).

Fuera de esta lista, para no tocarlos: `Nvr`, `Servidor`, `InternoIp`, `MaquinaTesoreria` y sus repositorios.

## Qué ver primero

1. `ComputadoraRepository.mergeUpdates` — el único patrón de escritura permitido.
2. Los ocho POJO de arriba — qué campo existe y cuál queda vacío.
3. `CatalogoBootstrapRunner` — `desktop`/`notebook` y tipos de periférico (`teclado`, `mouse`, `monitor`, `impresora`, `webcam`, `parlante`, `microfono`).
4. Un controller existente (`CelularController`, `@RequestMapping("/api/...")`) — estilo del GET nuevo.

## Qué tocar

- Código nuevo del módulo: DTO de proyección, servicio de lectura, backfill interno, `GET` (por ejemplo `/api/stock/unidades`).
- En cada POJO de las ocho colecciones: el campo `codigo_interno` (`@PropertyName("codigo_interno")`), para que un `set` posterior de la ficha no lo borre.
- En cada repositorio de esas colecciones: un método que haga `set` con merge de solo `codigo_interno`. En computadoras, reutilizar `mergeUpdates`.
- Test del backfill y del GET, sin emulador y sin Firestore real.

## Qué tocar (front — tipos / ubicaciones de alta)

- `inventario/inventario-front/src/components/stock/StockModals.jsx` — `ModalAlta`/`ModalEditar`: tipo con `useCatalogo('tipos_stock')`; ubicación con `useCatalogo('ubicaciones_stock')` (no `UBICACIONES_SUGERIDAS`).
- `inventario/inventario-front/src/constants/catalogosConfig.js` — entrada `ubicaciones_stock`.
- `inventario/src/main/java/.../bootstrap/CatalogoBootstrapRunner.java` — seed `ubicaciones_stock` (`deposito`).
- `StockAbmService.alta` — no crear en `stock_fichas` si la colección está vacía (mismo freno que ComputadoraService).
- `inventario/inventario-front/src/hooks/useCatalogo.js` — fallback de `tipos_stock` si la API falla; `resolverCodigoCatalogo` / `opcionesCatalogo` (opción extra con value exacto).
- `inventario/inventario-front/src/constants/tiposStock.js` — solo como fallback / labels; no es la fuente del select de alta.

## Qué tocar (fix auditoría 2026-11-27 — ubicación / normalización)

- `NormalizadorValoresStock` + test; aplicar en `FichaLectura.aDto` y `StockUnidadesService.aDto(StockFicha)`.
- `StockAbmService.modificar`: PCs → `ubicacion_stock` (no enum `ubicacion`); stock_fichas comentarios↔notas.
- `ProyeccionStock.desdeComputadora`: preferir `ubicacionStock`.
- Front: `StockModals.jsx` (diff en ModalEditar), `useCatalogo.js`, `DepositoTab.jsx` (label ubicación; estado ya normalizado en DTO).
- P-opc autorizado: en `ComputadoraRepository.documentToComputadora`, tolerancia si `ubicacion` no es enum válido (no reemplazar toda la PC).
- Docs: `docs/auditorias/`, `docs/planes/2026-11-27-fix-stock.md`, bloque post-auditoría en `docs/pendientes.md`.

## Qué tocar (spec obligatoria PC — desktop/notebook/computadora)

- `StockModals.jsx` `ModalAlta`/`ModalEditar`: campos `cpuModelo`, `ramTotalGb`, `discoResumen` obligatorios si el tipo es PC (`computadora`/`desktop`/`notebook`/`pc`/`laptop`).
- `AltaUnidadStockDTO` / `ModificarUnidadStockDTO`: mismos campos; en alta PC la API rechaza sin los tres; en modificar, si viene alguno se exigen los tres.
- `StockAbmService.alta` / `modificar`: persiste `especificacion_stock` (periféricos) o `especificacion_esperada` (computadoras) vía `EspecificacionStockMapper.toFirestoreMap`.
- `StockController.alta` / `modificar`: `400` con `{ "error": "..." }` ante validación (no 404/500).
- `ProyeccionStock` + `FichaLectura` + `UnidadStockDTO`: `descripcionCompleta` desde spec (`CPU · X GB RAM · disco`); expone `cpuModelo`/`ramTotalGb`/`discoResumen` para prefill de edición. Sin marca ni spec → fallback «PC Clon» solo legacy.
- `inventario-front/src/api/stockApi.js` — parsea `{ error }` del 400 para mensaje visible.
- Tests: `StockAbmServiceTest` (alta con/sin spec, modificar completa spec), `StockProyeccionTest` (spec sin inventar PC Clon).

## Qué NO tocar

- `StockAsignacionesService`, branch/PR fix depósito (reasignar-desde-deposito / PR #9/#10).
- Branch/feat `stock-spec` (spec obligatoria).
- Bajas, combos, importación, exportación (salvo lo listado arriba).
- Historial de computadoras y la rama `feature/computadoras-historial`.
- `inventario/public/assets` (build).
- NVR, servidores, internos IP, máquinas de tesorería, monitores anidados del agente.
- Métodos `set(entidad)` que reescriben el documento. El backfill no los usa.
- `firestore.rules`, secretos, CI, deploy, `README` (salvo pendientes/auditoría/plan).
- Colecciones y contratos del agente.
- Migración masiva de datos en Firestore prod.

## Dependencias

Este módulo usa: los `findAll` y el merge de un campo de las ocho colecciones.
Este módulo es usado por: nadie todavía. Stock 2 y Stock 4 quedan fuera.

## Rutas de este módulo

- `GET /api/stock/unidades` → `StockController.listar` → `StockUnidadesService.listar` (proyección en solo lectura)
- `GET /api/stock/unidades/{codigo}` → `StockController.obtenerPorCodigo` → `StockUnidadesService.obtenerPorCodigo`
- `POST /api/stock/unidades` → `StockController.alta` → `StockAbmService.alta` (alta en stock con cálculo de código y set+merge, historial en PC)
- `PATCH /api/stock/unidades/{codigo}` → `StockController.modificar` → `StockAbmService.modificar` (modificación parcial set+merge, diff en historial de PC)
- `POST /api/stock/unidades/{codigo}/baja` → `StockController.baja` → `StockAbmService.darDeBaja` (baja con motivo obligatorio, estado BAJA y registro en historial)
- Backfill interno: `CodigoInternoBackfillRunner` al arrancar (`app.stock.codigo-interno.backfill`, default activo) → `StockUnidadesService.backfill` → `CodigoInternoBackfill`
- Proyección: `ProyeccionStock`, ficha `FichaLectura`, DTO `UnidadStockDTO`
- Normalización lectura: `NormalizadorValoresStock` (estado/condición/ubicación) en `FichaLectura.aDto` y `StockUnidadesService.aDto(StockFicha)`
- DTOs ABM: `AltaUnidadStockDTO`, `ModificarUnidadStockDTO`, `BajaUnidadStockDTO`
- Merge de un campo / parcial: `actualizar(id, campos)` con `SetOptions.merge()` en los 8 repositorios (en computadoras `aplicarHistorial` y `mergeUpdates`)
- PC desde Stock: `ubicacion_stock` (no enum `ubicacion`); lectura tolerante en `ComputadoraRepository.documentToComputadora` si el enum es inválido
- Tests: `NormalizadorValoresStockTest`, `StockProyeccionTest`, `StockUnidadesServiceTest`, `StockAbmServiceTest`, `StockFichaDirectaServiceTest` (en memoria, sin emulador)

## Notas

- Prefijos: desktop/computadora `PC`, notebook `NB`, monitor `MON`, teclado `TEC`, mouse `MOU`, impresora `IMP`, webcam `WEB`, parlante `PAR`, microfono `MIC`, celular `CEL`, camara/camara_ip `CAM`, televisor `TV`, router `RTR`, switch `SW`, access point `AP`, telefono_ip `TEL`, otro y tipos de catálogo sin mapa `OTR`. Formato `PC-1`.
- El siguiente número es el máximo ya guardado de ese prefijo, más uno. Una ficha con código no se toca.
- Alta ABM: tipo vacío sigue rechazado; tipo desconocido del catálogo cae en `OTR` (no lanza). Entra solo `cantidad == 1` en periféricos manuales. Cantidad distinta o tipo vacío en proyección: no entra y el log nombra colección e id.
- `area` y `sitio` no se copian a ubicación. La MAC no es serie. La condición anidada en `especificacion_stock` no se copia.
- El backfill no es un endpoint. El GET no escribe.
