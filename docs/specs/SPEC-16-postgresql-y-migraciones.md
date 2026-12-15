# SPEC-16 — Esquema PostgreSQL, migraciones Flyway, datos semilla y revisión pre-V2

## Outcome relacionado

- ID: `OUT-02` ([OUT-02-esquema-reproducible-e-integridad-de-datos.md](../outcomes/OUT-02-esquema-reproducible-e-integridad-de-datos.md))
- Resultado esperado: Esquema PostgreSQL 16 versionado y reproducible en local, staging y producción, con migración verificada desde cero y desde `V1`, datos de prueba para dos granjas y revisión de históricos pre-V2.
- Métrica y meta: 100 % de migraciones (`V1` y `V2`) validadas en base vacía y en actualización `V1` → `V2`; seed reproducible para 2 granjas, 3 roles y lote de 500 aves; pruebas backend y SQL en verde.

## Contexto

### Problema

El esquema inicial (`V1`) y su extensión operativa (`V2`) existen en el repositorio, pero falta verificar formalmente la actualización desde `V1`, disponer de consultas reproducibles para auditar datos históricos pre-V2, contar con datos de prueba estandarizados (dos granjas, los tres roles y el lote de 500 aves del recorrido compartido) y tener pruebas automatizadas en el backend que validen el ciclo completo.

### Alcance

#### Incluye

- PostgreSQL 16 como base de datos oficial levantada localmente con `docker-compose.yml`.
- Verificación de migraciones ordenadas con Flyway (`V1__initial_schema.sql` y `V2__operational_contract.sql`) en dos escenarios:
  1. Base de datos vacía (`V1` → `V2`).
  2. Actualización incremental desde `V1` con datos históricos previos (`V1` → datos históricos → revisión pre-V2 → `V2`).
- Validación de esquema al arrancar el backend con `spring.jpa.hibernate.ddl-auto=validate`.
- Script SQL de revisión de datos históricos anteriores a `V2` conforme a `docs/DATA_MODEL.md`.
- Script SQL idempotente de datos semilla para desarrollo/staging (2 granjas, roles `OWNER`, `ADMIN` y `OPERATOR`, y lote inicial de 500 aves) ubicado fuera de `db/migration/`.
- Pruebas automatizadas de integración en `backend/src/test/java/` junto con la ejecución de `backend/src/test/sql/operational_contract.sql`.

#### Fuera de alcance

- Implementación de endpoints de negocio (`US-01` a `US-12`, `US-15`).
- Entidades y repositorios de dominio completos de cada módulo funcional (se incorporan con su respectiva US, donde `ddl-auto=validate` validará cada mapeo).
- Aprovisionamiento de RDS y pipelines CI/CD en AWS (`US-18`, `US-20`).
- Carga automática de datos de prueba en producción.

## Historia de usuario

Como equipo técnico, quiero un esquema PostgreSQL versionado y reproducible, para mantener integridad de datos en local, staging y producción.

- **Actor:** equipo backend y DevOps.
- **Valor:** migraciones confiables, trazabilidad y recuperación.

## Reglas de negocio

- [x] PostgreSQL 16 es el motor oficial (`postgres:16-alpine` en local).
- [x] Flyway gestiona las migraciones versionadas en orden (`V1`, `V2`, ...); las migraciones publicadas no se reescriben.
- [x] Todos los importes monetarios (`sale.total_amount`, `sale_item.unit_price`, `expense.amount`) usan `NUMERIC(14,2)` y `feed_kg` usa `NUMERIC(10,2)`.
- [x] El aislamiento por granja se protege con claves foráneas compuestas (`uq_lot_farm_id`, `uq_sale_farm_id`, `fk_expense_farm_lot`, `sale_allocation`).
- [x] Las restricciones `ck_daily_cracked_within_total` y `ck_sale_item_grade` se crean en `V2` como `NOT VALID` para conservar históricos y exigir validación solo en escrituras nuevas; los datos anteriores a `V2` deben revisarse antes de validarlas o habilitar ventas.
- [x] El script de datos semilla vive fuera de `backend/src/main/resources/db/migration/` para impedir que Flyway lo aplique en producción, y es idempotente al re-ejecutarse.
- [x] El backend mantiene `spring.jpa.hibernate.ddl-auto=validate` y `spring.jpa.open-in-view=false`.

