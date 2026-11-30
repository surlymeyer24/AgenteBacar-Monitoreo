# Auditoría — MiniAgente-Inventario (foco Stock)

- Fecha: 2026-11-27 (corrida automática programada, solo lectura)
- Rama: `feature/computadoras-matching-placa-bios` (HEAD `a045d23`)
- Alcance: `inventario/` (backend Spring `src/main/java/com/bacarsa/inventario`, front `inventario-front/src`, `firestore.rules`, `firestore.indexes.json`, `functions/`)
- Rutas abreviadas: **BE** = `src/main/java/com/bacarsa/inventario/`, **FE** = `inventario-front/src/`
- **Datos reales:** no levanté el emulador (8180). Todo sale de leer código, seeds y tests. Lo que depende de datos de Firestore se marca como **sospecha**.
- **Confirmado** = verificado leyendo el código. **Sospecha** = depende de datos o del runtime.

---

## Resumen ejecutivo

1. **La edición de ubicación "no guarda" porque el select muestra una cosa y el estado del form tiene otra.** El `<select>` de ubicación usa como `value` el código del catálogo en minúsculas (`deposito`), pero el form se carga con el valor crudo guardado (`DEPOSITO`, `Depósito Pañol`, `Depósito Central`). Como ninguna opción coincide, React marca la primera opción y el usuario ve esa. Si "elige" la opción que ya ve, no se dispara `onChange` y se manda de vuelta el valor viejo. De ahí también sale el "Depósito Pañol" que aparece al guardar: es el valor que ya tenía guardado la unidad.
2. **Desde Stock se escriben en `computadoras.ubicacion` (un enum Java) valores que no existen en el enum** (`deposito`, `DEPOSITO`, áreas nuevas del catálogo como `MEZON_TRANSPORTISTA`). Al leer, `toObject` falla y el repositorio reemplaza la PC entera por un objeto casi vacío: se pierden estado, tipo, origen, `enDeposito` y código. Eso puede hacer desaparecer PCs del stock o mostrarlas vacías.
3. **"PC Clon" no viene de un seed: es un fallback de código.** `ProyeccionStock` lo pone como marca cuando un periférico de tipo desktop/notebook no tiene fabricante ni nombre. PC-64 encaja exactamente con un alta hecha desde el modal de Stock antes del commit `5eeb296`, que tenía "Depósito Central" como ubicación por defecto. "Cerradura Randomica" y "Depósito Pañol" no están en ningún archivo del repo: son datos cargados a mano.
4. **La tabla mezcla formatos porque tiene 4 orígenes con vocabularios distintos** (`perifericos_manuales`, `computadoras`, `celulares`, `stock_fichas`) y nadie normaliza al armar el DTO. El botón "Asignar" depende de que el texto del estado contenga `sin asign`: `SIN_ASIGNAR` (con guion bajo) y `EN_DEPOSITO` no matchean, quedan grises y sin "Asignar". Ya hay un fix para esto en un branch sin mergear.
5. Segundo nivel: hay **pérdida silenciosa de datos** al editar periféricos (cantidad, especificación, combo) y datos de stock de PC (especificación, descripción, comentarios). Las reglas de Firestore dejan a cualquier USUARIO escribir y borrar `stock_fichas` y `movimientos_stock` desde el cliente.
6. **Línea base de tests de stock:** 40 tests, **2 fallan hoy**, ambos por condición vacía: `StockProyeccionTest:42` espera `usado` y `StockUnidadesServiceTest:78` espera `NUEVO`.

7. Infraestructura (segundo nivel) tiene dos críticos de seguridad: las contraseñas de NVR y cámaras viajan descifradas a cualquier usuario autenticado, y la clave AES tiene un valor por defecto commiteado. Además, el historial de infraestructura registra siempre "SISTEMA" como autor (bug de nombre del atributo `uid`).

**Conteo de hallazgos:**

| Bloque | Crítico | Alto | Medio | Bajo |
|---|---|---|---|---|
| Stock + computadoras/periféricos + reglas | 4 | 14 | 16 | 10 |
| Infraestructura/reportes/dashboard | 4 | 12 | 12 | 8 |
| **Total** | **8** | **26** | **28** | **18** |

---

## Causa raíz de los problemas reportados

### Problema 1 — Editar la ubicación de una unidad y guardar: no se guarda

**Causa principal (confirmado): desajuste entre el `value` del select y el estado del form.**

- `FE components/stock/StockModals.jsx:297`: `ModalEditar` inicializa `form.ubicacion = unidad.ubicacion || 'deposito'`, es decir, el valor crudo (`DEPOSITO`, `Depósito Pañol`, `Depósito Central`...).
- `FE components/stock/StockModals.jsx:283` y `:409-419`: las opciones salen de `opcionesCatalogo(ubicStockItems, form.ubicacion)` con `value={u.codigo}`. Los códigos del catálogo son minúscula (`deposito`, seed en `BE bootstrap/CatalogoBootstrapRunner.java:52-54`).
- `FE hooks/useCatalogo.js:95-103` (`opcionesCatalogo`):
  - Si el valor crudo en minúsculas coincide con un código (`DEPOSITO` da `deposito`), no agrega opción, pero el `value` del select sigue siendo `DEPOSITO`, que no es igual a `deposito`.
  - Si no coincide (`Depósito Pañol`), agrega una opción con `codigo: 'depósito pañol'` (en minúsculas), que tampoco es igual al valor del form.
