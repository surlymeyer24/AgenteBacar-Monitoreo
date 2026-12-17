# Plan: Update del inventario con `fecha_comando` fresca

## Context
El botón **Update** (System.jsx) manda `ACTUALIZAR_AGENTE` a `tareas/<uuid>`, pero el backend solo escribe `{comando}`. El agente C# (repo aparte, no está acá) descarta el comando como `REPLAY_DESCARTADO` porque no hay `fecha_comando` reciente. Objetivo: que cada comando lleve `fecha_comando = serverTimestamp()`. Opcional: botón para `ACTUALIZAR_INSTALADOR` (Wazuh).

Confirmado leyendo el código:
- `ComputadoraRepository.java:898-903` (`enviarComando`) y `:909-925` (`enviarComandoMasivo`) arman `data` solo con `"comando"`, y hacen `set(..., SetOptions.merge())`.
- `ComputadoraService.enviarComando` (`:644`) solo valida existencia; `enviarComandoMasivo` (`:862`) delega directo. Sin lista blanca de comandos → `ACTUALIZAR_INSTALADOR` pasa sin tocar backend.
- Front: todo pasa por `enviarComandoAMaquinas` → `POST /api/computadoras/comando-masivo` (`useComandoHW.js`), incluso el individual.
- No hay ninguna mención de `fecha_comando` en el repo fuera de `public/assets` (el consumidor es el agente C#).
- Backend: Maven con wrapper, Mockito disponible vía `spring-boot-starter-test`. No existe test de `ComputadoraRepository`; los tests de servicio están en `src/test/java/com/bacarsa/inventario/services/`.
- `inventario/public` está versionado (121 archivos; outDir de Vite = `../public`). Build: `npm run build` en `inventario/inventario-front`.
- Pendientes: el archivo es `inventario/docs/pendientes.md` (minúsculas, no `docs/PENDIENTES.md`). Nada bloquea. No existe `AGENTS.md`; mandan los `CLAUDE.md` del repo.

## Fuera de alcance
- Agente C# (validación de replay, handler de `ACTUALIZAR_INSTALADOR`).
- Lista blanca de comandos en el service.
- Los `public/assets` borrados de la rama actual (ver Paso 0).

## Enfoque
Agregar `fecha_comando` con `FieldValue.serverTimestamp()` en ambos métodos del repositorio. Un solo punto de escritura cubre individual y masivo. En el masivo el mismo `data` se reutiliza en los lotes: el sentinel de servidor es válido en cada `batch.set`, y cada documento recibe el timestamp del commit de su lote. Descartada: mandar la hora desde el front/backend con `Instant.now()` (depende del reloj del servidor/cliente y puede desfasarse contra el agente).

## Pasos
0. **Rama limpia.** La rama actual `fix/stock-mini-pc-tipo-equipo` tiene cambios sin commitear ajenos (assets borrados, `.claude/launch.json`). Crear la rama nueva desde `dev` (p. ej. `fix/comando-fecha-comando`) sin arrastrar esos cambios: `git stash -u` o `git worktree add` desde `dev`. No commitear nada sin que lo pidas.
1. **Backend** — `inventario/src/main/java/com/bacarsa/inventario/repository/ComputadoraRepository.java`:
   - `enviarComando` (después de `:901`) y `enviarComandoMasivo` (después de `:912`): `data.put("fecha_comando", com.google.cloud.firestore.FieldValue.serverTimestamp());`
   - Ajustar el Javadoc de `:895` a `{ comando, fecha_comando }`.
   - Verificar: `mvnw.cmd -q compile` desde `inventario/`.
2. **Test** — nuevo `inventario/src/test/java/com/bacarsa/inventario/repository/ComputadoraRepositoryComandoTest.java` (Mockito, sin Firestore real):
   - Mockear `Firestore`, `CollectionReference`, `DocumentReference`, `WriteBatch` y `ApiFuture`/`WriteResult`; construir `new ComputadoraRepository(firestore, "computadoras", "programas", "historial_horario", "tareas")`.
   - Caso individual: `ArgumentCaptor<Map>` sobre `ref.set(map, SetOptions.merge())`; assert `comando` correcto y `fecha_comando == FieldValue.serverTimestamp()` (el sentinel es comparable con `equals`).
   - Caso masivo: 2 uuids → `batch.set` capturado en ambos con `fecha_comando`; retorno 2.
   - Verificar: `mvnw.cmd test -Dtest=ComputadoraRepositoryComandoTest`, luego `mvnw.cmd test` completo.
3. **Botón Wazuh (aprobado, commit separado)** — front en `inventario/inventario-front/src`:
   - `hooks/useComandoHW.js` (return, ~`:81`): `enviarActualizarInstalador: () => enviar('ACTUALIZAR_INSTALADOR'),` y sumar `ACTUALIZAR_INSTALADOR` al JSDoc de `:23`.
   - `pages/System.jsx`: en `NodoComando` (`:46-75`, botones en `:129-142`) botón individual con `window.confirm` (mismo patrón que `ACTUALIZAR_AGENTE`, `:55-59`); en el bloque masivo (`:282-298`) handler y botón análogo. El texto del confirm avisa que requiere `config/instalador.activo = true`.
   - Reconstruir: `npm run build` en `inventario/inventario-front` (regenera `inventario/public/assets`).
   - Verificar: `npm run build` sin errores; probar en el emulador/preview que el botón envía `ACTUALIZAR_INSTALADOR` (Network: body de `comando-masivo`).

## Verificación final
- Automática: `mvnw.cmd test` en `inventario/` (incluye el test nuevo). No se corre E2E.
- Manual: apretar **Update** en una PC de prueba y revisar en Firestore que `tareas/<uuid>.fecha_comando` es un Timestamp con la hora actual y que el agente ya no loguea `REPLAY_DESCARTADO`. Repetir con envío masivo a 2 PCs de prueba. (Lo último depende del agente C#, fuera de este repo.)

## Riesgos
- Dato crítico: cola de comandos a agentes (`tareas`). Si falla, el agente sigue sin ejecutar el Update; no se corrompe inventario. Merge preserva el resto del documento.
- El agente podría exigir que `fecha_comando` sea más nueva que la última ejecución: el timestamp de servidor lo cumple. Si exige otro nombre/tipo (string ISO vs Timestamp), habría que ajustar; confirmar contra el agente antes de desplegar.
- Rebuild del front toca ~100+ archivos en `public/assets` (hashes nuevos): mantenerlo en un commit aparte del cambio de backend.
- `ACTUALIZAR_INSTALADOR` sin soporte/flag en el agente es no-op o descarte: por eso el confirm.

## Pendientes relacionados
No relacionados, no se tocan (solo mención): `inventario/docs/pendientes.md:405` (M6/M7 lecturas abiertas sobre `tareas`), y en `inventario/plan-seguridad.md` auditoría de comandos (§3.2), rate limit (§3.3) y URL del instalador de `ACTUALIZAR_AGENTE` (l.355-358). También quedan afuera los cambios sin commitear de la rama actual (assets borrados, `.claude/launch.json`).
Al cerrar: agregar a `inventario/docs/pendientes.md` lo no verificado (comportamiento real del agente con `fecha_comando`).

## Preguntas abiertas
Ninguna. Decidido: el Paso 3 (Wazuh) va en la misma rama como commit aparte; `fecha_comando` es Timestamp de Firestore.

## Entrega
Tras la aprobación: guardar este plan en `inventario/docs/planes/2026-12-17-comando-fecha-comando.md` (donde están los otros planes) y frenar (implementa Cursor).
