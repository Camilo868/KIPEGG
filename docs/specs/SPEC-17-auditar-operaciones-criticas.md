# SPEC-17 — Auditar operaciones críticas (`US-17`)

## Outcome relacionado

- ID: `OUT-11` ([OUT-11-auditoria-trazable-sin-secretos.md](../outcomes/OUT-11-auditoria-trazable-sin-secretos.md))
- Resultado esperado: Auditoría transaccional unificada en `audit_event` sin secretos ni datos innecesarios, consulta paginada exclusiva para `OWNER` en `GET /api/v1/farms/{farmId}/audit-events` y correlación segura por `traceId` para fallos relevantes.
- Métrica y meta: `100 %` de módulos críticos activos sobre `AuditRecorder`, `0` secretos en `audit_event` o logs de rechazo, `100 %` aislamiento `OWNER` y cobertura completa en `mvn -B -ntp -f backend/pom.xml verify`.

## Contexto

### Problema

Actualmente `com.kipegg.audit.AuditRecorder` (`US-02`, `US-08`) y `com.kipegg.population.PopulationAuditRecorder` (`US-04`, `US-06`) duplican el `INSERT` sobre `audit_event`, no aplican redacción automática de credenciales/tokens o tamaños excesivos sobre `detail`, no existe el endpoint `GET /api/v1/farms/{farmId}/audit-events` contratado en [openapi.yaml](../api/openapi.yaml), y los rechazos `401`/`403`/`409`/`422` no registran eventos de telemetría con `traceId`.

### Alcance

#### Incluye

- Consolidación de `com.kipegg.audit.AuditRecorder` como único mecanismo compartido, migrando `PopulationService` (`US-04`) y `DailyRecordService` (`US-06`) y eliminando la implementación duplicada en `population`.
- Sanitización centralizada en `AuditDetailSanitizer` antes de persistir `audit_event.detail`:
  - Remoción de claves sensibles (`password`, `passwordHash`, `secret`, `token`, `accessToken`, `refreshToken`, `jwt`, `authorization`, `cookie`, `apiKey`, `privateKey`, `credential`, etc.) de forma recursiva en mapas y colecciones.
  - Enmascaramiento de tokens `Bearer` y JWT embebidos dentro de valores de texto (`[REDACTED]`) y recorte de textos extensos (> 500 caracteres) para no guardar datos innecesarios.
