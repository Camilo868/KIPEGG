# OUT-11 — Auditoría trazable de operaciones críticas sin exposición de secretos

- **Historia vinculada:** [US-17 — Auditar operaciones críticas](https://github.com/Camilo868/KIPEGG/issues/19)
- **Especificación técnica:** [SPEC-17 — Auditar operaciones críticas](../specs/SPEC-17-auditar-operaciones-criticas.md)
- **Estado:** Implementado y verificado

## Resultado esperado

Como dueño (`OWNER`) de una granja, quiero consultar en un registro único e inmutable quién ejecutó cada operación crítica, sobre qué entidad, cuándo y con qué detalle resumido, correlacionando también las acciones fallidas por `traceId`, para detectar errores y mantener responsabilidad operativa sin exponer contraseñas, tokens ni datos innecesarios.

## Problema

Hasta ahora existen dos implementaciones paralelas que insertan directamente en `audit_event` (`JdbcAuditRecorder` para `US-02` granjas/miembros y `US-08` ventas, y `JdbcPopulationAuditRecorder` para `US-04` población y `US-06` jornadas), sin sanitización centralizada de secretos ni detalle acotado, sin endpoint para consultar `GET /api/v1/farms/{farmId}/audit-events` y sin registro estructurado con `traceId` cuando ocurren rechazos de autenticación, permisos o reglas operativas.

## Hipótesis

Si consolidamos todas las escrituras críticas sobre un módulo común `com.kipegg.audit` con redacción automática de campos sensibles y tokens en `detail`, exponemos `GET /api/v1/farms/{farmId}/audit-events` exclusivamente para `OWNER`, y emitimos telemetría estructurada por `traceId` en los rechazos HTTP/seguridad sin cuerpo ni credenciales, entonces el dueño tendrá trazabilidad completa y segura en producción y los módulos pendientes (`US-03` lotes y `US-09` gastos) integrarán la auditoría con el mismo contrato.

## Métrica

- **Línea base:** Existen las tablas `audit_event` (`V1`/`V2`), `AuditRecorder` (granjas, miembros y ventas) y `PopulationAuditRecorder` (población y jornadas), pero no existe redacción centralizada de secretos, no existe `GET /api/v1/farms/{farmId}/audit-events` y los rechazos 4xx/seguridad no dejan traza estructurada con `traceId`.
- **Meta:**
  - `100 %` de los módulos transaccionales presentes (`farm`, `population`, `production`, `sales`) comparten `com.kipegg.audit.AuditRecorder` dentro de la misma transacción de escritura.
  - `0` contraseñas, tokens (`Bearer` / JWT) o llaves sensibles persistidas en `audit_event.detail` ni impresas en telemetría de errores.
  - `100 %` de consultas a `/audit-events` restringidas exclusivamente a `OWNER` (`403 FORBIDDEN` para `ADMIN`/`OPERATOR`, `404 NOT_FOUND` fuera de la granja, `405` ante intentos de modificación/borrado).
  - `100 %` de acciones fallidas relevantes (`401`, `403`, `409`, `422`, `400`, `500`) correlacionables por `traceId` en logs y respuesta HTTP.
- **Fuente de evidencia:** `AuditDetailSanitizerTest`, `AuditControllerWebMvcTest`, `AuditIntegrationTest`, `GlobalExceptionHandlerTest` y verificación con `mvn -B -ntp -f backend/pom.xml verify`.
- **Fecha de revisión:** Al cierre del PR de `US-17` hacia `develop` y al integrar `US-03` (lotes) y `US-09` (gastos).

## Riesgos y supuestos

- **Módulos pendientes (`US-03` lotes y `US-09` gastos):** Sus controladores y servicios aún no existen en `develop`. Se deja unificado el puerto `AuditRecorder`, documentadas las acciones esperadas (`LOT_*`, `EXPENSE_*`) y verificado su contrato para que ambos módulos solo lo inyecten dentro de su transacción.
- **Consistencia transaccional vs. fallos:** Si una transacción de negocio falla y hace rollback, no debe quedar un falso evento confirmado en `audit_event`; el rastro del fallo vive en los logs estructurados correlacionados por `traceId` sin credenciales ni cuerpos crudos.
- **Inmutabilidad desde UI/API normal:** `audit_event` no expone `POST`, `PUT`, `PATCH` ni `DELETE` en la API REST; cualquier intento recibe `405 METHOD_NOT_ALLOWED`.

## Issues o especificaciones relacionadas

- Issue: `#19` (`US-17 — Auditar operaciones críticas`)
- Especificación: [SPEC-17](../specs/SPEC-17-auditar-operaciones-criticas.md)
- Relacionado con: `#1` (`EPIC-00`), `#3` (`US-01`), `#4` (`US-02`), `#5` (`US-03`), `#6` (`US-04`), `#8` (`US-06`), `#10` (`US-08`), `#11` (`US-09`), `#17` (`US-15`), `#18` (`US-16`), `#22` (`US-20`), [OBSERVABILITY.md](../OBSERVABILITY.md)
