# SPEC-02 — Configurar una granja (`US-02`)

## Outcome relacionado

- ID: `OUT-09` ([OUT-09-configuracion-de-granja-auditable.md](../outcomes/OUT-09-configuracion-de-granja-auditable.md))
- Resultado esperado: Crear y editar la granja con zona horaria IANA, moneda fija desde el alta, capacidad de cartón configurable y administración de miembros, manteniendo siempre al menos un `OWNER` activo y auditando cada cambio.
- Métrica y meta: `100 %` de altas con membresía `OWNER` y auditoría en la misma transacción; `0` granjas sin `OWNER` activo; `100 %` de validaciones y permisos cubiertos en `mvn -B -ntp -f backend/pom.xml verify`.

## Contexto

### Problema

`develop` solo expone lecturas de selección (`GET /api/v1/farms` y `GET /api/v1/farms/{farmId}/lots`). No existen endpoints para crear/consultar/editar granjas ni para listar o actualizar miembros, aunque el contrato OpenAPI, el modelo PostgreSQL y el flujo P0 (dueño → granja → lote → operador autorizado) ya los definen.

### Alcance

#### Incluye

- `POST /api/v1/farms` (`createFarm`): alta de granja con membresía `OWNER` en la misma transacción.
- `GET /api/v1/farms/{farmId}` (`getFarm`): consulta con el rol del solicitante.
- `PATCH /api/v1/farms/{farmId}` (`updateFarm`): edición parcial solo para `OWNER` de `name`, `timezone` y `unitsPerCarton`.
- `GET /api/v1/farms/{farmId}/members` (`listMembers`): listado paginado por cursor para `OWNER` y `ADMIN`.
- `PUT /api/v1/farms/{farmId}/members/{userId}` (`setMember`): upsert de membresía solo para `OWNER`, con protección del último `OWNER` activo.
- Validaciones de `name`, `timezone` IANA, `unitsPerCarton`, `currency`, `role` y `active`.
- Auditoría en `audit_event` dentro de la misma transacción: `FARM_CREATED`, `FARM_UPDATED`, `FARM_MEMBER_UPDATED`.
- Pruebas de integración con PostgreSQL 16 y MockMvc.

#### Fuera de alcance

- Creación de cuentas `app_user` (se aprovisionan por el equipo/otras historias).
- CRUD de lotes (`US-03`), población (`US-04`), jornadas (`US-05`/`US-06`) y demás módulos.
- Recuperación de contraseña, federación de identidad y rate limiting.
- Columna `farm.status`: no está en `farm` (`V1`/`V2`) ni en el esquema `Farm` de OpenAPI; no se agrega migración sin contrato.

## Historia de usuario

Como dueño, quiero registrar y editar los datos básicos de mi granja, para que lotes, usuarios y movimientos queden asociados a una unidad productiva.

- **Actor:** `OWNER` para configuración y miembros; `ADMIN`/`OPERATOR` solo consultan según su rol.
- **Valor:** contexto operativo, zona horaria correcta y aislamiento de datos.

## Reglas de negocio

