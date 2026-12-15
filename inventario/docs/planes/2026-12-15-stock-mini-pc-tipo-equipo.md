# Fix: Mini PC cargada desde Stock se ve como "Computadora / Desktop"

## Context
En Stock, el form de PC (select "Tipo de equipo", catálogo `tipos_equipo`: Desktop / Notebook / Mini PC) guarda `tipoEquipo = "mini_pc"` en la computadora, pero la ficha de stock (`stock_fichas`, fuente de verdad en prod) se crea con `tipo = "DESKTOP"` (todo lo que no es notebook colapsa a DESKTOP) y no guarda el subtipo. `StockUnidadesService.aDto` llena `tipoEquipo` con `ficha.tipo`, así que Depósito muestra "Computadora" + "Desktop" y el filtro "Mini PC" no la encuentra.

El front ya soporta Mini PC (`DepositoTab.jsx`: familia `pcs` incluye `mini_pc`, `formatTipoEquipo` devuelve "Mini PC", filtro usa `u.tipoEquipo`). El arreglo es solo backend.

**Decisión del usuario:** solo altas/ediciones de acá en adelante; las existentes se corrigen editándolas a mano (al editar la PC desde Stock se re-sincroniza el subtipo, ver paso 3).

## Objetivo / criterios de aceptación
- Una PC ingresada a stock con tipo de equipo Mini PC aparece en Depósito con columna Tipo "Computadora" y Tipo de equipo "Mini PC", y la encuentra el filtro "Mini PC".
- Editar el tipo de equipo de una PC en depósito actualiza el subtipo de su ficha.
- Desktop y Notebook se siguen viendo igual que hoy; `ficha.tipo` sigue siendo DESKTOP/NOTEBOOK y los códigos siguen siendo PC-N / NB-N.

## Fuera de alcance
- Corregir fichas existentes (sin migración/backfill).
- Fuente `legacy` (`ProyeccionStock.desdeComputadora` nunca setea `tipoEquipo`; ahí una mini_pc además cae en `tipo_desconocido`). No se usa en prod.
- `labelTipoStock(unidad.tipo)` en `StockModals.jsx` / `ModalDetalleHistorial.jsx` (seguirán diciendo "Desktop").
- Alta por modal "Alta de unidad" (catálogo `tipos_stock`) y `NormalizacionStockService`.
- No tocar `inventario/public/assets`.

## Enfoque
Agregar a `StockFicha` un campo `tipoEquipo` (Firestore `tipo_equipo`) con el subtipo crudo de la PC. `tipo` queda como categoría (DESKTOP/NOTEBOOK) para no romper `esTipoPcStock`, `prefijoParaTipo`, lotes, etc. `aDto` prioriza `tipo_equipo` y cae a `tipo` si está vacío (fichas viejas quedan igual que hoy).
Descartado: guardar `tipo = "MINI_PC"` → rompe `esTipoPcStock`/`prefijoParaTipo` (cae en OTR) y todo lo que asume DESKTOP/NOTEBOOK.

## Pasos
1. **Modelo** — `inventario/src/main/java/com/bacarsa/inventario/models/StockFicha.java`: agregar debajo de `tipo`
   ```java
   /** Subtipo de PC tal como viene del catálogo tipos_equipo (ej. mini_pc). Null fuera de PCs. */
   @Getter(onMethod_ = @PropertyName("tipo_equipo"))
   @Setter(onMethod_ = @PropertyName("tipo_equipo"))
   private String tipoEquipo;
   ```
   Verificar: `cd inventario; .\mvnw.cmd -q compile`.

2. **Ingreso a stock** — `inventario/src/main/java/com/bacarsa/inventario/services/ComputadoraService.java`, `registrarFichaStockIngreso(...)` (~línea 685): después de armar/obtener `ficha` (en el bloque común donde se hace `ficha.setEstado(...)`, ~línea 730), agregar `ficha.setTipoEquipo(blankToNull(tipoEquipo) != null ? tipoEquipo.trim() : null);` — así aplica tanto a ficha nueva como a reingreso. No tocar el `.tipo(...)`.
   Ídem en `inventario/src/main/java/com/bacarsa/inventario/services/VinculacionStockService.java`, `crearFichaAsignada` (~línea 321): agregar `.tipoEquipo(tipoEquipo != null && !tipoEquipo.isBlank() ? tipoEquipo.trim() : null)` al builder.
   Verificar: compila.