## Flujo principal

1. Levantar PostgreSQL 16 local con `docker compose up -d postgres`.
2. Arrancar Spring Boot (`mvn spring-boot:run`) o ejecutar las pruebas de backend (`mvn -f backend/pom.xml test`) para que Flyway aplique `V1` y `V2` sobre la base vacía y Hibernate valide el esquema (`ddl-auto=validate`).
3. Ejecutar `backend/src/test/sql/operational_contract.sql` para comprobar que las restricciones de integridad rechazan datos inválidos y luego revierten con `ROLLBACK`.
4. Ejecutar el script de datos semilla de desarrollo para crear dos granjas aisladas, usuarios de los tres roles y el lote de 500 aves.
5. Para ambientes con base existente en `V1`, ejecutar el script de revisión de históricos antes y después de promover `V2` para detectar anomalías (`cracked_eggs > eggs_total`, clasificaciones fuera de catálogo y ventas sin asignación).

## Casos alternos y errores

- **Base ya en `V1` con datos válidos:** Flyway aplica `V2` conservando jornadas, ventas y gastos previos; las nuevas columnas reciben sus valores por defecto (`currency='COP'`, `units_per_carton=30`, `sale.status='CONFIRMED'`).
- **Base en `V1` con datos inconsistentes:** El script de revisión pre-V2 reporta explícitamente jornadas con `cracked_eggs > eggs_total`, ítems con `grade` no estándar y ventas sin `sale_allocation` completo para que el equipo los concilie antes de habilitar el inventario en producción (`LEGACY_UNALLOCATED` / `INVENTORY_RECONCILIATION_REQUIRED`).
- **Escritura inválida tras `V2`:** Se rechaza a nivel SQL (verificado por `operational_contract.sql`): segunda baja por misma jornada, baja cruzada entre lotes, más huevos rotos que totales, asignación de venta o gasto a lote de otra granja.
- **Re-ejecución del seed local:** Al usar `ON CONFLICT DO NOTHING` con UUIDs/claves deterministas, volver a correr el seed no duplica granjas, usuarios ni lotes.

## Contrato técnico

### Archivos y configuración afectados

- `docker-compose.yml`: servicio `postgres` (`postgres:16-alpine`, puerto `5432`).
- `.env.example` / `.env`: variables `POSTGRES_*`, `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD`.
- `backend/src/main/resources/application.yml`: `spring.flyway.enabled=true`, `spring.jpa.hibernate.ddl-auto=validate`.
- `backend/src/main/resources/db/migration/V1__initial_schema.sql`: 11 tablas iniciales.
- `backend/src/main/resources/db/migration/V2__operational_contract.sql`: ampliación operativa (+4 tablas, claves compuestas, `NOT VALID`, auditoría e idempotencia).
- `backend/src/main/resources/db/seed/dev_seed.sql`: datos semilla idempotentes para desarrollo/staging (fuera de `db/migration/`).
- `backend/src/test/sql/pre_v2_reconciliation_check.sql`: consultas de diagnóstico para datos previos a `V2`.
- `backend/src/test/sql/operational_contract.sql`: verificación contractual de restricciones `V2`.
- `backend/src/test/java/com/kipegg/db/DatabaseMigrationContractTest.java`: pruebas automatizadas en Java para arranque con `ddl-auto=validate`, migración limpia y actualización desde `V1`.

### Estructura de datos semilla (`dev_seed.sql`)

| Granja | Moneda / Cartón | Usuarios y roles | Lotes iniciales |
| --- | --- | --- | --- |
| Granja A (`Granja La Esperanza`) | `COP`, `30`, `America/Bogota` | `owner_a` (`OWNER`), `admin_a` (`ADMIN`), `operator_a` (`OPERATOR`) | `LOT-A1` (`ACTIVE`, `500` aves), `LOT-A0` (`CLOSED`, `250` aves) |
| Granja B (`Granja El Mirador`) | `COP`, `30`, `America/Bogota` | `owner_b` (`OWNER`) sin membresía en Granja A | `LOT-B1` (`ACTIVE`, `200` aves) |

## Datos y seguridad