- [x] **Creación:** cualquier usuario autenticado puede crear una granja; se insertan `farm` y `farm_user(role='OWNER', active=true)` y el evento `FARM_CREATED` en una única transacción. Si falla cualquier paso, no queda ni la granja ni la membresía.
- [x] **Identificador:** cada granja recibe un UUID generado por PostgreSQL (`gen_random_uuid()`).
- [x] **Nombre:** obligatorio, no en blanco tras `trim`, `1..160` caracteres; se persiste recortado.
- [x] **Zona horaria:** obligatoria, `1..80` caracteres y válida mediante `ZoneId.of` (IANA); un valor inválido responde `422 VALIDATION_ERROR` en `fields[].field = "timezone"`. Las fechas operativas de los demás servicios se interpretan con la zona persistida en `farm.timezone`.
- [x] **Capacidad del cartón:** `unitsPerCarton` opcional al crear (por defecto `30`), entero `1..1000`; editable por `PATCH`.
- [x] **Moneda:** `currency` opcional al crear (por defecto `COP`), patrón `^[A-Z]{3}$`; se fija en el alta y no se edita en `PATCH` (los históricos conservan la moneda registrada).
- [x] **Campos desconocidos:** un campo no previsto en el cuerpo de granja o membresía responde `422 VALIDATION_ERROR` con `fields[].field = "body"`.
- [x] **Consulta:** `GET /farms/{farmId}` responde para `OWNER`, `ADMIN` u `OPERATOR` con membresía activa y devuelve el `role` del solicitante. Una granja ajena, inexistente o con membresía inactiva responde `404 NOT_FOUND`.
- [x] **Edición parcial:** `PATCH /farms/{farmId}` solo está autorizado para `OWNER`; `ADMIN`/`OPERATOR` reciben `403 FORBIDDEN`. Solo se actualizan los campos presentes; un cuerpo `{}` es un no-op `200` que no modifica ni audita. Un campo presente con valor inválido o `null` responde `422 VALIDATION_ERROR`.
- [x] **Miembros:** `GET /farms/{farmId}/members` permite `OWNER` y `ADMIN` (`OPERATOR` → `403`; sin membresía activa → `404`), incluye miembros activos e inactivos y pagina con cursor opaco (`limit` `1..100`, defecto `25`).
- [x] **Actualización de membresía:** `PUT /farms/{farmId}/members/{userId}` solo lo permite `OWNER`. La cuenta destino debe existir en `app_user` (`404 NOT_FOUND` si no existe). Si existe la membresía se actualiza; si no existía, se crea (upsert) con el rol y estado indicados. Los mismos valores repetidos devuelven `200` sin generar nueva auditoría.
- [x] **Último dueño activo:** antes de confirmar el cambio se bloquea la fila `farm` con `SELECT ... FOR UPDATE` y, tras aplicar el cambio de membresía, se cuentan los `OWNER` activos de la granja. Si el conteo es `0`, la transacción se revierte y se responde `409 LAST_ACTIVE_OWNER_REQUIRED`; no se escribe evento de auditoría ni cambia la membresía.
- [x] **Auditoría:** cada alta o cambio efectivo inserta en `audit_event` (misma transacción, `trace_id`, `actor_user_id`, `actor_username`) con detalle sin secretos:
  - `FARM_CREATED` (`entity_type = FARM`, `entity_id = farmId`, detalle: `name`, `timezone`, `unitsPerCarton`, `currency`).
  - `FARM_UPDATED` (`entity_type = FARM`, `entity_id = farmId`, detalle `changes` con `{from, to}` por campo modificado).
  - `FARM_MEMBER_UPDATED` (`entity_type = FARM_USER`, `entity_id = targetUserId`, detalle: `userId`, `username`, `role`, `active` y `previousRole`/`previousActive` cuando existía membresía).

## Flujo principal

### 1. Crear granja (`POST /api/v1/farms`)

1. `AuthenticatedUser.fromAuthentication` obtiene la identidad del JWT.
2. `FarmInputs.parseCreate` valida campos requeridos/opcionales y valores permitidos.
3. En una transacción: se inserta `farm`, se inserta `farm_user` con `OWNER` activo y se registra `FARM_CREATED` en `audit_event`.
4. Responde `201 Created` con `Farm` (`role: OWNER`) y cabecera `X-Trace-Id`.

### 2. Consultar granja (`GET /api/v1/farms/{farmId}`)

1. `FarmAccessService.requireRole(farmId, userId, OWNER, ADMIN, OPERATOR)` verifica membresía activa (`404`) y rol (`403`).
2. Se lee `farm` y se responde `200 OK` con los datos de configuración y el rol del solicitante.

### 3. Editar granja (`PATCH /api/v1/farms/{farmId}`)

1. `FarmAccessService.requireRole(farmId, userId, OWNER)` autoriza solo al dueño.
2. `FarmInputs.parseUpdate` valida el cuerpo parcial (campos opcionales; `{}` permitido).
3. Se bloquea la fila `farm` con `FOR UPDATE`, se calculan los cambios efectivos, se actualiza `farm` si hay cambios y se registra `FARM_UPDATED`; si no hay cambios se responde `200` sin auditoría.
4. Responde `200 OK` con la granja actualizada (la moneda no cambia).

### 4. Listar miembros (`GET /api/v1/farms/{farmId}/members`)

1. `FarmAccessService.requireRole(farmId, userId, OWNER, ADMIN)` autoriza la consulta.
2. `CursorCodec.normalizeLimit` normaliza `limit`; se decodifica el cursor con alcance `members:<userId>:<farmId>`.
3. Se consulta `farm_user JOIN app_user` ordenado por `user_id` con `limit + 1` filas; si hay sobrante se devuelve `nextCursor`.
4. Responde `200 OK` con `items[]` y `nextCursor`.