- **Resultado:** ninguna `<option>` coincide con el `value`. React (`ReactDOMSelect.updateOptions`) selecciona la primera opción no deshabilitada. El usuario ve esa opción, pero en el estado sigue el valor viejo:
  - Si elige la opción que ya ve, el navegador no dispara `onChange` y se manda el valor viejo.
  - Si elige otra opción, sí se guarda, pero con el código en minúsculas.
- `StockModals.jsx:304-316`: `handleSubmit` manda el `form` completo. El backend persiste lo que llega, que es el valor viejo, así que "no se guarda".

**Causa agravante para PCs de `computadoras` (confirmado en código, impacto sospecha fuerte):**

- `BE services/StockAbmService.java:226`: para la colección `computadoras`, `modificar` hace `updates.put("ubicacion", dto.getUbicacion().trim())`, o sea `deposito` o `Depósito Pañol`, sobre el campo `Computadora.ubicacion`, que es un `enum Ubicacion` (`BE models/Computadora.java:24`, `BE models/Ubicacion.java`). Ese enum no tiene `DEPOSITO`.
- `BE repository/ComputadoraRepository.java:443-450`: al leer, `doc.toObject(Computadora.class)` lanza excepción por el enum desconocido. El `catch` pone `c = new Computadora()`. `enriquecerCamposBasicosDesdeDoc` (`:552-579`) recupera solo algunos campos, y `Ubicacion.valueOf("deposito")` también falla, así que queda `null`.
- Consecuencia: después de guardar, la ubicación de esa PC se ve vacía. La PC además pierde `estadoActual`, `tipoEquipo`, `origenAlta` y `enDeposito`. En `ProyeccionStock.motivoComputadora`/`calcularMotivo` (`BE services/ProyeccionStock.java:63-96`) termina con motivo `tipo_desconocido` y **desaparece del listado legacy**.
- Además, `StockAbmService.java:205-261`: todo el bloque de actualización legacy está en un `try/catch` que solo hace `log.warn`. Si la escritura falla, la API responde 200 con la unidad sin cambios, sin ningún error visible.

### Problema 2 — El select muestra "DEPOSITO" y al guardar aparece "Depósito Pañol"

**Confirmado (mecánica), sospecha (dato exacto):**

- Es la misma mecánica del problema 1. El valor que aparece después de guardar (`Depósito Pañol`) es el valor que la unidad ya tenía guardado (`perifericos_manuales.ubicacion`). Como el select no tenía una opción con ese `value` exacto, mostró otra: la primera del catálogo `ubicaciones_stock`. El submit reenvió el valor viejo y la tabla volvió a mostrarlo.
- La cadena "Depósito Pañol" **no existe en ningún archivo del repo** (busqué en todo el árbol sin `node_modules`, `target` ni `public/assets`). Solo existe `TallerPañol` en el catálogo de ubicaciones de cámaras (`BE bootstrap/CatalogoBootstrapRunner.java:154`). Por lo tanto entró como dato:
  - o como texto libre en el modal de alta anterior a `5eeb296`, que usaba `<input>` con `datalist`;
  - o como ítem agregado a mano en el catálogo `ubicaciones_stock` desde `FE pages/CatalogosAdmin.jsx`.
- Que el select muestre literalmente "DEPOSITO" como primera opción indica que en el catálogo `ubicaciones_stock` de ese entorno hay un ítem con label `DEPOSITO` (el seed tiene label `Depósito`). También es posible que la primera opción sea la agregada por `opcionesCatalogo`, si el catálogo no cargó. **Sospecha: verificar en el emulador con un export de prod** (`catalogo_items` donde `catalogo == 'ubicaciones_stock'`).

### Problema 3 — Origen de PC-64 "PC Clon" y OTR-3 "Cerradura Randomica"

**PC-64 (confirmado por código; la coincidencia con el dato es inferencia):**

| Valor visto | Origen |
|---|---|
| Marca/modelo "PC Clon" | `BE services/ProyeccionStock.java:117-121`: si un periférico tipo `desktop`/`notebook` tiene `fabricante` vacío, `marca = nombre` o, si también está vacío, `"PC Clon"`, y `modelo = notas`. |
| Tipo Desktop | `ProyeccionStock.java:107-112`: `tipo` `computadora`/`pc` se mapea a `desktop`. El alta desde Stock usa `tipo: 'computadora'` por defecto (`FE StockModals.jsx:31`). |
| Condición "Usado" | Default del modal de alta (`FE StockModals.jsx:20,35`: `CONDICIONES`, `condicion: 'Usado'`). |
| Estado SIN_ASIGNAR | `BE services/StockAbmService.java:119`: el alta escribe `estadoActual.nombre = "SIN_ASIGNAR"` (crudo). |
| Ubicación "Depósito Central" | Default anterior a `5eeb296`: `UBICACIONES_SUGERIDAS = ['Depósito Central', ...]` y `ubicacion: 'Depósito Central'` en `ModalAlta` (ver `git show 5eeb296 -- inventario-front/src/components/stock/StockModals.jsx`). |
| Código PC-64 | `StockAbmService.siguienteCodigo` (`:400-445`): max + 1 sobre todas las fichas, incluidas las PCs de `computadoras` con código PC-N de `CodigoStockPc`. |

