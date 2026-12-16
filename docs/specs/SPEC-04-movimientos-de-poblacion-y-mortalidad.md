# SPEC-04 — Movimientos de población y mortalidad (`US-04`)

## Outcome relacionado

- ID: `OUT-04` ([OUT-04-trazabilidad-y-exactitud-de-poblacion.md](../outcomes/OUT-04-trazabilidad-y-exactitud-de-poblacion.md))
- Resultado esperado: Registro transaccional, idempotente y auditable de altas, mortalidades fuera de jornada y traslados entre lotes dentro de una misma granja, manteniendo `lot.current_birds` consistente en todo momento.
- Métrica y meta: `0` saldos negativos o traslados incompletos, `100 %` de trazabilidad (`created_by`, `audit_event`, `traceId`) y cobertura completa de los criterios de aceptación en `mvn -f backend/pom.xml test`.

## Contexto

### Problema

El contrato [openapi.yaml](../api/openapi.yaml) y las migraciones [V1](../backend/src/main/resources/db/migration/V1__initial_schema.sql) / [V2](../backend/src/main/resources/db/migration/V2__operational_contract.sql) ya definen la estructura de `lot` y `population_event`, pero el backend Spring Boot aún no implementa los endpoints ni la lógica transaccional de `US-04`.

### Alcance

#### Incluye

- `GET /api/v1/farms/{farmId}/lots/{lotId}/population-events` (`listPopulationEvents`): consulta paginada por cursor de movimientos del lote.
- `POST /api/v1/farms/{farmId}/lots/{lotId}/population-events` (`recordPopulationEvent`): registro idempotente de `ADDITION` o `MORTALITY` fuera de jornada.
- `POST /api/v1/farms/{farmId}/population-transfers` (`transferPopulation`): traslado idempotente entre dos lotes de la misma granja (`TRANSFER_OUT` + `TRANSFER_IN` correlacionados por `transfer_id`).
- Actualización transaccional de `lot.current_birds` con bloqueo pesimista (`FOR UPDATE`, ordenado por UUID en traslados).
- Método de dominio reutilizable para que `US-06` registre la mortalidad originada en una jornada diaria (`daily_record_id`) una sola vez.
- Registro en `audit_event` dentro de la misma transacción mediante un componente desacoplado compatible con `US-17`.
- Pruebas unitarias, WebMvc (`MockMvc`) y de integración contra PostgreSQL 16.

#### Fuera de alcance

- Endpoints CRUD de lotes (`US-03`: `/farms/{farmId}/lots`, `/close`).
- Endpoint de jornadas diarias (`US-05`/`US-06`: `/daily-records`).
- Traslados entre granjas distintas (no soportado por el modelo actual).
- Endpoint de consulta de auditoría (`US-17`: `GET /audit-events`).

## Historia de usuario

Como `OPERATOR`, `ADMIN` u `OWNER`, quiero registrar mortalidad y movimientos de población, para conocer las aves vivas disponibles de cada lote.

- **Actor:** `OPERATOR`, `ADMIN` u `OWNER` según el tipo de movimiento y estado del lote.
- **Valor:** población real para calcular postura, mortalidad y productividad.

## Reglas de negocio

- [x] **Tipos permitidos:** `eventType` se limita en `population_event` a `ADDITION`, `MORTALITY`, `TRANSFER_IN` y `TRANSFER_OUT`. En `POST /population-events` solo se aceptan `ADDITION` y `MORTALITY`; `TRANSFER_IN` y `TRANSFER_OUT` solo se crean mediante `POST /population-transfers`.
- [x] **Cantidad positiva:** `quantity` debe ser un entero mayor o igual a `1` (`1..2147483647`).
- [x] **Stock de aves disponible:** en `MORTALITY` y `TRANSFER_OUT`, `quantity <= lot.current_birds`. Nunca se permite que `current_birds` sea menor que `0`.
- [x] **Fecha y motivo obligatorios:** `eventDate` (`YYYY-MM-DD`) y `reason` (texto no vacío tras `trim`, longitud `1..255`) son obligatorios tanto en ajustes como en traslados.
- [x] **Rango de fecha operativa:** usando la zona horaria `farm.timezone`:
  - `eventDate >= lot.entry_date` (no puede ser anterior al ingreso del lote).
  - `eventDate <= LocalDate.now(ZoneId.of(farm.timezone))` (no se permiten fechas futuras).
  - En correcciones históricas de `OWNER` sobre un lote `CLOSED`, además `eventDate <= lot.closed_at.atZone(farmZone).toLocalDate()`.
