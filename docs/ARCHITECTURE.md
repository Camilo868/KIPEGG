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

## Modelo de datos

```mermaid
erDiagram
    FARM ||--o{ FARM_USER : has
    FARM ||--o{ LOT : owns
    LOT ||--o{ POPULATION_EVENT : changes
    LOT ||--o{ DAILY_RECORD : receives
    DAILY_RECORD ||--o{ EGG_GRADE : classifies
    FARM ||--o{ SALE : records
    SALE ||--o{ SALE_ITEM : contains
    FARM ||--o{ EXPENSE : records
    FARM ||--o{ AUDIT_EVENT : tracks
    FARM ||--o{ ASSISTANT_THREAD : owns
    ASSISTANT_THREAD ||--o{ ASSISTANT_MESSAGE : contains

    FARM { uuid id PK string name string timezone }
    FARM_USER { uuid farm_id FK uuid user_id FK string role }
    LOT { uuid id PK uuid farm_id FK string code date entry_date int initial_birds int current_birds string status }
    POPULATION_EVENT { uuid id PK uuid lot_id FK date event_date string type int quantity string reason }
    DAILY_RECORD { uuid id PK uuid lot_id FK date record_date decimal feed_kg int eggs_total int cracked_eggs int mortality text notes }
    EGG_GRADE { uuid id PK uuid daily_record_id FK string grade int quantity }
    SALE { uuid id PK uuid farm_id FK date sale_date string customer_name decimal total_amount }
    SALE_ITEM { uuid id PK uuid sale_id FK string grade int cartons decimal unit_price }
    EXPENSE { uuid id PK uuid farm_id FK date expense_date string category decimal amount string description }
    AUDIT_EVENT { uuid id PK uuid farm_id FK string actor string action string entity_type uuid entity_id }
    ASSISTANT_THREAD { uuid id PK uuid farm_id FK string title }
    ASSISTANT_MESSAGE { uuid id PK uuid thread_id FK string role text content jsonb sources }
```

## Reglas de integridad

- Un lote solo puede tener un registro diario por fecha.
- La mortalidad no puede superar las aves vivas disponibles.
- La clasificación no puede superar los huevos buenos.
- Una venta no puede superar el inventario disponible.
- Los valores monetarios se almacenan como `numeric(14,2)`.
- Las fechas se interpretan en la zona horaria de la granja.
- El asistente debe indicar período, lote y métricas utilizadas.

## Contratos REST iniciales

Todas las rutas protegidas usan `Authorization: Bearer <jwt>`.

### Autenticación

```http
POST /api/v1/auth/login
Content-Type: application/json
```

```json
{"username":"owner","password":"********"}
```

```json
{"accessToken":"jwt","username":"owner","role":"OWNER"}
```

### Lotes

```http
POST /api/v1/lots
GET  /api/v1/lots
GET  /api/v1/lots/{lotId}
```

```json
{"code":"LOTE-2026-01","entryDate":"2026-12-14","initialBirds":500}
```

### Jornada diaria

```http
POST /api/v1/lots/{lotId}/daily-records
GET  /api/v1/lots/{lotId}/daily-records?from=2026-12-01&to=2026-12-14
```

```json
{
  "recordDate":"2026-12-14",
  "feedKg":42.50,
  "eggsTotal":410,
  "crackedEggs":7,
  "mortality":1,
  "grades":[{"grade":"A","quantity":120},{"grade":"AA","quantity":180},{"grade":"AAA","quantity":103}],
  "notes":"Jornada normal"
}
```

### Dashboard y asistente

```http
GET  /api/v1/dashboard?from=2026-12-01&to=2026-12-14&lotId={id}
POST /api/v1/assistant/threads/{threadId}/messages
```

El asistente será de consulta en el MVP: no crea ventas, modifica registros ni ejecuta acciones sin confirmación explícita.

La instrumentación del asistente es opcional y vendor-neutral. OpenTelemetry define la correlación runtime. Ward opera aparte como quality gate de los agentes de código y del CI; consulta [Observabilidad de agentes](OBSERVABILITY.md).

### Errores

```json
{"code":"VALIDATION_ERROR","message":"La clasificación supera los huevos buenos disponibles.","traceId":"01J..."}
```
