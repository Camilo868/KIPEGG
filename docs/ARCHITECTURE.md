# KipEgg — arquitectura, datos y contratos

## Componentes

```mermaid
flowchart TB
    M[Flutter Android / iOS] --> API[Spring Boot REST API]
    A[Panel React] --> API
    API --> AUTH[JWT + RBAC]
    API --> DOMAIN[Servicios de dominio]
    DOMAIN --> DB[(PostgreSQL)]
    DOMAIN --> AUDIT[Auditoría]
    DOMAIN --> METRICS[Indicadores]
    METRICS --> ASSISTANT[Asistente virtual]
    ASSISTANT --> OBS[Observabilidad runtime]
    OBS --> OTEL[OpenTelemetry]
    OTEL --> EVAL[Proveedor de trazas/evaluación]
    QUALITY[Ward quality gates] -.-> M
    QUALITY -.-> A
    QUALITY -.-> API
```

## Fuentes de referencia

- [Modelo de datos PostgreSQL](DATA_MODEL.md) define entidades, claves y transacciones.
- [Contratos REST](API.md) explica permisos, errores, indicadores e idempotencia.
- [OpenAPI 3.1.1](api/openapi.yaml) define la interfaz que comparten Flutter, React y Spring Boot.
- [Flyway V1](../backend/src/main/resources/db/migration/V1__initial_schema.sql) y [V2](../backend/src/main/resources/db/migration/V2__operational_contract.sql) implementan el esquema. Las siguientes versiones se agregan como migraciones nuevas.
- [Observabilidad](OBSERVABILITY.md) y [despliegue en AWS](implementacion/despliegue-aws.md) documentan el funcionamiento por ambiente.

La API valida el rol de cada usuario para la granja solicitada. La jornada confirma población y producción en una transacción. El servicio de ventas atribuye las unidades a lotes concretos. El asistente de consulta reutiliza los mismos permisos e indicadores.