### 5. Actualizar membresía (`PUT /api/v1/farms/{farmId}/members/{userId}`)

1. `FarmAccessService.requireRole(farmId, actor.userId(), OWNER)` verifica al dueño.
2. `FarmInputs.parseMember` exige `role` válido y `active` booleano.
3. Se bloquea la fila `farm` con `FOR UPDATE`, se verifica que `app_user` exista (`404`) y se lee la membresía previa.
4. Si no cambian los valores, se responde `200` sin escritura ni auditoría.
5. Se ejecuta upsert en `farm_user`; se cuentan `OWNER` activos; si es `0` se lanza `409 LAST_ACTIVE_OWNER_REQUIRED` y se revierte todo.
6. Se registra `FARM_MEMBER_UPDATED` y se responde `200 OK` con `Member`.

## Casos alternos y errores

- **Sin autenticación, token inválido o expirado:** `401 UNAUTHENTICATED`.
- **JSON malformado o cuerpo ausente:** `400 BAD_REQUEST`.
- **Campos faltantes, tipos incorrectos, nombres vacíos, zona IANA inválida, moneda no válida, cartón fuera de `1..1000`, rol desconocido o `active` no booleano:** `422 VALIDATION_ERROR` con `fields`.
- **Granja inexistente, ajena o membresía inactiva:** `404 NOT_FOUND`.
- **Rol insuficiente (`ADMIN`/`OPERATOR` editando granja; `OPERATOR` o cualquier no-`OWNER` actualizando miembros; `OPERATOR` listando miembros):** `403 FORBIDDEN`.
- **Cuenta destino inexistente en `PUT` de membresía:** `404 NOT_FOUND`.
- **Intento de dejar la granja sin `OWNER` activo:** `409 LAST_ACTIVE_OWNER_REQUIRED` y rollback.
- **Cursor o `limit` inválidos en listado de miembros:** `400 BAD_REQUEST`.

## Contrato técnico

### API, evento o pantalla

Definido en [docs/api/openapi.yaml](../api/openapi.yaml):
- `POST /api/v1/farms` (`createFarm`, `201`)
- `GET /api/v1/farms/{farmId}` (`getFarm`, `200`)
- `PATCH /api/v1/farms/{farmId}` (`updateFarm`, `200`)
- `GET /api/v1/farms/{farmId}/members` (`listMembers`, `200`)
- `PUT /api/v1/farms/{farmId}/members/{userId}` (`setMember`, `200`)

### Request / estado de entrada

```json
// POST /api/v1/farms
{"name": "Granja La Esperanza", "timezone": "America/Bogota"}
```

```json
// PATCH /api/v1/farms/{farmId}
{"name": "Granja Norte", "timezone": "Europe/Madrid", "unitsPerCarton": 24}
```

```json
// PUT /api/v1/farms/{farmId}/members/{userId}
{"role": "OWNER", "active": true}
```

### Response / estado de salida

```json
// 201 Farm
{
  "id": "11111111-1111-4111-8111-111111111111",
  "name": "Granja La Esperanza",
  "timezone": "America/Bogota",
  "unitsPerCarton": 30,
  "currency": "COP",
  "role": "OWNER",
  "createdAt": "2026-12-17T20:00:00Z"
}
```

```json
// 200 Member
{"userId": "aaaa2222-2222-4222-8222-222222222222", "username": "admin_a", "role": "ADMIN", "active": true}
```

## Datos y seguridad

- **Entidades o tablas afectadas:** `farm` (lectura/escritura), `app_user` (lectura por `userId`), `farm_user` (lectura/escritura), `audit_event` (inserción). No se requieren migraciones nuevas: `V1` y `V2` ya definen `farm.timezone`, `farm.currency`, `farm.units_per_carton`, `farm_user.role/active`, la PK compuesta `(farm_id, user_id)` y las columnas de auditoría.
- **Comentario de base de datos:** la regla «al menos un `OWNER` activo» no se puede expresar como restricción de fila/columna en PostgreSQL; se garantiza en el servicio dentro de la transacción bloqueando la fila `farm` (`FOR UPDATE`) antes de modificar `farm_user`. No se cambia el esquema ni se reescriben migraciones publicadas.
- **Roles autorizados:** alta de granja: cualquier usuario autenticado; consulta: `OWNER`/`ADMIN`/`OPERATOR`; edición y `PUT` de miembros: solo `OWNER`; listado de miembros: `OWNER`/`ADMIN`.
- **Datos sensibles:** no se reciben ni devuelven contraseñas en estos endpoints; la auditoría no almacena tokens, contraseñas ni datos personales, solo nombre de usuario y campos de configuración/membresía.
- **Auditoría requerida:** `FARM_CREATED`, `FARM_UPDATED`, `FARM_MEMBER_UPDATED` en la misma transacción de la escritura, con `trace_id` propagado por `TraceIdFilter`. Se usa el puerto `AuditRecorder` desacoplado para facilitar la consolidación de US-17.

