# KipEgg — calidad y observabilidad de agentes

KipEgg tiene dos necesidades diferentes:

1. **Calidad de agentes de código:** Ward verifica los cambios que los agentes hacen en el repositorio.
2. **Observabilidad runtime:** la aplicación registra las conversaciones, llamadas al modelo y herramientas del asistente virtual.

No se deben mezclar ambas responsabilidades. Ward es un quality gate de desarrollo y CI; no es el backend de trazas de producción.

La observabilidad runtime del asistente debe permitir responder cuatro preguntas:

1. ¿Qué solicitó el productor?
2. ¿Qué agente, modelo y herramientas participaron?
3. ¿Qué datos fueron consultados y qué acción se propuso?
4. ¿La respuesta fue útil, segura, rápida y costo-efectiva?

## Arquitectura propuesta

```mermaid
flowchart LR
    U[Usuario móvil o web] --> API[Spring Boot]
    API --> AG[Orquestador del asistente]
    AG --> TOOLS[Herramientas de KipEgg]
    AG --> TRACE[Eventos OpenTelemetry]
    CODE[Agente de código] --> WARD[Ward quality gates]
    WARD --> CI[Commit, push y CI]
    TRACE --> EVAL[Proveedor de trazas y evaluación]
    TRACE --> LOGS[Logs y métricas operativas]
```

- **Ward:** quality gate para los agentes de código. Sus reglas viven en `ward.toml` y ejecutan validaciones de edición, commit, push y CI.
- **OpenTelemetry:** contrato neutral para correlacionar `traceId`, latencia, errores y llamadas runtime.
- **Proveedor runtime:** opción futura para visualizar sesiones, turnos, llamadas de modelo, llamadas de herramientas y evaluaciones.

La aplicación seguirá funcionando con `provider=none` durante desarrollo local y pruebas.

## Ward en el ciclo SDD

La especificación SDD define el comportamiento esperado; Ward comprueba que la implementación conserve los gates técnicos:

```text
SDD / criterios de aceptación
        ↓
Agente modifica el repositorio
        ↓
ward check                  # feedback rápido
ward check --profile pre-push
ward check --profile ci     # gate de integración
```

La configuración está en [`ward.toml`](../ward.toml). Ward soporta los proyectos Java/Maven y JavaScript/TypeScript/npm de KipEgg; Flutter queda declarado como comando custom.

## Eventos mínimos

| Evento | Datos mínimos |
|---|---|
| `agent.run` | trace, sesión, agente, usuario, estado, duración |
| `llm.call` | modelo, proveedor, tokens, costo estimado, latencia |
| `tool.call` | herramienta, argumentos redactados, resultado resumido, error |
| `retrieval` | fuente, filtros, cantidad de resultados, latencia |
| `approval` | acción solicitada, rol, decisión, actor |
| `evaluation` | criterio, puntuación, evaluador, versión |

## Correlación

- Propagar `traceId` desde la petición HTTP hasta cada llamada del agente.
- Usar `sessionId` para agrupar la conversación del productor.
- Usar `agentVersion` y `promptVersion` para comparar cambios.
- Asociar toda acción de escritura con `audit_event` de KipEgg.

## Seguridad y privacidad

- No registrar contraseñas, tokens, instrucciones internas ni datos personales completos.
- Redactar argumentos y resultados antes de enviarlos a un proveedor externo.
- Mantener desactivada la captura de entradas y salidas completas por defecto.
- Separar datos de desarrollo, staging y producción.
- Las recomendaciones del asistente no modifican la granja sin confirmación explícita.

## Configuración inicial

```yaml
kipegg:
  observability:
    agent:
      enabled: false
      provider: none # none | otel | weave | otro
      endpoint: ""
      service-name: kipegg-agent
      capture-inputs: false
      capture-outputs: false
```

Para activar un proveedor se usarán variables de entorno y secretos del ambiente; nunca se guardarán API keys en el repositorio.

## Métricas de calidad

- Tasa de respuestas con datos suficientes.
- Tasa de errores de herramientas.
- Latencia p50/p95 por turno.
- Costo estimado por conversación.
- Tasa de recomendaciones aceptadas o corregidas.
- Evaluación de exactitud, trazabilidad y seguridad.

