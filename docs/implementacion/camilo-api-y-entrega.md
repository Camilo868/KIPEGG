# Camilo · API, datos y entrega

Tu primera entrega es el contrato que Flutter y React pueden usar con datos simulados. Luego habilitas PostgreSQL, la auditoría y la promoción desde staging hasta producción en AWS. [Guía del equipo](README.md)

## En qué orden trabajar

1. **[US-15 · API REST](https://github.com/Camilo868/KIPEGG/issues/17).** Parte del endpoint de salud actual. Usa [OpenAPI](../api/openapi.yaml) para los ejemplos de login, granja, lotes, jornadas y errores de validación. Los recursos operativos se identifican bajo `/api/v1/farms/{farmId}`.
2. **[US-16 · PostgreSQL y migraciones](https://github.com/Camilo868/KIPEGG/issues/18).** Verifica una base vacía y una actualización desde V1. Entrega datos de prueba para dos granjas con distintos roles. Antes de promover V2, aplica la revisión de históricos del [modelo de datos](../DATA_MODEL.md#datos-anteriores-a-v2).
3. **[US-18 · Calidad y Ward](https://github.com/Camilo868/KIPEGG/issues/20).** Prepara CI desde el arranque con Maven, Flutter, React y una base PostgreSQL de prueba. Comprueba que el perfil de Ward falla ante una prueba rota y que conserva evidencia al pasar. Usa [ward.toml](../../ward.toml) como punto de partida.
4. **[US-17 · Auditoría](https://github.com/Camilo868/KIPEGG/issues/19).** Entrega temprano el mecanismo común y un ejemplo de evento. Acuerda con cada responsable qué operación lo emite. Verifica que la consulta queda restringida al dueño de la granja y que los eventos se pueden correlacionar con `traceId`.
5. **[US-20 · Despliegue y observabilidad](https://github.com/Camilo868/KIPEGG/issues/22).** Prepara ECS/Fargate, RDS y CloudFront para staging, con roles y secretos propios. Habilita OIDC para CI, versiona la imagen en ECR y ejecuta Flyway en una tarea dedicada. Ensaya la recuperación y promueve los mismos artefactos a producción. En P2 acuerda con Stevens qué atributos de las trazas del asistente se pueden registrar. [Despliegue en AWS](despliegue-aws.md) · [Observabilidad](../OBSERVABILITY.md)

## Coordinación y entrega

- Al iniciar, comparte el contrato con **Stevens, Santiago y Andrea**. Avisa cuando cambien sus ejemplos o los códigos de error.
- Antes de integrar movimientos o ventas, revisa con **Danilo y Santiago** los límites de la transacción y dónde se escribe la auditoría.
- Tu entrega se verifica al levantar PostgreSQL desde cero, ejecutar las pruebas de backend y probar en staging un cambio válido, uno sin permiso y un fallo de migración o recuperación controlado. En el PR deja los comandos, el resultado de Ward/CI y el enlace a la evidencia del recorrido.
