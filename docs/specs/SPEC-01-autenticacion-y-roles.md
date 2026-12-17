# SPEC-01 — Autenticación y roles de usuario (`US-01`)

## Outcome relacionado

- ID: `OUT-08` ([OUT-08-acceso-seguro-y-autorizacion-por-rol.md](../outcomes/OUT-08-acceso-seguro-y-autorizacion-por-rol.md))
- Resultado esperado: Login con JWT de expiración definida y autorización por granja y rol (`OWNER`, `ADMIN`, `OPERATOR`), con errores uniformes, contraseñas BCrypt y sin filtración de credenciales.
- Métrica y meta: `100 %` de los criterios de acceso cubiertos por pruebas automatizadas en `mvn -B -ntp -f backend/pom.xml test`; `0` accesos no autorizados o credenciales expuestas.

## Contexto

### Problema

US-15 implementó la base transversal de seguridad (`SecurityConfig`, `JwtTokenService`, `FarmAccessService`, `TraceIdFilter` y manejo uniforme de errores) y `SessionController` expone el login inicial. Sin embargo, US-01 no cuenta con especificación propia ni con pruebas dedicadas que verifiquen el login exitoso, la expiración del token, el rechazo genérico de credenciales inválidas y la autorización por rol y granja en el contrato real.

### Alcance

#### Incluye

- `POST /api/v1/auth/login` conforme a `docs/api/openapi.yaml`, con validación de entrada y respuesta `Session`.
- Emisión y validación de JWT HS256 (subject = `userId`, claim `username`, `iss`, `iat`, `exp`) con vigencia configurable (`JWT_EXPIRATION_SECONDS`, `1..86400`).
- Verificación de contraseña con BCrypt (`app_user.password_hash`), sin contraseñas en texto plano.
- Autenticación Bearer obligatoria en rutas protegidas: ausencia, token inválido o expirado → `401 UNAUTHENTICATED`.
- Autorización por membresía activa y rol en `farm_user`: rol insuficiente → `403 FORBIDDEN`; granja ajena o membresía inactiva → `404 NOT_FOUND`.
- Respuestas de error uniformes `{code, message, traceId}` y cabecera `X-Trace-Id`.
- Pruebas unitarias/WebMvc/de integración contra PostgreSQL 16.

#### Fuera de alcance

- Recuperación de contraseña y federación de identidad.
- Endpoints de administración de miembros (`/farms/{farmId}/members`, `/farms/{farmId}/members/{userId}`), que corresponden a US-02.
- CRUD de granjas (US-02), CRUD de lotes (US-03), asistente virtual (US-12) y rate limiting distribuido (`429 RATE_LIMITED`).
- Eliminación física de datos críticos: el contrato opera con anulaciones/auditoría en sus propias historias.

## Historia de usuario

Como usuario de KipEgg, quiero iniciar sesión y operar según mi rol, para proteger los datos de la granja y mostrar únicamente acciones autorizadas.

- **Actor:** operador, administrador o dueño (`OPERATOR`, `ADMIN`, `OWNER`).
- **Valor:** seguridad, trazabilidad y separación de responsabilidades.

## Reglas de negocio

- [x] `LoginInput` exige `username` (`1..80`, no en blanco) y `password` (`1..128`, no en blanco); un JSON válido con campos inválidos responde `422 VALIDATION_ERROR` con `fields` ordenados; un JSON ilegible responde `400 BAD_REQUEST`.
- [x] Un login válido responde `200 OK` con `accessToken`, `tokenType: "Bearer"`, `expiresIn`, `userId` y `username`, y cabecera `Cache-Control: no-store`.
- [x] El JWT se firma con HS256 y contiene `sub` (`userId`), `username`, `iss` (`kipegg-api`), `iat` y `exp`; `expiresIn` coincide con la configuración efectiva.
- [x] Las contraseñas se almacenan como hash BCrypt y se comparan con `BCryptPasswordEncoder`; nunca se devuelven ni se registran en claro.
- [x] Usuario inexistente y contraseña incorrecta producen el mismo `401 UNAUTHENTICATED` con mensaje genérico; el tiempo de verificación usa un hash ficticio cuando el usuario no existe. Una contraseña de más de 72 bytes se trata como credencial inválida (`401`).
- [x] Los roles válidos son `OPERATOR`, `ADMIN` y `OWNER`; el token no incluye el rol porque la autorización se resuelve por granja contra `farm_user`.
- [x] Una petición a ruta protegida sin `Authorization`, con Bearer malformado, firma incorrecta o token expirado responde `401 UNAUTHENTICATED`; `GET /api/v1/health` y `POST /api/v1/auth/login` son públicos.
- [x] Cada operación protegida verifica membresía activa en `farm_user` para la granja de la ruta: si no existe o está inactiva responde `404 NOT_FOUND`; si existe con rol insuficiente responde `403 FORBIDDEN`.
- [x] Un `OPERATOR` no puede ejecutar acciones reservadas a `OWNER`/`ADMIN` (por ejemplo, dashboard o inventario); la administración de usuarios se restringe en US-02 con las mismas guardas y `setMember` solo para `OWNER`.
- [x] Todos los errores incluyen `code`, `message` y `traceId`, y propagan `X-Trace-Id`; el detalle interno nunca se expone.

