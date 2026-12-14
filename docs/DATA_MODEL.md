# KipEgg · Modelo de datos

PostgreSQL 16 conserva la operación de cada granja. Flyway aplica [V1](../backend/src/main/resources/db/migration/V1__initial_schema.sql) y [V2](../backend/src/main/resources/db/migration/V2__operational_contract.sql) en ese orden. [Contrato REST](API.md)

```mermaid
erDiagram
    FARM ||--o{ FARM_USER : autoriza
    APP_USER ||--o{ FARM_USER : pertenece
    FARM ||--o{ LOT : contiene
    LOT ||--o{ DAILY_RECORD : recibe
    DAILY_RECORD ||--o{ EGG_GRADE : clasifica
    LOT ||--o{ POPULATION_EVENT : cambia
    DAILY_RECORD o|--o| POPULATION_EVENT : origina
    FARM ||--o{ SALE : registra
    SALE ||--|{ SALE_ITEM : contiene
    SALE_ITEM ||--|{ SALE_ALLOCATION : distribuye
    LOT ||--o{ SALE_ALLOCATION : aporta
    FARM ||--o{ EXPENSE : registra
    LOT o|--o{ EXPENSE : atribuye
    FARM ||--o{ AUDIT_EVENT : audita
    FARM_USER ||--o{ API_IDEMPOTENCY : reintenta
    FARM_USER ||--o{ ASSISTANT_THREAD : abre
    ASSISTANT_THREAD ||--o{ ASSISTANT_MESSAGE : contiene
```

| Entidad | Campos y relación clave |
| --- | --- |
| Granja y acceso | `farm` contiene zona horaria IANA, moneda y unidades por cartón. `app_user` almacena el hash de contraseña. `farm_user` vincula una cuenta con un rol y un estado activo por granja. |
| Lote y aves | `lot` identifica un grupo por `(farm_id, code)` y conserva aves iniciales, actuales y metadatos de cierre. `population_event` guarda el movimiento, su actor y su jornada o traslado cuando aplica. |
| Jornada y clasificación | `daily_record` es único por lote y fecha. `egg_grade` guarda una cantidad por clasificación dentro de esa jornada. |
| Venta y salida | `sale` guarda el cliente como dato de la operación, el total y su estado. `sale_item` guarda clasificación, unidades, cartones y precio por huevo. `sale_allocation` asigna cada renglón a uno o más lotes de esa granja. |
| Gastos | `expense` guarda categoría, importe, fecha y descripción. Puede referenciar un lote de la misma granja. |
| Evidencia y reintentos | `audit_event` identifica actor, acción y entidad, con `trace_id` cuando aplica. `api_idempotency` conserva el hash de la solicitud y su respuesta exitosa para la misma operación, usuario y granja. |
| Asistente P2 | `assistant_thread` pertenece a una cuenta de la granja. `assistant_message` guarda pregunta o respuesta y sus referencias estructuradas. La consulta de métricas usa las mismas reglas de autorización y cálculo que el panel. |

## Reglas que comparten base de datos y servicios

- **Aislamiento.** El servicio resuelve la membresía activa para la granja de la ruta. Las claves foráneas compuestas impiden asociar gastos o asignaciones de venta a lotes de otra granja. Crear la granja y su dueño es una transacción. Los cambios de membresía se serializan por granja para conservar al menos un dueño activo.
- **Fechas y población.** Cada fecha operativa pertenece a la zona horaria de la granja. Las marcas de auditoría y creación se guardan como instantes UTC. Los lotes arrancan con `current_birds = initial_birds`. La jornada aplica la mortalidad en el mismo commit que registra la producción. Si hay baja, crea un único `population_event` vinculado a esa jornada. La mortalidad registrada de forma independiente es para eventos fuera de la jornada. Un traslado crea las dos filas correlacionadas con el mismo `transfer_id` dentro de la misma granja y transacción.
- **Producción.** Huevos buenos = huevos totales menos rotos. La clasificación enviada nunca supera los huevos buenos. El saldo sin clasificar se guarda como `UNCLASSIFIED` y la respuesta devuelve la clasificación completa. El cliente puede enviar explícitamente esa clasificación y el servidor agrega cualquier remanente al mismo registro.
- **Inventario.** El saldo a una fecha se calcula por lote y clasificación con la producción confirmada menos las unidades de ventas vigentes. Los lotes cerrados pueden conservar existencias para venta. No hay stock editable aparte. Para evitar sobreventa, el servicio bloquea las filas de los lotes afectados en orden de UUID antes de calcular y escribir. Toda modificación que cambie el stock usa el mismo orden. Si se permite una fecha anterior, se valida que el saldo de cada fecha posterior afectada también siga siendo no negativo. Una anulación deja los registros para auditoría y excluye sus unidades del saldo recalculado.
- **Ventas y gastos.** El precio de venta se expresa por huevo. Las asignaciones suman las unidades de la línea. El número de cartones es informativo y `cartones × unidades por cartón ≤ unidades`. Se guarda la capacidad de cartón vigente en el renglón. El total es la suma de `unidades × precio` calculada en el servidor. Gastos y precios deben ser mayores que cero. La moneda de una granja se fija al crearla. Los gastos anulados y las ventas anuladas quedan fuera de los indicadores.
- **Auditabilidad.** Los eventos de auditoría de escrituras se confirman con la operación que describen. El detalle es una lista de campos permitidos. Los metadatos técnicos de telemetría excluyen contraseñas, tokens, contactos y contenido de conversaciones. [Observabilidad](OBSERVABILITY.md)

## Datos anteriores a V2

V2 conserva las jornadas, ventas y gastos existentes. Las restricciones nuevas marcadas `NOT VALID` protegen las escrituras nuevas y dejan los registros antiguos disponibles para revisión. Antes de promover una base con datos reales, revisa jornadas con más huevos rotos que totales, tipos de clasificación y ventas sin asignación.

Un ítem histórico sin asignaciones completas se devuelve como `LEGACY_UNALLOCATED`. La API rechaza el cálculo de stock y las ventas nuevas de la clasificación afectada en esa granja con `INVENTORY_RECONCILIATION_REQUIRED` hasta que un responsable asigne las unidades con evidencia. Los agregados históricos por lote muestran una advertencia y excluyen los importes que todavía no se pueden atribuir. No se deducen lotes ni se reinterpreta el precio histórico. El equipo reconcilia los datos en staging antes de validar las restricciones pendientes o habilitar el flujo en producción.

Las sumas de clasificaciones y asignaciones, el saldo histórico, el dueño activo y el par de movimientos del traslado requieren validaciones del servicio en transacciones. Las restricciones SQL cubren la integridad que puede garantizarse fila a fila o mediante claves. [Restricciones de PostgreSQL 16](https://www.postgresql.org/docs/16/ddl-constraints.html) · [Migraciones versionadas de Flyway](https://documentation.red-gate.com/flyway/flyway-concepts/migrations/versioned-migrations)

Para comprobar V2 en una base de prueba migrada, ejecuta [operational_contract.sql](../backend/src/test/sql/operational_contract.sql) con `psql -v ON_ERROR_STOP=1`. El archivo se revierte al terminar y comprueba las restricciones de mortalidad, huevos rotos, gastos y asignaciones entre granjas. Las pruebas de servicio deberán comprobar la idempotencia y las ventas concurrentes cuando se implementen esas rutas.
