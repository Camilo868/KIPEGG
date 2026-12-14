# ADR-001 — Separar Ward de la observabilidad runtime

## Estado

Aceptada

## Contexto

KipEgg se desarrollará con agentes de código y tendrá un asistente virtual en producción. Necesitamos controlar la calidad de los cambios generados por agentes y, por separado, observar las conversaciones y herramientas del asistente.

## Decisión

- Usar [Ward](https://github.com/RicardoRB/ward-ai) como quality gate del repositorio.
- Mantener sus reglas y comandos en `ward.toml`.
- Usar los perfiles `default`, `pre-commit`, `pre-push` y `ci` según el costo de cada validación.
- Usar OpenTelemetry como contrato neutral para la observabilidad runtime.
- Conectar después un proveedor de trazas/evaluación de agentes, sin convertirlo en una dependencia del dominio KipEgg.

## Consecuencias

- Ward validará backend, panel, móvil y consistencia del diff antes de integrar cambios.
- Ward no recibirá prompts ni será usado como almacenamiento de trazas del asistente.
- La observabilidad runtime podrá cambiar de proveedor sin modificar reglas de negocio.
- Los comandos definidos en Ward deben estar disponibles en la máquina o CI; Ward reporta herramientas faltantes, no las instala.