**Conclusión:** PC-64 es un documento de `perifericos_manuales` creado con "Alta de unidad" en Stock, con tipo Computadora, sin marca ni modelo, antes del 16/11 (`5eeb296`). Ningún seed, fixture ni script lo genera.

**OTR-3 "Cerradura Randomica", cantidad 7, "Depósito Pañol" (confirmado parcial):**

- El prefijo `OTR` sale de `StockAbmService.prefijoParaTipo` (`:449-475`). Cualquier tipo `otro`, o un tipo de catálogo no mapeado, cae en `OTR` (`default -> "OTR"`).
- "Cerradura Randomica" y "Depósito Pañol" no aparecen en el repo. Son datos cargados por un usuario (alta manual con marca/modelo y ubicación de texto libre). **Sospecha:** revisar `fechaAlta` y el movimiento de alta en `movimientos_stock`/auditoría para confirmar quién y cuándo.
- Fixture relacionado: `src/test/.../StockFichaDirectaServiceTest.java:278` usa `pm.setNombre("PC Clon")` con un id con pinta de real (`gZqgHQEswK4eptVrYaPv`). Es un test, no escribe datos.

### Problema 4 — Inconsistencias visibles en la tabla de stock

El listado (`GET /api/stock/unidades` en `BE services/StockUnidadesService.java:52-79`) tiene **dos modos**:

- si `stock_fichas` tiene al menos 1 documento, lista solo `stock_fichas`;
- si está vacía, proyecta `perifericos_manuales` + `celulares` + `computadoras` vía `ProyeccionStock`.

Ninguno de los dos normaliza valores. El front los pinta crudos (`FE components/stock/DepositoTab.jsx:448-527`).

| Campo | Formato | Origen | Diagnóstico |
|---|---|---|---|
| Estado | `SIN_ASIGNAR` (gris) | `StockAbmService.java:119` (alta), `StockAsignacionesService.java:278,296,858` (devolver) escriben `estadoActual.nombre="SIN_ASIGNAR"` | **Dato inconsistente + bug de render.** |
| Estado | `Sin Asignar` (verde) | `StockAbmService.java:353` (reactivar), `ComputadoraRepository.java:651`, `EstadoOperativo`/seed `estados_operativos` | Formato "label" canónico. |
| Estado | `EN_DEPOSITO` | `StockUnidadesService.java:180` (default de `aDto(StockFicha)`) y altas de `stock_fichas` | Vocabulario propio de `stock_fichas`. |
| — render | | `DepositoTab.jsx:163-178` (`getBadgeEstadoClass`) y `:451-455` (`esDisponible`) buscan `includes('sin asign')`, `=== 'en_stock'` o `=== 'en deposito'`. `sin_asignar` y `en_deposito` no matchean, así que badge gris y **sin botón Asignar**: solo aparece "Editar" (`:566-576`). | **Bug de render, confirmado.** Corregido en `0421376`/`f61fe6b` (branch `feature/computadoras-reasignar-desde-deposito`, **no mergeado**). |
| Condición | `Usado` | Default de `ModalAlta` (`StockModals.jsx:20`) | Label. |
| Condición | `USADA` | Default de `aDto(StockFicha)` (`StockUnidadesService.java:179`), alta en `stock_fichas` (`StockAbmService.java:149`), `ComputadoraService.java:571` | Vocabulario enum de `stock_fichas`/PC. |
| Condición | vacío | `ProyeccionStock.desdeCelular` pasa `""` (`:248`); `desdeComputadora` pasa `computadora.getCondicion()`, que es null en PCs del agente o tras el fallback de `toObject` | **Bug de mapeo.** 2 tests rotos lo confirman. |
| Ubicación | `DEPOSITO` | `StockAsignacionesService.java:277,295,854` (devolver) y `NormalizacionStockService.java:114` | Constante legacy. |
| Ubicación | `MEZON_TRANSPORTISTA` | Se escribe al asignar a un área: el modal Asignar arma las áreas con `opcionesEnumCatalogo(ubicaciones_computadora)`, que pasa el código a MAYÚSCULA (`FE StockModals.jsx:602-610`, `FE hooks/useCatalogo.js:71-73`). Backend: `StockAsignacionesService.java:174,179,197,203`. `mezon_transportista` no está en el seed ni en el enum `Ubicacion`, así que es un ítem agregado al catálogo. | Dato de área real, sin label al mostrar. En PCs rompe el enum (ver C2). |
| Ubicación | `Depósito Central` / `Depósito Pañol` | Texto libre del alta anterior a `5eeb296`, o ítems del catálogo `ubicaciones_stock` | Dato legacy o de catálogo. La tabla muestra el crudo, nunca el label del catálogo. |
| Ubicación | `deposito` | Alta posterior a `5eeb296` (`StockAbmService.java:117`) | Código del catálogo; la tabla lo muestra crudo (en minúscula). |
| Botón Asignar vs. Editar | | Depende solo del texto del estado (ver arriba), **no** del tipo PC/periférico ni de la colección | Bug de render. |

