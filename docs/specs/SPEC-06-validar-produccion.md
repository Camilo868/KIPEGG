# SPEC-06 — Validar y registrar la producción diaria

[OUT-06](../outcomes/OUT-06-integridad-de-jornada.md) · [US-06](https://github.com/Camilo868/KIPEGG/issues/8) · [OpenAPI](../api/openapi.yaml) · [Modelo de datos](../DATA_MODEL.md)

Como operador quiero corregir una jornada inválida y recuperar la misma confirmación si la envío de nuevo. La API valida para Flutter y el panel. Esta historia cubre la escritura de jornadas. La consulta histórica, la captura móvil y la cola sin conexión tienen alcance separado.

## Contrato y ejemplo

Enviar `POST /api/v1/farms/{farmId}/lots/{lotId}/daily-records` con sesión Bearer, `Idempotency-Key` UUID y una membresía activa OWNER, ADMIN u OPERATOR. Usar el ejemplo de `createDailyRecord` en un lote activo de 500 aves ingresado antes del 14 de diciembre de 2026.

```json
{"recordDate":"2026-12-14","feedKg":"42.50","eggsTotal":410,"crackedEggs":7,"mortality":1,
 "grades":[{"grade":"A","quantity":120},{"grade":"AA","quantity":180},{"grade":"AAA","quantity":103}]}
```

Esperar 201 con el `DailyRecord` completo, ID, autor, instante, notas nulas y 403 huevos buenos. Quedan 499 aves. Si AAA baja a 100, completar 3 como UNCLASSIFIED. En pruebas usar una fecha relativa al día local para que el ejemplo sea reproducible.

## Criterios verificables

- Exigir cantidades enteras de 0 a 2147483647, alimento como cadena decimal con hasta ocho enteros y dos decimales, y notas opcionales de 1 a 4000 caracteres. Los rotos no pueden exceder el total.
- Aceptar de cero a siete líneas positivas con los grados de OpenAPI. Sumar sin desbordar y rechazar si superan los huevos buenos. Consolidar líneas del mismo grado en una fila, incluido el remanente de UNCLASSIFIED. No insertar filas de cantidad cero.
- Aceptar desde el ingreso del lote hasta hoy inclusive según la zona de la granja. Bloquear el lote antes de comprobar sus aves disponibles. Con mortalidad cero no debe existir evento.
- Devolver 422 con `VALIDATION_ERROR`, `message`, `traceId` y `fields` para datos de campo inválidos. Un JSON ilegible o una clave ausente o inválida da 400. Sin sesión se obtiene 401. Sin membresía activa o con un lote ajeno se obtiene 404.
- Un lote cerrado da 409 `LOT_CLOSED`. Otra clave para la misma jornada da 409 `DAILY_RECORD_EXISTS`. Repetir la clave cambiando el lote o cuerpo da 409 `IDEMPOTENCY_KEY_REUSED`. Con el mismo envío devolver el 201 inicial sin repetir la baja. Verificar acceso antes de recuperar la respuesta.
- Guardar jornada, clasificación, movimiento de US-04, auditoría y respuesta idempotente en la misma transacción. Reutilizar V1 y V2. No guardar tokens ni notas en la auditoría.

## Pruebas previstas

Probar límites, fechas y totales como reglas aisladas. Probar el contrato con JWT y MockMvc contra PostgreSQL 16, incluida la revocación de acceso, la concurrencia y un fallo inducido tras aplicar la baja. Comprobar las filas y los saldos, además de la respuesta. El principal riesgo es descontar mortalidad dos veces si el cliente renueva la clave al reintentar. La restricción única por lote y fecha protege ese caso.

## Ejecución del 16 de diciembre de 2026

Se usaron Java 21, Maven 3.9.16, PostgreSQL 16.16 temporal y Ward 0.13.0. El primer intento del caso válido sobre el código de `develop` devolvió 404. Tras implementar el controlador, el mismo caso devolvió 201 y la respuesta se recuperó tras reordenar las propiedades JSON.

| Comprobación | Resultado |
| --- | --- |
| `ward check --gate backend-tests,diff` en la rama de US-06 | Ambos controles aprobados. Maven ejecutó 45 pruebas, sin fallos ni omisiones. |
| [DailyRecordInputTest](../../backend/src/test/java/com/kipegg/production/DailyRecordInputTest.java) | 11 pruebas de campos, límites de enteros, clasificación y fecha local. |
| [DailyRecordIntegrationTest](../../backend/src/test/java/com/kipegg/production/DailyRecordIntegrationTest.java) | 10 pruebas con Spring, JWT, MockMvc y PostgreSQL. Incluyen el último saldo de aves, acceso revocado, claves concurrentes y reversión. |
| `ward check --profile ci` en una copia temporal de integración | Seis controles aprobados con US-06 en `71587de`, la PR #26 en `78a4908` y US-13 en `2257549`. Maven empaquetó la API. También pasaron OpenAPI, el build del panel, el análisis y las pruebas de Flutter y el diff. |

Se reutilizaron el bloqueo de lotes, el registro de mortalidad y la auditoría de US-04. El cliente debe conservar su clave de envío ante fallos de red. La comprobación con la pantalla de captura y la medición con operadores quedan para US-05.
