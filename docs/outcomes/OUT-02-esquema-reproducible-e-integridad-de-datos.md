# OUT-02 — Esquema PostgreSQL reproducible e integridad operativa de datos

## Resultado esperado

Como equipo técnico de KipEgg (backend, móvil, panel y operación), queremos contar con un esquema PostgreSQL 16 versionado, migraciones Flyway verificadas tanto desde cero como desde `V1`, y datos semilla aislados de producción, para habilitar la implementación paralela del MVP (`OUT-01`) con integridad referencial, aislamiento entre granjas y trazabilidad desde el primer arranque.

## Problema

Sin migraciones reproducibles, validación de actualizaciones `V1` → `V2`, revisión de históricos y datos iniciales consistentes para dos granjas y los tres roles (`OWNER`, `ADMIN`, `OPERATOR`), cada integrante trabaja con supuestos incompatibles y se arriesga corrupción de stock, mezcla de datos entre granjas o bloqueos al desplegar en staging y producción.

## Hipótesis

Si versionamos el esquema operativo completo en Flyway (`V1` y `V2`), verificamos automáticamente la migración desde cero y desde `V1`, separamos el seed de desarrollo fuera de `db/migration/` y automatizamos la revisión de históricos pre-V2, entonces todo el equipo podrá levantar el entorno local en minutos y validar permisos, jornadas, inventario, ventas y gastos sobre el mismo contrato de datos sin incidentes de esquema al promover ambientes.

## Métrica

- **Línea base:** Solo existen scripts DDL (`V1`, `V2`) y una prueba manual SQL (`operational_contract.sql`), sin datos semilla para las 2 granjas/3 roles, sin script de auditoría histórica pre-V2 y sin pruebas automatizadas Java que validen migración limpia e incremental.
- **Meta:**
  - 100 % de las migraciones (`V1`, `V2`) aplicadas y validadas automáticamente en base vacía y en actualización `V1` → `V2`.
  - 100 % de las restricciones de contrato (`operational_contract.sql`) y revisión pre-V2 verificadas sin errores.
  - Entorno local reproducible con 2 granjas de prueba, 3 roles y un lote activo de 500 aves cargables en un solo comando idempotente.
- **Fuente de evidencia:**
  - Ejecución de `flyway_schema_history`, `operational_contract.sql` y script de revisión pre-V2 contra PostgreSQL 16.
  - Pruebas automatizadas en `backend/src/test/java/` ejecutadas con `mvn -f backend/pom.xml test`.
  - Arranque de Spring Boot (`ddl-auto=validate`) y verificación de datos semilla.
- **Fecha de revisión:** Al cierre del PR de `US-16` hacia `develop` y antes de promover `V2` en staging de AWS (`US-20`).

## Riesgos y supuestos

- **Riesgo de contaminar producción:** Si los datos semilla se colocan dentro de `db/migration/`, Flyway los ejecutaría en staging/producción. Mitigación: mantener el seed fuera de `db/migration/` y en ejecución explícita para desarrollo/staging.
- **Riesgo con datos previos a V2:** Las restricciones marcadas `NOT VALID` (`ck_daily_cracked_within_total`, `ck_sale_item_grade`) permiten migrar históricos sin fallar, pero exigen revisión previa antes de habilitar el flujo de ventas.
- **Supuesto de contraseñas semilla:** Los usuarios semilla usan hashes BCrypt compatibles con Spring Security (`pgcrypto` `crypt(..., gen_salt('bf'))`), sujeto a confirmación con `US-01`.

## Issues o especificaciones relacionadas

- Issue: `#18` (`US-16 — Crear esquema PostgreSQL y migraciones`)
- Especificación: [SPEC-16](../specs/SPEC-16-postgresql-y-migraciones.md)
- Relacionado con: `#1` (`EPIC-00`), `#17` (`US-15`), `#20` (`US-18`), `#22` (`US-20`), `OUT-01`
