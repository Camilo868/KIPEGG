# OUT-11 · Gastos trazables y costos por lote

- **Historia vinculada:** [US-09 — Registrar gastos y costos](https://github.com/Camilo868/KIPEGG/issues/11)
- **Especificación técnica:** [SPEC-09 — Gastos y costos](../specs/SPEC-09-gastos-y-costos.md)
- **Estado:** Implementado; verificación local parcial (ver SPEC-09)

## Quién tiene el problema y qué quiere lograr

El administrador (`ADMIN`) y el dueño (`OWNER`) de la granja necesitan registrar los gastos operativos (`FEED`, `MEDICATION`, `TRANSPORT`, `MAINTENANCE`, `OTHER`) con precisión decimal, asociándolos a la granja y opcionalmente a un lote específico, para alimentar el cálculo de costo por huevo, margen y rentabilidad en el dashboard y los reportes.

Además, necesitan corregir gastos activos cuando haya errores de captura y permitir que el dueño (`OWNER`) anule un gasto con motivo trazable sin borrar el registro histórico.

## Cómo se ve la mejora

| Dimensión | Situación de partida | Meta esperada con US-09 | Cómo se mide / verifica |
| --- | --- | --- | --- |
| Trazabilidad financiera por granja y lote | El dashboard y reportes consultan `expense`, pero no existen endpoints `/expenses` para registrar, listar, corregir o anular gastos | `GET`, `POST`, `PATCH` y `POST .../void` operativos bajo `/api/v1/farms/{farmId}/expenses` | Pruebas `WebMvcTest` y de integración contra PostgreSQL 16 cubriendo los 4 endpoints |
| Integridad de importes y lotes | Riesgo de importes `<= 0`, fechas futuras o asociación a lotes de otra granja | `amount` positivo con 2 decimales (`NUMERIC(14,2)`), `lotId` validado contra `farmId` (`404` si es ajeno) y `expenseDate <= today(farm.timezone)` | Pruebas de validación `422` y aislamiento `404` en `ExpenseIntegrationTest` |
| Corrección y anulación auditadas | Sin control formal sobre edición de gastos anulados o permisos de anulación | `ADMIN`/`OWNER` corrigen gastos activos; solo `OWNER` anula con `reason`; cambios registrados en `audit_event` | Pruebas de autorización (`ADMIN` recibe `403` al anular) y auditoría (`EXPENSE_CREATED`, `EXPENSE_UPDATED`, `EXPENSE_VOIDED`) |
| Reintentos de red seguros | Un reintento en creación o anulación podría duplicar el gasto | Idempotencia obligatoria con `Idempotency-Key` en `createExpense` y `voidExpense` | Pruebas de replay idéntico (`201`/`200`) y reúso con payload distinto (`409 IDEMPOTENCY_KEY_REUSED`) |

## Criterio de éxito del flujo completo

1. **Registro válido:** `POST /api/v1/farms/{farmId}/expenses` registra el gasto general (`lotId = null`) o asociado a un lote de la misma granja, con `status = CONFIRMED`, moneda de la granja y evento `EXPENSE_CREATED` en `audit_event`.
2. **Corrección y anulación:** `PATCH /api/v1/farms/{farmId}/expenses/{expenseId}` actualiza un gasto activo (`CONFIRMED`) y registra `EXPENSE_UPDATED` (rechaza `409` si ya fue anulado). `POST .../void` por `OWNER` marca `voided_at`, `voided_by` y `void_reason`, devuelve `status = VOIDED` y registra `EXPENSE_VOIDED`.
3. **Consulta filtrada:** `GET /api/v1/farms/{farmId}/expenses` filtra por `from..to` y opcionalmente `lotId`, paginando por cursor de forma determinística.
