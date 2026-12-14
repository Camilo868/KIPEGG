# KipEgg — observabilidad de agentes

La observabilidad del asistente virtual debe permitir responder cuatro preguntas:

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
    TRACE --> WARD[Ward: gobierno, datos y permisos]
    TRACE --> WEAVE[W&B Weave: trazas y evaluaciones]
    TRACE --> LOGS[Logs y métricas operativas]
```

- **OpenTelemetry:** contrato neutral para correlacionar `traceId`, latencia, errores y llamadas.
- **Ward:** candidato para gobierno de datos, identidad del agente y control de qué puede leer, calcular o escribir.
- **W&B Weave:** candidato para visualizar sesiones, turnos, llamadas de modelo, llamadas de herramientas y evaluaciones de calidad.

Ward y Weave se integrarán detrás de un puerto interno. La aplicación seguirá funcionando con `provider=none` durante desarrollo local y pruebas.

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
      provider: none # none | otel | ward | weave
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

