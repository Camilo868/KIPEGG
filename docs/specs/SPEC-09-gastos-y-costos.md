# SPEC-09 · Gastos y costos

- **Issue:** [US-09 — Registrar gastos y costos](https://github.com/Camilo868/KIPEGG/issues/11)
- **Outcome vinculado:** [OUT-11 — Gastos trazables y costos por lote](../outcomes/OUT-11-gastos-trazables-y-costos-por-lote.md)
- **Estado:** Implementado; verificación local parcial

---

## 1. Contexto y alcance

Implementar el módulo de gastos y costos en el backend Spring Boot (`com.kipegg.expenses`) cumpliendo el contrato OpenAPI (`/farms/{farmId}/expenses`, `/farms/{farmId}/expenses/{expenseId}`, `/farms/{farmId}/expenses/{expenseId}/void`) y el modelo PostgreSQL (`V1__initial_schema.sql` + `V2__operational_contract.sql`).

### Incluido en el alcance
- `GET /api/v1/farms/{farmId}/expenses`: listado paginado por cursor (`cursor`, `limit`), rango de fechas obligatorio (`from`, `to` validados con `DateRangeValidator.validateInclusive`) y filtro opcional por `lotId`. Acceso `OWNER` y `ADMIN`.
- `POST /api/v1/farms/{farmId}/expenses`: registro de gasto con `Idempotency-Key` obligatoria. Acceso `OWNER` y `ADMIN`.
- `PATCH /api/v1/farms/{farmId}/expenses/{expenseId}`: corrección completa de un gasto activo (`status = CONFIRMED`). Enviar `lotId` nulo o ausente desvincula el gasto del lote. Acceso `OWNER` y `ADMIN`.
- `POST /api/v1/farms/{farmId}/expenses/{expenseId}/void`: anulación de un gasto activo con `reason` e `Idempotency-Key` obligatoria. Acceso exclusivo `OWNER`.
- Auditoría transaccional en `audit_event` mediante `AuditRecorder` para `EXPENSE_CREATED`, `EXPENSE_UPDATED` y `EXPENSE_VOIDED`.

### Fuera de alcance
- Cuentas por pagar, proveedores o adjuntos/facturas.
- Eliminación física de gastos (solo anulación lógica).

---

## 2. Reglas de negocio y contrato de datos

### 2.1 Autorización e idempotencia
- Todos los endpoints exigen JWT válido (`AuthenticatedUser`).
- `listExpenses`, `createExpense`, `updateExpense`: roles permitidos `OWNER`, `ADMIN`. Un `OPERATOR` recibe `403 FORBIDDEN`; un usuario sin membresía activa en `farmId` recibe `404 NOT_FOUND`.
- `voidExpense`: rol permitido exclusivamente `OWNER` (`ADMIN` y `OPERATOR` reciben `403 FORBIDDEN`).
- `createExpense` y `voidExpense` requieren cabecera `Idempotency-Key` (UUID válido) gestionada con `IdempotencyService.execute(...)`:
  - Misma clave + mismo payload: devuelve respuesta persistida (`201` o `200`).
  - Misma clave + payload distinto: `409 IDEMPOTENCY_KEY_REUSED`.

### 2.2 Validaciones de entrada (`ExpenseInput`)
- `expenseDate`: obligatoria, formato ISO `YYYY-MM-DD`, no futura respecto a la fecha actual en `farm.timezone` (`422 VALIDATION_ERROR` si `expenseDate > today(farm.timezone)`).
- `category`: obligatoria, enum `ExpenseCategory` (`FEED`, `MEDICATION`, `TRANSPORT`, `MAINTENANCE`, `OTHER`).
- `lotId`: opcional (`UUID` o `null`). Si se informa, debe existir en `farmId` (`404 NOT_FOUND` si no existe o pertenece a otra granja).
- `amount`: obligatorio, string decimal positivo con 2 decimales (`> 0.00`, patrón `^(?!0\.00$)(?:0|[1-9][0-9]{0,11})\.[0-9]{2}$`).
- `description`: obligatoria, longitud `1..500` tras recortar espacios (`422 VALIDATION_ERROR` si está en blanco).

### 2.3 Corrección y anulación
- `PATCH /expenses/{expenseId}`:
  - Bloquea el registro `expense` (`FOR UPDATE`) en `(farm_id, id)`. Si no existe: `404 NOT_FOUND`.
  - Si ya está anulado (`voided_at IS NOT NULL`): `409 EXPENSE_ALREADY_VOIDED`.
  - Valida `ExpenseInput` (incluido `lotId` perteneciente a `farmId` si no es nulo).
  - Actualiza `expense_date`, `category`, `lot_id`, `amount`, `description` y registra `EXPENSE_UPDATED` en `audit_event`.
- `POST /expenses/{expenseId}/void`:
  - Requiere rol `OWNER` y `Reason` (`reason` no vacío, `1..255` caracteres tras recortar espacios).
  - Bloquea el registro `expense` (`FOR UPDATE`). Si no existe en la granja: `404 NOT_FOUND`.
  - Si ya fue anulado (`voided_at IS NOT NULL`): `409 EXPENSE_ALREADY_VOIDED`.
  - Actualiza `voided_at = now()`, `voided_by = actor.userId()`, `void_reason = reason` y registra `EXPENSE_VOIDED` en `audit_event`.

### 2.4 Listado (`listExpenses`)
- Requiere `from` y `to` validados con `DateRangeValidator.validateInclusive(from, to)`.
- Si se envía `lotId`, verifica que pertenezca a `farmId` (`404 NOT_FOUND` si no existe en la granja) y filtra por `e.lot_id = ?`.
- Orden determinístico: `e.expense_date DESC, e.created_at DESC, e.id DESC`, paginado con cursor (`CursorCodec`).
- Devuelve `ExpensePage { items, nextCursor }`, con `status = CONFIRMED` cuando `voided_at IS NULL` o `VOIDED` cuando `voided_at IS NOT NULL`.

---

## 3. Diseño de componentes (`com.kipegg.expenses`)

- `ExpenseCategory` (`FEED`, `MEDICATION`, `TRANSPORT`, `MAINTENANCE`, `OTHER`)
- `ExpenseStatus` (`CONFIRMED`, `VOIDED`)
- `ExpenseInput` (record de entrada con Bean Validation)
- `VoidExpenseRequest` (record `{ reason }` con `@NotBlank` y `@Size(max = 255)`)
- `ExpenseResponse` (record de salida alineado con OpenAPI `Expense`)
- `ExpenseRepository` (`JdbcTemplate`): consultas de granja/lote, inserción, actualización con `FOR UPDATE`, anulación y listado paginado por cursor.
- `ExpenseService` (`@Transactional`): permisos, idempotencia, validaciones de fecha/lote/importe, actualización, anulación y `AuditRecorder`.
- `ExpenseController`: exposición REST bajo `/api/v1/farms/{farmId}/expenses`.

---

## 4. Plan de pruebas y verificación

### Pruebas unitarias / WebMvc (`ExpenseControllerWebMvcTest`)
- `401` sin JWT en los 4 endpoints.
- `400` por `from`/`to` faltante o `Idempotency-Key` faltante.
- `422` por `amount` `"0.00"`, `description` en blanco o `reason` en blanco.
- `201`/`200` con payload OpenAPI completo (`currency`, `lotId`, `status`, `voidedAt`).

### Pruebas de integración contra PostgreSQL 16 (`ExpenseIntegrationTest`)
- Alta de gasto general (`lotId = null`) y gasto asociado a lote (`lotA1`) con auditoría `EXPENSE_CREATED`.
- Rechazo `404` si `lotId` pertenece a otra granja, y `422` por fecha futura o descripción en blanco.
- Corrección (`PATCH`) de gasto activo por `ADMIN`/`OWNER` (incluyendo desvincular `lotId = null`) con auditoría `EXPENSE_UPDATED`, y rechazo `409` al intentar editar un gasto ya anulado.
- Anulación (`OWNER`) con `200`, `status = VOIDED`, `voidedAt != null`, auditoría `EXPENSE_VOIDED`, rechazo `403` para `ADMIN`/`OPERATOR`, rechazo `409` en segunda anulación e idempotencia (`201`/`200` replay y `409 IDEMPOTENCY_KEY_REUSED`).
- Listado con filtro `from..to`, filtro opcional `lotId` y paginación por cursor.

---

## 5. Evidencia de ejecución

Ejecuciones locales del 18 de diciembre de 2026:

- `mvn -B -ntp -f backend/pom.xml verify`: pasó con PostgreSQL 16.15; 96 pruebas, sin fallos ni errores, y JAR generado.
- `mvn -B -ntp -f backend/pom.xml -Dtest=ExpenseControllerWebMvcTest,ExpenseIntegrationTest test`: pasó; 7 pruebas específicas de US-09.
- `openapi-spec-validator --schema 3.1 docs/api/openapi.yaml`: pasó con `openapi-spec-validator` 0.8.2.
- `npm --prefix admin run build`: pasó.
- `python3 scripts/mobile.py test`: pasó; 29 pruebas.
- `python3 scripts/mobile.py analyze`: el gate devolvió 1 con Flutter 3.50.3 por 8 avisos informativos deprecados en archivos móviles existentes. Con `flutter analyze --no-pub --no-fatal-infos` terminó con código 0. El CI fija Flutter 3.44.9, que no está instalado en este entorno.
- `ward check --gate pre-push` no pudo ejecutarse porque Ward no está instalado localmente.

La validación de OpenAPI, React, backend y pruebas móviles pasó. La comprobación móvil exacta del perfil Ward queda pendiente de ejecutarse con Flutter 3.44.9 y Ward 0.13.0.