## Criterios de aceptación

- [x] Se puede crear una granja con nombre y zona horaria IANA.
- [x] La granja recibe un identificador único UUID.
- [x] Las fechas operativas respetan la zona horaria configurada (se persiste una zona IANA válida que consumen los servicios de jornadas y población).
- [x] Solo el dueño puede modificar la configuración y las membresías.
- [x] La creación y los cambios efectivos quedan auditados.
- [x] Una granja no puede quedar sin dueño activo (`409 LAST_ACTIVE_OWNER_REQUIRED`).
- [x] Los endpoints coinciden con `docs/api/openapi.yaml` y `docs/API.md`.

## Pruebas y evidencia

- **Integración PostgreSQL/MockMvc:** [`FarmIntegrationTest`](../../backend/src/test/java/com/kipegg/farm/FarmIntegrationTest.java) (9 pruebas) cubre:
  - Alta con valores por defecto (`COP`, `30`), UUID, `role: OWNER`, membresía activa, `FARM_CREATED` con `traceId` y detalle en la misma transacción.
  - Alta con `unitsPerCarton`/`currency` personalizados e identificadores distintos.
  - Validaciones `422` de `timezone`, `name`, `currency`, `unitsPerCarton` y campos desconocidos sin persistir datos; `400` JSON malformado y `401` sin token.
  - Consulta con `OWNER`/`ADMIN`/`OPERATOR`, membresía inactiva y granja ajena (`404`), y `401`.
  - `PATCH` solo `OWNER` (`403` para `ADMIN`/`OPERATOR`, `404` ajeno), actualización parcial, `createdAt` y `currency` estables, `{}` no-op sin auditoría, `FARM_UPDATED` con `from`/`to`, validación de zona horaria y rechazo de moneda.
  - Listado de miembros paginado por cursor, incluye inactivos, `OWNER`/`ADMIN` permitidos, `OPERATOR` `403`, ajeno `404`, cursor inválido `400`.
  - `PUT` de membresía: solo `OWNER`, upsert de cuenta existente, cambios de rol auditados, valores repetidos sin auditoría extra, cuenta inexistente `404`, validaciones `422`, y `409 LAST_ACTIVE_OWNER_REQUIRED` con rollback verificado en transacción real (sin transacción de prueba).
- **Comando ejecutado y resultado:** el 17 de diciembre de 2026, con Java 21.0.13.1, Maven 3.9.9 y PostgreSQL 16.16 temporal:
  - `mvn -B -ntp -f backend/pom.xml -Dtest=FarmIntegrationTest test` → `Tests run: 9, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`).
  - `mvn -B -ntp -f backend/pom.xml verify` → `Tests run: 66, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`), incluidas migraciones `V1`→`V2` y las suites existentes de seguridad, jornadas, población, inventario, dashboard y reportes.
  - `git diff --check HEAD` → sin errores.
  - Nota de documentación: se actualizó la descripción de `setMember` en `docs/api/openapi.yaml` y se agregó `LAST_ACTIVE_OWNER_REQUIRED` a la tabla de errores de `docs/API.md`; el validador OpenAPI local no estaba instalado en este entorno y queda cubierto por `ward check`/CI.

## Decisiones y preguntas abiertas

- **Estado de la granja:** la issue lo menciona en el alcance, pero no existe en el modelo ni en OpenAPI. No se agrega columna en US-02; se usa `farm_user.active` para el acceso y se deja pendiente confirmar si el equipo requiere un estado operativo explícito en una migración posterior.
- **`PUT /members/{userId}`:** se interpreta como upsert para una cuenta existente (`app_user`), no como creación de usuarios; una cuenta inexistente devuelve `404`.
- **Código de conflicto:** se usa `LAST_ACTIVE_OWNER_REQUIRED` para el `409`; se recomienda reflejarlo en `docs/API.md` y en OpenAPI si el equipo lo aprueba.
- **`PATCH {}`:** se acepta como no-op `200` sin auditoría, coherente con `required: []` de `FarmUpdate`.
