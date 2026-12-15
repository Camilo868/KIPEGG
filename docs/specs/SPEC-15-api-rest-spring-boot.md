# SPEC-15 — Base transversal de API REST `/api/v1` en Spring Boot

## Outcome relacionado

- ID: `OUT-03` ([OUT-03-contrato-api-y-seguridad-uniforme.md](../outcomes/OUT-03-contrato-api-y-seguridad-uniforme.md))
- Resultado esperado: Infraestructura transversal `/api/v1` en Spring Boot con trazabilidad `traceId`, errores uniformes, seguridad stateless Bearer JWT, RBAC por granja, CORS, paginación por cursor, validación de rangos de fecha e idempotencia transaccional.
- Métrica y meta: 100 % de errores, respuestas `401`/`403`/`404`/`422`/`409`, CORS y servicio de idempotencia cubiertos por pruebas automatizadas en `mvn -f backend/pom.xml test`.

## Contexto

### Problema

El contrato [openapi.yaml](../api/openapi.yaml) define 33 operaciones y reglas comunes en [API.md](../API.md), pero el backend actual solo tiene `HealthController` sin Spring Security, manejo global de errores, correlación por `traceId` ni primitivas compartidas para las historias funcionales.

### Alcance

#### Incluye

- Ejemplos concretos en `docs/api/openapi.yaml` para `Error`, `LoginInput`, `Session`, `FarmInput`, `Farm`, `LotInput` y `Lot`.
- Dependencias `spring-boot-starter-security` y `spring-boot-starter-oauth2-resource-server` (JWT HS256 con `JWT_SECRET` y `BCryptPasswordEncoder`).
- Filtro HTTP `TraceIdFilter` (`X-Trace-Id` / `traceparent` → `MDC` y cabecera de respuesta `X-Trace-Id`).
- Manejo global de excepciones (`GlobalExceptionHandler`, `ApiException`, `ApiErrorResponse`, `ApiFieldError`) conforme al esquema `Error` de OpenAPI.
- Configuración de seguridad stateless (`SecurityConfig`) con CORS (`ADMIN_CORS_ORIGIN`), rutas públicas (`/api/v1/health`, `/api/v1/auth/login`), rutas protegidas (`/api/v1/**`) y respuestas JSON uniformes para `401` y `403`.
- Servicio reutilizable de autorización por granja (`FarmAccessService`) sobre `farm_user` (`OWNER`, `ADMIN`, `OPERATOR`), devolviendo `404` cuando no existe membresía activa y `403` cuando el rol es insuficiente.
- Primitivas compartidas de contrato: `Role`, `EggGrade`, `CursorPage`/`CursorCodec`, `DateRangeValidator` (`from <= to`, máx. 366 días → `400 INVALID_DATE_RANGE`) e `IdempotencyService` sobre `api_idempotency`.
- Pruebas unitarias, WebMvc (`MockMvc`) y de integración en PostgreSQL.

#### Fuera de alcance

- Controladores de negocio específicos (`US-01` login/usuarios, `US-02` granjas, `US-03` lotes, `US-04..US-12` operación, ventas, gastos, dashboard, asistente, `US-17` auditoría).
- Rate limiting distribuido en infraestructura (`429 RATE_LIMITED`).

## Historia de usuario

Como aplicación móvil o panel administrativo, quiero una API REST versionada, para consumir las mismas reglas y datos desde cualquier cliente.

- **Actor:** cliente Flutter, panel React y futuros integradores.
- **Valor:** consistencia, evolución y contratos verificables.

## Reglas de negocio

