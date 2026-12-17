# OUT-08 — Acceso seguro y autorización por rol por granja

## Resultado esperado

Como operador, administrador o dueño de una granja, queremos iniciar sesión y operar según nuestro rol en cada granja, para proteger los datos de la operación, evitar accesos entre granjas y mostrar únicamente las acciones autorizadas.

## Problema

La base transversal de US-15 dejó JWT, `FarmAccessService` y el login inicial, pero no existía una especificación ni una batería de pruebas propias de US-01 que demostrara el ciclo completo de autenticación. Sin esa verificación, un fallo en la expiración del token, en la comparación de contraseñas o en la autorización por rol podría exponer datos de otra granja o permitir acciones administrativas a un operador.

## Hipótesis

Si verificamos con pruebas automatizadas el login con BCrypt y JWT HS256 con expiración, el rechazo uniforme de credenciales inválidas y la autorización por membresía activa y rol en cada granja, entonces el acceso a KipEgg será seguro y trazable para Flutter, React y la API, sin contraseñas en texto plano ni filtración de credenciales.

## Métrica

- **Línea base:** `develop` cuenta con `SessionController`, `JwtTokenService`, `SecurityConfig` y `FarmAccessService` implementados como base de US-15, pero sin pruebas dedicadas del endpoint de login, de la expiración del token ni del flujo completo de autorización de US-01.
- **Meta:**
  - `100 %` de logins válidos devuelven un JWT con identidad, emisor, expiración y `Cache-Control: no-store`.
  - `100 %` de credenciales inválidas, tokens expirados o tokens alterados responden `401 UNAUTHENTICATED` sin exponer contraseñas, hashes ni si el usuario existe.
  - `0` contraseñas almacenadas o devueltas en texto plano.
  - `100 %` de accesos a granjas ajenas o con membresía inactiva responden `404 NOT_FOUND`; los roles insuficientes responden `403 FORBIDDEN`.
  - `0` acciones reservadas a `OWNER`/`ADMIN` permitidas a un `OPERATOR`.
  - Cobertura completa en `mvn -B -ntp -f backend/pom.xml test`.
- **Fuente de evidencia:** pruebas de integración en `backend/src/test/java/com/kipegg/security/` y resultados de Maven/Ward CI.
- **Fecha de revisión:** Al cierre del PR de `US-01` hacia `develop` y durante la integración de `US-02` (miembros) y `US-03` (lotes).

## Riesgos y supuestos

- **Alcance de administración de usuarios:** los endpoints `/farms/{farmId}/members` se implementan en US-02; en US-01 se verifica que las rutas existentes reservadas a `OWNER`/`ADMIN` rechacen a `OPERATOR` y se deja la restricción de miembros pactada para US-02.
- **Contraseñas y JWT:** las contraseñas semilla y de prueba usan BCrypt compatible con `pgcrypto`; el secreto JWT se inyecta por variable de entorno y nunca se versiona.
- **Aislamiento entre granjas:** una membresía inexistente o inactiva responde `404` para no revelar la existencia de la granja; solo una membresía activa con rol insuficiente responde `403`.
- **Recuperación de contraseña y federación:** fuera de alcance de US-01.

## Issues o especificaciones relacionadas

- Issue: `#3` (`US-01 — Autenticación y roles de usuario`)
- Especificación: [SPEC-01](../specs/SPEC-01-autenticacion-y-roles.md)
- Relacionado con: `#1` (`EPIC-00`), `#4` (`US-02`), `#17` (`US-15`), `OUT-03`, `SPEC-15`