- Endpoint de solo lectura `GET /api/v1/farms/{farmId}/audit-events` (`listAuditEvents`) conforme a [openapi.yaml](../api/openapi.yaml#L827-L851):
  - Acceso exclusivo para `OWNER` (`ADMIN` y `OPERATOR` reciben `403 FORBIDDEN`; usuario sin membresía activa o granja ajena recibe `404 NOT_FOUND`).
  - Rango obligatorio `[from, to]` interpretado en la zona horaria IANA de la granja (`farm.timezone`), validado con `DateRangeValidator.validateInclusive(from, to)` (máximo 366 días).
  - Orden determinístico `created_at DESC, id DESC` (aprovechando `idx_audit_farm_time`) y paginación opaca por cursor (`CursorCodec`, ligado a usuario, granja y filtros `from`/`to`).
- Ausencia total de endpoints de edición o eliminación (`DELETE`/`POST`/`PUT`/`PATCH` responden `405 METHOD_NOT_ALLOWED`).
- Telemetría estructurada con `traceId` para rechazos relevantes en `GlobalExceptionHandler` y `SecurityConfig` (solo `traceId`, estado HTTP, `code`, método y ruta URI, excluyendo cuerpo JSON, encabezados `Authorization`, parámetros de consulta, contraseñas y tokens).

#### Fuera de alcance

- Implementación de los endpoints de `US-03` (lotes) y `US-09` (gastos), cuyos servicios integrarán `AuditRecorder` en sus respectivas historias con acciones sugeridas (`LOT_CREATED`, `LOT_UPDATED`, `LOT_CLOSED`, `EXPENSE_CREATED`, `EXPENSE_UPDATED`, `EXPENSE_VOIDED`).
- Interfaz web React para visualizar auditoría.
- Cambio de esquema SQL: `V1__initial_schema.sql` y `V2__operational_contract.sql` ya incluyen todas las columnas e índices necesarios en `audit_event`.

## Historia de usuario

Como `OWNER`, quiero consultar quién hizo cada operación crítica, para corregir errores y mantener responsabilidad sobre los datos.

- **Actor:** `OWNER` para consulta; el sistema registra los eventos dentro de cada transacción crítica.
- **Valor:** trazabilidad, control, privacidad y cumplimiento interno.

## Reglas de negocio

- [x] **Acceso exclusivo del dueño:** solo un miembro activo con rol `OWNER` en `farmId` puede consultar `/audit-events`; `ADMIN` y `OPERATOR` reciben `403 FORBIDDEN`, y un usuario externo o inactivo recibe `404 NOT_FOUND`.
- [x] **Inmutabilidad en interfaz normal:** no existen rutas para eliminar o alterar filas de `audit_event` desde la API operativa (`DELETE /audit-events` responde `405 METHOD_NOT_ALLOWED`).
- [x] **Integridad transaccional:** las escrituras en `audit_event` participan en la transacción del cambio de negocio; si el cambio falla o la auditoría falla, toda la transacción se revierte sin dejar eventos confirmados huérfanos.
- [x] **Completitud del evento:** cada fila registra `farm_id`, `actor_user_id`, `actor_username`, `action`, `entity_type`, `entity_id`, `trace_id`, `created_at` y `detail`.
- [x] **Higiene y no exposición de secretos:** `AuditDetailSanitizer` elimina claves sensibles, reemplaza tokens `Bearer`/JWT incrustados en cadenas por `[REDACTED]`, omite valores nulos redundantes o mapas vacíos innecesarios y acota cadenas/colecciones extensas.
- [x] **Filtro por fecha en zona de la granja:** `from` y `to` son obligatorios (`YYYY-MM-DD`, rango máximo 366 días con `from <= to`). El intervalo `[from 00:00, (to + 1 día) 00:00)` se calcula en `farm.timezone` y se compara contra `audit_event.created_at`.
- [x] **Paginación estable por cursor:** orden `created_at DESC, id DESC`; el `nextCursor` opaco queda vinculado a `(farmId, userId, from, to)` y si se reutiliza con otra granja o rango responde `400 BAD_REQUEST`.
- [x] **Correlación segura de fallos:** las respuestas y rechazos relevantes (`401`, `403`, `404`, `409`, `422`, `400`, `500`) propagan `traceId` en cabecera `X-Trace-Id`, cuerpo JSON y log estructurado sin incluir contraseñas, tokens ni payloads completos.

## Flujo principal

1. Un servicio de dominio (`FarmService`, `PopulationService`, `DailyRecordService`, `SaleService`, etc.) invoca `AuditRecorder.record(...)` dentro de su método `@Transactional`.
2. `JdbcAuditRecorder` valida los identificadores de evento, sanitiza `detail` con `AuditDetailSanitizer`, toma `TraceContext.currentTraceId()` e inserta en `audit_event`.
3. Al consultar `GET /api/v1/farms/{farmId}/audit-events?from=...&to=...&cursor=...&limit=...`:
   - `FarmAccessService.requireRole(farmId, user.userId(), Role.OWNER)` autoriza al dueño.
   - `DateRangeValidator.validateInclusive(from, to)` y `CursorCodec.normalizeLimit(limit)` validan parámetros.
   - Se convierte `[from, to]` usando `farm.timezone` y se consulta `audit_event` paginando `limit + 1` filas por `(created_at DESC, id DESC)`.
   - Se responde `200 OK` con `{ "items": [...], "nextCursor": ... }`.
4. Ante una operación fallida (`401` en filtro de seguridad o `400..422`/`500` en controladores), `SecurityConfig` o `GlobalExceptionHandler` emite el log correlacionado por `traceId` sin credenciales ni cuerpo crudo y devuelve el error uniforme.

## Casos alternos y errores

- **Sin autenticación o JWT inválido/expirado:** `401 UNAUTHENTICATED` + log con `traceId` sin cabecera `Authorization`.
- **Rol `ADMIN` u `OPERATOR`:** `403 FORBIDDEN` + log con `traceId`.
- **Granja ajena, inexistente o membresía inactiva:** `404 NOT_FOUND` + log con `traceId`.
- **Falta `from`/`to`, formato inválido, `limit` fuera de `[1, 100]` o `cursor` alterado/de otro rango:** `400 BAD_REQUEST`.
- **`from > to` o rango mayor a `366` días:** `400 INVALID_DATE_RANGE`.
- **Intento de `DELETE`/`POST`/`PUT`/`PATCH` en `/audit-events`:** `405 METHOD_NOT_ALLOWED`.

## Contrato técnico

### API, evento o pantalla

Definido en [docs/api/openapi.yaml](../api/openapi.yaml#L827-L851):
- `GET /api/v1/farms/{farmId}/audit-events?from=YYYY-MM-DD&to=YYYY-MM-DD[&cursor=...][&limit=25]`

### Response / estado de salida (`200 OK`)

```json
{
  "items": [
    {
      "id": "e1111111-1111-4111-8111-111111111111",
      "actorUserId": "aaaa1111-1111-4111-8111-111111111111",
      "actorUsername": "owner_a",
      "action": "SALE_VOIDED",
      "entityType": "SALE",
      "entityId": "d1111111-1111-4111-8111-111111111111",
      "traceId": "trace-sale-void-1",
      "createdAt": "2026-12-17T18:30:00.123456Z",
      "detail": {
        "reason": "Error en cantidad facturada",
        "saleDate": "2026-12-17",
        "total": "24000.00",
        "currency": "COP"
      }
    }
  ],
  "nextCursor": null
}
```

## Datos y seguridad

- **Entidades o migraciones afectadas:** tabla `audit_event` (`V1` y `V2`) con índice `idx_audit_farm_time ON audit_event(farm_id, created_at DESC, id DESC)`; lectura auxiliar de `farm.timezone`. No requiere migraciones nuevas.
- **Roles autorizados:** `OWNER` exclusivamente para lectura de `/audit-events`.
- **Datos sensibles:** contraseñas, hashes, secretos JWT, tokens Bearer/JWT, cookies y encabezados `Authorization` quedan excluidos tanto de `audit_event.detail` como de los logs de fallo.
- **Auditoría requerida:** operaciones críticas consolidadas por `AuditRecorder`:
  - `FARM_CREATED`, `FARM_UPDATED`, `FARM_MEMBER_UPDATED` (`US-02`)
  - `POPULATION_DAILY_MORTALITY_RECORDED`, `POPULATION_EVENT_RECORDED`, `POPULATION_TRANSFER_RECORDED` (`US-04`)
  - `DAILY_RECORD_CREATED` (`US-06`)
  - `SALE_CREATED`, `SALE_VOIDED` (`US-08`)
  - Contratos listos para `LOT_*` (`US-03`) y `EXPENSE_*` (`US-09`).

## Criterios de aceptación

- [x] Se auditan las operaciones críticas implementadas (`farm`, `farm_user`, `population`, `daily_record`, `sale`) sobre el servicio unificado `com.kipegg.audit.AuditRecorder` en la misma transacción.
- [x] Cada evento devuelto por `GET /api/v1/farms/{farmId}/audit-events` cumple el esquema `AuditEvent` (`id`, `actorUserId`, `actorUsername`, `action`, `entityType`, `entityId`, `traceId`, `createdAt`, `detail`).
- [x] `AuditDetailSanitizer` / `JdbcAuditRecorder` impide guardar contraseñas, tokens o datos innecesarios en `audit_event`.
- [x] La API no permite eliminar ni modificar eventos desde rutas normales (`DELETE` → `405`).
- [x] Solo `OWNER` puede consultar `/audit-events` (`ADMIN`/`OPERATOR` → `403`, externo → `404`, sin JWT → `401`).
- [x] Los rechazos relevantes (`401`, `403`, `409`, `422`, `500`) se registran correlacionados por `traceId` sin credenciales ni secretos en los logs.

## Plan de pruebas y evidencia

- **Unitarias (`AuditDetailSanitizerTest`, `GlobalExceptionHandlerTest`):** redacción recursiva de secretos/tokens/tamaños en `detail` y emisión de logs correlacionados por `traceId` sin datos sensibles (incluido login fallido y `ApiException`).
- **WebMvc (`AuditControllerWebMvcTest`):** validación de `from`/`to`/`limit`/`cursor`, método `DELETE` → `405`, `401` sin JWT y logs de rechazo en `SecurityConfig`.
- **Integración PostgreSQL (`AuditIntegrationTest` + suite completa):** verificación end-to-end contra PostgreSQL 16 de eventos de granjas, miembros, población, jornadas y ventas, paginación con cursor y filtros en `farm.timezone`, restricción estricta a `OWNER`, aislamiento entre granjas, rollback ante error y ausencia de secretos persistidos.
- **Evidencia ejecutada (2026-12-17, Java 21.0.13.1 + PostgreSQL 16 en `kipegg-postgres`):**
  - `mvn -B -ntp -f backend/pom.xml verify` → `Tests run: 89, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`, incluido empaquetado JAR con Spring Boot `repackage`):
    - `AuditDetailSanitizerTest`: `3/3`
    - `AuditControllerWebMvcTest`: `3/3`
    - `AuditIntegrationTest`: `3/3`
    - `GlobalExceptionHandlerTest`: `5/5`
    - `DailyRecordIntegrationTest` (migrado a `AuditRecorder`): `10/10`
    - `PopulationIntegrationTest`, `FarmIntegrationTest`, `SaleIntegrationTest`, `AuthenticationIntegrationTest`, `SecurityAndFarmAccessTest`, `DashboardIntegrationTest`, `InventoryIntegrationTest`, `DatabaseMigrationContractTest` e `IdempotencyServiceIntegrationTest`: `100 %` en verde.
  - `git diff --check` → `0` incidencias.
