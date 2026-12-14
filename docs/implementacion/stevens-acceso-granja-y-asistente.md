# Stevens · Acceso, granja, lotes y asistente

Tu flujo inicial deja al dueño con una granja, un lote activo y roles que Flutter y React pueden respetar. En P2 reutilizas ese control de acceso para el asistente. [Guía del equipo](README.md)

## En qué orden trabajar

1. **[US-01 · Autenticación y roles](https://github.com/Camilo868/KIPEGG/issues/3).** Acuerda con Camilo el formato del token, su vigencia y el contexto de granja. Publica ejemplos con éxito, `401` y `403` para Santiago y Andrea. Verifica los roles `OPERATOR`, `ADMIN` y `OWNER`, las credenciales inválidas y el acceso entre granjas.
2. **[US-02 · Configurar una granja](https://github.com/Camilo868/KIPEGG/issues/4).** Puedes empezar en paralelo con datos de prueba una vez acordada la creación del primer dueño. Entrega creación y edición de granja, zona horaria y auditoría. Prueba que siempre queda un dueño activo y que otro rol no puede cambiar la configuración.
3. **[US-03 · Crear y administrar lotes](https://github.com/Camilo868/KIPEGG/issues/5).** Entrega alta, consulta y cierre del lote. Comparte con Danilo y Santiago un lote activo y uno cerrado. Prueba un código repetido en una misma granja, el mismo código en otra granja y el rechazo de jornadas nuevas en lotes cerrados.
4. **[US-12 · Asistente virtual](https://github.com/Camilo868/KIPEGG/issues/14).** En P2 acuerda con Andrea el contrato de métricas de US-11. Empieza con preguntas de prueba sobre un lote y período. Conecta las fuentes, limita las consultas a la granja autorizada y mantén el asistente de solo lectura. Con Camilo verifica trazas con entradas y salidas sensibles excluidas de la captura.

## Coordinación y entrega

- **Camilo** verifica el aprovisionamiento de la primera cuenta y la creación de su granja y membresía en una sola transacción. Los hilos del asistente se limitan al usuario creador y su granja activa. [Contrato REST](../API.md) · [Modelo de datos](../DATA_MODEL.md)
- **Danilo y Santiago** necesitan los ID, estados y zona horaria del lote antes de integrar jornadas y movimientos. **Andrea** necesita los roles para las vistas del panel.
- Para P0, muestra el recorrido dueño → granja → lote → operador autorizado. Para P2, muestra una pregunta con resultados verificables, otra sin datos y un intento de leer otra granja. Deja en el PR los resultados y la traza redactada de la evaluación.
- En staging de AWS, confirma con **Camilo** el aislamiento por granja tanto desde Flutter como desde el panel por CloudFront. En P2 verifica que una petición del asistente se puede correlacionar con sus trazas sin capturar tokens ni información sensible. [Despliegue en AWS](despliegue-aws.md)