3. **Edición desde depósito** — mismo `ComputadoraService.java`, `sincronizarFichaDatosStock` (~línea 254): agregar
   ```java
   if (dto.getTipoEquipo() != null) {
       ficha.setTipoEquipo(dto.getTipoEquipo().isBlank() ? null : dto.getTipoEquipo().trim());
   }
   ```
   (Esto también permite corregir a mano las Mini PC existentes.)

4. **Lectura** — `inventario/src/main/java/com/bacarsa/inventario/services/StockUnidadesService.java`, `aDto` (línea 225): reemplazar por
   ```java
   String tipoEq = ficha.getTipoEquipo() != null && !ficha.getTipoEquipo().isBlank()
           ? ficha.getTipoEquipo() : ficha.getTipo();
   dto.setTipoEquipo(tipoEq != null ? tipoEq.trim().toLowerCase(Locale.ROOT) : "");
   ```
   `dto.setTipo(...)` no cambia.

5. **Tests** (unitarios, JUnit + Mockito, mismo estilo que los existentes):
   - `src/test/java/com/bacarsa/inventario/services/ComputadoraServiceIngresoStockTest.java`: nuevo test `conTipoMiniPcGuardaTipoEquipoEnLaFicha` — copia de `conFuenteFichasCreaLaFichaVinculadaAunqueLaColeccionEsteVacia` con `IngresarStockDTO` con `setTipoEquipo("mini_pc")`; asserts `tipo == "DESKTOP"`, `tipoEquipo == "mini_pc"`, código `PC-1`.
   - `src/test/java/com/bacarsa/inventario/services/ComputadoraServiceDatosStockTest.java`: test que `actualizarDatosStock` con `tipoEquipo="mini_pc"` y fuente fichas guarda la ficha con `tipoEquipo == "mini_pc"` (seguir el setup existente del archivo).
   - Test de `StockUnidadesService.aDto` (en `StockUnidadesServiceTest.java`): ficha `tipo="DESKTOP", tipoEquipo="mini_pc"` → dto `tipo "desktop"`, `tipoEquipo "mini_pc"`; ficha sin `tipoEquipo` → `tipoEquipo "desktop"` (comportamiento actual).
   Verificar: `cd inventario; .\mvnw.cmd test -Dtest="ComputadoraServiceIngresoStockTest,ComputadoraServiceDatosStockTest,StockUnidadesServiceTest"`.

## Verificación final
- `cd inventario; .\mvnw.cmd test` (suite completa verde).
- Manual (emulador o dev con `app.stock.fuente=fichas`): Stock → nueva PC con Tipo de equipo "Mini PC" → ingresar a stock → Depósito, pestaña PCs: Tipo "Computadora", Tipo de equipo "Mini PC"; filtro "Mini PC" la muestra. Editar una Desktop existente a Mini PC → pasa a "Mini PC". Desktop y Notebook sin cambios. En Firestore la ficha tiene `tipo: DESKTOP` y `tipo_equipo: mini_pc`.

## Riesgos
- `stockFichaRepository.save` hace set completo: el campo nuevo viaja en el objeto, sin riesgo de pisar otros. Fichas viejas sin `tipo_equipo` → fallback al comportamiento actual.
- Otros lectores de `stock_fichas` ignoran el campo extra (Firestore no falla por campos desconocidos al mapear con POJO; si alguno loguea warning de "No setter/field", es inofensivo).

## Pendientes relacionados
- Fuente legacy sin `tipoEquipo` y labels de `StockModals`/`ModalDetalleHistorial`: quedan fuera, anotar en pendientes.
- Fichas Mini PC existentes: corrección manual vía edición (paso 3).

## Preguntas abiertas
Ninguna.
