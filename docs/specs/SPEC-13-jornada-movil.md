# SPEC-13 — Base Flutter y recorrido de la jornada

**Borrador de trabajo para [OUT-01](../outcomes/OUT-01-jornada-movil.md).** Como operador de una granja quiero registrar la producción junto al lote y conservarla si pierdo conexión. La meta en línea es confirmar el registro en menos de dos minutos.

## Primer incremento y dependencias

| Historia | Comportamiento que se debe probar | Evidencia prevista |
| --- | --- | --- |
| [US-13 · Flutter](https://github.com/Camilo868/KIPEGG/issues/15) | Desde Inicio se abre la jornada en pantallas móviles. Inicio, Jornada y Más permiten navegar. El cliente centraliza URL por ambiente, token, granja, tiempo de espera y errores. | Widgets en dos tamaños y pruebas del cliente con respuestas simuladas de carga, éxito, 401, 403, error y desconexión. Verificar Android e iOS antes de entregar. |
| [US-06 · Validaciones](https://github.com/Camilo868/KIPEGG/issues/8) | La API comprueba permisos, lote activo, fecha en zona de la granja, cantidades, clasificación y aves disponibles. Aplica las mismas reglas desde móvil y panel. | Pruebas unitarias de límites e integración con PostgreSQL de concurrencia, reversión e idempotencia. |
| [US-05 · Formulario](https://github.com/Camilo868/KIPEGG/issues/7) | Exige lote y fecha. Recibe alimento, huevos, rotos, bajas, clasificaciones y notas. Muestra errores por campo, impide el doble envío y confirma con el ID. Si falla la red, conserva el borrador, cuerpo y clave. | Widgets con 201, 422 y fallo de red. Probar un doble toque y medir el recorrido contra la API real. |
| [US-19 · Sin conexión, P2](https://github.com/Camilo868/KIPEGG/issues/21) | Guardar localmente como `DRAFT`, mostrar pendientes y estado, conservarlos al reiniciar y registrar cuándo y con qué resultado se sincronizaron. Un conflicto conserva el borrador, explica la diferencia y requiere decisión. | Modo avión, cierre, reapertura, renovación de sesión, reintento y conflictos 409. Comprobar los saldos después de reconectar. |

## Ejemplo compartido de aceptación

Usar el [ejemplo de createDailyRecord](../api/openapi.yaml) desde Flutter y Spring. Con un lote de 500 aves, enviar `POST /api/v1/farms/{farmId}/lots/{lotId}/daily-records` con JWT, un UUID en `Idempotency-Key` y este cuerpo.

```json
{
  "recordDate": "2026-12-14",
  "feedKg": "42.50",
  "eggsTotal": 410,
  "crackedEggs": 7,
  "mortality": 1,
  "grades": [
    {"grade": "A", "quantity": 120},
    {"grade": "AA", "quantity": 180},
    {"grade": "AAA", "quantity": 103}
  ]
}
```

- Para `OWNER`, `ADMIN` u `OPERATOR` autorizado, esperar 201 con `id` y `goodEggs = 403`. Quedan 499 aves y una sola baja. Si AAA baja a 100 en una jornada nueva, completar 3 como `UNCLASSIFIED`.
- Rechazar negativos, rotos mayores que el total, clasificación superior a los buenos o mortalidad superior a las aves. Para errores de campo devolver 422 con `VALIDATION_ERROR`, `message`, `traceId` y `fields`. El formulario muestra el error junto al campo y conserva la entrada.
- Repetir clave y cuerpo tras perder la respuesta devuelve el mismo 201 e ID, sin duplicar efectos. Cambiar el cuerpo con la misma clave da 409 `IDEMPOTENCY_KEY_REUSED`. Otra clave para la misma fecha y lote da 409 `DAILY_RECORD_EXISTS`.
- Verificar la membresía incluso en reintentos. Distinguir sesión caducada (401), rol insuficiente (403) y recurso de otra granja (404). No incluir tokens ni datos personales en la evidencia.

## Datos, riesgos y acuerdos pendientes

Usar `daily_record`, `egg_grade`, `population_event` y `api_idempotency` del [modelo](../DATA_MODEL.md). Guardar jornada, clasificación, baja y respuesta idempotente en una transacción. Si falla la baja, no debe quedar jornada parcial. Reutilizar `PopulationService.applyDailyRecordMortality` y comprobar con Danilo el caso de saldo insuficiente, donde el servicio actual usa 409 y la validación de campo de US-06 requiere 422. Acordar con Stevens las respuestas de sesión y lotes y definir la persistencia local segura antes de P2.

## Estado y evidencia

Las [tres pruebas de widgets](../../apps/mobile/test/widget_test.dart) pasaron localmente con Flutter 3.44.9. Comprueban el resumen y el recorrido desde Inicio al formulario y de regreso en 320 × 568 y 390 × 844. Quedan pendientes la navegación por pestañas, el cliente HTTP, el guardado real, la sincronización y la medición con operadores. Registrar en cada PR los [resultados de Ward](../implementacion/ward-ci.md) y la evidencia de la historia que se implemente.
