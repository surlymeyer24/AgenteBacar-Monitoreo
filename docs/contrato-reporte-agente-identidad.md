# Contrato: identidad en `POST /api/computadoras/reporte-agente`

El agente (Python / CyberWatch) resuelve la cascada **en el cliente** y envía los campos.
El backend **valida**, **rechaza placeholders** y **nunca inventa** un BIOS UUID.

## Cascada (orden)

1. `bios_uuid` — solo si es real (no `0000…`, no `FFFF…`, no `To Be Filled By O.E.M.`, no vacío)
2. `motherboard_serial` — serial de placa usable
3. `disco_sistema_serial` — serial del disco de sistema / HW estable
4. `machine_guid` — `HKLM\SOFTWARE\Microsoft\Cryptography\MachineGuid`
5. `agente_local_id` — UUID generado por el agente y **persistido en archivo local** del agente
6. `hostname` — **solo display / match débil**. Nunca id único.

El campo `uuid` del documento/payload debe ser el id fuerte elegido por la cascada (no el hostname).

## Campos aceptados (snake o camel)

| Campo | Alternativas | Notas |
|---|---|---|
| `uuid` | | Id del reporte (preferir el de la cascada) |
| `hostname` | | Display; se actualiza en rename |
| `bios_uuid` | `biosUuid` | Se ignora si es placeholder |
| `motherboard_serial` | `motherboardSerial` | |
| `disco_sistema_serial` | `discoSistemaSerial` | |
| `machine_guid` | `machineGuid` | |
| `agente_local_id` | `agenteLocalId` | Obligatorio como último recurso |
| `serial_equipo` | `serialEquipo` | Para absorb PC-5 / marca-modelo-serie |
| `marca` / `modelo` | `fabricante` | Match depósito |
| telemetría existente | `ultima_sincronizacion`, HW, etc. | Sin cambio |

## Respuestas

- `200` + `decision`: `ACTUALIZADA` | `ALTA_NUEVA` | `ABSORBIDA_MANUAL`
- `409 CONFLICT` + `decision: CONFLICTO` + `candidatosUnir` + `conciliacionId` → UI Conciliaciones «¿Unir a NB-10 / PC-5?»

## Qué debe cambiar el agente Python

1. Dejar de usar hostname como `uuid`.
2. Implementar la cascada y guardar `agente_local_id` en disco local.
3. Enviar los campos de la tabla en cada reporte.
4. No fabricar BIOS UUID si SMBIOS viene vacío/OEM.