- [x] **Permisos por rol y estado del lote:**
  - `listPopulationEvents`: `OWNER`, `ADMIN`, `OPERATOR`.
  - `recordPopulationEvent`:
    - `OPERATOR`: solo `MORTALITY` y únicamente sobre lote `ACTIVE`. Si intenta `ADDITION`, responde `403 FORBIDDEN`.
    - `ADMIN`: `MORTALITY` y `ADDITION`, únicamente sobre lote `ACTIVE`.
    - `OWNER`: `MORTALITY` y `ADDITION` sobre lote `ACTIVE`, y es el **único rol** autorizado para registrar un ajuste histórico sobre un lote `CLOSED` (con `eventDate <= fecha de cierre`).
    - Si un `OPERATOR` o `ADMIN` intenta modificar un lote `CLOSED`, responde `409 LOT_CLOSED`.
  - `transferPopulation`:
    - Solo `OWNER` o `ADMIN` (`OPERATOR` recibe `403 FORBIDDEN`).
    - `sourceLotId` y `destinationLotId` deben pertenecer a la misma `farmId` (`404 NOT_FOUND` si alguno no existe o pertenece a otra granja).
    - `sourceLotId` y `destinationLotId` deben ser distintos (`422 VALIDATION_ERROR`).
    - Ambos lotes deben estar en estado `ACTIVE` (`409 LOT_CLOSED` si cualquiera está `CLOSED`).
- [x] **Atomicidad y concurrencia:**
  - Toda escritura actualiza `lot.current_birds`, inserta en `population_event`, inserta en `audit_event` y guarda la respuesta en `api_idempotency` dentro de la misma transacción.
  - En `recordPopulationEvent` se bloquea el lote con `FOR UPDATE`.
  - En `transferPopulation` se bloquean ambos lotes con `FOR UPDATE` en orden ascendente de `UUID` para prevenir deadlocks, y se insertan las dos filas (`TRANSFER_OUT` y `TRANSFER_IN`) con el mismo `transfer_id`.
- [x] **Trazabilidad:** `population_event.created_by` almacena siempre el `userId` del `AuthenticatedUser` que ejecuta la operación.

## Flujo principal

### 1. Ajuste de población (`POST /api/v1/farms/{farmId}/lots/{lotId}/population-events`)

1. `FarmAccessService.requireRole(farmId, auth, OWNER, ADMIN, OPERATOR)` verifica membresía activa en la granja (`404` si no pertenece).
2. Se valida la cabecera obligatoria `Idempotency-Key` (UUID) y el cuerpo `AdjustmentInput` (`@Valid`).
3. `IdempotencyService.execute(...)` verifica si la clave ya existe para `(farmId, userId, "POST /population-events/" + lotId, key)` (reproduce respuesta o lanza `409 IDEMPOTENCY_KEY_REUSED`).
4. Dentro de la transacción:
   - Se valida permiso funcional de rol vs `eventType` (`OPERATOR` no puede `ADDITION` → `403 FORBIDDEN`).
   - Se bloquea el lote (`lotId` y `farmId`, `FOR UPDATE`; `404` si no existe en esa granja).
   - Si `lot.status == CLOSED` y el rol no es `OWNER` → `409 LOT_CLOSED`.
   - Se valida `eventDate` contra `farm.timezone`, `lot.entry_date` y (si está `CLOSED`) `lot.closed_at`.
   - Si es `MORTALITY` y `lot.current_birds < quantity` → `409 INSUFFICIENT_BIRDS`.
   - Se actualiza `lot.current_birds` (`+ quantity` para `ADDITION`, `- quantity` para `MORTALITY`).
   - Se inserta `population_event` (`daily_record_id = null`, `transfer_id = null`, `created_by = userId`).
   - Se registra `audit_event` (`POPULATION_EVENT_RECORDED`) con `traceId`.
5. Responde `201 Created` con `PopulationEvent`.

### 2. Traslado entre lotes (`POST /api/v1/farms/{farmId}/population-transfers`)

