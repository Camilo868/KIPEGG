# OUT-10 · Ventas trazables y conciliación de inventario

- **Historia vinculada:** [US-08 — Registrar ventas y clientes](https://github.com/Camilo868/KIPEGG/issues/10)
- **Especificación técnica:** [SPEC-08 — Registrar ventas y clientes](../specs/SPEC-08-ventas-y-clientes.md)
- **Estado:** Propuesto para implementación

## Quién tiene el problema y qué quiere lograr

El administrador (`ADMIN`) y el dueño (`OWNER`) de la granja necesitan registrar cada venta con su cliente, fecha, clasificación, unidades, cartones, precio unitario y asignación explícita por lote, descontando el inventario disponible de forma exacta y en una sola transacción.

Además, cuando una venta confirmada tiene un error, el dueño (`OWNER`) necesita poder anularla con motivo trazable para devolver las existencias al inventario y registrar una venta nueva sin alterar el historial comercial.

## Cómo se ve la mejora

| Dimensión | Situación de partida | Meta esperada con US-08 | Cómo se mide / verifica |
| --- | --- | --- | --- |
| Trazabilidad de salida de huevos | La API calcula inventario (`US-07`), pero no existen endpoints `/sales` para registrar salidas comerciales ni anularlas | `POST`, `GET` (listado y detalle) y `POST .../void` operativos bajo `/api/v1/farms/{farmId}/sales` | Pruebas `WebMvcTest` y de integración contra PostgreSQL 16 cubriendo los 4 endpoints |
| Exactitud financiera e inventario | Riesgo de calcular totales en cliente o vender sin stock disponible por lote | Total calculado en servidor con `NUMERIC(14,2)`, bloqueo ordenado de lotes (`FOR UPDATE`) y validación de stock antes de confirmar | Escenario compartido: con 403 huevos `A`, venta de 30 deja 373; intento de sobreventa devuelve `409` sin alterar saldo |
| Reintentos de red seguros | Un reintento tras caída de red podría duplicar la venta y descontar el inventario dos veces | Idempotencia obligatoria con `Idempotency-Key` en `createSale` y `voidSale` | Prueba de integración con reintento idéntico (`201`/`200` replay) y reúso con payload distinto (`409`) |
| Corrección controlada sin borrado | Falta de mecanismo formal para corregir ventas ya confirmadas | Solo `OWNER` anula ventas `CONFIRMED` con `reason`, devolviendo existencias y registrando evento en `audit_event` | Pruebas de autorización (`ADMIN` recibe `403`, `OWNER` recibe `200`, segunda anulación devuelve `409`) |

## Criterio de éxito del flujo completo

1. **Venta válida:** Con inventario conciliado y suficiente por lote/clasificación, `POST /api/v1/farms/{farmId}/sales` persiste `sale`, `sale_item` y `sale_allocation` en una transacción, calcula `total = sum(units * unitPrice)` en servidor y descuenta el saldo disponible en `GET /inventory`.
2. **Sobreventa o inconsistencia:** Si falta stock en alguno de los lotes asignados, si las asignaciones no suman `units`, si la granja requiere conciliación de inventario (`LEGACY_UNALLOCATED` / cobertura incompleta) o si el lote pertenece a otra granja, la transacción se revierte sin modificar el inventario.
3. **Anulación:** `POST /api/v1/farms/{farmId}/sales/{saleId}/void` por `OWNER` marca la venta como `VOIDED` con `void_reason`, `voided_by` y `voided_at`, restaura las existencias al inventario y deja traza en `audit_event` con el `traceId` vigente.