- [x] Todos los endpoints de la API usan el prefijo `/api/v1`; los recursos operativos de una granja se ubican bajo `/api/v1/farms/{farmId}`.
- [x] `GET /api/v1/health` y `POST /api/v1/auth/login` son públicos; el resto de rutas bajo `/api/v1/**` exigen Bearer JWT válido.
- [x] Un token ausente, malformado o expirado responde `401 UNAUTHENTICATED`.
- [x] Una granja inexistente, ajena o con membresía inactiva responde `404 NOT_FOUND`; una membresía activa con rol insuficiente responde `403 FORBIDDEN`.
- [x] Todos los errores responden con `{ "code", "message", "traceId" }` (y `"fields"` opcional en validaciones); `code` cumple `^[A-Z0-9_]+$` y `traceId` tiene longitud `1..64`.
- [x] Errores de deserialización JSON, parámetros inválidos, rangos > 366 días o ausencia de `Idempotency-Key` responden `400`; incumplimiento de validaciones `@Valid` o reglas de dominio en cuerpo JSON válido responden `422 VALIDATION_ERROR` con `fields`.
- [x] `Idempotency-Key` (UUID) calcula SHA-256 hex del payload/operación normalizados y confirma el resultado exitoso en `api_idempotency` dentro de la misma transacción; reutilizar la misma clave con contenido distinto responde `409 IDEMPOTENCY_KEY_REUSED`.
- [x] Las consultas paginadas aceptan `limit` (`1..100`, defecto `25`) y `cursor` opaco, devolviendo `{ "items", "nextCursor" }`.

## Flujo principal

1. La petición HTTP entra por `TraceIdFilter`, que toma `X-Trace-Id` (si cumple formato seguro `1..64`) o genera un UUID, lo guarda en `MDC` y lo añade al header de respuesta `X-Trace-Id`.
2. `SecurityConfig` evalúa CORS y autenticación Bearer JWT (`NimbusJwtDecoder` HS256). Si falla, delega en `AuthenticationEntryPoint` (`401 UNAUTHENTICATED`).
3. El controlador/servicio valida entradas (`@Valid` → `422`, parámetros/headers → `400`), verifica membresía y rol mediante `FarmAccessService` (`404` / `403`) y ejecuta la operación dentro de una transacción (`@Transactional`).
4. Las escrituras idempotentes ejecutan `IdempotencyService.execute(...)`, que serializa y guarda la respuesta en `api_idempotency` en la misma transacción o reproduce la respuesta previa ante reintentos idénticos.

## Casos alternos y errores

- **JSON inválido o tipo erróneo en path/query:** `400 BAD_REQUEST` sin exponer trazas internas.
- **Rango `from`/`to` invertido o mayor a 366 días:** `400 INVALID_DATE_RANGE`.
- **Falta cabecera `Idempotency-Key` o no es UUID válido:** `400 BAD_REQUEST`.
- **Reintento con mismo `Idempotency-Key` y mismo cuerpo:** devuelve el mismo HTTP status y cuerpo JSON almacenados.
- **Reintento con mismo `Idempotency-Key` y cuerpo u operación distinta:** `409 IDEMPOTENCY_KEY_REUSED`.
- **Cuerpo JSON válido que falla `@Valid`:** `422 VALIDATION_ERROR` con `fields: [{field, message}]`.

## Contrato técnico

### API, evento o pantalla

- Prefijo `/api/v1`, contrato maestro en `docs/api/openapi.yaml` (`GET /api/v1/health` implementado y mantenido público).
- Cabeceras transversales: `Authorization: Bearer <jwt>`, `Idempotency-Key: <uuid>`, `X-Trace-Id: <id>`.

### Ejemplos de error uniforme (`Error`)

```json
{
  "code": "VALIDATION_ERROR",
  "message": "Los datos enviados contienen errores de validación.",
  "traceId": "4f8c2a1b9d7e4a2c8b1e3f5a6d7c8b9a",
  "fields": [
    {
      "field": "crackedEggs",
      "message": "No puede superar eggsTotal"
    }
  ]
}
```

## Datos y seguridad