1. `FarmAccessService.requireRole(farmId, auth, OWNER, ADMIN)` verifica acceso (`403` para `OPERATOR`, `404` si no es miembro).
2. Se valida `Idempotency-Key` y `TransferInput` (`sourceLotId != destinationLotId`).
3. `IdempotencyService.execute(...)` gestiona idempotencia para `"POST /population-transfers"`.
4. Dentro de la transacción:
   - Se bloquean `sourceLotId` y `destinationLotId` en orden ascendente de UUID (`FOR UPDATE`); si alguno no existe en `farmId` → `404 NOT_FOUND`.
   - Si alguno está `CLOSED` → `409 LOT_CLOSED`.
   - Se valida `eventDate` contra `farm.timezone` y el `entry_date` de ambos lotes.
   - Si `sourceLot.current_birds < quantity` → `409 INSUFFICIENT_BIRDS`.
   - Se descuenta `quantity` del lote origen y se suma `quantity` al lote destino.
   - Se genera `transferId = UUID.randomUUID()` y se insertan `TRANSFER_OUT` (origen) y `TRANSFER_IN` (destino).
   - Se registra `audit_event` (`POPULATION_TRANSFER_RECORDED`) con `traceId`.
5. Responde `201 Created` con `Transfer`.

### 3. Listado de movimientos (`GET /api/v1/farms/{farmId}/lots/{lotId}/population-events`)

1. `FarmAccessService.requireRole(farmId, auth, OWNER, ADMIN, OPERATOR)` valida acceso.
2. Verifica que `lotId` pertenezca a `farmId` (`404 NOT_FOUND` si no existe).
3. Normaliza `limit` (`CursorCodec.normalizeLimit`, defecto `25`, máx `100`) y decodifica `cursor` (`event_date|created_at|id` en Base64 URL-safe).
4. Consulta `population_event` ordenado por `event_date DESC, created_at DESC, id DESC` trayendo `limit + 1` filas para calcular `nextCursor`.
5. Responde `200 OK` con `PopulationEventPage` (`items`, `nextCursor`).

## Casos alternos y errores

- **Granja ajena o lote de otra granja:** `404 NOT_FOUND`.
- **Rol insuficiente (`OPERATOR` intentando `ADDITION` o `population-transfers`):** `403 FORBIDDEN`.
- **Lote cerrado para `OPERATOR`/`ADMIN` o traslado con lote cerrado:** `409 LOT_CLOSED`.
- **Cantidad supera `current_birds` disponible:** `409 INSUFFICIENT_BIRDS`.
- **Reintento con mismo `Idempotency-Key` y distinto payload:** `409 IDEMPOTENCY_KEY_REUSED`.
- **Reintento con mismo `Idempotency-Key` e idéntico payload:** devuelve la respuesta `201` original sin modificar `current_birds`.
- **`sourceLotId == destinationLotId`, `quantity <= 0`, `reason` vacío/en blanco, `eventType` inválido, o `eventDate` fuera de rango (`< entry_date`, futura, o `> closed_at`):** `422 VALIDATION_ERROR` con detalle en `fields`.
- **Falta `Idempotency-Key` o formato UUID inválido / cursor inválido:** `400 BAD_REQUEST`.

## Contrato técnico

### API, evento o pantalla

Definido en [docs/api/openapi.yaml](../api/openapi.yaml):
- `GET /api/v1/farms/{farmId}/lots/{lotId}/population-events`
- `POST /api/v1/farms/{farmId}/lots/{lotId}/population-events`
- `POST /api/v1/farms/{farmId}/population-transfers`

### Request / estado de entrada

```json
// POST /api/v1/farms/{farmId}/lots/{lotId}/population-events
{
  "eventDate": "2026-12-15",
  "eventType": "MORTALITY",
  "quantity": 3,
  "reason": "Baja por golpe de calor en galpón 1"
}
```

```json
// POST /api/v1/farms/{farmId}/population-transfers
{
  "sourceLotId": "33333333-3333-4333-8333-333333333301",
  "destinationLotId": "33333333-3333-4333-8333-333333333302",
  "eventDate": "2026-12-15",
  "quantity": 25,
  "reason": "Reubicación por densidad del galpón"
}
```

### Response / estado de salida

```json
// 201 PopulationEvent
{
  "id": "e1a2b3c4-0000-4000-8000-000000000001",
  "lotId": "33333333-3333-4333-8333-333333333301",
  "eventDate": "2026-12-15",
  "eventType": "MORTALITY",
  "quantity": 3,
  "reason": "Baja por golpe de calor en galpón 1",
  "createdBy": "aaaa3333-3333-4333-8333-333333333333",
  "dailyRecordId": null,
  "transferId": null,
  "createdAt": "2026-12-15T23:50:00Z"
}
```

