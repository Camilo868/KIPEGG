# Santiago · Flutter, jornada y sincronización

Tu recorrido empieza con una app que puede probarse con respuestas simuladas. Termina cuando el operador puede registrar una jornada, recuperar un borrador y sincronizarlo al volver la conexión. [Guía del equipo](README.md)

Consulta [OUT-01](../outcomes/OUT-01-jornada-movil.md) para medir el recorrido y [SPEC-13](../specs/SPEC-13-jornada-movil.md) para los ejemplos de las cuatro historias. Desde la raíz puedes repetir el análisis y los widgets con `ward check --gate mobile-analyze,mobile-tests` una vez [preparado el entorno](ward-ci.md).

## En qué orden trabajar

1. **[US-13 · Base Flutter](https://github.com/Camilo868/KIPEGG/issues/15).** Parte de la app existente en `apps/mobile`. Prepara navegación, cliente HTTP y estados de carga, error y conexión. Usa respuestas de prueba de Camilo y Stevens para probar el flujo antes de que estén listos todos los endpoints.
2. **[US-06 · Validaciones de producción](https://github.com/Camilo868/KIPEGG/issues/8).** Prepara ejemplos válidos e inválidos en paralelo con la pantalla. En el backend valida lote, zona horaria, cantidades, clasificación, población y una jornada por lote y día. Con Danilo define qué servicio aplica la baja y prueba que un envío repetido no altera el conteo por segunda vez.
3. **[US-05 · Registrar la jornada](https://github.com/Camilo868/KIPEGG/issues/7).** Puedes montar el formulario temprano con datos de prueba. Conecta el lote activo y la API real al completar las validaciones. Muestra el error en el campo correcto, conserva el borrador cuando falla la red y presenta la confirmación devuelta por el servidor.
4. **[US-19 · Sincronizar jornadas sin conexión](https://github.com/Camilo868/KIPEGG/issues/21).** En P2 guarda localmente la jornada pendiente y conserva la misma clave de idempotencia en cada reintento. Prueba pérdida de conexión, cierre y reapertura de la app, reintento con sesión renovada y conflicto con una jornada ya guardada.

## Coordinación y entrega

- **Camilo y Stevens** validan los lotes accesibles y una sesión vencida. Usa la respuesta `fields` para errores de formulario. Persiste `Idempotency-Key` y el contenido del borrador desde US-05. [Contrato de jornada y reintentos](../API.md#reintentos-permisos-y-correcciones)
- **Danilo** acuerda contigo la transacción que aplica la mortalidad y cuándo la producción alimenta el inventario. Comparte con **Andrea** los datos de prueba de la jornada.
- Para P0, ejecuta `flutter analyze`, `flutter test` y las pruebas del backend que cubren US-06. Demuestra la jornada válida y la duplicada. Registra el tiempo del recorrido para contrastarlo con la meta de dos minutos. Para P2, demuestra el ciclo en modo avión, reapertura y sincronización con la API.
- Con **Camilo**, configura la URL HTTPS de la API por ambiente y verifica el recorrido con la compilación de pruebas contra staging en AWS. Conserva compatibilidad con las versiones móviles ya distribuidas cuando se promueve un cambio de API. [Despliegue en AWS](despliegue-aws.md)