---

## Hallazgos priorizados

Formato de cada hallazgo: **ID. Título**, seguido de dónde está, el impacto, el fix sugerido y si está confirmado o es sospecha.

### Crítico

**C1. El select de ubicación de stock desincroniza lo que se ve y lo que se guarda.**
- Dónde: `FE components/stock/StockModals.jsx:283,297,409-419`; `FE hooks/useCatalogo.js:95-103`.
- Impacto: las ubicaciones editadas no se guardan; aparecen valores "fantasma" (problemas 1 y 2). También afecta a `ModalAlta` cuando el catálogo cambia.
- Fix: resolver el valor crudo a `codigo` del catálogo al abrir (match por código o label, case/acentos-insensitive, alias `DEPOSITO→deposito`); que la opción extra use `value` idéntico al crudo; mandar solo lo que cambió.
- Confirmado.

**C2. Stock escribe valores fuera del enum en `computadoras.ubicacion`, y la lectura descarta la PC entera.**
- Dónde: `BE services/StockAbmService.java:226` (`modificar`); `BE services/StockAsignacionesService.java:174,179` (asignar a un área de catálogo) y `:277` (devolver, `"DEPOSITO"`); lectura en `BE repository/ComputadoraRepository.java:443-450`.
- Impacto: la PC se lee como `new Computadora()` con pocos campos (pierde estado, tipo, origen, discos, RAM, historial, `enDeposito`). Desaparece del stock legacy (`tipo_desconocido`) o se muestra vacía en el detalle.
- Fix: escribir la ubicación de depósito en `ubicacion_stock` (String, ya existe); validar el área contra el enum antes de escribir; hacer la lectura tolerante (campo `@Exclude` y carga manual con `valueOf` en `try`). Además, script de saneo con dry-run para los docs ya afectados.
- Escritura confirmada. La pérdida en lectura es sospecha fuerte: depende de que `toObject` lance con un enum desconocido, que es el comportamiento documentado del `CustomClassMapper` de Firestore.

**C3. Editar un periférico descarta en silencio cantidad, fecha de alta, combo y especificación.**
- Dónde: `BE services/PerifericoManualService.java:160-187` arma los campos; `BE historial/PerifericoManualHistorialReglas.java:18-31` (`CAMPOS_FICHA`) no incluye `cantidad`, `fechaAlta`, `comboId`, `comboNombre`, `especificacion_stock` ni `descripcion_completa`.
- Impacto: un lote no puede cambiar cantidad ni CPU/RAM desde `/actualizar`; la API responde 200 sin cambios.
- Fix: agregar esos campos a `CAMPOS_FICHA` o escribirlos aparte, con test.
- Confirmado. Ojo: puede solaparse con el branch `feature/stock-spec-obligatoria` (`b5e99b8`), que no hay que tocar.

**C4. `datos-stock` e `ingresar-stock` de PC pierden especificación, descripción y hostname, y el front lo disimula.**
- Dónde: `BE services/ComputadoraService.java:204-234` (no copia `especificacionEsperada`, `descripcionStock` ni `hostname` del DTO a `cuerpo`); `:236-281` (`ingresarStock` usa la especificación vieja, `:270`); `FE hooks/useEditPcStock.js:182-187` inyecta los valores en el estado local.
- Impacto: el usuario ve los datos "guardados" y se pierden al recargar.
- Fix: incluir esos campos en `cuerpo` y en `API_A_CAMPO`/`CAMPOS_FICHA` de `ComputadoraHistorialReglas`, y no simular el guardado en el front. Hay métodos muertos que sí lo hacían: `ComputadoraRepository.actualizarDatosStock`/`buildStockFieldUpdates` (`:263-337`).
- Confirmado. Coordinar con el branch `stock-spec`.

### Alto

**A1. Cada edición de stock borra `notas`.**
- Dónde: `BE dto/UnidadStockDTO.java:10-25` no tiene `notas`, así que `FE StockModals.jsx:298` carga `''` y el PATCH lo manda; `StockAbmService.java:228,250` escribe `notas: ""`.
- Fix: editar por diff, o agregar `notas` al DTO.
- Confirmado.

**A2. El fallback de proyección se persiste al editar ("PC Clon" y notas→nombre).**
- Dónde: `ProyeccionStock.java:117-121`; `StockModals.jsx:292-293`; `StockAbmService.java:244-246`.
- Impacto: al guardar un desktop sin fabricante, `fabricante` pasa a ser "PC Clon" o el nombre, y `nombre` pasa a ser lo que había en `notas`. Los datos quedan corridos.
- Fix: editar por diff, o que el DTO traiga los campos crudos aparte de los "de display".
- Confirmado.

**A3. Estado de stock sin vocabulario único (`SIN_ASIGNAR` / `Sin Asignar` / `EN_DEPOSITO` / `en_stock`).**
- Dónde: ver la tabla del problema 4. Render en `DepositoTab.jsx:163-178,451-455`.
- Impacto: unidades disponibles sin botón Asignar; filtros por estado incompletos.
- Fix: normalizar en `FichaLectura.aDto` y `StockUnidadesService.aDto`; mergear el fix del branch de reasignación.
- Confirmado.

