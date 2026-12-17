# Pendientes — CyberWatch / MiniAgente-Inventario

Documento de seguimiento de funcionalidades pendientes.  
Última actualización: 2026-12-17.

---

## Resumen ejecutivo

| # | Pendiente | Estado | Prioridad sugerida |
|---|-----------|--------|-------------------|
| 1 | Card total PCs → modal activas/inactivas | **Hecho** | — |
| 2 | Computadoras por área | **Hecho** | — |
| 3 | Trazabilidad PCs/periféricos (asignaciones, historial unificado) | Parcial | Media |
| 4 | Stock real + mínimo de reposición | **Hecho** | — |
| 5 | Dashboard de periféricos | **Hecho** | — |
| 6 | Inventario de televisores | **Hecho** | — |
| 7 | Inventario de celulares | **Hecho** | — |
| 8 | Separar access points de routers/switches | **Hecho** | — |
| 9 | Credenciales en NVR / cámaras | **Hecho (básico)** | Baja (mejoras opcionales) |
| 10 | Completar teléfonos IP | Parcial | Baja–Media |

**Progreso:** 8 de 10 ítems completados (2 parciales: #3 y #10).

---

## Detalle por ítem

### 1. Card total computadoras → modal activas/inactivas ✅

**Descripción:** Al hacer click en la KPI card "Total computadoras" del dashboard principal, abrir un modal o drawer con filtro por estado: Activas / Inactivas / Todas, con tabla compacta y enlace al detalle de cada PC.

**Estado actual (2026-07-07):**
- Card "Total Comp." es clickeable en `Dashboard.jsx`.
- Modal `ComputadorasEstadoModal.jsx` con tabs Activas / Inactivas / Todas, contadores y tabla con hostname, usuario, área (`ubicacion`), estado y enlace al detalle.

**Archivos relacionados:**
- `inventario-front/src/pages/Dashboard.jsx`
- `inventario-front/src/components/ComputadorasEstadoModal.jsx`

**Criterios de aceptación:**
- [x] Click en card "Total computadoras" abre modal/drawer.
- [x] Tabs o pills: Activas | Inactivas | Todas, con contador en cada uno.
- [x] Tabla con hostname, usuario, área, estado, última actualización.
- [x] Link "Ver detalle" por fila → detalle de computadora.
- [x] Misma paleta visual que el resto del dashboard.

---

### 2. Computadoras por área ✅

**Descripción:** Poder ver y filtrar cuántas computadoras hay por área (departamento, sucursal, sector).

**Estado actual (2026-07-07):**
- Campo `ubicacion` persistido en `Computadora.java` / Firestore.
- Filtro por ubicación en `ComputadoraList.jsx` (dropdown con constantes en `ubicaciones.js`).
- Gráfico de barras "Computadoras por área" en `Dashboard.jsx` (`porUbicacionComputadoras`).

**Criterios de aceptación:**
- [x] Campo área/ubicación persistido en Firestore.
- [x] Filtro por área en listado de computadoras.
- [x] KPI o gráfico "Computadoras por área" en dashboard.

**Nota:** El campo operativo es `ubicacion` (enum/lista fija), no un campo `area` separado.

---

### 3. Trazabilidad de computadoras y periféricos

**Descripción:** Seguimiento de quién tiene asignada cada PC/periférico, historial de asignaciones, y que equipos sin asignación pasen automáticamente a stock.

**Estado actual (2026-07-07):**
- **PCs:** `historialEstados` + `cambiarEstado()` en `ComputadoraRepository`; estados IT (`Asignada`, `Sin Asignar`, `En mantenimiento`, `Baja`); vistas `ComputadoraAsignaciones.jsx` y `AsignacionesBoard.jsx`; alta y asignación desde stock en `PerifericoManualList.jsx`.
- **Periféricos manuales:** `historialEstados` en `PerifericoManual.java`; stock con campo `cantidad`.
- **Televisores / celulares:** `responsable`, `area` y `estado` (`activo` / `en_stock` / `baja`) manuales, sin historial de asignaciones.
- **Pendiente:** entidad `Asignacion` unificada cross-tipo, timeline en detalle de TV/celular, y desasignación automática a stock en todos los módulos.

**Modelo sugerido:**

```
Asignacion {
  id,
  equipoId,
  tipoEquipo,        // pc | periferico | televisor | celular
  responsable,
  area,
  fechaInicio,
  fechaFin,          // null si asignación activa
  motivo,
  registradoPor,
  observaciones
}
```

**Reglas de negocio:**
- PC/periférico sin asignación activa → estado `en_stock`.
- Al desasignar: cerrar asignación actual (`fechaFin`), pasar equipo a stock.
- Desde vista Stock: botón "Nueva asignación" abre modal reutilizable.
- Detalle de equipo: tab "Historial de asignaciones" (timeline vertical).

**Archivos de referencia:**
- `models/Camara.java` — historial de estados
- `CamaraRepository.cambiarEstado()` — transacción Firestore

**Criterios de aceptación:**
- [ ] Entidad `Asignacion` en backend + colección Firestore (hoy se usa `historialEstados` embebido en PCs).
- [ ] CRUD de asignaciones vía API unificada.
- [x] Desasignación de PC mueve equipo a stock (`Sin Asignar` + `ubicacion_stock`).
- [x] Historial de estados en PC (vía `historialEstados`).
- [x] Asignación desde stock (`PerifericoManualList.jsx` → modal asignar PC).
- [ ] Timeline de historial en detalle de TV y celular.
- [ ] Integración formal con televisores (#6) y celulares (#7).

---

### 4. Stock real + mínimo de reposición ✅

**Descripción:** Manejo de stock de PCs y periféricos.

**Estado actual (2026-07-07):** Implementado el flujo operativo de stock.

**Periféricos manuales:**
- Campo `cantidad` en `PerifericoManual.java`.
- Vista `/perifericos/stock` (`PerifericoManualList.jsx`): solapas **Periféricos** y **Computadoras**, alta/edición, botones +/- de cantidad, filtros y búsqueda.
- Entrada en menú (`topicos.js`) y acceso desde `PerifericosDashboard.jsx`.

**Computadoras:**
- Estado IT `Sin Asignar` = en stock; `ubicacion_stock` en `historialEstados`.
- Alta de PC directo al stock y asignación desde la misma vista.
- `ComputadoraRepository.cambiarEstado()` con transacción Firestore.

**Televisores / celulares:**
- Estado `en_stock` manual en cada módulo.

**Modelo operativo:**
- PCs: 1 unidad por registro (no lotes).
- Periféricos manuales: `cantidad` numérica por ítem.

**Criterios de aceptación:**
- [x] Campos stock en modelos correspondientes (`cantidad` periféricos; estado `Sin Asignar` / `en_stock` en PCs y TVs/celulares).
- [x] Vista centralizada de stock (`/perifericos/stock`).
- [x] Registrar ingreso a stock (alta de periférico o PC con estado stock).
- [x] Ajuste de cantidad (+/-) en periféricos manuales.
- [ ] Alertas por `minimoReposicion` (no implementado — no requerido operativamente).
- [ ] Campo `minimoReposicion` (no implementado).

**Mejora opcional futura:** mínimo de reposición + alertas en dashboard si el equipo lo necesita.

---

### 5. Dashboard de periféricos ✅

**Descripción:** Dashboard dedicado con KPIs y gráficos de periféricos (monitores, teclados, impresoras, etc.).

**Estado actual (2026-07-07):**
- Página `PerifericosDashboard.jsx` con KPIs, accesos rápidos y contadores por categoría.
- Entrada en menú lateral (`topicos.js`, `SidebarNav.jsx`) y ruta en `App.jsx`.
- Incluye acceso a monitores, televisores, celulares y demás periféricos manuales.

**Archivos relacionados:**
- `inventario-front/src/pages/PerifericosDashboard.jsx`
- `PerifericosMonitoresList.jsx`
- `MonitorService.java` → `GET /api/monitores`

**Criterios de aceptación:**
- [x] Página `PerifericosDashboard.jsx`.
- [x] KPIs por categoría.
- [ ] Gráfico por tipo/área (mejora futura).
- [x] Entrada en menú lateral (`topicos.js`).
- [ ] Indicador stock vs mínimo de reposición (mejora opcional, ítem #4).

---

### 6. Inventario de televisores ✅

**Descripción:** Módulo para inventariar televisores (pantallas en salas, recepción, etc.).  
**Nota:** "Teles" = **televisores**, no teléfonos.

**Estado actual (2026-07-07):** Implementado completo (backend + frontend).

**Campos:**

| Campo | Tipo | Obligatorio | Notas |
|-------|------|-------------|-------|
| `marca` | string | sí | ej. Samsung, LG |
| `modelo` | string | sí | |
| `numeroSerie` | string | no | trazabilidad |
| `area` | string | sí | sala, recepción, depósito… |
| `direccionIp` | string | no | Smart TV / gestión remota |
| `estado` | enum | sí | `activo` \| `en_stock` \| `baja` |

**Backend:**
- `Televisor.java`, `EstadoTelevisor.java`
- Colección Firestore: `televisores`
- API: `GET/POST/PUT/DELETE /api/televisores`
- Caché en `CacheConfig`

**Frontend:**
- `TelevisorList.jsx` — listado, CRUD modal, filtros por área y estado
- Ruta `/perifericos/televisores`
- Import Excel/CSV (`televisoresSchema.js`)
- Menú y dashboard de periféricos

**Integración futura:** Cuando exista trazabilidad (#3), TVs entran en el mismo flujo de asignaciones e historial.

**Criterios de aceptación:**
- [x] CRUD completo backend + frontend.
- [x] Listado con columnas acordadas.
- [x] Import Excel funcional.
- [x] Filtros por área y estado.

---

### 7. Inventario de celulares ✅

**Descripción:** Módulo para móviles corporativos.

**Estado actual (2026-07-07):** Implementado completo (backend + frontend), mismo patrón que televisores.

**Campos implementados:**
- marca, modelo, IMEI, línea/número, responsable, área, estado (`activo` \| `en_stock` \| `baja`)

**Backend:**
- `Celular.java`, `EstadoCelular.java`
- Colección Firestore: `celulares`
- API: `GET/POST/PUT/DELETE /api/celulares`
- Caché en `CacheConfig`

**Frontend:**
- `CelularList.jsx` — listado en tarjetas, modal CRUD, filtros y búsqueda
- Ruta `/perifericos/celulares`
- Import Excel/CSV (`celularesSchema.js`)
- Menú, `topicos.js` y dashboard de periféricos

**Criterios de aceptación:**
- [x] Modelo `Celular.java` + colección Firestore.
- [x] CRUD + listado.
- [x] Import Excel.
- [ ] Integración con asignaciones (#3) cuando esté disponible.

**Pendiente definir:** ¿IMEI obligatorio?

---

### 8. Separar access points de routers/switches ✅

**Descripción:** Los puntos de acceso WiFi deben tener inventario propio, separado de routers y switches.

**Estado actual (2026-07-07):**
- Entidad `AccessPoint.java` con colección Firestore propia.
- API CRUD: `/api/access-points`
- Listado unificado en `/routers-switches` con solapas (routers, switches, APs).
- Al editar: selector "Tipo de equipo" para convertir entre router, switch y AP conservando el ID.
- `POST /api/infraestructura/cambiar-tipo` — migración entre colecciones en una sola llamada.
- `InfraestructuraLimpiezaService` — detección y limpieza de duplicados (`GET/POST /api/infraestructura/duplicados` y `limpiar-duplicados`).
- Botón "Limpiar duplicados" en frontend; listado oculta duplicados en pantalla hasta limpiar en Firestore.
- Card en `InfraestructuraDashboard.jsx` y entrada en menú.

**Criterios de aceptación:**
- [x] Entidad y colección Firestore para APs.
- [x] Listado separado de routers y switches (solapas en vista unificada).
- [x] Card en dashboard de infraestructura.
- [x] Entrada en menú lateral.
- [ ] Sync Omada (opcional, no implementado).

**Pendiente definir:** ¿Sync Omada además del inventario manual?

---

### 9. Credenciales en NVR / cámaras ✅ (básico)

**Descripción:** Guardar credenciales de acceso (usuario/contraseña) en NVRs y cámaras.

**Estado actual (2026-07-07):**
- Campos `usuario` / `password` en `Nvr.java` y `Camara.java`.
- UI con máscara y botón mostrar/ocultar (`CredentialsField.jsx`) en `NvrDetail.jsx` y `CamaraDetail.jsx`.
- Edición desde modales de detalle.

**Criterios de aceptación:**
- [x] Campos credenciales en modelos NVR y Cámara.
- [x] Almacenamiento cifrado (AES-256-GCM, prefijo `ENC:`; ya no es texto plano). Vault externo: no implementado.
- [x] UI con máscara y botón "Revelar" (solo administrador; 2026-12-09).
- [x] Permisos por rol para ver credenciales: solo ADMINISTRADOR (2026-12-09, `66c066d`).
- [x] No exponer contraseñas en respuestas API sin autorización (2026-12-09, `66c066d`). Las respuestas de lectura no llevan `password`; el endpoint de revelar loguea uid e id sin el valor.

**Mejoras opcionales:** vault externo (BacarPass / Firebase), cifrado en Firestore, permisos por rol.

---

### 10. Teléfonos IP (completar — ítem aparte de televisores)

**Descripción:** Completar el módulo de teléfonos IP / internos ya iniciado.

**Estado actual:**
- `TelefonoIpList.jsx`, `internosSchema.js`, KPI en dashboard.
- Posibles gaps en CRUD backend o campos enriquecidos.

**Criterios de aceptación:**
- [ ] CRUD backend completo si falta.
- [ ] Campos enriquecidos según necesidad operativa.
- [ ] Import Excel estable.

---

## Fases de implementación sugeridas

> Las fases 1, 2, 4 y 5 originales están completadas. Stock (#4) operativo en `/perifericos/stock`.

### Fase actual — Trazabilidad unificada (parcial)
1. Entidad `Asignacion` cross-tipo o extender historial a TVs/celulares (#3)
2. Timeline de historial en detalle de TV y celular (#3)
3. Integración formal de asignaciones con televisores (#6) y celulares (#7)

### Fase siguiente — Completar y pulir
5. Completar teléfonos IP (#10)
6. Gráfico por tipo/área en dashboard de periféricos (#5, mejora)
7. Credenciales: vault/cifrado y permisos por rol (#9, mejora)
8. Sync Omada para access points (#8, opcional)

### Completado ✅
- Card PCs activas/inactivas (#1)
- Computadoras por área (#2)
- Stock operativo: periféricos + PCs + estados en_stock (#4)
- Dashboard de periféricos (#5)
- Televisores (#6)
- Celulares (#7)
- Access Points + migración de tipo + limpieza duplicados (#8)
- Credenciales NVR/cámaras básicas (#9)

---

## Dependencias

```
Stock operativo (#4) ✅
    ├── Vista /perifericos/stock (periféricos + PCs)
    └── Asignación de PC desde stock

Trazabilidad unificada (#3) — PARCIAL   ← PRÓXIMO BLOQUE
    ├── PCs: historialEstados + asignaciones ✅
    ├── Integración TVs/celulares — pendiente
    └── Entidad Asignacion cross-tipo — pendiente

Dashboard periféricos (#5) ✅
    └── Alertas mínimo reposición — opcional

Access Points (#8) ✅
    └── Sync Omada — opcional

Credenciales (#9) ✅ básico
    └── Vault / cifrado / roles — mejora opcional
```

---

## Decisiones pendientes de negocio

| Tema | Opciones | Ítem |
|------|----------|------|
| Mínimo de reposición | Implementar alertas vs no requerido | #4 (opcional) |
| Celulares | ¿IMEI obligatorio? | #7 |
| Credenciales | Vault externo vs cifrado Firestore vs estado actual | #9 |
| Access Points | Sync Omada además de inventario manual | #8 |

---

## Referencia: arquitectura de persistencia

**Fuente de verdad:** Firestore (modelo documental).  
**Patrón:** cada activo es un documento con estado actual; historial IT embebido (`historialEstados` + `estadoActual` denormalizado).  
**Caché:** Caffeine en Spring (TTL ~3 min), solo rendimiento.  
**Tiempo real:** `onSnapshot` solo en pantalla Sistema; el resto del inventario va por REST con lecturas puntuales (`.get()`).

---

## Referencia: design system (frontend)

Para diseño UI en Google AI Studio / Figma, ver prompt completo en conversación del 2026-07-02 o solicitar regeneración.

**Pantallas prioritarias para diseño (próximas):**
1. Detalle TV/celular con historial de asignaciones
2. Timeline unificado cross-tipo
3. Alertas de stock bajo mínimo (si se implementa)

**Stack frontend:** React + Vite + Tailwind + React Router. Auth Firebase. UI en español.

---

## Auditoría 2026-11-27: pendientes fuera del plan de stock

Fuentes: `docs/auditorias/2026-11-27-auditoria.md` (los IDs remiten a ese informe) y el plan `docs/planes/2026-11-27-fix-stock.md`, que cubre C1, C2 (parcial), A1–A5.

### Bloqueantes / decisiones (2026-11-27)

- [x] **Mergear `feature/computadoras-reasignar-desde-deposito`**: ya está en `main` (PR #9/#10). Verificado el 2026-12-03.
- [x] **"Depósito Central" / "Depósito Pañol"**: decidido el 2026-12-03, se unifican en `deposito` (`NormalizadorValoresStock.ubicacionFicha`).
- [x] **Fuente de verdad del stock**: decidido el 2026-12-03, es `stock_fichas`. El cambio de modo ahora lo controla el flag `app.stock.fuente=legacy|fichas`, no la cantidad de documentos. Plan `docs/planes/2026-12-03-stock-fichas-fuente-de-verdad.md`.
- [x] **Línea base de tests rota (2026-11-27):** `StockProyeccionTest:42` (espera condición `usado`) y `StockUnidadesServiceTest:78` (espera `NUEVO`) fallaban en `feature/computadoras-matching-placa-bios`. El 2026-12-07, en `chore/env-prod-stock-fichas`, `./mvnw.cmd -q test` completo pasa en verde: ya no fallan (no se investigó qué commit lo resolvió).

### Seguridad (2026-11-27), prioridad máxima

- [x] **I-C1 Contraseñas de NVR y cámaras descifradas en `GET /api/nvrs` y `/api/camaras`.** Resuelto y deployado en prod el 2026-12-10 (commit `66c066d`, PR #27 a `dev` y #28 a `main`): los DTOs ya no llevan `password` y la contraseña en claro se pide a `/{id}/credenciales`, solo ADMINISTRADOR. Ver la sección "Seguridad de credenciales" más abajo.
- [x] **I-C2 Clave AES con valor por defecto commiteado** (estaba en `application.properties:48` y `CredencialCryptoService:35`; el informe decía `:46`). Resuelto y deployado en prod el 2026-12-10 (mismo commit): clave obligatoria desde Secret Manager (`crypto-key`), clave anterior opcional y migración `recifrar-credenciales`. En prod no había ninguna credencial guardada, así que la rotación no tuvo datos que re-cifrar. El literal viejo sigue en el historial de git del repo (que es público), pero ya no protege nada.
- [x] **A8 Reglas de `stock_fichas` y `movimientos_stock`**: ahora tienen `write: if false` (PR3 `7e761c5`, 2026-12-03). **Falta deployar las reglas.**
- [ ] **M6/M7 Lecturas abiertas a cualquier autenticado** (`computadoras`, `logs_*`, `tareas`). Verificar si la function `validarDominioCorporativo` está desplegada: no figura en `firebase.json`.

### Stock, no incluido en el plan (2026-11-27)

- [x] **C2 (escritura)**: devolver ya no escribe `"DEPOSITO"` y asignar no escribe áreas que no existen en el enum (PR3, 2026-12-03). **Queda pendiente** el script de saneo con dry-run para los documentos de prod que ya tienen valores inválidos en `computadoras.ubicacion`.
- [x] **A6** Hay un solo generador de códigos, `CodigoStockService`, sobre fichas y colecciones de origen (PR3, 2026-12-03).
- [ ] **A7** `modificar`/`darDeBaja`/`reactivar` silencian los errores de escritura y responden 200.
- [ ] **M2** `NormalizacionStockService` normaliza a `DEPOSITO` en mayúscula, contradiciendo el catálogo `deposito`. No correrlo hasta alinearlo.
- [ ] **M3** `modificar` no registra movimiento ni auditoría.
- [ ] **M1/M5** Hay 4 o más valores distintos para "depósito" (`deposito`, `DEPOSITO`, `stock`, `Depósito Sistemas`). Unificar en un PR de migración con dry-run, después del fix.

### Computadoras / periféricos (2026-11-27)

- [ ] **C3** Editar un periférico descarta `cantidad`, `fechaAlta`, `comboId`, `especificacion_stock` y `descripcion_completa`, porque no están en `CAMPOS_FICHA`. Coordinar con el branch `feature/stock-spec-obligatoria`.
- [ ] **C4** `datos-stock`/`ingresar-stock` de PC pierden especificación, descripción y hostname (`ComputadoraService:204-281`), y el front lo disimula (`useEditPcStock.js:182-187`).
- [ ] **A9/A10/A11/A14/M8/M9/M16** Inconsistencias en la derivación de estado y asignación de PC:
  - `asignacion_tipo` no se limpia al cambiar de estado;
  - el detalle y el listado usan reglas distintas;
  - los comentarios de PC se borran en cada guardado;
  - un periférico creado con hostname no queda asignado;
  - se registra un cambio falso de `asignacion_tipo` en el historial.
- [ ] **A12** `PerifericosTodosList` compara contra `SIN_ASIGNAR`, pero el DTO trae "Sin Asignar": todos los ítems quedan "En stock".
- [ ] **A13/I-A12** Los catálogos editables (ubicaciones, estados) se validan con `valueOf` de enums fijos. Un ítem nuevo da 400 o rompe la lectura.
- [ ] **M11–M15** Periféricos:
  - `/actualizar` escribe null en los campos ausentes;
  - un periférico puede quedar en una PC y en un área a la vez;
  - `cambiarEstado` saltea las reglas de baja;
  - `sacar-de-pipeline` no valida;
  - hay textos de ubicación inventados en el listado.

### Infraestructura / dashboard (2026-11-27)

- [ ] **I-A1** El historial de infraestructura registra siempre "SISTEMA" como autor: 7 controllers leen el atributo `firebaseUid`, pero el filtro guarda `uid`.
- [x] **I-C3/I-A2** Editar una cámara o una NVR desde `/camaras` borraba usuario y contraseña (cámara) o el usuario (NVR), y en la cámara además cambiaba `fechaAlta` a hoy. Resuelto el 2026-12-09 (`66c066d`): `update` conserva usuario, contraseña y `fechaAlta` si no vienen. Efecto: ya no se pueden vaciar usuario ni contraseña (ver pendientes abajo).
- [ ] **I-C4** Dar de alta una cámara con un id existente sobrescribe el documento y su historial.
- [ ] **I-A3/I-A4/I-A11** Flujos rotos:
  - crear una NVR desde la pantalla principal (falta `dispositivo`);
  - editar una cámara (llama a `updateEstadoCamara` con un label);
  - importar NVR.
- [ ] **I-A5–I-A8** Hay 3 o más formatos de estado entre tipos de equipo. Además:
  - el KPI de cámaras online cuenta las bajas;
  - el dashboard y los reportes cuentan bajas;
  - el estado de los teléfonos IP nunca se persiste.
- [ ] **I-A9/I-A10** El cambio de tipo de un equipo de red y la "limpieza de duplicados" hacen hard-delete sin transacción.
- [ ] **I-M1–I-M12, I-B1–I-B8 y B1–B10** Ver el informe: cambio de password falso, altas sin estado, códigos HTTP, índices huérfanos, código muerto, etc.

### Plan stock_fichas (2026-12-03): fuera de alcance y menores de la revisión del 2026-12-04

Contexto: se implementaron los PR1–PR4 del plan más un commit de correcciones de la revisión (hallazgos 1–8). El 2026-12-04 se probó en el emulador con un export filtrado de prod (`D:/Backups/firestore/stock-emu-2026-12-04b`): migración real con 99 fichas y 0 colisiones; la segunda corrida no crea nada. Sin push.

- [x] **Corte en prod** (hecho por el usuario el 2026-12-04; dry-run y migración real dieron 99/5 y PC-65 a PC-71; `APP_STOCK_FUENTE=fichas`). Pasos que siguió: backup GCS (ya está `backup-2026-12-04`), migración en dry-run, migración real, `app.stock.fuente=fichas`, redeploy, deploy de reglas. El dry-run en prod tiene que dar lo mismo que en el emulador: 99 fichas, 5 omitidas (4 `detectada_sin_ingresar` y 1 `duplicado_reemplazado`), PC-65 a PC-71 generados para las PCs del agente.
- [x] **Colisiones de código entre carga manual y PC del agente** (PC-1, 2, 3, 4, 6, 7 y 8): la carga manual conserva el código impreso y la PC recibe uno nuevo. Decidido por el usuario el 2026-12-04 (`8554d58`).
- [x] **Editar una PC desde el depósito no actualizaba la ficha** y "Dar código → En depósito" daba 400 "El estado no cambió". También: las cargas manuales de PC abrían el modal de PC (404) y el modal borraba los comentarios (`ff8789e`, 2026-12-04).
- [x] **`StockFicha` se guardaba en camelCase**: `@PropertyName` estaba sobre campos privados y el SDK lo ignoraba. Ahora va en getters y setters, y los documentos quedan en snake_case como dice el esquema (2026-12-04). En prod `stock_fichas` estaba vacía, así que no hace falta migrar nada.
- [x] **`tiene_agente` en null** en 75 de 80 PCs: "Detectadas sin ingresar" y "Sin vincular" lo leían literal. Ahora usan `Computadora.reportoAgente()`: `tiene_agente`, `primer_reporte_agente_at` o `ultima_sincronizacion` (2026-12-04).
- [x] **`PC-5-REEMPLAZADA`**: las cargas manuales con código terminado en `-REEMPLAZADA` se omiten en la migración como `duplicado_reemplazado` (2026-12-04).
- [x] **PC-1 contra PC-SUPERV-SP2**: descartado, no son la misma máquina (Ryzen 5 4600G de Eduardo Toledo contra una Intel de 7.ª generación en Seguridad Privada).
- [ ] **Confirmaciones con `window.confirm()`** en "Vincular" y "Dar código" (`ConciliacionesList.jsx`): en el resto de la app se usan modales.
- [ ] **El modal de PC ofrece condición "Nueva/Usada"** (catálogo `condiciones_equipo` de computadoras) y la ubicación de depósito es un texto libre; la ficha lo normaliza a NUEVO/USADO y `deposito`. Conviene unificarlo con el select de ubicaciones del modal genérico.
- [x] **Hallazgo 6:** resuelto el 2026-12-04. El reporte contra un uuid marcado `ficha_reemplazada_por` ahora va a la PC canónica (`MatchingIdentidadService`), sin verificar en el emulador. Original: si el agente sigue reportando contra el uuid viejo después de "Unir", `tiene_agente` vuelve a `true`. Ya se excluyen las PCs con `ficha_reemplazada_por` de "Detectadas sin ingresar" y de la migración, pero hay que confirmar que el reporte no genere otra cosa (otra sugerencia o una ficha).
- [ ] **Asignar a un área fuera del enum** deja en `computadoras.ubicacion` el área anterior. Conviene escribir null (`StockAsignacionesService`, `areaEnumValida`).
- [ ] **Tests que faltan:** mapper (plan 3.3); `listar` con fuente=fichas propagando un error de lectura; hook de `ComputadoraHistorialService` (ALTA_NUEVA → sugerencia); dedupe de `MatchingIdentidadService.registrarConflicto`.
- [ ] **Front de Conciliaciones:**
  - "Sin vincular" sale de la consulta de pendientes, que trae 50 como máximo y solo los últimos 90 días.
  - El contador de "Pendientes" cuenta solo la página cargada.
  - El contador de "Detectadas" aparece recién al abrir la pestaña.
  - Con fuente=legacy, "Detectadas" muestra un 409 (ahora con el mensaje, no el JSON crudo).
- [ ] **"Dar código" como Asignada** deja marca y modelo vacíos (`Computadora` no tiene esos campos) y la descripción es el hostname.
- [ ] **Concurrencia en códigos:** dos altas simultáneas pueden obtener el mismo código (`StockFichaRepository.save` hace `set()` sin precondición). Ya pasaba antes.
- [ ] **Documentar en el esquema del plan** los valores `EN_MANTENIMIENTO` (estado) y `PC` (`asignacion_tipo` para periféricos conectados a una PC).
- [ ] **Escritura en orígenes:** la migración real escribe `computadoras.codigo_interno` en las PCs que no tenían código válido (corrección del hallazgo 2). Tenerlo en cuenta para el rollback: borrar `stock_fichas` no deshace esos códigos.
- [ ] **Asignaciones de Stock lee `stock_fichas` sin mirar el flag** (`StockAsignacionesService.listar()`): basta con que la colección tenga datos. En prod no importa porque la fuente ya es `fichas` (2026-12-04).
- [ ] **MARIANO-CASTIL** (registro del agente viejo, id = hostname) es la misma notebook que PLABOMAGININ (NB-10). Cuando se deploye "Registro viejo de…", unificarla desde Detectadas sin ingresar. Revisar si MARCE-SANTUCHO y `cande-reartes_3f149461` son el mismo caso (2026-12-04).
- [ ] **Sin probar en el emulador** (2026-12-04): la sugerencia "¿Unir a…?" por hostname con otro id de hardware, el desvío del reporte a la PC canónica y "Unificar".
- [ ] **Lint del front:** `npm run lint` tiene unos 100 errores preexistentes (por ejemplo `SidebarNav.jsx:103`).

### Plan asignar-validaciones (2026-12-04): estado de la ficha y responsable con equipo

Contexto: plan `docs/planes/2026-12-04-stock-asignar-validaciones.md`. Lo implementó Claude el 2026-12-07 (Cursor sin créditos), sin commit, en `chore/env-prod-stock-fichas`. Después se corrigieron los hallazgos 1–3 de la revisión.

- [x] **Asignar una unidad que no está en depósito** (ASIGNADA, BAJA, REEMPLAZADA, DEVUELTA, EN_MANTENIMIENTO) ahora da 409 antes de escribir nada. Solo con fuente=fichas (2026-12-07).
- [x] **Asignar a una persona que ya tiene equipo del mismo grupo** (PC/notebook o celular) da 409 con la lista. Busca en `stock_fichas` ASIGNADA, en las PCs previas de `computadoras` y en los celulares activos. Con `confirmarAdicional` asigna igual y deja `adicional_confirmado` y `adicional_a` en el movimiento. El modal muestra el aviso y "Asignar igual" (2026-12-07).
- [x] **Revisión, hallazgo 1:** la guarda leía la ficha del cache, que es por instancia y dura 180 s. Con más de una instancia de Cloud Run se podía asignar dos veces. Ahora `asignar()` lee con `StockFichaRepository.findByIdSinCache` (2026-12-07).
- [x] **Revisión, hallazgo 2:** `asignar()` modificaba la ficha cacheada antes de guardarla. Si el save fallaba, el cache quedaba en ASIGNADA. Ahora modifica una copia leída sin cache (2026-12-07).
- [x] **Revisión, hallazgo 3:** tests de lote parcial, dedupe por `computadoraRef`, PC en BAJA, celular inactivo y fuente que falla (`StockAsignacionesGuardasTest`, 27 tests) (2026-12-07).
- [ ] **Prueba manual en el emulador** (pasos 4a–4f del plan): el modal de aviso no se probó en pantalla porque el front no tiene tests.
- [ ] **400 sin cuerpo en `StockController` asignar/devolver** (paso 6 opcional, no incluido). Capturan `IllegalArgumentException` y devuelven `badRequest().build()`, así que el front muestra "Error 400" en vez del motivo (por ejemplo, "la cantidad supera la disponible").
- [ ] **`devolver()` también modifica la ficha cacheada** antes de guardarla (mismo patrón que el hallazgo 2). Si el save falla, el cache queda en EN_DEPOSITO hasta 180 s. Además, la guarda de duplicados usa `findAll` cacheado: con varias instancias puede no avisar durante 3 minutos, pero eso no bloquea nada. Revisar `max-instances` en Cloud Run.
- [ ] **Reemplazo en un solo acto:** devolver la PC anterior y asignar la nueva con movimientos enlazados. Quedó fuera de alcance por decisión del 2026-12-04.
- [ ] **Selector de personas en `ModalAsignar`:** hoy el responsable es texto libre y `responsableId` es el slug del nombre. Con un selector se usaría el id real y se evitarían falsos negativos como "J. Pérez".
- [ ] **Hallazgos menores que se aceptaron:** el aviso no tiene botones propios (se usan los del pie); si un reenvío falla, se ven el aviso y el error juntos; una PC previa en SIN_ASIGNAR con `responsable_inventario` viejo genera un aviso de más.

### Seguridad de credenciales NVR/cámaras (2026-12-09): I-C1, I-C2, I-C3/I-A2

Contexto: plan `docs/planes/2026-12-09-seguridad-credenciales.md`. Lo implementó Claude el 2026-12-09 (Cursor sin créditos) en un solo commit, `66c066d`, rama `fix/credenciales-nvr-camaras-ocultas`: PR #27 a `dev` y #28 a `main`. Revisión independiente: aprobado con observaciones; se corrigieron los hallazgos 1, 2, 5, 6, 7 y 10. Suite: 267 tests en verde. Se commiteó junto el PR A (ocultar y revelar) y el PR B (clave y migración) porque el código está acoplado.

**Operación en prod (hecha por el usuario, 2026-12-10):**

- [x] **Pre-chequeo:** Cloud Run no tenía `APP_CRYPTO_SECRET_KEY`, así que prod usaba el default público del repo como clave.
- [x] Backup de `nvrs` y `camaras` como JSON local en `D:\Backups\firestore\credenciales-2026-12-10` (volcado por la API REST de Firestore, sin Storage). **Sin credenciales adentro** (ver abajo): se puede borrar.
- [x] Clave nueva en Secret Manager como `crypto-key`, con permiso para la cuenta de Compute que usa Cloud Run; copia en el gestor de contraseñas del usuario.
- [x] Deploy de rotación (`--update-secrets` y `--update-env-vars` con la clave anterior y el flag de migración, `--max-instances 1`) y redeploy limpio (`--remove-env-vars` y `--max-instances 20`, revisión `inventario-api-00123-t2l`). Quedó sin `APP_CRYPTO_OLD_SECRET_KEY` ni el flag de migración. No se registró el resultado de la migración, pero no había datos que migrar.
- [x] **Hallazgo de datos:** ningún NVR (6) ni cámara tiene credenciales guardadas: todos con `tienePassword: false` y `usuario: null`, y con `historial` vacío (nunca editados). Probablemente vienen de la importación de abril, que no trae usuario ni contraseña. Por eso la rotación no re-cifró nada.
- [x] **Decisión operativa retirada:** "evaluar cambiar las contraseñas reales de los equipos" ya no aplica; no había ninguna guardada en el sistema.

**Interfaz de detalle (2026-12-10):** tocar una card en `/camaras` y `/nvrs` solo la selecciona, y el detalle (donde están usuario, contraseña y "Revelar") no era accesible desde el listado. Se agregó un botón con ojo en cada card (PR #29 a `dev`, #30 a `main`, `acbdf05`). El formulario de edición del listado sigue sin campos de credenciales: se cargan desde el detalle, con "Editar".

- [ ] **Deploy del front con el ojito** (`npm run deploy:hosting` desde `inventario-front`): confirmar que está hecho, con `Ctrl+F5` por el service worker.

**Verificación manual pendiente (el front no tiene tests):** nadie cargó todavía una credencial desde la interfaz, así que el flujo completo está sin probar en prod. Cargar usuario y contraseña en un NVR o cámara desde el detalle con "Editar"; verificar que queda `••••••••`, que el ojito de revelar la muestra (solo ADMIN), que en Firestore queda como `ENC:`, y que editar sin tocar credenciales no las borra ni cambia `fechaAlta`. Con VISUALIZADOR: `GET /api/nvrs` sin `password` y `/credenciales` da 403.

**Menores del revisor que quedaron abiertos:**

- [ ] **Dev local sin clave:** `run-backend-emu.cmd` y `.claude/launch.json` no definen `APP_CRYPTO_SECRET_KEY`, así que el backend local no arranca. Si el emulador tiene datos cifrados con el default viejo, hace falta también `APP_CRYPTO_OLD_SECRET_KEY`. Documentar un ejemplo o hacer que el `.cmd` falle con un mensaje claro.
- [ ] **No se pueden vaciar usuario ni contraseña** de un NVR o cámara: el backend ignora el campo vacío sin avisar. Aceptado por diseño; documentarlo o agregar un flag explícito para borrar.
- [ ] **`cifrar()` deja en texto plano cualquier valor que empiece con `ENC:`** (`CredencialCryptoService`). Previo a este cambio. Una contraseña real con ese prefijo se guarda sin cifrar y la migración la cuenta como fallida.
- [ ] **Tests que faltan:** controllers `/credenciales` (404 y que el log no incluya el valor); el filtro con HEAD y con métodos distintos de GET; la cadena real de filtros con MockMvc.
- [ ] **Riesgo que sigue abierto:** el rol por defecto VISUALIZADOR para cualquier cuenta Firebase sin documento en `usuarios`. Ya no ve credenciales, pero sigue leyendo el resto (M6/M7).
- [ ] **`inventario/CLAUDE.md` §3** dice que el paquete `security` está "(reservado)", pero tiene tres clases en uso.
- [ ] **I-M1** (cambio de password falso en el historial): se atenúa solo porque el front ya no reenvía la contraseña. Verificar y cerrar.

### Comandos a agentes: `fecha_comando` y botón Wazuh (2026-12-17)

Contexto: plan `docs/planes/2026-12-17-comando-fecha-comando.md`. Lo implementó Claude el 2026-12-17 a pedido del usuario, sin commit, en la rama `fix/comando-fecha-comando` (worktree desde `dev`). Revisión independiente: aprobado con observaciones.

- [x] **`fecha_comando` en `tareas/<uuid>`:** `enviarComando` y `enviarComandoMasivo` escriben `FieldValue.serverTimestamp()` junto con `comando`, para que el agente deje de descartar el Update como `REPLAY_DESCARTADO`. Test: `ComputadoraRepositoryComandoTest` (2 tests; fallan sin el fix) (2026-12-17).
- [x] **Botón Wazuh** (`ACTUALIZAR_INSTALADOR`) individual y por lote en `System.jsx`, con confirm que avisa de `config/instalador.activo = true` (2026-12-17).
- [ ] **Prueba manual con el agente real:** apretar Update en una PC de prueba y ver que `tareas/<uuid>.fecha_comando` queda como Timestamp con la hora actual y que el agente ya no loguea `REPLAY_DESCARTADO`. Repetir con lote de 2 PCs.
- [ ] **Confirmar contra el agente C#** (repo aparte) que espera `fecha_comando` como Timestamp de Firestore (se asumió) y que tiene handler para `ACTUALIZAR_INSTALADOR` y lee `config/instalador.activo`. `RESETEAR_ID` y `ACTUALIZAR_DATOS` también pasan a llevar `fecha_comando`.
- [ ] **Probar los botones Wazuh en el navegador** (Network: body de `comando-masivo` con `ACTUALIZAR_INSTALADOR`). El front no tiene tests.
- [ ] **Rebuild de `inventario/public` arrastra el front de dev sin compilar** (último build commiteado `169204c`, 2026-11-13; hay cambios de front posteriores como `66c066d` y `acbdf05` y un chunk `horarioUso-*.js`). Al commitear, dejarlo en commit aparte y avisar en el PR; confirmar que ese front y su backend están validados en prod.
- [ ] **Un comando nuevo pisa a uno pendiente:** hay un solo `comando` por PC con merge, gana el último que escribe (por ejemplo Update y enseguida Wazuh en lote). Paliativo barato: deshabilitar los tres botones de lote con el OR de sus flags. Diseño de fondo: cola de comandos.
- [ ] **Menores:** los botones de lote Update y Wazuh comparten el estado de mensaje (`errorAgenteSeleccion`/`okAgenteSeleccion`); `core.autocrlf` mete cambios de fin de línea en `manifest.webmanifest`, `workbox-*.js` y revisiones de `sw.js` del rebuild.
- [x] **Filtro por área en "Comandos a Máquinas"** (`System.jsx`, 2026-12-17): select "Área" con el catálogo `ubicaciones_computadora` (respaldo: enum `UBICACIONES_COMPUTADORA`, más cualquier ubicación presente en las PCs). Usa el campo `ubicacion` del doc de `computadoras` (ahora lo expone `useComputadorasHW`). El área se muestra junto al UUID de cada PC. Dos correcciones atadas: la selección solo cuenta PCs visibles con los filtros (antes una PC oculta seguía recibiendo el lote) y "Forzar Lectura General" manda solo a las filtradas (antes mandaba a todas aunque el confirm dijera "listadas").
- [ ] **Probar el filtro por área en el navegador:** elegir un área, "Seleccionar Todas", y verificar en Network que `comando-masivo` lleva solo los UUID de esa área. Sin probar: el front no tiene tests y requiere backend y login.
- [ ] **Filtro por área, revisión (aprobado con observaciones):**
  - [x] **`SEGURIDADPRIVAD` legacy (corregido 2026-12-17):** `useComputadorasHW` lee Firestore sin pasar por `Ubicacion.normalizar` del backend, así que el select duplicaba "Seguridad Privada" y las PCs con el valor viejo quedaban fuera del filtro y del lote. `System.jsx` ahora normaliza con `codigoCatalogoDesdeValor(v).toUpperCase()` (helper `ubicacionNormalizada`) antes de comparar y de armar las opciones. Chequeado con node sobre el helper; sin prueba en navegador. Sigue abierto dimensionar cuántas PCs de prod lo tienen (`whereEqualTo("ubicacion","SEGURIDADPRIVAD")`).
  - **Ubicaciones fuera del enum** (`DEPOSITO`, `STOCK`, texto libre) entran como opciones del select; el backend las pasa a `ubicacionStock`. Decisión de producto: dejarlas o filtrar los extras contra el catálogo.
  - **Selección oculta persiste:** al cambiar el filtro, las PCs ocultas siguen marcadas y vuelven al mostrar "Todas"; "Deseleccionar" no las limpia mientras están ocultas. Opcional: podar `idsAgenteSeleccion` a `idsValidos`.
  - **Cambio de comportamiento a mencionar en el PR:** el buscador de texto y el filtro de versión también sacan PCs del lote (antes una PC marcada y oculta igual lo recibía).
  - **Cosmético:** el mensaje de OK (`okAgenteSeleccion`) queda visible tras cambiar el filtro. Sin tests de front para la lógica de filtro.
- [ ] **Lint preexistente** en `useComputadorasHW.js:38` (`react-hooks/set-state-in-effect`); no es de este cambio.
- [ ] **Test de contexto en worktrees:** `InventarioApplicationTests.contextLoads` falla sin `inventario/auth/serviceAccountKey.json` (gitignoreada). Es de entorno; en un worktree hay que copiar la clave a mano para correr la suite completa.

---

## Changelog de este documento

| Fecha | Cambio |
|-------|--------|
| 2026-07-02 | Creación inicial con 10 ítems, fases, spec de televisores, dependencias |
| 2026-07-07 | Movido desde `Documents/MiniAgente-Inventario` a `Desarrollo/MiniAgente-Inventario` |
| 2026-07-07 | Sincronización con código: #1–#2, #5–#9 marcados hechos; #10 parcial; fases reorganizadas; notas de infraestructura (migración tipo, duplicados) y arquitectura de persistencia |
| 2026-11-27 | Sección "Auditoría 2026-11-27" con los hallazgos fuera del plan fix-stock (corrida automática) |
| 2026-12-04 | Plan stock_fichas: se cierran C2 (escritura), A6, A8 y las 3 decisiones; se agregan los pendientes de la revisión |
| 2026-12-07 | Plan asignar-validaciones implementado y revisado (hallazgos 1–3 corregidos); se cierra la línea base de tests rota |
| 2026-07-07 | #4 stock marcado hecho (`/perifericos/stock`, cantidad, PCs Sin Asignar); #3 reclasificado como parcial (PCs ya tienen historial y asignaciones) |
| 2026-12-09 | Seguridad de credenciales: I-C1 e I-C3/I-A2 cerrados en código, I-C2 cerrado en código con la operación en prod pendiente (`66c066d`, sin push ni deploy); #9 actualizado; se agregan los pendientes operativos y los menores de la revisión |
| 2026-12-10 | Seguridad de credenciales deployada en prod (PR #27/#28): I-C1, I-C2 e I-C3/I-A2 cerrados; la operación de rotación se hizo y no había credenciales guardadas, así que se retira la decisión de cambiar contraseñas reales. Botón de ojo para abrir el detalle desde el listado (PR #29/#30). Quedan el deploy del front con el ojito y la prueba manual de cargar y revelar una credencial |
| 2026-12-17 | Comandos a agentes: `fecha_comando` con timestamp de servidor en `tareas` (contra `REPLAY_DESCARTADO`) y botón Wazuh (`ACTUALIZAR_INSTALADOR`). Implementado y revisado, sin commit; quedan las pruebas con el agente real y los menores de la revisión. Se suma el filtro por área en la misma rama (posterior a la revisión, sin revisar) |
