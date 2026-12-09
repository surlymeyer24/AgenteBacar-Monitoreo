# Plan: seguridad de credenciales NVR/cámaras (I-C1 + I-C2) — 2026-12-09

Destino al aprobar: `inventario/docs/planes/2026-12-09-seguridad-credenciales.md`.
Rutas relativas a `D:\Desarrollo\MiniAgente-Inventario\inventario` (BE = `src/main/java/com/bacarsa/inventario`, FE = `inventario-front/src`).

## Objetivo y criterios de aceptación
Que ningún usuario autenticado pueda leer contraseñas de NVR/cámaras salvo un ADMINISTRADOR por un endpoint dedicado, y que la clave AES deje de estar en el repo.
- [ ] Ningún `GET/POST/PUT` de `/api/nvrs` y `/api/camaras` (ni `/api/nvrs/{id}/camaras`) devuelve `password`. Devuelven `tienePassword: boolean`.
- [ ] `GET /api/nvrs/{id}/credenciales` y `GET /api/camaras/{id}/credenciales` devuelven `{usuario, password}` solo a ADMINISTRADOR (403 al resto) y loguean uid + id (nunca el valor).
- [ ] Editar un NVR o cámara desde cualquier pantalla ya NO borra usuario ni contraseña (cierra I-C3/I-A2, necesario porque el front deja de precargar la contraseña).
- [ ] Sin `APP_CRYPTO_SECRET_KEY` el backend no arranca. No queda ningún valor por defecto en `application.properties` ni en `CredencialCryptoService`.
- [ ] Los documentos de `nvrs` y `camaras` en prod quedan cifrados con una clave nueva guardada en Secret Manager.

## Fuera de alcance
Rol por defecto VISUALIZADOR / auto-registro (queda como riesgo, ver abajo), cifrar `usuario`, M6/M7, I-M1 (cambio de password falso en historial; se atenúa solo), I-C4, I-A1, vault externo.

## Enfoque
Dos PRs separados, en este orden:
- **PR A (I-C1 + I-C3/I-A2):** solo código, sin operaciones. Se puede deployar solo.
- **PR B (I-C2):** código + migración + operación en prod. Depende de que A esté deployado.

Por qué A primero: es la exposición real hoy (cualquier autenticado lee todo) y no requiere tocar prod. Rotar la clave sin cerrar I-C1 no sirve de nada, porque la API seguiría devolviendo el texto descifrado.

Alternativas descartadas: ocultar solo en el front (la API sigue abierta); `@JsonIgnore` global (el endpoint de revelar necesita el campo); permitir revelar a USUARIO (decidido: solo ADMINISTRADOR); dejar clave de dev en el repo (decidido: obligatoria en todos lados).

## PR A — pasos

