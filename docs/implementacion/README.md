# Guía de implementación de KipEgg

El primer flujo que debe funcionar de punta a punta es el de una granja que registra su jornada desde Flutter, vende parte de los huevos y revisa en React cómo quedaron el inventario, los gastos y la producción. Los reportes históricos, el asistente de consulta y la sincronización sin conexión amplían ese recorrido.

## Quién lleva cada parte

| Responsable | Historias | Entrega principal |
| --- | --- | --- |
| [Camilo](camilo-api-y-entrega.md) | US-15, US-16, US-17, US-18, US-20 | API, base de datos, auditoría, CI y despliegue en AWS |
| [Stevens](stevens-acceso-granja-y-asistente.md) | US-01, US-02, US-03, US-12 | Acceso, granja, lotes y asistente de consulta |
| [Danilo](danilo-operacion-y-comercio.md) | US-04, US-07, US-08, US-09 | Población de aves, inventario, ventas y gastos |
| [Santiago](santiago-movil-y-jornada.md) | US-13, US-06, US-05, US-19 | Flutter, validaciones, jornada y trabajo sin conexión |
| [Andrea](andrea-panel-y-reportes.md) | US-14, US-10, US-11 | Producto, panel React, dashboard y reportes |

Andrea también lleva [EPIC-00](https://github.com/Camilo868/KIPEGG/issues/1) y [DOC-01](https://github.com/Camilo868/KIPEGG/issues/2). Las [historias en GitHub](https://github.com/Camilo868/KIPEGG/issues) se verifican contra el [modelo de datos](../DATA_MODEL.md) y los [contratos REST](../API.md).

## Orden de trabajo

```mermaid
flowchart TD
    A["Arranque en paralelo<br/>Contratos y datos de prueba · React y Flutter · Acceso y granja"]
    A --> B["Configurar granja y lote"]
    B --> C["Registrar y validar la jornada"]
    B --> D["Registrar gastos"]
    C --> E["Consultar existencias y registrar ventas"]
    D --> F["Revisar indicadores en el panel"]
    E --> F
    F --> G["Validar el MVP en staging de AWS"]
    G --> P["Promover a producción y comprobar salud"]
    P --> H["P1 · Reportes históricos"]
    H --> I["P2 · Asistente de consulta"]
    P --> J["P2 · Jornada sin conexión"]
```

1. **Arranquen en paralelo.** Camilo publica ejemplos de contrato y habilita la base local. Stevens prepara acceso y granja. Santiago y Andrea montan Flutter y React con respuestas simuladas. Danilo prepara datos de población, inventario y gastos para probar las reglas.
2. **Integren un flujo por vez.** Primero crean una granja y un lote. Después registran una jornada real desde Flutter y verifican la población y la producción en la base de datos. Con esa producción prueban la venta y, en paralelo, registran un gasto.
3. **Cierren P0 en staging de AWS.** Conecten CloudFront y el panel a la API en ECS y validen la operación sobre RDS. Comprueben que los números coinciden y recorran permisos, auditoría y recuperación de errores. Camilo prepara el entorno y CI desde el inicio. [Guía de despliegue en AWS](despliegue-aws.md)
4. **Amplíen el producto.** En P1 Andrea completa los reportes. En P2 Stevens reutiliza las métricas acordadas para el asistente, y Santiago integra la cola offline sobre la jornada en línea. Ambos frentes pueden avanzar en paralelo cuando sus contratos estén listos.

## Cómo llevar una US desde la issue hasta la entrega

1. **Definir el resultado.** Lee la US y acuerda qué mejora para el usuario. Usa como referencia ODD la meta del producto de registrar una jornada en menos de dos minutos. Registra la línea base y mide un mismo recorrido antes y después cuando haya datos disponibles. [MVP y métricas](../PRODUCT.md)
2. **Acordar el comportamiento.** Con SDD deja en la issue o especificación un ejemplo válido, los errores esperados, los roles y el contrato que usarán los otros frentes. Alinea el ejemplo antes de conectar sistemas. [Plantilla SDD](../specs/TEMPLATE.md)
3. **Implementar y probar.** Parte de `develop`. Usa datos de prueba para avanzar mientras otra parte se integra. Ejecuta las pruebas de tu capa y repite al menos el caso que consume la otra persona.
4. **Revisar e integrar.** Abre un PR hacia `develop` y enlaza la US. Deja comandos, resultados, cambios de contrato y evidencia del flujo. Solicita revisión a quien consume el cambio. Ejecuta el perfil de Ward que corresponda al ambiente y registra el resultado de CI. [Plantilla de PR](../../.github/PULL_REQUEST_TEMPLATE.md)
5. **Validar, desplegar y observar.** En staging de AWS ejecuta el recorrido de aceptación con datos de prueba. Antes de promover el candidato, revisa las migraciones, la salud de ECS y RDS, y la recuperación de la versión anterior. Promueve el mismo digest de ECR y la misma versión del panel que pasaron la validación. Después de desplegar, repite una prueba corta, revisa CloudWatch y deja la evidencia en el PR o la issue. [Promoción y recuperación en AWS](despliegue-aws.md#de-develop-a-producción)

## Una prueba compartida para todo el equipo

Usen una granja de prueba con un dueño, un operador y un lote de **500 aves**. Usen además una segunda granja para verificar permisos.

| Acción | Qué debe verse |
| --- | --- |
| El dueño entra y crea el lote. El operador registra una jornada con 410 huevos, 7 rotos y 1 baja. Clasifica 120 A, 180 AA y 103 AAA. | Quedan 499 aves vivas y 403 huevos buenos. La jornada tiene un único registro para el lote y la fecha. |
| El administrador vende 30 huevos A y registra un gasto de alimento. | Quedan 90 huevos A y 373 huevos buenos en total. La venta y el gasto aparecen una sola vez. |
| El dueño filtra el panel por granja, lote y período según el contrato de cada indicador. | Los valores coinciden con las jornadas, ventas y gastos. Las unidades, fechas y advertencias son claras. |
| Repiten el envío de la jornada, intentan vender más de lo disponible y consultan el registro desde la otra granja. | El reintento no duplica datos. La sobreventa se rechaza. La otra granja no puede acceder al registro. Los eventos auditables se pueden rastrear. |
| En P1 comparan períodos. En P2 preguntan al asistente por la producción y sincronizan una jornada nueva tras recuperar la conexión. | El reporte indica el período y los filtros. El asistente cita la granja autorizada, el período y la métrica. La cola offline conserva y sincroniza el registro una sola vez. |

## Cuándo hablar con los demás

| Momento | Personas | Decisión que debe quedar en la issue |
| --- | --- | --- |
| Antes de conectar las interfaces | Camilo, Stevens, Santiago y Andrea | Formato de solicitudes y respuestas, roles y códigos de error de US-15. |
| Antes de guardar una jornada | Stevens, Danilo, Santiago y Camilo | Identificación del lote, zona horaria, transacción y quién aplica la baja de aves. |
| Antes de confirmar la primera venta | Danilo, Santiago y Camilo | Clasificación, unidades por cartón, asignación de lotes, sobreventa, reversión y auditoría. |
| Antes de validar el dashboard y los reportes | Andrea, Danilo y Santiago | Fórmulas, unidades, corte de fechas y juego de datos que sirve para comprobarlas. |
| Antes de integrar las funciones P2 | Santiago, Stevens, Andrea y Camilo | Reintentos y conflictos offline en US-19. Permisos, fuentes y trazas en US-12. |
| Antes de promover en AWS | Camilo y los responsables de cada componente | Versión a promover, migraciones, recorrido aprobado en staging, compatibilidad de Flutter y recuperación de API, panel y base de datos. |

La prueba compartida es un ejemplo de aceptación. Los nombres de campos, permisos detallados y decisiones pendientes se confirman en la US correspondiente.
