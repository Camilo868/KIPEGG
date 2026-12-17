# SPEC-08 · Registrar ventas y clientes

- **Issue:** [US-08 — Registrar ventas y clientes](https://github.com/Camilo868/KIPEGG/issues/10)
- **Outcome vinculado:** [OUT-10 — Ventas trazables y conciliación de inventario](../outcomes/OUT-10-ventas-trazables-y-conciliacion-de-inventario.md)
- **Estado:** Implementado y verificado

---

## 1. Contexto y alcance

Implementar el módulo de ventas en el backend Spring Boot (`com.kipegg.sales`) cumpliendo el contrato OpenAPI (`/farms/{farmId}/sales`, `/farms/{farmId}/sales/{saleId}`, `/farms/{farmId}/sales/{saleId}/void`) y el modelo PostgreSQL (`V1__initial_schema.sql` + `V2__operational_contract.sql`).

### Incluido en el alcance
- `GET /api/v1/farms/{farmId}/sales`: listado paginado por cursor (`cursor`, `limit`) y rango de fechas (`from`, `to` obligatorio según `DateRangeValidator`), acceso `OWNER` y `ADMIN`.
- `POST /api/v1/farms/{farmId}/sales`: registro de venta con cliente (`customerName`, `customerPhone`, `purchaseLocation`), fecha (`saleDate`), líneas (`grade`, `units`, `cartons`, `unitPrice`, `allocations`) e `Idempotency-Key` obligatoria, acceso `OWNER` y `ADMIN`.
- `GET /api/v1/farms/{farmId}/sales/{saleId}`: consulta de detalle de una venta de la granja, acceso `OWNER` y `ADMIN`.
- `POST /api/v1/farms/{farmId}/sales/{saleId}/void`: anulación de una venta `CONFIRMED` con `reason` e `Idempotency-Key` obligatoria, acceso exclusivo `OWNER`.
- Auditoría transaccional en `audit_event` mediante `AuditRecorder` para `SALE_CREATED` y `SALE_VOIDED`.

### Fuera de alcance
- Pagos parciales, abonos, cartera y cuentas por cobrar.
- Autoasignación automática de lotes en servidor (el cliente envía `allocations` explícitas por lote y el servidor las valida).
- Edición directa de una venta confirmada (para corregir, el `OWNER` anula la venta y registra una nueva).

---

## 2. Reglas de negocio y contrato de datos

### 2.1 Autorización e idempotencia
- Todos los endpoints exigen JWT válido (`AuthenticatedUser`).
- `listSales`, `createSale`, `getSale`: roles permitidos `OWNER`, `ADMIN`. Un `OPERATOR` recibe `403 FORBIDDEN`; un usuario sin membresía activa en `farmId` recibe `404 NOT_FOUND` (`FarmAccessService.requireRole`).
- `voidSale`: rol permitido exclusivamente `OWNER` (`ADMIN` y `OPERATOR` reciben `403 FORBIDDEN`).
- `createSale` y `voidSale` requieren cabecera `Idempotency-Key` (UUID válido) gestionada con `IdempotencyService.execute(...)`:
  - Misma clave + mismo payload: devuelve respuesta persistida (`201` o `200`).
  - Misma clave + payload distinto: `409 IDEMPOTENCY_KEY_REUSED`.

### 2.2 Validaciones de entrada (`createSale`)
- `saleDate`: obligatoria, formato ISO `YYYY-MM-DD`, no futura respecto a la fecha actual en `farm.timezone` (`422 VALIDATION_ERROR` si `saleDate > today(farm.timezone)`).
- `customerName`: obligatorio, longitud `1..160` tras recortar espacios (`422` si está en blanco).
- `customerPhone`: opcional; si se envía, longitud `1..50`.
- `purchaseLocation`: opcional; si se envía, longitud `1..160`.
- `items`: `1..100` líneas. Cada `SaleLineInput`:
  - `grade`: valor válido de `EggGrade` (`C`, `B`, `A`, `AA`, `AAA`, `JUMBO`, `UNCLASSIFIED`).
  - `units`: entero `>= 1`.
  - `cartons`: entero opcional `>= 0` (si se omite, `0`).
  - `unitPrice`: decimal positivo con 2 decimales (`> 0.00`, patrón `^(?!0\.00$)(?:0|[1-9][0-9]{0,11})\.[0-9]{2}$`).
  - `allocations`: `1..100` asignaciones; cada una con `lotId` (UUID) y `quantity >= 1`.
  - No se permiten `lotId` repetidos dentro de las `allocations` de una misma línea (`422 VALIDATION_ERROR`).
  - La suma de `allocations[*].quantity` en la línea debe ser exactamente igual a `units` (`422 VALIDATION_ERROR`).
  - Consistencia de cartones: en cada `sale_item` se guarda la capacidad vigente de cartón de la granja (`farm.units_per_carton`) en `units_per_carton`, y debe cumplirse `cartons * unitsPerCarton <= units` (`422 VALIDATION_ERROR` si se excede, alineado con `DATA_MODEL.md` y `ck_sale_item_cartons`).

### 2.3 Integridad transaccional, concurrencia e inventario (`createSale`)
1. Bloqueo determinístico: recopilar todos los `lotId` únicos de todas las líneas, ordenarlos por UUID ascendente y bloquearlos con `PopulationRepository.lockLotsInUuidOrder(farmId, lotIds)` (`SELECT ... FOR UPDATE` en `lot`).
   - Si algún `lotId` no existe en `farmId`: `404 NOT_FOUND`.
2. Validación de conciliación: para cada `grade` presente en las líneas de la venta, invocar `InventoryService.ensureReconciled(farmId, saleDate, grade)`. Si existen ventas `LEGACY_UNALLOCATED` u otra condición no conciliada para esa clasificación, rechaza con `409 INVENTORY_RECONCILIATION_REQUIRED`.
3. Validación de disponibilidad acumulada por `(lotId, grade)` hasta `saleDate`:
   - Sumar las cantidades solicitadas por cada par `(lotId, grade)` a lo largo de todas las líneas de la venta (evitando que dos líneas sobre el mismo lote y grado excedan juntas el saldo).
   - Consultar `InventoryService.getAvailableStock(farmId, lotId, grade, saleDate)`.
   - Si `requestedQuantity > availableStock`: rechazar toda la transacción con `409 INSUFFICIENT_STOCK`.
4. Cálculo de total en servidor:
   - `total = sum(BigDecimal.valueOf(item.units()).multiply(unitPrice))` con escala `2` y `RoundingMode.HALF_UP`.
   - `currency` tomada de `farm.currency` (ej. `COP`).
5. Persistencia en `sale`, `sale_item` y `sale_allocation`, más `auditRecorder.record(..., "SALE_CREATED", "SALE", saleId, detail)`.

### 2.4 Consulta y listado (`listSales`, `getSale`)
- `GET /sales`: requiere `from` y `to` validados con `DateRangeValidator.validateInclusive(from, to)` (máximo 366 días).
  - Orden determinístico: `sale_date DESC, created_at DESC, id DESC`, paginado con cursor (`CursorCodec`).
  - Devuelve `SalePage { items, nextCursor }`, incluyendo `status` (`CONFIRMED` | `VOIDED`), `voidedAt` y `allocationStatus` (`COMPLETE` cuando tiene asignaciones o está vacía/anulada según contrato, o `LEGACY_UNALLOCATED` cuando existen `sale_item` sin cubrir completamente en `sale_allocation`).
- `GET /sales/{saleId}`: devuelve `Sale` si pertenece a `farmId`; si no existe en `farmId`, devuelve `404 NOT_FOUND`.

### 2.5 Anulación (`voidSale`)
- Requiere rol `OWNER`.
- Requiere `Reason` con `reason` no vacío (`1..255` caracteres tras recortar espacios; `422 VALIDATION_ERROR` si inválido).
- Bloquea la fila `sale` (`SELECT ... FOR UPDATE`) filtrada por `(farm_id, id)`.
  - Si no existe en la granja: `404 NOT_FOUND`.
  - Si ya tiene `status = 'VOIDED'`: `409 CONFLICT` (`SALE_ALREADY_VOIDED`).
- Actualiza `status = 'VOIDED'`, `voided_at = now()`, `voided_by = actor.userId()`, `void_reason = reason`.
  - Al cambiar a `VOIDED`, las consultas de `InventoryService` dejan de restar sus `sale_allocation`, devolviendo automáticamente las existencias al inventario.
- Registra evento en `audit_event` (`action = "SALE_VOIDED"`, `entity_type = "SALE"`, `entity_id = saleId`, detalle con `reason`, `total`, `saleDate`).

---

## 3. Diseño de componentes (`com.kipegg.sales`)

- `SaleGrade`, `SaleStatus`, `AllocationStatus` (enums alineados con OpenAPI y `EggGrade`)
- `SaleAllocationDto`, `SaleLineInput`, `SaleInput`, `VoidSaleRequest` (records de entrada con Bean Validation)
- `SaleLineResponse`, `SaleResponse`, `SalePageResponse` (records de salida según OpenAPI `SaleLine`, `Sale`, `SalePage`)
- `SaleRepository` (`JdbcTemplate`): inserción/consulta/bloqueo de `sale`, `sale_item`, `sale_allocation`, moneda de `farm` y zona horaria de `farm`.
- `SaleService` (`@Transactional`): orquestación de permisos, idempotencia, bloqueo de lotes, conciliación/disponibilidad vía `InventoryService`, cálculo decimal en servidor, anulación y `AuditRecorder`.
- `SaleController`: exposición REST bajo `/api/v1/farms/{farmId}/sales`.

---

## 4. Plan de pruebas y verificación

### Pruebas unitarias / WebMvc (`SaleControllerWebMvcTest`)
- `401` sin JWT; `403` si `OPERATOR` intenta listar/crear/consultar ventas o si `ADMIN` intenta anular (`voidSale`).
- `400` por `Idempotency-Key` faltante o inválida, UUID inválido o rango de fechas inválido.
- `422` por `customerName` en blanco, `unitPrice` `0.00` o formato inválido, `allocations` vacía o con suma distinta a `units`, o `reason` vacío en anulación.

### Pruebas de integración contra PostgreSQL 16 (`SaleIntegrationTest`)
- Escenario compartido del equipo: con 403 huevos `A` en `LOT-A1`, `POST /sales` por 30 unidades (`unitPrice = 800.00`) responde `201` con `total = "24000.00"`, `status = "CONFIRMED"`, `allocationStatus = "COMPLETE"`, y `GET /inventory` pasa a mostrar 373 disponibles.
- Sobreventa: intentar vender 374 unidades cuando solo quedan 373 responde `409 INSUFFICIENT_STOCK` y mantiene el inventario en 373.
- Asignación inválida / lote ajeno: lote de otra granja devuelve `404`; suma de asignaciones distinta a `units` devuelve `422`.
- Idempotencia: reenviar `createSale` con la misma `Idempotency-Key` y mismo cuerpo devuelve `201` replay sin descontar inventario otra vez; misma clave con distinto cuerpo devuelve `409 IDEMPOTENCY_KEY_REUSED`.
- Listado y detalle: `GET /sales?from=...&to=...` pagina correctamente y `GET /sales/{saleId}` devuelve la venta esperada.
- Anulación (`OWNER`): `POST /sales/{saleId}/void` devuelve `200` con `status = "VOIDED"`, restaura los 30 huevos en `GET /inventory` (vuelve a 403), deja registro `SALE_VOIDED` en `audit_event`, rechaza segunda anulación con `409` y rechaza intento de `ADMIN` con `403`.

---

## 5. Evidencia de ejecución

- **Comando de pruebas:**
  ```bash
  DATABASE_URL=jdbc:postgresql://localhost:5433/kipegg \
  DATABASE_USERNAME=kipegg \
  DATABASE_PASSWORD=kipegg_local_password \
  mvn -f backend/pom.xml test
  ```
- **Ambiente:** PostgreSQL 16.14 en contenedor Docker con migraciones Flyway `V1` y `V2`.
- **Resultados observados:**
  - `com.kipegg.sales.SaleControllerWebMvcTest`: `Tests run: 4, Failures: 0, Errors: 0, Skipped: 0`
  - `com.kipegg.sales.SaleIntegrationTest`: `Tests run: 4, Failures: 0, Errors: 0, Skipped: 0`
  - Suite completa backend (`mvn -f backend/pom.xml test`): `Tests run: 79, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`)
- **Formato / whitespace:** `git diff --check` sin errores (código de salida `0`).