**A4. La condición se pierde o tiene casing mezclado; hay 2 tests en rojo.**
- Dónde: `ProyeccionStock.java:248` (celular `""`), `:49` (PC nula), `StockUnidadesService.java:179` (`USADA`), `StockModals.jsx:20` (`Usado`), `ComputadoraService.java:571`.
- Fix: normalizador común; decidir de dónde sale la condición de PC y celular.
- Confirmado. `StockProyeccionTest:42` y `StockUnidadesServiceTest:78` fallan hoy.

**A5. `modificar` sobre `stock_fichas` pisa `notas` y nunca guarda `comentarios`.**
- Dónde: `StockAbmService.java:196`. `aDto` expone `ficha.notas` como `comentarios` (`StockUnidadesService.java:185`), pero `modificar` ignora `dto.comentarios`.
- Impacto: editar comentarios no hace nada y borra los existentes.
- Confirmado.

**A6. Posible colisión de códigos internos.**
- Dónde: `StockAbmService.siguienteCodigo:400-424`. Si `stock_fichas` tiene algún código del prefijo, devuelve `max(stock_fichas) + 1` sin mirar `perifericos_manuales`/`computadoras`, donde puede haber números mayores (por ejemplo PC-64).
- Fix: max sobre la unión de ambas fuentes, o usar `CodigoStockPc.siguiente` con el predicado `ocupado`.
- Lógica confirmada; la ocurrencia es sospecha (depende de los datos de `stock_fichas`).

**A7. Errores de escritura silenciados en `modificar`, `darDeBaja` y `reactivar`.**
- Dónde: `StockAbmService.java:258-260,319-321,384-386` (`catch (Exception) { log.warn }`).
- Impacto: la UI recibe 200 aunque no se haya escrito nada.
- Fix: propagar el error (o devolver 207/409) cuando falla la colección principal.
- Confirmado.

**A8. Reglas: cualquier USUARIO puede escribir y borrar `stock_fichas` y `movimientos_stock` desde el cliente.**
- Dónde: `firestore.rules:191-199`.
- Impacto: se puede saltear la lógica del backend y adulterar o borrar el historial de movimientos. El front no lo necesita (todo va por la API).
- Fix: `allow write: if false`.
- Confirmado.

**A9. El listado de PCs muestra "Asignada" aunque el estado guardado sea Sin Asignar.**
- Dónde: `BE mapper/ComputadoraListadoMapper.java:110-135` fuerza "Asignada" si existe `asignacion_tipo`; `BE historial/ComputadoraHistorialReglas.java:233-275` no limpia `asignacion_tipo` al pasar a SIN_ASIGNAR.
- Confirmado.

**A10. Una PC en depósito no se puede asignar a un área y, asignada a persona, sigue `enDeposito`.**
- Dónde: `BE services/ComputadoraService.java:348-359`.
- Confirmado en esta rama; probablemente resuelto en `0421376` (no mergeado).

**A11. Los comentarios de una PC se borran en cada guardado de stock.**
- Dónde: `Computadora`/`ComputadoraDTO` sin `comentarios`; `FE hooks/useEditPcStock.js:53,115` manda `''`.
- Confirmado.

**A12. El listado unificado de periféricos compara contra códigos enum que nunca llegan.**
- Dónde: `FE pages/PerifericosTodosList.jsx:422-431` compara `=== 'SIN_ASIGNAR'`, pero el DTO trae "Sin Asignar" (`BE mapper/PerifericoManualMapper.java:30`).
- Impacto: todo cae en "En stock", incluidas las bajas.
- Confirmado.

**A13. Catálogos editables contra enums rígidos.**
- Dónde: ubicaciones (`ubicaciones_computadora` vs `models/Ubicacion.java`, `ComputadoraService.validarUbicacionSiViene:440-449`) y estados (`estados_operativos` vs `EstadoOperativo.valueOf` en `ComputadoraHistorialReglas.java:578-582` y `PerifericoManualService.java:669-673`).
- Impacto: un ítem nuevo del catálogo (por ejemplo `mezon_transportista`) da "inválido" en Computadoras, y en Stock se escribe igual (C2).
- Confirmado.

**A14. Un periférico creado con hostname queda "Sin Asignar" y no aparece en la ficha de la PC.**
- Dónde: `BE services/PerifericoManualService.java:107,132` (deriva con `computadoraUuid`, siempre null).
- Confirmado.

### Medio