## Flujo principal

1. El cliente envía `POST /api/v1/auth/login` con `username` y `password`.
2. `SessionController` valida el cuerpo, busca la cuenta en `app_user` y verifica la contraseña con `PasswordEncoder`. Si es inválida, lanza `401 UNAUTHENTICATED` genérico.
3. Si es válida, `JwtTokenService` emite el JWT HS256 con identidad y expiración, y se devuelve `Session` sin datos sensibles.
4. En una ruta protegida, `TraceIdFilter` asigna/hereda el `traceId`, `SecurityConfig` valida el Bearer JWT y `AuthenticatedUser` extrae `userId` y `username`.
5. El controlador consulta `FarmAccessService.requireRole(farmId, userId, roles...)`, que lee `farm_user` activo: devuelve `404` si no hay membresía activa y `403` si el rol no está permitido; luego ejecuta la operación.

## Casos alternos y errores

- **JSON malformado o tipo incorrecto:** `400 BAD_REQUEST` con `code`, `message`, `traceId`.
- **Campos faltantes, username/password vacíos o longitudes fuera de rango:** `422 VALIDATION_ERROR` con `fields`.
- **Credenciales inválidas (usuario inexistente o contraseña incorrecta):** `401 UNAUTHENTICATED` uniforme, sin indicar cuál falló ni exponer valores.
- **Contraseña > 72 bytes UTF-8:** `401 UNAUTHENTICATED` (límite de BCrypt).
- **Ruta protegida sin token, token malformado o expirado:** `401 UNAUTHENTICATED`.
- **Granja ajena o membresía inactiva:** `404 NOT_FOUND`.
- **Membresía activa con rol insuficiente (p. ej. `OPERATOR` en dashboard/inventario):** `403 FORBIDDEN`.
- **Error interno inesperado:** `500 INTERNAL_ERROR` sin stack trace ni SQL.

## Contrato técnico

### API, evento o pantalla

Definido en [docs/api/openapi.yaml](../api/openapi.yaml):
- `POST /api/v1/auth/login` (`login`)
- `GET /api/v1/farms` (`listFarms`, requiere Bearer)
- `GET /api/v1/health` (`getHealth`, público)

Cabeceras: `Authorization: Bearer <jwt>`, `X-Trace-Id` (respuesta y opcional en petición), `Cache-Control: no-store` en login.

### Request / estado de entrada

```json
{
  "username": "owner_a",
  "password": "KipEggDev123!"
}
```

### Response / estado de salida (200)

```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
  "tokenType": "Bearer",
  "expiresIn": 3600,
  "userId": "aaaa1111-1111-4111-8111-111111111111",
  "username": "owner_a"
}
```

### Error uniforme (ejemplo 401)

```json
{
  "code": "UNAUTHENTICATED",
  "message": "Credenciales inválidas, vencidas o ausentes.",
  "traceId": "4f8c2a1b9d7e4a2c8b1e3f5a6d7c8b9a"
}
```

## Datos y seguridad

