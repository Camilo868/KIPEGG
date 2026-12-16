# OUT-04 — Trazabilidad y exactitud de la población de aves por lote

## Resultado esperado

Como operador, administrador o dueño de una granja avícola, queremos registrar de forma controlada y auditable cada alta, mortalidad y traslado de aves entre lotes, para conocer en tiempo real las aves vivas disponibles (`current_birds`) y calcular indicadores confiables de postura y mortalidad.

## Problema

Sin un registro estructurado de movimientos de población fuera de jornada y traslados entre lotes, los productores ajustan manualmente sus conteos en cuadernos o pierden el rastro de muertes extraordinarias, ingresos de aves y reubicaciones entre galpones. Esto provoca saldos negativos o desfasados en `current_birds`, distorsiona los porcentajes de postura y mortalidad, y deja correcciones sobre lotes cerrados sin justificación ni responsable.

## Hipótesis

Si implementamos los endpoints transaccionales de movimientos (`ADDITION`, `MORTALITY`) y traslados (`TRANSFER_OUT` / `TRANSFER_IN`) con control de acceso por rol (`FarmAccessService`), bloqueo pesimista ordenado por UUID, validación de fechas según la zona horaria de la granja, idempotencia (`IdempotencyService`) y registro de auditoría (`audit_event`), entonces `current_birds` reflejará siempre la población real del lote sin duplicaciones ni saldos negativos.

## Métrica

- **Línea base:** Solo existen las tablas `lot` y `population_event` (`V1`/`V2`) con datos semilla en `dev_seed.sql`, sin endpoints ni servicios de población en el backend.
- **Meta:**
  - `100 %` de los movimientos y traslados validan permisos por granja y rol (`404` fuera de granja, `403` rol insuficiente) y dejan `created_by` y evento en `audit_event` con `traceId`.
  - `0` casos posibles de `current_birds < 0` o traslados con una sola pierna (`TRANSFER_OUT` sin `TRANSFER_IN`), incluso ante concurrencia o reintentos con `Idempotency-Key`.
  - `100 %` de los criterios de aceptación de `US-04` verificados con pruebas unitarias, `MockMvc` e integración contra PostgreSQL 16 en `mvn -f backend/pom.xml test`.
- **Fuente de evidencia:** Pruebas automatizadas en backend (`PopulationEventServiceTest`, `PopulationControllerWebMvcTest`, `PopulationIntegrationTest`) y validación de esquema/datos contra PostgreSQL 16.
- **Fecha de revisión:** Al cierre del PR de `US-04` hacia `develop` y durante la integración con `US-06` (jornadas) y `US-10` (dashboard).

## Riesgos y supuestos

- **Integración futura con `US-06` (jornadas):** Si la mortalidad de una jornada se registra tanto por `daily-records` como por `population-events` sin coordinación, se duplicaría la baja. Mitigación: `POST /population-events` queda restringido a eventos fuera de jornada (`daily_record_id IS NULL`) y el servicio de dominio expondrá un método específico para `US-06` respaldado por `uq_population_day`.
- **Concurrencia en traslados:** Dos traslados simultáneos entre los mismos lotes en sentido inverso podrían provocar interbloqueos (*deadlocks*). Mitigación: bloquear siempre los lotes involucrados en orden ascendente de UUID (`SELECT ... FOR UPDATE`).
- **Pendiente `US-17` (auditoría común):** `US-17` aún no está en `develop`. Mitigación: encapsular la escritura en `audit_event` mediante un componente desacoplado que use `TraceContext` para integrarse sin fricción con `US-17`.

## Issues o especificaciones relacionadas

- Issue: `#6` (`US-04 — Registrar movimientos de población y mortalidad`)
- Especificación: [SPEC-04](../specs/SPEC-04-movimientos-de-poblacion-y-mortalidad.md)
- Relacionado con: `#1` (`EPIC-00`), `#5` (`US-03`), `#8` (`US-06`), `#17` (`US-15`), `#18` (`US-16`), `#19` (`US-17`), `OUT-02`, `OUT-03`
