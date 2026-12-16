# OUT-06 — Una sola jornada y una sola baja

El operador puede perder la respuesta al guardar la producción. Si repite el envío, debe recuperar la confirmación sin descontar aves dos veces ni alterar el inventario. [US-06](https://github.com/Camilo868/KIPEGG/issues/8) · [SPEC-06](../specs/SPEC-06-validar-produccion.md)

**Línea base.** En `600233a` existen las restricciones de V1 y V2 y el servicio de mortalidad de US-04. La API todavía no permite confirmar una jornada. No hay medición de incidentes de producción.

**Hipótesis.** Si móvil y panel usan la misma validación transaccional, los reintentos recuperarán la confirmación original y las jornadas inválidas no afectarán los saldos.

| Medida | Meta de aceptación | Fuente |
| --- | --- | --- |
| Registros tras enviar dos veces el caso de 500 aves | Un ID, una jornada, 403 huevos clasificados, una baja y 499 aves. | Respuestas HTTP y consultas a PostgreSQL. |
| Escrituras parciales al rechazar o interrumpir el registro | Cero jornadas, clasificaciones, bajas, auditorías o claves confirmadas por la operación fallida. | Pruebas de reversión y recuentos por lote. |
| Conflictos simultáneos | Dos claves para la misma fecha generan un 201 y un 409. La misma clave devuelve dos respuestas 201 idénticas. | Peticiones concurrentes con transacciones independientes. |

Estos indicadores comprueban integridad. El tiempo de captura de OUT-01 requiere medir a operadores cuando US-05 consuma la API. Una prueba local no permite estimar la frecuencia de fallos en campo.

## Resultado del 16 de diciembre de 2026

En PostgreSQL 16.16 las [pruebas de integración](../../backend/src/test/java/com/kipegg/production/DailyRecordIntegrationTest.java) verificaron los tres objetivos. El reintento devolvió el mismo ID con 403 huevos buenos y 499 aves. El fallo inducido al auditar revirtió todas las escrituras. Las dos peticiones concurrentes devolvieron 201 y 201 con la misma clave, y 201 y 409 con claves distintas. Ambos escenarios dejaron una sola jornada y una sola baja.
