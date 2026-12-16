# SPEC-05 — Registrar la jornada desde Flutter

[US-05](https://github.com/Camilo868/KIPEGG/issues/7) · [OUT-01](https://github.com/Camilo868/KIPEGG/blob/78a4908/docs/outcomes/OUT-01-jornada-movil.md) · [OpenAPI](../api/openapi.yaml) · [US-06](https://github.com/Camilo868/KIPEGG/pull/27)

## Resultado y línea base

Como operador quiero enviar la producción del lote desde el galpón, corregir un campo y recuperar una confirmación si pierdo la red. En US-13 (`2257549`) puedo abrir el formulario con un toque. No puedo confirmar una jornada y el borrador se pierde al terminar la app.

La meta de OUT-01 es menos de 120 segundos desde Inicio, con sesión y granja activas, hasta ver el ID confirmado. Cronometrar el [caso compartido](../implementacion/README.md#una-prueba-compartida-para-todo-el-equipo) en un dispositivo con el operador y registrar errores, conectividad e intentos fallidos. Como condición de integridad, un doble toque debe producir una sola petición y un reintento debe conservar el lote, el contenido y el UUID. Las pruebas de widgets miden estas condiciones, no el tiempo humano.

## Recorrido y aceptación

1. Con sesión de operador, administrador o dueño, abrir Jornada. Seleccionar un lote activo de la granja y una fecha operativa explícita. Capturar 410 huevos, 7 rotos, 42,50 kg, una baja y cantidades A 120, AA 180 y AAA 103. Permitir notas opcionales y clasificaciones parciales.
2. Guardar un borrador incompleto o enviar. Antes del POST conservar localmente el contenido y un UUID. No enviar si la copia falla. Al enviar, bloquear otra pulsación y la edición hasta conocer el resultado.
3. Enviar Bearer e `Idempotency-Key` a `POST /api/v1/farms/{farmId}/lots/{lotId}/daily-records`. Usar fecha ISO, `feedKg` como texto con dos decimales y cantidades enteras. Omitir notas vacías. Las reglas de población y producción se aplican en la API.
4. Con 201 mostrar el ID y los 403 huevos buenos de la respuesta. Retirar el borrador confirmado. El modo de demostración no debe fingir una escritura real.
5. Con 422 mostrar `fields` junto a los controles, incluso si la API señala una posición de la lista de clasificaciones. Permitir corregir y volver a enviar. Un conflicto 409 debe explicar el motivo y conservar la entrada.
6. Si se pierde la respuesta, recuperar la copia local y reintentar manualmente con la misma clave y el mismo cuerpo. Ante 401 volver al acceso. No exponer borradores de otro usuario, ambiente o granja.

## Alcance y pruebas

Usar un borrador por usuario y granja en almacenamiento protegido de Android e iOS. No persistir credenciales. US-19 cubre la cola de múltiples jornadas, el arranque sin red y la sincronización. Esta historia requiere una sesión activa para recuperar datos al reabrir.

Probar el formulario pequeño con teclado, validación local, error 422, confirmación, doble toque, conflicto, fallo de almacenamiento y recuperación después de perder la red. Verificar el contrato con US-06 y ejecutar los controles de Ward.
