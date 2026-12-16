# OUT-01 — Registrar la jornada en menos de dos minutos

El operador necesita capturar la producción en el galpón. Transcribir datos o repetir un envío después de un corte de red puede costarle tiempo y duplicar una baja.

**Hipótesis.** Si el operador puede elegir el lote, corregir los campos y recuperar un envío desde Flutter, podrá registrar la jornada en menos de dos minutos y conservar un único registro por lote y fecha.

| Medida | Línea base | Meta y evidencia |
| --- | --- | --- |
| Tiempo de registro en línea | Pendiente. La pantalla inicial solo abre un formulario parcial. | [Meta del producto](../PRODUCT.md) de menos de 120 s. Cronometrar desde Inicio con sesión y granja activas hasta ver el identificador confirmado. |
| Integridad tras un reintento | Pendiente de integración | Una jornada, 403 huevos buenos y 499 aves en el [caso compartido](../implementacion/README.md#una-prueba-compartida-para-todo-el-equipo). Contrastar la respuesta y los saldos en PostgreSQL. |
| Recuperación sin red en P2 | Pendiente de implementación | Tras cerrar y reabrir, recuperar el pendiente y sincronizarlo una sola vez. Registrar fecha y resultado de la sincronización. |

Repetir el mismo recorrido antes y después con datos de prueba. Registrar versión, dispositivo, conectividad, duración y errores en el PR. Anotar también los intentos que no llegan a confirmación. Separar el tiempo sin red de la medición en línea. Una prueba automática de widgets no mide el tiempo que necesita un operador.

La [especificación de jornada](../specs/SPEC-13-jornada-movil.md) vincula las cuatro historias a estas medidas.
