# SPEC-07 — Calcular y consultar inventario de huevos (`US-07`)

## Outcome relacionado

- ID: `OUT-07` ([OUT-07-inventario-conciliable-de-huevos.md](../outcomes/OUT-07-inventario-conciliable-de-huevos.md))
- Resultado esperado: Consulta conciliable de inventario de huevos por granja, lote, clasificación y fecha de corte `asOf`, calculada desde jornadas confirmadas y asignaciones de ventas vigentes.
- Métrica y meta: `100 %` de exactitud frente al caso compartido (403 buenos, venta 30 A → 90 A / 373 total), `0` saldos negativos y cobertura completa en `mvn -f backend/pom.xml test`.

## Contexto

### Problema

Aunque `US-06` ya registra jornadas diarias y clasificaciones (`daily_record` y `egg_grade`) y `V2` define `sale_allocation`, el backend aún no expone `GET /api/v1/farms/{farmId}/inventory` ni el cálculo de existencias reutilizable por `US-08` (ventas) y `US-10` (dashboard).

### Alcance

#### Incluye

- Endpoint `GET /api/v1/farms/{farmId}/inventory` (`getInventory`) conforme a [openapi.yaml](../api/openapi.yaml).
- Cálculo de `produced`, `sold` y `available` por `(lotId, grade)` hasta `asOf`, con ventana opcional `[from, asOf]` para los totales de movimiento (`produced`, `sold`) manteniendo `available` acumulado hasta `asOf`.
- Filtros opcionales por `lotId` y `grade`.
- Detección de ventas confirmadas sin asignación completa (`409 INVENTORY_RECONCILIATION_REQUIRED`).
- Exclusión de ventas anuladas (`status = 'VOIDED'`) e inclusión de lotes `ACTIVE` y `CLOSED` que conserven existencias.
- Métodos de dominio reutilizables por `US-08` para consultar existencias y conciliación dentro de una transacción con bloqueo de lotes.
- Pruebas WebMvc (`MockMvc`) y de integración contra PostgreSQL 16.

#### Fuera de alcance

- Registro y anulación de ventas (`US-08`: `POST /sales`, `POST /sales/{saleId}/void`).
- Indicadores agregados del dashboard (`US-10`: `GET /dashboard`).
- Reconciliación manual de ventas históricas (`LEGACY_UNALLOCATED`).

## Historia de usuario

Como `ADMIN` u `OWNER`, quiero consultar el inventario de huevos por clasificación, para conocer qué producto está disponible antes de vender.

- **Actor:** `ADMIN` u `OWNER`.
- **Valor:** inventario conciliable y prevención de sobreventa.

## Reglas de negocio

- [x] **Acceso:** solo `OWNER` y `ADMIN` pueden consultar `/inventory` (`OPERATOR` recibe `403 FORBIDDEN`; usuario sin membresía activa en la granja recibe `404 NOT_FOUND`).
- [x] **Fechas:** `asOf` es obligatorio (`YYYY-MM-DD`). Si se envía `from`, se valida `from <= asOf` y rango inclusivo máximo de `366` días mediante `DateRangeValidator.validateOptionalRange(from, asOf)` (`400 INVALID_DATE_RANGE`).
- [x] **Filtro por lote:** si se envía `lotId`, debe pertenecer a `farmId` (`404 NOT_FOUND` si no existe o pertenece a otra granja). Tanto lotes `ACTIVE` como `CLOSED` pueden tener inventario disponible.
- [x] **Conciliación previa:** si existen ventas `CONFIRMED` en `farmId` con `sale_date <= asOf` (y de la `grade` filtrada si `grade != null`) donde `SUM(sale_allocation.quantity) != sale_item.units`, la API rechaza la consulta con `409 INVENTORY_RECONCILIATION_REQUIRED`.
- [x] **Fórmula de inventario:**
  - Producción acumulada por `(lot_id, grade)`: suma de `egg_grade.quantity` de `daily_record` del lote con `record_date <= asOf`.
  - Ventas acumuladas por `(lot_id, grade)`: suma de `sale_allocation.quantity` de `sale` con `status = 'CONFIRMED'` y `sale_date <= asOf`.
  - `available = produced_cumulative(<= asOf) - sold_cumulative(<= asOf)`.
  - Si `from == null`: `produced = produced_cumulative(<= asOf)` y `sold = sold_cumulative(<= asOf)`.
  - Si `from != null`: `produced = produced_in_range(from..asOf)` y `sold = sold_in_range(from..asOf)`, mientras `available` sigue siendo el saldo acumulado hasta `asOf`.
- [x] **No negatividad:** si por inconsistencia de datos `available < 0`, no se devuelve un saldo negativo; se rechaza con `409 INVENTORY_RECONCILIATION_REQUIRED`.
- [x] **Ventas anuladas:** las ventas con `status = 'VOIDED'` no descuentan inventario ni disparan bloqueo de conciliación.

## Flujo principal