- **Entidades o tablas usadas:** lectura de `farm_user` (en `FarmAccessService`) y lectura/escritura transaccional en `api_idempotency` (en `IdempotencyService`).
- **Roles autorizados:** `OWNER`, `ADMIN`, `OPERATOR` validados por granja mediante `FarmAccessService`.
- **Datos sensibles:** `JWT_SECRET` inyectado por variable de entorno (`kipegg.security.jwt.secret`); `GlobalExceptionHandler` nunca expone stack traces, secretos ni detalles internos SQL. `PasswordEncoder` usa BCrypt compatible con `app_user.password_hash`.
- **Auditoría requerida:** la propagación de `traceId` en `TraceContext` deja listo el identificador que consumirá `US-17` al escribir `audit_event`.

## Criterios de aceptación

- [x] Los endpoints nuevos/base usan el prefijo `/api/v1`.
- [x] Se definen request, response, errores, permisos y códigos HTTP uniformes (`ApiErrorResponse`, `ApiException`, `GlobalExceptionHandler`).
- [x] Las entradas se validan en el backend (`400` y `422` con `fields`).
- [x] Los errores incluyen `code`, `message` y `traceId` (y `fields` cuando aplica).
- [x] Las rutas protegidas aplican autenticación JWT y autorización por granja/rol (`401`/`403`/`404`).
- [x] Las operaciones multi-tabla e idempotentes son transaccionales (`IdempotencyService` con `api_idempotency`).
- [x] Los contratos y ejemplos coinciden con `docs/api/openapi.yaml` versionado.

## Pruebas y evidencia

- **Unitarias y `MockMvc`:**
  - `ContractPrimitivesTest` (2 pruebas): `DateRangeValidator` (rangos válidos de 1..366 días, `400 INVALID_DATE_RANGE`) y `CursorCodec` (límites `1..100`, defecto `25`, codificación/decodificación Base64 URL-safe y rechazo `400` de cursores inválidos).
  - `GlobalExceptionHandlerTest` (4 pruebas): `TraceIdFilter`, `422 VALIDATION_ERROR` con `fields`, `400 BAD_REQUEST` en JSON malformado / UUID inválido / cabecera faltante, mapeo `ApiException` y ocultamiento de trazas internas en `500 INTERNAL_ERROR`.
- **Integración PostgreSQL y seguridad:**
  - `SecurityAndFarmAccessTest` (4 pruebas): `/api/v1/health` público + preflight CORS, rechazo `401 UNAUTHENTICATED` sin token o con token inválido, autenticación con JWT emitido por `JwtTokenService`, compatibilidad `BCryptPasswordEncoder` ↔ `pgcrypto`, aislamiento por granja (`404` fuera de membresía activa) y RBAC (`403` por rol insuficiente) en `FarmAccessService`.
  - `IdempotencyServiceIntegrationTest` (1 prueba): almacenamiento transaccional en `api_idempotency`, replay exacto independiente del orden de claves JSON y rechazo `409 IDEMPOTENCY_KEY_REUSED` ante payload modificado.
  - `DatabaseMigrationContractTest` (3 pruebas): migración `V1` → `V2`, actualización desde `V1`, `ddl-auto=validate`, `operational_contract.sql` e idempotencia de `dev_seed.sql`.
- **Comando ejecutado y resultado:** `mvn -f backend/pom.xml test` → `Tests run: 14, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS` sobre PostgreSQL 16.16).

## Decisiones y preguntas abiertas

- Se utiliza `spring-boot-starter-oauth2-resource-server` (`NimbusJwtEncoder` / `NimbusJwtDecoder` con `HS256` sobre `JWT_SECRET`) para evitar dependencias JWT externas no gestionadas por el BOM de Spring Boot 3.5.3.
- Los claims del JWT emitido incluyen `sub` (`userId` UUID), `username`, `iss` (`kipegg-api`), `iat` y `exp` (configurable vía `JWT_EXPIRATION_SECONDS`, por defecto `3600`, dentro de `1..86400`).
- El controlador `POST /api/v1/auth/login` se implementa en `US-01` reutilizando `JwtTokenService` y `PasswordEncoder` provistos aquí.
