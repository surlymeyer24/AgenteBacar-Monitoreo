# Módulo: Computadoras

Slug: `computadoras`

## Qué es

Ficha de PC: alta, edición de inventario, estados operativos (asignada, depósito, reparación, baja) e historial de cambios.

## Dónde buscar

- `inventario/src/main/java/com/bacarsa/inventario/controller/ComputadoraController.java`
- `inventario/src/main/java/com/bacarsa/inventario/services/ComputadoraService.java` — `cambiarEstado` (regla de baja), `ingresarStock`
- `inventario/src/main/java/com/bacarsa/inventario/services/ComputadoraHistorialService.java`
- `inventario/src/main/java/com/bacarsa/inventario/historial/ComputadoraHistorialReglas.java`
- `inventario/src/main/java/com/bacarsa/inventario/repository/ComputadoraRepository.java`
- `inventario/src/main/java/com/bacarsa/inventario/models/Computadora.java`, `EstadoOperativo.java`
- `inventario/src/main/java/com/bacarsa/inventario/dto/CambiarEstadoDTO.java`
- `inventario/inventario-front/src/pages/ComputadoraDetail.jsx`
- `inventario/inventario-front/src/pages/ComputadoraNueva.jsx`
- `inventario/inventario-front/src/pages/ComputadoraAsignaciones.jsx`
- `inventario/inventario-front/src/components/AsignacionesBoard.jsx` — cambio de estado por fila («En Reparación» = `EN_MANTENIMIENTO`, «Retirada» = `BAJA`)
- `inventario/inventario-front/src/api/computadoraApi.js`
- Tests: `historial/ComputadoraHistorialReglasTest.java`, `services/ComputadoraServiceTest.java`, `services/ComputadoraServiceIngresoStockTest.java`
- Contrato: `docs/plan-historial-cambios.md`

## Qué ver primero

1. `ComputadoraHistorialReglas` — qué renglón se arma y cuándo no
2. `ComputadoraRepository.aplicarHistorial` — la transacción ficha + renglón
3. `ComputadoraService.cambiarEstado` — validación de la baja antes de escribir
4. `ComputadoraDetail.jsx` y `AsignacionesBoard.jsx` — guardado de ficha y cambio de estado

## Qué tocar

- Alta, edición de ficha, cambio de estado y baja lógica de la PC
- Modelo `historial` en el documento de la computadora
- Detalle de la PC y su API (`/api/computadoras`)
- Migración por lotes `POST /api/computadoras/migracion-historial`
- Llegada del primer reporte: `MatchingDeteccionService.registrarLlegadaDeReporte` y `POST /api/computadoras/reporte-agente`
- Identidad estable: `IdentidadEquipoHelper` + `MatchingIdentidadService` en `POST /reporte-agente` (BIOS usable → placa → disco → MachineGuid → id local); hostname solo match débil; contrato en `docs/contrato-reporte-agente-identidad.md`
- Absorb de alta manual (`perifericos_manuales` tipo computadora → `Reemplazada` / absorbido) solo desde el flujo de reporte/matching (`PerifericoManualRepository.marcarAbsorbidoPorAgente`)
- UI de conflicto «¿Unir a ficha X?» en Conciliaciones (`OrigenConciliacion.IDENTIDAD_DUDOSA`) cuando el match es dudoso o no hay id fuerte

## Qué NO tocar

- Pantallas/ABM de stock (`components/stock/`), lotes, celulares (salvo el absorb puntual desde matching)
- Routers, switches, cámaras, access points, televisores, servidores, NVR, internos, tesorería
- `ArmadoComboService`, `ConciliacionStockService` (siguen escribiendo la PC por afuera)
- Código del agente (Python AgenteBacar / instalador) en otros repos — acá solo contrato de payload + backend/UI
- Borrar `historialEstados`
- `inventario/public` (build de hosting)
- Fix filtro depósito / reasignar EN_DEPOSITO (otra tarea / PR #9/#10)

## Dependencias

Este módulo usa Firestore (`computadoras`), usuarios de Firebase para el autor, el índice de responsables y el catálogo `estados_operativos`.

Lo usan el listado, el detalle, el ingreso a stock de una PC, asignaciones, reportes y el job de primer reporte.

## Notas

- El renglón vive en `historial` del mismo documento. Si esa lista no entra en la transacción, la ficha no cambia. La fecha y el autor salen del servidor y del token. Un reporte posterior del agente no agrega renglón `FICHA` ni `ESTADO`.
- `BAJA` solo se acepta si el estado actual es `EN_MANTENIMIENTO` y hay motivo. Lo valida `ComputadoraService.cambiarEstado` antes de escribir. En `AsignacionesBoard` la opción «Retirada (Dar de baja)» aparece en reparación (y en una PC que ya está en baja).
- `SIN_ASIGNAR` es la vuelta de operativo a stock disponible. Al ingresar a depósito la PC recibe `codigo_interno` PC-N/NB-N si no tenía.