1. `FarmAccessService.requireRole(farmId, userId, Role.OWNER, Role.ADMIN)` verifica membresía activa y rol.
2. `DateRangeValidator.validateOptionalRange(from, asOf)` valida `asOf` obligatorio y rango `[from, asOf]`.
3. Si `lotId != null`, se verifica que el lote pertenezca a `farmId` (`404 NOT_FOUND` si no existe).
4. Se verifica si existen ítems de ventas confirmadas hasta `asOf` sin asignación completa (filtrando por `grade` si se indicó); si existen, responde `409 INVENTORY_RECONCILIATION_REQUIRED`.
5. Se consultan y consolidan las líneas `(lotId, grade)` con movimientos hasta `asOf`, aplicando filtros `lotId` y `grade` y calculando `produced`, `sold` y `available`.
6. Se verifica `available >= 0` para todas las líneas y se responde `200 OK` con `{ "asOf", "from", "items" }`.

## Casos alternos y errores

- **Sin autenticación o token inválido:** `401 UNAUTHENTICATED`.
- **Rol `OPERATOR`:** `403 FORBIDDEN`.
- **Granja ajena o `lotId` inexistente/de otra granja:** `404 NOT_FOUND`.
- **Falta `asOf`, formato inválido o `grade` desconocido:** `400 BAD_REQUEST`.
- **`from > asOf` o rango > 366 días:** `400 INVALID_DATE_RANGE`.
- **Venta histórica sin asignación completa (`LEGACY_UNALLOCATED`):** `409 INVENTORY_RECONCILIATION_REQUIRED`.

## Contrato técnico

### API, evento o pantalla

Definido en [docs/api/openapi.yaml](../api/openapi.yaml):
- `GET /api/v1/farms/{farmId}/inventory?asOf=YYYY-MM-DD[&from=YYYY-MM-DD][&lotId=UUID][&grade=GRADE]`

### Response / estado de salida

```json
{
  "asOf": "2026-12-16",
  "from": null,
  "items": [
    {
      "lotId": "33333333-3333-4333-8333-333333333301",
      "grade": "A",
      "produced": 120,
      "sold": 30,
      "available": 90
    }
  ]
}
```

## Datos y seguridad

- **Entidades o tablas usadas:** lectura de `lot`, `daily_record`, `egg_grade`, `sale`, `sale_item`, `sale_allocation`. No requiere migraciones nuevas (`V1` y `V2` ya incluyen todas las columnas e índices).
- **Roles autorizados:** `OWNER`, `ADMIN`.
- **Datos sensibles:** ninguno (solo cantidades por lote y clasificación).
- **Auditoría requerida:** operación de solo lectura; no genera `audit_event`.

## Criterios de aceptación

- [x] La producción confirmada incrementa el inventario.
- [x] Las ventas confirmadas descuentan inventario.
- [x] Se consulta por granja, lote, clasificación y rango de fechas (`asOf` y `from` opcional).
- [x] La respuesta muestra `produced`, `sold` y `available`.
- [x] No se permite que el disponible sea negativo.
- [x] El saldo acumulado y por período se reconstruye exactamente desde jornadas y ventas asignadas.
- [x] Ventas sin asignación completa hasta `asOf` devuelven `409 INVENTORY_RECONCILIATION_REQUIRED`.

## Pruebas y evidencia

- **WebMvc (`MockMvc`):** autenticación `401`, rol `OPERATOR` `403` (vía integración), `asOf` faltante `400`, `from > asOf` / > 366 días `400 INVALID_DATE_RANGE`, `grade` inválido `400`, respuesta `200` conforme al contrato OpenAPI.
- **Integración PostgreSQL:**
  - Caso compartido del equipo: 410 huevos, 7 rotos (`403` buenos: `120 A`, `180 AA`, `103 AAA`) y venta asignada de `30 A` → `90 A` disponibles y `373` totales.
  - Filtro `from` limita `produced` y `sold` al período manteniendo `available` acumulado hasta `asOf`.
  - Filtros `lotId` y `grade`, incluyendo lotes `CLOSED` con existencias.
  - Ventas `VOIDED` excluidas del descuento y de conciliación.
  - Venta histórica sin `sale_allocation` completo → `409 INVENTORY_RECONCILIATION_REQUIRED`.
  - Aislamiento entre granjas (`404 NOT_FOUND` para otra granja o `lotId` ajeno).
- **Comando ejecutado y resultado:** `mvn -f backend/pom.xml test` → `Tests run: 51, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS` sobre PostgreSQL 16.15; incluye `InventoryControllerWebMvcTest` con 3 pruebas y `InventoryIntegrationTest` con 3 pruebas).

## Decisiones y preguntas abiertas

- **Ordenamiento de `items`:** ordenar de forma determinista por `lotId ASC` y el orden natural de `EggGrade` (`C, B, A, AA, AAA, JUMBO, UNCLASSIFIED`) para respuestas reproducibles en pruebas y clientes.
- **Reutilización en `US-08`:** exponer en `InventoryService` / `InventoryRepository` la consulta de saldo por `(lotId, grade, asOf)` y la verificación de conciliación para usarlas dentro de la transacción con bloqueo de lotes de `US-08`.
