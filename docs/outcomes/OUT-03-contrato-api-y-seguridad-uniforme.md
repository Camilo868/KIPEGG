# OUT-03 — Contrato REST versionado, errores uniformes y seguridad multi-granja

## Resultado esperado

Como equipo de producto y desarrollo (Flutter, React y Spring Boot), queremos una base de API REST `/api/v1` con autenticación JWT, autorización por granja/rol, trazabilidad (`traceId`), formato uniforme de errores e idempotencia común, para implementar todas las historias operativas (`US-01` a `US-12`, `US-17`) sobre un mismo contrato verificable sin duplicar lógica de seguridad ni romper clientes.

## Problema

Aunque el contrato OpenAPI 3.1.1 ya está definido, el backend Spring Boot solo cuenta con `GET /api/v1/health`. Sin una capa transversal de errores (`code`, `message`, `traceId`, `fields`), seguridad stateless JWT, verificación de membresía en `/api/v1/farms/{farmId}`, paginación por cursor e idempotencia transaccional, cada desarrollador tendría que improvisar respuestas y controles de acceso distintos en sus historias.

## Hipótesis

Si implementamos en `US-15` la infraestructura común de la API `/api/v1` alineada con `openapi.yaml` y `docs/API.md` —y enriquecemos los ejemplos del contrato— entonces Stevens, Danilo, Santiago y Andrea podrán conectar `US-01`..`US-12` directamente con seguridad, aislamiento entre granjas, reintentos seguros y mensajes de validación consistentes en Flutter y React.

## Métrica

- **Línea base:** Solo existe `HealthController` sin Spring Security, sin filtro de `traceId`, sin `@RestControllerAdvice`, sin guard de membresía por granja, sin servicio de idempotencia ni pruebas WebMvc/seguridad.
- **Meta:**
  - 100 % de errores HTTP (`400`, `401`, `403`, `404`, `409`, `422`) devuelven la estructura `Error` (`code`, `message`, `traceId` y `fields` cuando aplica).
  - 100 % de endpoints protegidos bajo `/api/v1/**` rechazan peticiones sin Bearer JWT válido con `401 UNAUTHENTICATED`.
  - 100 % de accesos a granjas no autorizadas responden `404 NOT_FOUND` y roles insuficientes responden `403 FORBIDDEN`.
  - 100 % de operaciones idempotentes reutilizan `api_idempotency` en la misma transacción rechazando colisiones distintas con `409 IDEMPOTENCY_KEY_REUSED`.
- **Fuente de evidencia:** Pruebas unitarias, `@WebMvcTest` / `MockMvc` y pruebas de integración contra PostgreSQL 16 ejecutadas con `mvn -f backend/pom.xml test`.
- **Fecha de revisión:** Al cierre del PR de `US-15` hacia `develop` y durante la integración de `US-01`..`US-09`.

## Riesgos y supuestos

- **Desfase de contrato con clientes:** Si el formato de `Error` o claims JWT difiere de lo acordado, Flutter y React fallarán al parsear errores o tokens. Mitigación: validar estrictamente contra `docs/api/openapi.yaml` y publicar ejemplos concretos en OpenAPI.
- **Fuga de datos entre granjas:** Devolver `403` cuando un usuario no pertenece a una granja revelaría la existencia del UUID de esa granja. Mitigación: el guard de membresía devuelve `404 NOT_FOUND` si no hay membresía activa en `farm_user`, y `403 FORBIDDEN` solo cuando la membresía existe pero el rol no alcanza.

## Issues o especificaciones relacionadas

- Issue: `#17` (`US-15 — Implementar API REST Spring Boot`)
- Especificación: [SPEC-15](../specs/SPEC-15-api-rest-spring-boot.md)
- Relacionado con: `#1` (`EPIC-00`), `#3` (`US-01`), `#18` (`US-16`), `#19` (`US-17`), `#20` (`US-18`), `OUT-02`
