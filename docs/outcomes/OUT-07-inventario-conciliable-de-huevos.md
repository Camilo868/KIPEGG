# OUT-07 — Inventario conciliable de huevos por lote y clasificación

## Resultado esperado

Como administrador o dueño de una granja avícola, queremos consultar las existencias reales de huevos por lote, clasificación y fecha de corte (`asOf`), calculadas desde la producción confirmada y las ventas asignadas, para prevenir sobreventas y conciliar el inventario sin saldos editables manualmente.

## Problema

Cuando el inventario de huevos se lleva en cuadernos o totales manuales separados de la postura diaria y las ventas, se producen ventas sin stock real, diferencias entre lo clasificado y lo despachado, e imposibilidad de rastrear qué lote aportó los huevos vendidos. Además, las ventas históricas anteriores a V2 sin asignación por lote pueden distorsionar el saldo si no se exige su conciliación.

## Hipótesis

Si calculamos el inventario dinámicamente en el backend a partir de `daily_record` + `egg_grade` (producción confirmada) menos `sale` + `sale_item` + `sale_allocation` (ventas `CONFIRMED`), validando conciliación de históricos (`INVENTORY_RECONCILIATION_REQUIRED`), entonces `US-08` (ventas) y `US-10` (dashboard) compartirán una única fuente de verdad conciliable y nunca se venderá más de lo disponible.

## Métrica

- **Línea base:** Existen las tablas `daily_record`, `egg_grade`, `sale`, `sale_item`, `sale_allocation` (`V1`/`V2`) y el módulo `production` (`US-06`), pero no existe el endpoint ni el servicio de consulta de inventario (`/inventory`).
- **Meta:**
  - `100 %` de los saldos consultados coinciden exactamente con `producción confirmada - ventas confirmadas asignadas` (verificado con el caso compartido del equipo: 403 huevos buenos, venta de 30 A → 90 A disponibles y 373 totales).
  - `0` saldos negativos expuestos y `100 %` de detección de ventas históricas sin asignar con `409 INVENTORY_RECONCILIATION_REQUIRED`.
  - `100 %` de aislamiento por granja (`404`) y restricción de acceso a `OWNER`/`ADMIN` (`403` para `OPERATOR`).
- **Fuente de evidencia:** Pruebas automatizadas (`InventoryControllerWebMvcTest`, `InventoryIntegrationTest`) ejecutadas con `mvn -f backend/pom.xml test`.
- **Fecha de revisión:** Al cierre del PR de `US-07` hacia `develop` y durante la integración de `US-08` (ventas) y `US-10` (dashboard).

## Riesgos y supuestos

- **Ventas históricas sin asignación (`V1` → `V2`):** Si existen ventas confirmadas sin `sale_allocation` completo hasta `asOf`, el cálculo devolvería un saldo erróneo. Mitigación: rechazar la consulta afectada con `409 INVENTORY_RECONCILIATION_REQUIRED`.
- **Concurrencia con `US-08` (ventas):** La consulta `GET /inventory` es de solo lectura, pero `US-08` necesitará bloquear los lotes afectados en orden de UUID antes de validar disponibilidad. Mitigación: exponer métodos de consulta reutilizables en `InventoryService` para que `US-08` los ejecute dentro de su transacción con bloqueo `FOR UPDATE`.

## Issues o especificaciones relacionadas

- Issue: `#9` (`US-07 — Calcular y consultar inventario de huevos`)
- Especificación: [SPEC-07](../specs/SPEC-07-inventario-de-huevos.md)
- Relacionado con: `#1` (`EPIC-00`), `#8` (`US-06`), `#10` (`US-08`), `#12` (`US-10`), `#17` (`US-15`), `#18` (`US-16`), `OUT-02`, `OUT-03`
