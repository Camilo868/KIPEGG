# US-13 — Preparar la jornada en Flutter

[Historia #15](https://github.com/Camilo868/KIPEGG/issues/15) · [OUT-01](https://github.com/Camilo868/KIPEGG/blob/78a490813663af78f2012eb462005c47a6073e6b/docs/outcomes/OUT-01-jornada-movil.md) · [SPEC-13 del recorrido](https://github.com/Camilo868/KIPEGG/blob/78a490813663af78f2012eb462005c47a6073e6b/docs/specs/SPEC-13-jornada-movil.md)

## Resultado para el operador

Como operador quiero abrir la jornada de la granja correcta en el galpón y poder recuperarme si falla la consulta de lotes.

En `600233a` la pestaña Jornada no responde y el botón de Inicio abre una hoja con el lote en texto libre. No hay selección de granja ni tratamiento de fallos. Con sesión y granja activas, el operador debe llegar al formulario con un toque desde Inicio en 320 × 568 y 390 × 844, poder completar el último campo con teclado y volver sin perder lo escrito. Tras un corte, un toque en Reintentar debe recuperar los lotes si vuelve la red.

La meta de OUT-01 sigue siendo menos de 120 segundos hasta la confirmación del servidor. En US-05 se cronometrará el recorrido completo con operadores, anotando versión, dispositivo, conectividad, tiempo y fallos. Los toques y el tiempo de una prueba automática no miden esa duración.

## Comportamiento y contrato

1. Con API configurada, enviar usuario y contraseña a `POST /api/v1/auth/login` por HTTPS. Conservar el token Bearer en memoria. No incluir credenciales en registros ni en la configuración de compilación.
2. Consultar `GET /api/v1/farms` y elegir entre las granjas devueltas. Si solo hay una, abrirla directamente. En Más se puede cambiar de granja o cerrar sesión.
3. Consultar `GET /api/v1/farms/{farmId}/lots`. Respetar la paginación con cursor opaco y mostrar los lotes activos de esa granja. En el [ejemplo de OpenAPI](../api/openapi.yaml), Granja La Esperanza ofrece LOT-A1 con 500 aves.
4. Abrir Jornada desde Inicio o la barra inferior. Probar 410 huevos, 42.50 kg y una baja. Volver y reabrir el borrador en la misma sesión y granja. No mezclar entradas entre granjas. Al salir se descarta el estado de sesión.
5. La API decide permisos, cantidades, clasificación, mortalidad y duplicados. La escritura, el UUID de reintento y la confirmación corresponden a US-05, las validaciones a US-06 y la recuperación tras cerrar la app a US-19. Sin cambios de esquema.

## Casos de aceptación

| Situación | Evidencia esperada |
| --- | --- |
| Espera y respuesta 200 | Indicador de carga seguido del nombre de la granja y lotes disponibles. |
| Sin granjas o sin lotes activos | Explicar qué falta y permitir actualizar. |
| 401 | Pedir acceso de nuevo. Eliminar el token anterior y los datos de la sesión. |
| 403 o 404 | Distinguir acceso denegado de recurso no disponible y permitir regresar. |
| 422 | Conservar `code`, `message`, `traceId` y `fields` para el formulario. |
| Fallo de conexión, espera agotada o respuesta inválida | Mostrar un mensaje y permitir reintentar sin presentar un éxito ficticio. |
| Formulario estrecho | Desplazar el contenido y alcanzar Guardar borrador incluso con el teclado abierto. |

Validar con pruebas del cliente y widgets con respuestas simuladas. Antes de la entrega en dispositivos, repetir en Android e iOS contra el entorno de pruebas con las rutas de US-01 a US-03 disponibles.

## Evidencia del 16 de diciembre de 2026

Flutter 3.44.9 en Windows. Los datos y la red se simularon con los [ejemplos del contrato](../../apps/mobile/test/fixtures.dart).

| Medida | Antes | Con US-13 |
| --- | --- | --- |
| Abrir el formulario al tocar Jornada | 0 de 2 tamaños. Ambas pruebas fallaron al buscar Lote. | 2 de 2 tamaños con un toque. También se alcanzó Guardar borrador con un teclado simulado de 240 píxeles. |
| Recuperar los campos al regresar | La hoja anterior descartaba los valores. | 410, 42.50 y 1 se conservaron en ambos tamaños. Un cambio de granja no expuso las entradas del borrador anterior. |
| Recuperar lotes tras perder la red | No había consulta. | El primer intento falló y un toque en Reintentar recuperó LOT-A1 y sus 500 aves. |

- Desde `apps/mobile`, `flutter analyze --no-pub` terminó sin hallazgos y `flutter test --no-pub` pasó 16 pruebas. Véanse las pruebas de [navegación](../../apps/mobile/test/navigation_test.dart), [sesión](../../apps/mobile/test/session_test.dart) y [cliente](../../apps/mobile/test/api_test.dart).
- En una copia temporal con `462fc3c` y `78a4908` de la [PR #26](https://github.com/Camilo868/KIPEGG/pull/26), pasaron las 18 pruebas y los tres controles de `ward check --gate mobile-analyze,mobile-tests,diff`.
- Quedan pendientes Android e iOS físicos, la conexión a los servicios de sesión, granjas y lotes, y la medición de OUT-01 con operadores. La [guía móvil](../../apps/mobile/README.md) explica cómo reproducir la demo y configurar el ambiente.