- **Entidades / tablas:** `farm`, `app_user`, `farm_user`, `lot`, `population_event`, `daily_record`, `egg_grade`, `sale`, `sale_item`, `sale_allocation`, `expense`, `audit_event`, `api_idempotency`, `assistant_thread`, `assistant_message`.
- **Roles autorizados:** Solo entorno local y staging usan `dev_seed.sql`. En producción las migraciones corren con tarea Flyway dedicada y el servicio API corre con `SPRING_FLYWAY_ENABLED=false` según `docs/implementacion/despliegue-aws.md`.
- **Datos sensibles:** `.env` se mantiene fuera de Git (`.gitignore`); las contraseñas de usuarios semilla son exclusivas para desarrollo/pruebas locales y se almacenan con hash BCrypt (`crypt(..., gen_salt('bf'))`).
- **Auditoría requerida:** No aplica emisión de `audit_event` en migraciones de esquema ni seed local; los índices y columnas de `audit_event` (`actor_user_id`, `trace_id`) quedan disponibles para `US-17`.

## Criterios de aceptación

- [x] PostgreSQL es la base de datos oficial.
- [x] Flyway ejecuta migraciones ordenadas (`V1` y `V2`) en base vacía y en actualización desde `V1`.
- [x] Existen tablas para granjas, usuarios, lotes, población, jornadas, huevos, ventas, gastos y auditoría.
- [x] Hay claves foráneas, restricciones e índices relevantes.
- [x] Los montos usan `numeric(14,2)`.
- [x] Docker Compose levanta la base local.
- [x] El backend valida el esquema con `ddl-auto=validate`.
- [x] Existe script de datos de prueba para dos granjas con los tres roles y un lote de 500 aves, sin ejecutarse en producción.
- [x] Existe script reproducible para revisar datos históricos anteriores a `V2`.

## Pruebas y evidencia

- **Unitarias / Integración (`backend`):** `mvn -f backend/pom.xml test` — `Tests run: 3, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`, PostgreSQL 16.16):
  - `contextLoadsWithValidateModeAndAppliedFlywayMigrations`: arranca Spring Boot con `ddl-auto=validate`, `flyway.enabled=true` y migraciones `1` y `2` aplicadas.
  - `cleanMigrationFromEmptySchemaMeetsContractAndSeedIsIdempotent`: aplica `V1` → `V2` en esquema temporal aislado, valida las 15 tablas, `numeric(14,2)`, índices, `operational_contract.sql` y la idempotencia de `dev_seed.sql`.
  - `upgradeFromV1PreservesLegacyDataReportsAnomaliesAndRejectsNewInvalidWrites`: aplica `V1`, inserta datos históricos (incluyendo anomalías previas), migra a `V2` conservando registros, verifica detección en `pre_v2_reconciliation_check.sql` (`1`, `1`, `2`) y confirma rechazo de nuevas escrituras inválidas.
- **SQL contrato V2 y revisión histórica:** `psql -h 127.0.0.1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 -f backend/src/test/sql/pre_v2_reconciliation_check.sql -f backend/src/test/sql/operational_contract.sql` — `0` hallazgos pendientes, `operational_contract.sql` ejecutado con `ROLLBACK` y `16` tablas en `public` (`15` operativas + `flyway_schema_history`).
- **Seed de desarrollo (`dev_seed.sql`):** verificado automáticamente en esquema aislado (`2` granjas, `4` usuarios, `3` roles distintos en Granja A, `1` usuario en Granja B, lote `LOT-A1` activo con `500` aves y `LOT-A0` cerrado).
- **Quality gate:** `git diff --check` sin errores (`ward` aún no instalado en el entorno local).

## Decisiones y preguntas abiertas

- Se mantiene `dev_seed.sql` fuera de `db/migration/` para evitar que Flyway cargue usuarios o granjas demo en producción.
- En `OUT-02`, el enlace al archivo hermano usa ruta relativa; pendiente confirmar en `US-01` el formato exacto de contraseña BCrypt (`$2a$` generado por `pgcrypto` `gen_salt('bf')` es compatible con `BCryptPasswordEncoder` de Spring Security).
- Pendiente confirmar en `US-15`/`US-01..US-12` la estructura de paquetes para las entidades JPA de dominio; conforme se añadan, `ddl-auto=validate` verificará automáticamente cada entidad contra `V1`/`V2`.