- **Entidades o tablas involucradas:** lectura de `app_user` (`id`, `username`, `password_hash`) y `farm_user` (`farm_id`, `user_id`, `role`, `active`); sin migraciones nuevas (`V1` y `V2` ya contienen las columnas y restricciones).
- **Roles autorizados:** `OWNER`, `ADMIN`, `OPERATOR` según operación; `GET /auth/login` público y el resto bajo `/api/v1/**` autenticado.
- **Datos sensibles:** `password_hash`, contraseñas de entrada, `JWT_SECRET` y tokens. No se registran ni se incluyen en respuestas de error; el secreto se inyecta por variable de entorno.
- **Auditoría requerida:** el login no genera `audit_event` en US-01; las escrituras críticas se auditan en US-17. `traceId` queda disponible para correlación.

## Criterios de aceptación

- [x] Un usuario válido recibe un token con expiración.
- [x] Los roles soportados son `OPERATOR`, `ADMIN` y `OWNER`.
- [x] Una solicitud sin token recibe `401`.
- [x] Un usuario sin permiso recibe `403`.
- [x] Un operador no puede administrar usuarios ni eliminar datos críticos (rutas existentes reservadas a `OWNER`/`ADMIN` rechazan a `OPERATOR`; miembros en US-02).
- [x] No se almacenan contraseñas en texto plano.
- [x] Los login fallidos no exponen credenciales.
- [x] El contrato de `POST /api/v1/auth/login` coincide con `docs/api/openapi.yaml`.

## Pruebas y evidencia

- **Unitarias:** reglas de `LoginInput`, `JwtProperties` (vigencia y secreto), `AuthenticatedUser` y `FarmAccessService` (cubiertos por `ContractPrimitivesTest`, `GlobalExceptionHandlerTest` y `SecurityAndFarmAccessTest`).
- **WebMvc (`MockMvc`) e integración PostgreSQL:** [`AuthenticationIntegrationTest`](../../backend/src/test/java/com/kipegg/security/AuthenticationIntegrationTest.java) (5 pruebas) cubre:
  - Login exitoso con hash BCrypt y JWT decodificable (`sub`, `username`, `iss`, `iat`, `exp`), `expiresIn` configurado, `Cache-Control: no-store`, sin contraseña ni hash en la respuesta y acceso posterior a `GET /api/v1/farms`.
  - Login fallido (usuario inexistente, contraseña incorrecta, contraseña de más de 72 bytes) con `401 UNAUTHENTICATED` idéntico y sin fuga de usuario, contraseña ni hash.
  - Validación de entrada: `{}` y campos en blanco → `422 VALIDATION_ERROR` con `fields`; JSON malformado → `400 BAD_REQUEST`.
  - Token ausente, malformado, expirado o sin claim `username` → `401 UNAUTHENTICATED` con `traceId`.
  - Roles y aislamiento: `OWNER`, `ADMIN` y `OPERATOR` con membresía activa; `OPERATOR` en dashboard/inventario → `403 FORBIDDEN`; granja ajena y membresía inactiva → `404 NOT_FOUND`; selector de granjas solo muestra granjas activas con su rol.
- **Widget/UI:** no aplica en el backend; Flutter y React consumen el contrato y se validan en sus historias.
- **Comando ejecutado y resultado:** el 17 de diciembre de 2026, con Java 21.0.13.1, Maven 3.9.9 y PostgreSQL 16.16 temporal:
  - `mvn -B -ntp -f backend/pom.xml -Dtest=AuthenticationIntegrationTest test` → `Tests run: 5, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`).
  - `mvn -B -ntp -f backend/pom.xml verify` → `Tests run: 62, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`), incluidas migraciones `V1`→`V2`, `SecurityAndFarmAccessTest` y las pruebas de dashboard, inventario, población y jornadas.

## Decisiones y preguntas abiertas

- Los endpoints de administración de miembros (`GET/PUT /farms/{farmId}/members...`) se implementan en US-02, donde se verificará que siempre quede al menos un `OWNER` activo y que `OPERATOR` no administre usuarios.
- El JWT no lleva claim de rol porque un mismo usuario puede tener roles distintos por granja; la autorización se resuelve siempre contra `farm_user` en el servidor.
- No se agregan dependencias nuevas: se reutiliza `spring-boot-starter-oauth2-resource-server` (Nimbus HS256) y `BCryptPasswordEncoder` de Spring Security.
