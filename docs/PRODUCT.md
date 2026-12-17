# KipEgg · Producto y MVP

KipEgg ayuda a pequeños avicultores a saber cuántas aves tienen, cuánto producen, qué pueden vender y cuánto les queda después de los gastos. El operador registra la jornada desde el celular. El dueño y el administrador revisan la operación desde el panel web.

## Qué entra en cada entrega

| Prioridad | Qué puede hacer el productor | Historias y validación |
| --- | --- | --- |
| **P0 · Operar la granja** | Configurar una granja y sus lotes, registrar aves, alimento, huevos y bajas, consultar inventario, registrar ventas y gastos y revisar el resumen. Las acciones críticas quedan en auditoría. | US-01 a US-10, US-13 a US-18 y US-20. El equipo prueba el recorrido completo con Flutter, la API y React en staging de AWS. |
| **P1 · Entender el rendimiento** | Comparar períodos y lotes, revisar costos por huevo y ampliar el análisis con exportación, alertas e inventario de insumos. | US-11 cubre comparación y diseño del contrato CSV. La descarga y las demás ampliaciones se trabajan en sus propias entregas. |
| **P2 · Consultar y operar sin conexión** | Preguntar al asistente por las cifras de la granja y guardar jornadas cuando se pierde la conexión. | US-12 cubre el asistente. US-19 cubre la sincronización. Las notificaciones y recomendaciones son extensiones de esta etapa. |

La prioridad indica el orden de validación del producto. Consulta el estado por historia y el recorrido que comparten los cinco frentes del equipo. [GitHub Issues](https://github.com/Camilo868/KIPEGG/issues) · [Guía de implementación](implementacion/README.md) · [EPIC-00](https://github.com/Camilo868/KIPEGG/issues/1)

## Quién hace qué en la granja

| Rol | Trabajo habitual |
| --- | --- |
| Operador (`OPERATOR`) | Consulta lotes y registra la jornada o una baja ocurrida fuera de la jornada. |
| Administrador (`ADMIN`) | Gestiona lotes, registra ventas y gastos, y consulta inventario, resumen y reportes. |
| Dueño (`OWNER`) | También administra la configuración y los usuarios, consulta auditoría y puede anular ventas y gastos. |
| Asistente virtual | En P2 explica cifras de la granja con el alcance autorizado de la persona que consulta. |

El rol se asigna por granja. Una misma persona puede tener permisos diferentes en dos granjas. El [contrato REST](API.md#lo-que-flutter-y-react-comparten) explica cómo se verifica el acceso en la API.

## Cómo saber si el MVP funciona

| Qué queremos comprobar | Cómo se mide |
| --- | --- |
| Registrar una jornada en menos de dos minutos | Medir desde que el operador abre el formulario para el lote hasta que recibe la confirmación. Comparar con el proceso actual cuando exista una medición de referencia. |
| Asociar el 100 % de las jornadas confirmadas a un lote | Revisar que cada jornada guardada tenga la granja, el lote y la fecha correctos. Repetir el envío y verificar que quede una sola jornada. |
| Conciliar producción, aves e inventario | Con 500 aves, registrar 410 huevos, 7 rotos y 1 baja. Deben quedar 499 aves y 403 huevos buenos. Después de vender 30 huevos, quedan 373 disponibles. |
| Entender costos y margen | Conciliar el panel con las ventas y gastos del período. Revisar el costo de alimento por huevo bueno y las advertencias cuando falten datos. |
| Reducir registros incompletos | Comparar la proporción de jornadas incompletas en el proceso previo con los errores detectados en el formulario y los registros confirmados en KipEgg. |

El ejemplo de 500 aves usa datos de prueba. Las metas se validan con el [recorrido del equipo](implementacion/README.md#una-prueba-compartida-para-todo-el-equipo) y las [fórmulas compartidas](API.md#indicadores-compartidos).

## Dónde encontrar las reglas

- [Flujos y casos de uso](WORKFLOWS.md) para entender qué hace cada persona y cómo se resuelven los errores.
- [Arquitectura](ARCHITECTURE.md), [modelo PostgreSQL](DATA_MODEL.md) y [OpenAPI](api/openapi.yaml) para saber cómo se conectan Flutter, React y Spring Boot.
- [SDD y ODD](SDD-ODD.md) para preparar una historia, probarla y dejar evidencia con Ward.
- [Despliegue en AWS](implementacion/despliegue-aws.md) para verificar el recorrido en staging y preparar la promoción.