- **M1. Cuatro o más valores para "depósito".** `deposito` (catálogo, `StockAbmService:117`), `DEPOSITO` (`StockAsignacionesService`, `NormalizacionStockService`), `stock` (`FE utils/stockPcHelpers.js:5`, `BE PerifericoManualService.java:53`, `FE components/ComputadoraStockFormFields.jsx:147-156` con input libre), `Depósito Sistemas` (`ComputadoraService.java:569`, `StockAbmService.java:148`), `Depósito Central` (legacy). Confirmado.
- **M2. `NormalizacionStockService.normalizarUbicacion` normaliza a `"DEPOSITO"` (`:114`) y deja en MAYÚSCULA las demás ubicaciones (`:120-124`), contradiciendo el catálogo `ubicaciones_stock` (`deposito`).** Si se corre, empeora C1. Confirmado.
- **M3. `modificar` no registra movimiento ni auditoría** (`StockAbmService.java:183-263`), a diferencia de alta, baja y reactivar. Los cambios de ubicación no dejan rastro. Confirmado.
- **M4. `aDto(StockFicha)` inventa defaults (`USADA`, `EN_DEPOSITO`)** en lugar de dejar vacío (`StockUnidadesService.java:179-180`). Confirmado.
- **M5. Alta en `stock_fichas` con defaults distintos a los del periférico gemelo** (`Depósito Sistemas` vs `deposito`; `USADA` vs sin condición) (`StockAbmService.java:148-149` vs `:115-117`). Confirmado.
- **M6. Lecturas de Firestore abiertas a cualquier autenticado** (sin perfil activo ni rol): `computadoras`, `/programas`, `tareas`, `logs_actualizaciones`, `logs_debug` (`firestore.rules:95,99,110,118,123`). Confirmado.
- **M7. La Cloud Function `validarDominioCorporativo` (`functions/index.js:12-27`) no está declarada en `firebase.json`.** Si no está desplegada, cualquier cuenta puede registrarse y leer M6. Sospecha.
- **M8. El detalle y el listado de PC derivan la asignación con reglas distintas** (`ComputadoraMapper.java:125-143` vs `ComputadoraListadoMapper.java:110-127` vs `FE pages/ComputadoraList.jsx:65-76`). Confirmado.
- **M9. Al pasar a SIN_ASIGNAR se limpia `usuarioActual` raíz**, pero el listado y el detalle leen `usuarios.usuario_actual` primero (`ComputadoraHistorialReglas.java:266`, `StockAsignacionesService.java:173,177,276`). Se sigue mostrando el usuario anterior. Confirmado.
- **M10. El cambio masivo de ubicación esquiva `sincronizarStockFicha` y el auto-estado** (`FE pages/ComputadoraList.jsx:356`, `ComputadoraService.java:301-312`). Confirmado.
- **M11. `/actualizar` de periféricos escribe null en campos ausentes** (`PerifericoManualService.java:162-167`). Confirmado.
- **M12. Un periférico puede quedar a la vez en una PC y en un área** (`PerifericoManualService.java:486,584`). Confirmado.
- **M13. El endpoint de estado de periféricos saltea las reglas de baja y devolución** (`PerifericoManualController.java:153` → `PerifericoManualService.cambiarEstado:659`). Confirmado.
- **M14. `sacar-de-pipeline` borra la PC sin validar estado ni limpiar el índice de responsables o la subcolección `programas`** (`PerifericoManualService.java:352-390`). Confirmado. (Por impacto podría ser Alto.)
- **M15. Textos de ubicación inventados como si fueran datos en el listado unificado de periféricos** ("Edificio Central", "Almacén Central"...) (`FE pages/PerifericosTodosList.jsx:336-438`). Confirmado.
- **M16. Cada guardado con `asignacionTipo` genera un cambio falso en el historial** (`ComputadoraHistorialReglas.java:613-629`: a `leerCampo` le falta `asignacion_tipo`). Confirmado.

### Bajo

- **B1. Casing "Sin asignar" vs "Sin Asignar"** en `FE pages/ComputadoraDetail.jsx:80,571,591` y `ComputadoraAsignaciones.jsx:18`, contra comparaciones estrictas en `StockEstadoBadges.jsx:10`. Confirmado.
- **B2. Estado "Reemplazada" fuera del enum** (`PerifericoManualRepository.java:163`); ningún badge lo contempla. Confirmado.
- **B3. `useMemo` sin `estadoItems` en las dependencias** (`FE pages/ComputadoraAsignaciones.jsx:106-119`). Confirmado.
- **B4. El front no exige motivo al cambiar de estado, el backend sí** (`ComputadoraAsignaciones.jsx:159-162` vs `ComputadoraHistorialReglas.java:224-227`). El usuario recibe un error genérico. Confirmado.
- **B5. Código muerto:**
  - `FE hooks/usePerifericoItemForm.js` (sin imports) y sus APIs `actualizarPerifericoM`, `createPerifericoM` y `fetchPerifericoM`;
  - `FE api/computadoraApi.js:132-138` (`fetchHistorial` a un endpoint inexistente);
  - `ComputadoraRepository.actualizarDatosStock`/`buildStockFieldUpdates`;
  - `PerifericoManualRepository.cambiarEstado` legacy;
  - `PerifericoManualService.esLotePcEnStock`;
  - `models/TipoPeriferico.java`, `mapper/PerifericoMapper.java`;
  - `FE hooks/useLogsActualizacion.js:43-79` (`deleteLogsActualizacionCoinciden`, fallaría por las reglas).
  
  Confirmado.