1. **DTOs sin password.** `BE/dto/NvrDTO.java:17-18`, `BE/dto/CamaraDTO.java:28-29`. Separar escritura y lectura: el `password` queda aceptado en el request (`@JsonProperty(access = WRITE_ONLY)`) y se agrega `boolean tienePassword` de solo lectura. `BE/services/NvrService.aDto` (L38-45) y `BE/services/CamaraService.aDto` (L53-62): dejar de descifrar; setear `tienePassword = password no vacío`. Verificar: test de servicio que el DTO serializado no contiene `password`.
2. **Endpoint de revelar.** `BE/controller/NvrController.java` y `CamaraController.java`: `GET /{id}/credenciales` → `{usuario, password}` descifrado vía un método nuevo `obtenerCredenciales(id)` en cada service (usa `CredencialCryptoService.descifrar`). Log SLF4J info con `uid` (atributo `request.getAttribute("uid")`) y id. 404 si no existe. Verificar: test de servicio.
3. **Regla de rol.** `BE/security/RoleAuthorizationFilter.java`: la ruta `/api/(nvrs|camaras)/{id}/credenciales` exige ADMINISTRADOR, incluso en GET (hoy VISUALIZADOR pasa todo GET, L73-76). Seguir el patrón de las reglas existentes (L63-127). Verificar: test nuevo (hoy no hay ninguno del filtro) que cubre ADMIN=200, USUARIO=403, VISUALIZADOR=403 en esa ruta, y que el resto de GET sigue igual.
4. **update/crear que no borran.** `NvrService.java:120-128` y `CamaraService.java:232-233,147-149`: si `usuario` o `password` vienen null/blank, conservar el valor existente (hoy el usuario de NVR y ambos de cámara se pisan con null). `fechaAlta` de cámara no se toca en update (I-C3 la cambia a hoy; confirmar en `CamaraService.update`). Verificar: tests de `NvrServiceTest`/`CamaraServiceTest`: update sin credenciales conserva ambas y `fechaAlta`; update con password nuevo la cifra.
5. **Front.** `FE/api/nvrApi.js` y `FE/api/camaraApi.js`: agregar `obtenerCredenciales(id)`. `FE/components/CredentialsField.jsx` (`CredentialsDisplay`): en vez de mostrar `value`, mostrar `••••••••` si `tienePassword` y, solo si el usuario es ADMINISTRADOR, un botón "Revelar" que llama al endpoint y muestra el valor unos segundos. Sin ser admin: sin botón. `FE/pages/NvrDetail.jsx` (L118-119, 129-135, 366-373) y `FE/pages/CamaraDetail.jsx` (L58-59, 79-80, 243-250): no precargar password; en el modal de edición el campo password empieza vacío con placeholder "Dejar vacío para no cambiar" y se envía solo si se escribió. `FE/pages/NvrList.jsx:126,142-143`: el `{...item}` ya no trae password, queda correcto. Verificar a mano (el front no tiene tests): ver pruebas manuales.
6. **Tests de regresión de arquitectura.** Un test (MockMvc o de DTO) que falle si `NvrDTO`/`CamaraDTO` se serializan con la clave `password` en una respuesta de lectura.

## PR B — pasos

0. **Pre-chequeo en prod (lo hacés vos):** ver si Cloud Run tiene seteada `APP_CRYPTO_SECRET_KEY`: `gcloud run services describe inventario-api --region us-central1 --project devbac-42d14 --format="yaml(spec.template.spec.containers[0].env)"` (no pegues el valor). `env-prod.yaml` no la tiene, así que lo más probable es que prod use el default público del repo. Eso decide qué clave es la "vieja" en el paso 3.
1. **Quitar el default.** `BE/security/CredencialCryptoService.java:35` y `src/main/resources/application.properties:48`: `${APP_CRYPTO_SECRET_KEY}` sin fallback; si falta o está vacía, el constructor lanza `IllegalStateException` con mensaje claro. Verificar: test que el servicio no se construye sin clave.
2. **Clave anterior para rotar.** Mismo servicio: propiedad opcional `app.security.crypto.old-secret-key` (`APP_CRYPTO_OLD_SECRET_KEY`). `descifrar` prueba primero la nueva y, si falla el tag GCM, la vieja. Hoy un fallo devuelve el `ENC:` crudo (L114-116): se mantiene ese comportamiento solo si fallan ambas. Verificar: tests de `CredencialCryptoServiceTest` (roundtrip con clave nueva; valor cifrado con la vieja se descifra; valor basura devuelve crudo).
3. **Migración de re-cifrado**, copiando el patrón de `BE/controller/AdminMigracionController.java:117-140`: `POST /api/admin/migracion/recifrar-credenciales`, `dryRun=true` por defecto, flag `app.migration.recifrar-credenciales.enabled` apagado por defecto (403 si está apagado). Servicio nuevo `MigracionRecifradoCredencialesService`: recorre `nvrs` y `camaras`, descifra con la clave nueva/vieja, vuelve a cifrar con la nueva y guarda solo si cambió. Los valores en texto plano legacy también quedan cifrados. Idempotente. Devuelve conteos (revisados, recifrados, ya OK, texto plano cifrado, fallidos), sin valores. Verificar: test unitario con repos mockeados (como `MigracionStockFichasServiceTest`) cubriendo dry-run sin escribir, idempotencia y valor irrecuperable.
4. **Operación en prod (la hacés vos, en este orden):**
   1. Backup de Firestore (`nvrs`, `camaras`) como en el corte de stock.
   2. Generar clave nueva de 32+ bytes aleatorios y guardarla en Secret Manager (`crypto-key`). Nunca en `env-prod.yaml` ni en el chat.
   3. Deploy con `--set-secrets APP_CRYPTO_SECRET_KEY=crypto-key:latest` y `APP_CRYPTO_OLD_SECRET_KEY` apuntando a la clave anterior (el default público del repo si el pre-chequeo confirma que prod lo usa), más `APP_MIGRATION_RECIFRAR_CREDENCIALES_ENABLED=true` (comillas en env vars, `--project devbac-42d14`).
   4. Dry-run por el endpoint, revisar conteos, correr real, correr de nuevo (debe dar 0 recifrados).
   5. Probar revelar una contraseña en la pantalla como ADMIN.
   6. Redeploy sin `OLD_SECRET_KEY` y sin el flag de migración.
