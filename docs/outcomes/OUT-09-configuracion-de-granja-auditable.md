# OUT-09 — Configuración de granja auditable y con dueño activo

## Resultado esperado

Como dueño de una granja, queremos crear y actualizar los datos básicos de nuestra granja (nombre, zona horaria IANA, moneda y capacidad del cartón) y administrar sus miembros, para que los lotes, las fechas operativas y los permisos queden asociados a una unidad productiva confiable y aislada.

## Problema

Sin endpoints de configuración de granja ni de membresías, el equipo y los clientes dependen de datos sembrados manualmente. No existe una forma controlada de crear una granja con su `OWNER` inicial, cambiar la zona horaria o la capacidad del cartón, autorizar a un operador ni impedir que una granja quede sin un `OWNER` activo; tampoco quedan auditados esos cambios.

## Hipótesis

Si implementamos el alta transaccional de granja con membresía `OWNER`, la consulta y edición parcial solo para `OWNER`, la administración de miembros con bloqueo por granja y auditoría en `audit_event`, entonces toda granja de KipEgg tendrá un identificador UUID, una zona horaria válida, al menos un dueño activo y trazabilidad de cada cambio sin romper el aislamiento existente.

## Métrica

- **Línea base:** `develop` solo tiene `GET /api/v1/farms` y `GET /api/v1/farms/{farmId}/lots` de lectura para selectores; no existen endpoints de alta/edición de granja ni de miembros, ni pruebas propias de US-02.
- **Meta:**
  - `100 %` de altas crean `farm` y `farm_user(OWNER, active)` en la misma transacción y dejan `audit_event(FARM_CREATED)`.
  - `100 %` de actualizaciones parciales de granja y cambios de membresía quedan auditadas con `traceId` y solo las permite `OWNER`.
  - `0` granjas quedan sin al menos un `OWNER` activo; el intento responde `409 LAST_ACTIVE_OWNER_REQUIRED` y revierte el cambio.
  - `100 %` de zonas horarias inválidas se rechazan con `422 VALIDATION_ERROR`; las fechas operativas siguen usando la zona IANA persistida.
  - Cobertura completa en `mvn -B -ntp -f backend/pom.xml verify`.
- **Fuente de evidencia:** `FarmIntegrationTest`, pruebas de contrato/validación y resultados de Maven/Ward CI.
- **Fecha de revisión:** Al cierre del PR de `US-02` hacia `develop` y durante la integración de `US-03` (lotes), `US-04` (población) y `US-06` (jornadas).

## Riesgos y supuestos

- **Estado de la granja:** el alcance de la issue menciona «estado de la granja», pero ni `farm` en PostgreSQL ni el esquema `Farm` de OpenAPI tienen `status`. Se decidió no agregar una columna sin contrato; el estado de acceso se representa con `farm_user.active` y se deja constancia para aclaración con el equipo.
- **PUT de miembros:** se comporta como upsert para una cuenta existente en `app_user`; si la cuenta no existe responde `404 NOT_FOUND`. Esto permite que el `OWNER` autorice a un operador ya aprovisionado sin crear usuarios en esta historia.
- **Concurrencia:** los cambios de membresía y la edición de granja bloquean la fila `farm` con `FOR UPDATE` dentro de la transacción; así se serializan por granja y no se pierde el último `OWNER` activo.
- **Moneda:** se fija al crear la granja (`^[A-Z]{3}$`, por defecto `COP`); `PATCH` no la modifica porque los históricos conservan la moneda registrada.
- **Sin migración nueva:** las columnas y restricciones necesarias ya existen en `V1` y `V2`.

## Issues o especificaciones relacionadas

- Issue: `#4` (`US-02 — Configurar una granja`)
- Especificación: [SPEC-02](../specs/SPEC-02-configurar-granja.md)
- Relacionado con: `#1` (`EPIC-00`), `#3` (`US-01`), `#5` (`US-03`), `#17` (`US-15`), `#18` (`US-16`), `OUT-03`, `OUT-08`