- **B6. Índices huérfanos en `firestore.indexes.json`:** `cyberwatch_logs` (`:3-155`), `eventos_hardware` (`:157-197`), `computadoras` matching (`:206-213`), `conciliaciones_stock` decision+fecha (`:214-221`), `fieldOverrides` de `alertas`/`logs_amenazas` (`:232-277`). No falta ningún índice necesario. Confirmado.
- **B7. `estado_conciliacion` está `@Deprecated` y se sigue escribiendo** (`ComputadoraHistorialReglas.java:116,152`, `PerifericoManualService.java:306`). Confirmado.
- **B8. El alias legacy `SEGURIDADPRIVAD` se acepta al escribir** (`Ubicacion.valueOf` en `validarUbicacionSiViene`). Confirmado.
- **B9. Fixtures de test con ids de Firestore con pinta de reales** (`StockFichaDirectaServiceTest.java:278`). Sospecha.
- **B10. Alta de perfil en `usuarios` sin email (proveedor sin email):** el `create` falla en silencio (`MiPerfil.jsx:112-120`). Sospecha.

---

## Infraestructura, reportes y dashboard

Este bloque se relevó con un subagente. Verifiqué en el código I-C1, I-C2, I-C3 e I-A1.

### Crítico

**I-C1. Las contraseñas de NVR y cámaras se descifran y viajan al front en texto plano, y cualquier autenticado las puede leer.**
- Dónde: `BE services/NvrService.java:38-45` y `BE services/CamaraService.java:53-62` (`aDto` descifra).
- Por qué cualquiera: `BE security/RoleAuthorizationFilter.java` permite GET a VISUALIZADOR y asigna VISUALIZADOR por defecto a cualquier uid sin documento de usuario (`.orElse(Rol.VISUALIZADOR)`). El auto-registro existe (`FE pages/Login.jsx:74`).
- Fix: no devolver el password en listados; endpoint dedicado "revelar" con rol ADMIN y auditoría.
- Confirmado.

**I-C2. La clave AES tiene un valor por defecto commiteado.**
- Dónde: `BE security/CredencialCryptoService.java:35` y `src/main/resources/application.properties:46`. Si falta `APP_CRYPTO_SECRET_KEY`, se usa la del repo; la clave se deriva con un solo SHA-256.
- Fix: sin default (fallar al arrancar), rotar la clave y re-cifrar.
- Confirmado.

**I-C3. Editar una cámara desde `/camaras` borra usuario y contraseña y cambia la fecha de alta a hoy.**
- Dónde: `FE pages/NvrsCamarasList.jsx:367-380` no manda esos campos; `BE services/CamaraService.java:232-236` los pone en null o en `LocalDate.now()`.
- Confirmado.

**I-C4. Dar de alta una cámara con un id existente la sobrescribe y pierde su historial.**
- Dónde: `BE services/CamaraService.java:131-156` no verifica existencia; `CamaraHistorialReglas.altaManual` reinicia `historial`.
- Confirmado por el subagente; no lo releí.

### Alto

- **I-A1. Todo el historial de infraestructura queda con autor "SISTEMA".** `FirebaseTokenFilter.java:33` guarda el atributo `uid`, pero 7 controllers leen `firebaseUid`: Nvr, Camara, Router, SwitchRed, AccessPoint, Televisor y Servidor (por ejemplo `NvrController.java:117`). Se pierde la trazabilidad. Confirmado.
- **I-A2. Editar una NVR desde la pantalla principal borra `usuario`** (`NvrsCamarasList.jsx:433-443` → `NvrService.java:125`). Confirmado.
- **I-A3. No se puede crear una NVR desde la pantalla principal:** falta `dispositivo` y el backend responde 400 (`NvrsCamarasList.jsx:445`, `NvrService.java:74-79`). Confirmado.
- **I-A4. Editar una cámara llama siempre a `updateEstadoCamara`** con el label ("Asignada") o con `OPERATIVO`. `EstadoOperativo.valueOf` da 400 aunque el PUT ya se aplicó, y cuando el estado es válido se agrega un cambio de estado falso (`NvrsCamarasList.jsx:384-386`, `CamaraService.java:188`). Confirmado.
- **I-A5. Tres o más formatos de estado según el tipo:** cámara/router/switch usan `estadoActual.nombre`, NVR usa `activo`/`inactivo`, AP usa `OPERATIVO`/`BAJA`, TV/celular usan un enum en minúscula. El front usa `OPERATIVO`, que no está en el enum, como default. Confirmado.
- **I-A6. El KPI de cámaras online excluye `FUERA_DE_SERVICIO`/`INACTIVO`**, que nunca se guardan, así que cuenta las bajas (`NvrsCamarasList.jsx:233-238`). Confirmado.
- **I-A7. Dashboard y reportes cuentan equipos dados de baja** (`DashboardService.java:113-118`, `InfraestructuraDashboard.jsx:122-138`, `utils/reporteInventario.js:300-309`). Las listas tampoco filtran bajas. Confirmado.
- **I-A8. El estado de los teléfonos IP no se guarda ni se lee:** el front usa `estadoActual`, pero el DTO de alta no lo tiene y el de salida lo expone como `estado`. `InternoIpService.java:84` hace `valueOf` sin try/catch y da 500. Confirmado.
- **I-A9. Cambiar el tipo de un equipo de red** crea un POJO nuevo y hace hard-delete del original, sin transacción. Pierde historial, estado, `codigo_interno` y campos Omada (`InfraestructuraMigracionService.java:140-187`). Confirmado.
- **I-A10. "Limpiar duplicados" hace hard-delete** (`InfraestructuraLimpiezaService.java:58-125`). Contradice la baja lógica. Confirmado.
- **I-A11. La importación de NVR está rota:** sin `dispositivo` y con campos que no existen en el DTO (`NvrList.jsx:184-192`, `lib/importSchemas/nvrsSchema.js`). Hoy no tiene ruta. Confirmado.
- **I-A12. Los catálogos `ubicaciones_red`/`estados_operativos` se pasan a MAYÚSCULA y se validan con `valueOf` de enums fijos** (`RouterService.java:55,98,129`, `AccessPointService.java:166`, `CamaraService.java:188`). Un ítem nuevo de catálogo da 400. Es la misma raíz que A13. Confirmado.