## Datos y seguridad

- **Entidades o tablas afectadas:** lectura/bloqueo de `farm` (para `timezone`) y `lot` (`current_birds`, `status`, `entry_date`, `closed_at`); lectura/escritura en `population_event`, `api_idempotency` y `audit_event`. No requiere nuevas migraciones SQL (`V1` y `V2` ya contemplan todas las columnas y restricciones).
- **Roles autorizados:** `OWNER`, `ADMIN`, `OPERATOR` según operación y estado del lote, verificados mediante `FarmAccessService`.
- **Datos sensibles:** no se almacenan ni exponen credenciales ni PII en `audit_event.detail`.
- **Auditoría requerida:** cada ajuste o traslado inserta un registro en `audit_event` en la misma transacción con `farm_id`, `actor_user_id`, `actor_username`, `action`, `entity_type`, `entity_id`, `trace_id` y `detail` JSONB (lote(s), tipo, cantidad, fecha y motivo).

## Criterios de aceptación

- [x] El tipo se limita a `ADDITION`, `MORTALITY`, `TRANSFER_IN` o `TRANSFER_OUT`.
- [x] La cantidad es un entero positivo (`>= 1`).
- [x] Una mortalidad o salida no supera la población disponible (`current_birds`).
- [x] El sistema actualiza `current_birds` de forma transaccional (y en traslados crea `TRANSFER_OUT` + `TRANSFER_IN` con el mismo `transfer_id`).
- [x] Se exige fecha y motivo para mortalidad, adición o traslado.
- [x] No se modifica un lote cerrado sin permiso de dueño (`OWNER`).
- [x] El movimiento queda asociado al usuario que lo registró (`created_by`) y auditado en `audit_event`.

## Pruebas y evidencia

- **Unitarias:** reglas de validación de fechas, permisos por rol/estado, rechazo de `sourceLotId == destinationLotId`, ordenamiento determinista de UUID para bloqueo.
- **WebMvc (`MockMvc`):** contratos HTTP, códigos `200`/`201`/`400`/`401`/`403`/`404`/`409`/`422`, cabeceras `Idempotency-Key` y `X-Trace-Id`, estructura `Error` con `fields`.
- **Integración PostgreSQL:**
  - `OPERATOR` registra `MORTALITY` (ok) y es rechazado para `ADDITION` o traslado (`403`).
  - `OWNER` corrige lote `CLOSED` con ajuste histórico hasta la fecha de cierre; `ADMIN`/`OPERATOR` reciben `409 LOT_CLOSED`.
  - Traslado atómico entre dos lotes de la misma granja verifica `current_birds` en origen y destino y par `TRANSFER_OUT`/`TRANSFER_IN` con igual `transfer_id`.
  - Sobregiro de aves (`409 INSUFFICIENT_BIRDS`) revierte sin alterar `current_birds`.
  - Reintento con mismo `Idempotency-Key` reproduce respuesta sin duplicar descuento; payload distinto devuelve `409 IDEMPOTENCY_KEY_REUSED`.
  - Aislamiento entre granjas (`404 NOT_FOUND`) y registro en `audit_event`.
- **Widget/UI:** no aplica en `US-04` (alcance backend/API).
- **Evaluación de agente:** N/A (no interviene el asistente P2).
- **Comando ejecutado y resultado:** `mvn -f backend/pom.xml test` → `Tests run: 24, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS` sobre PostgreSQL 16.15; incluye `PopulationControllerWebMvcTest` con 4 pruebas y `PopulationIntegrationTest` con 6 pruebas).

## Decisiones y preguntas abiertas

- **Código de conflicto por stock insuficiente de aves:** usar `409 INSUFFICIENT_BIRDS` (homólogo a `INSUFFICIENT_STOCK` de ventas) porque la petición es válida estructuralmente pero entra en conflicto con el estado actual (`current_birds`) del lote.
- **Servicio puente para `US-06` y `US-17`:** exponer un método de dominio para mortalidad vinculada a `daily_record_id` (`US-06`) y encapsular la escritura en `audit_event` detrás de una interfaz/componente propio hasta que `US-17` se integre en `develop`.
- **Orden de bloqueo en traslados:** bloquear siempre `lot` en orden lexicográfico ascendente de `UUID` (`SELECT id, farm_id, entry_date, current_birds, status, closed_at FROM lot WHERE farm_id = ? AND id = ? FOR UPDATE`) para garantizar ausencia de deadlocks bajo concurrencia.