5. **Local/dev:** documentar en `README.md` (sección 27) que `APP_CRYPTO_SECRET_KEY` es obligatoria y cómo setearla en local; `.claude/launch.json` o tu entorno la define. Actualizar `inventario/CLAUDE.md` §3 (`security` ya no está "reservado") solo si pedís tocar ese archivo.

## Verificación final
- Tests: `./mvnw.cmd -q test` en `inventario/` (línea base verde desde 2026-12-07). Sin E2E.
- Pruebas manuales PR A (emulador o dev):
  1. Con un usuario sin documento en `usuarios` (VISUALIZADOR): `GET /api/nvrs` no trae `password`; `GET /api/nvrs/{id}/credenciales` da 403.
  2. Con ADMIN: el detalle muestra "Revelar" y muestra la clave correcta.
  3. Editar una cámara desde `/camaras` y desde el detalle sin tocar credenciales: usuario y contraseña siguen ahí y `fechaAlta` no cambia.
  4. Cambiar la contraseña desde el detalle: queda cifrada (`ENC:`) en Firestore y se revela la nueva.
- Pruebas PR B: backend sin la env var no arranca; tras la migración, la contraseña se sigue revelando y en Firestore todo valor empieza con `ENC:`.

## Riesgos y mitigación
- **Perder contraseñas al rotar** (clave vieja equivocada o sin respaldo): backup previo, dry-run con conteo de "fallidos" y no se retira la clave vieja hasta correr la migración dos veces con 0 fallidos.
- **Edición que borra credenciales** al sacar el password del front: lo cubre el paso 4 del PR A, con tests. Es la razón de incluir I-C3/I-A2.
- **El default sigue en el historial de git**: por eso rotar es obligatorio. Tratar la clave vieja como pública y las contraseñas de cámaras/NVR como potencialmente expuestas: **considerar cambiar las contraseñas reales de los equipos**. Es una decisión operativa tuya, aparte del código.
- **Riesgo que queda abierto:** el rol por defecto VISUALIZADOR para cualquier cuenta Firebase sin documento. Con este plan ya no ve credenciales, pero sigue leyendo el resto (M6/M7). Va como pendiente aparte.
- Roles/permisos y datos de clientes son lógica crítica: el plan incluye tests automatizados (unitarios).

## Pendientes relacionados
- **Incluidos:** I-C1, I-C2, I-C3/I-A2 (parte de credenciales y `fechaAlta`). Se tildan también `pendientes.md` #9 "Permisos por rol para ver credenciales" y "No exponer contraseñas" cuando cierre.
- **Quedan:** I-M1 (historial: se atenúa), I-C4, I-A1 (autor "SISTEMA"), I-A3/I-A4/I-A11, M6/M7, rol por defecto. No relacionados: todo lo de stock.
- Corrección de `pendientes.md`: I-C2 cita `application.properties:46`, hoy es la línea 48.

## Preguntas abiertas
Ninguna de diseño. Una dependencia tuya: el resultado del pre-chequeo de prod (PR B, paso 0).