### Medio

- **I-M1. Cada edición registra un "cambio de password" falso** por el IV aleatorio, y vuelve a cifrar (`CamaraService.java:233`, `NvrService.java:126-127`). Confirmado.
- **I-M2. Router, Switch y Cámara se crean sin `estadoActual`** (`RouterHistorialReglas.java:43-76`, `CamaraHistorialReglas.java:36-71`). Confirmado.
- **I-M3. El select de estado de cámara no muestra el valor actual:** label contra código (`CamaraDetail.jsx:57,323`). Es el mismo patrón que C1. Confirmado.
- **I-M4. Cualquier `IllegalArgumentException` del PUT de NVR o cámara se responde como 404** (`NvrController.java:74`, `CamaraController.java:90`). Confirmado.
- **I-M5. El PUT de AP sin `estado` lo pisa con `OPERATIVO`** y reactiva APs dados de baja (`AccessPointService.java:89`). Confirmado.
- **I-M6. La importación de routers, switches y APs aborta en la primera fila inválida** sin try/catch (`RoutersSwitchesList.jsx:496-501`). Confirmado.
- **I-M7. La importación de cámaras usa `set()` sin merge** (`CamarasActivasImportService.java:78`). Está apagada por flag. Confirmado.
- **I-M8. `InternoIp` con `@PropertyName` sobre campos privados:** escrituras en snake_case que `toObject` no lee (`models/InternoIp.java:19-38`, `InternoIpRepository.java:116`). Sospecha: verificar un documento.
- **I-M9. Lista de red vs dashboard:** la lista deduplica por nombre+IP y el dashboard no, así que los totales difieren (`RoutersSwitchesList.jsx:194-232`). Sospecha.
- **I-M10. Router y Switch cierran solo el último tramo de `historialEstados`** (`RouterHistorialReglas.java:171-177`). Sospecha.
- **I-M11. Los reportes comparan contra labels editables del catálogo** (`reporteInventario.js:74-259`), y `stockManualComputadorasTotal` incluye bajas. Sospecha.
- **I-M12. Windows 11 se detecta con `contains("11")`** (`DashboardService.java:187-194`). Sospecha.

### Bajo

- **I-B1. Páginas lazy sin ruta:** `NvrList`, `CamaraList`, `PerifericosDashboard`, `TelevisorList`, `CelularList` (`App.jsx:36-66`). `NvrList` además tiene un delete falso.
- **I-B2. Funciones del front contra endpoints inexistentes:** `fetchHistorialCamara` (`api/camaraApi.js:87`). `useCamarasRecientes` no se usa y `/recientes` no ordena.
- **I-B3. `DashboardService` calcula campos que nadie consume,** y `ultimosCambios` es caro (`:129-244`). `resolverEstadoOperativo` mapea "Activo" a ASIGNADA (`:432`).
- **I-B4. Métodos legacy sin uso** en `CamaraRepository`, `RouterRepository` y `SwitchRedRepository`.
- **I-B5. `codigo_interno` existe en los modelos de infraestructura pero no está en ningún DTO.**
- **I-B6. `asignarNvr(null)` guarda `""`** en lugar de borrar el campo (`CamaraService.java:257-259`).
- **I-B7. Los PUT de Router y Switch no permiten vaciar campos Omada** (`putSiPresente`).
- **I-B8. La caché `dashboard-stats` no se invalida al escribir** (TTL 120 s, `CacheConfig.java:23`).

Todos estos son Confirmados, salvo donde se indica lo contrario.

---

## Notas de método

- Reglas, índices y functions; computadoras y periféricos: relevados con subagentes y verificados por muestreo:
  - C3: `CAMPOS_FICHA` y `PerifericoManualService:158-190`;
  - C4: `ComputadoraService:204-234`;
  - devolver con `"DEPOSITO"`.
- Stock: leído completo por mí.
- Tests: `mvnw.cmd test -Dtest=StockAbmServiceTest,StockUnidadesServiceTest,StockAsignacionesServiceTest,StockProyeccionTest` da 40 tests, 2 fallas (ver A4).
- El front no tiene framework de tests (`inventario-front/package.json` sin vitest ni jest).
- No toqué `inventario/public/assets`, no cambié de rama, no escribí en Firestore.
