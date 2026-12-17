# KipEgg · Procesos y casos de uso

La operación empieza con una granja y un lote. La jornada registra lo que pasó ese día. La venta usa los huevos disponibles y el gasto aporta los costos. El resumen reúne esas cifras para que el productor pueda decidir qué ajustar.

Este mapa describe el comportamiento acordado en el [MVP](PRODUCT.md). Para verificar qué entregas ya se integraron, consulta [GitHub Issues](https://github.com/Camilo868/KIPEGG/issues). [DOC-01](https://github.com/Camilo868/KIPEGG/issues/2)

## Mapa de procesos

| Proceso y propósito | Quién lo hace | Qué necesita | Qué obtiene y qué regla aplica |
| --- | --- | --- | --- |
| **Configurar granja y lote** para empezar a trabajar | Dueño y administrador, según la acción | Cuenta, granja, zona horaria, moneda, código del lote y aves iniciales | Granja y lote habilitados. El acceso se asigna por granja y el código del lote es único dentro de ella. [CU-01](#cu-01--preparar-la-granja-y-crear-un-lote) |
| **Mantener el saldo de aves** para conocer la población | Operador, administrador o dueño según el movimiento | Lote, fecha, cantidad y motivo | Saldo actualizado e historial. Una baja de jornada se registra desde la jornada. [CU-07](#cu-07--registrar-un-movimiento-de-aves) |
| **Registrar la jornada** para guardar lo que pasó en el galpón | Operador, administrador o dueño | Lote, fecha, alimento, huevos, rotos, clasificación y bajas | Jornada confirmada, producción incorporada y bajas aplicadas una vez. [CU-02](#cu-02--registrar-la-jornada) |
| **Consultar inventario** para decidir cuánto vender | Administrador o dueño | Granja, fecha de corte y lote opcional | Huevos disponibles por clasificación. El saldo acumula producción y ventas hasta la fecha de corte. [CU-08](#cu-08--consultar-huevos-disponibles) |
| **Registrar una venta** para dejar salida e ingreso | Administrador o dueño | Unidades, clasificación, precio, asignaciones por lote y datos del cliente según el contrato | Venta e inventario actualizados en una transacción. Si falta stock, la venta se rechaza. [CU-03](#cu-03--registrar-una-venta) |
| **Registrar gastos** para entender los costos | Administrador o dueño | Fecha, categoría, importe y lote cuando corresponda | Gasto registrado. Un gasto general se incluye en el total de la granja. [CU-04](#cu-04--registrar-un-gasto) |
| **Revisar rendimiento** para decidir dónde ajustar | Administrador o dueño | Granja, período y lote opcional | Resumen y comparación con filtros y advertencias. Un indicador sin datos suficientes aparece sin dato. [CU-05](#cu-05--consultar-el-resumen-y-comparar-períodos) |
| **Consultar al asistente** para entender el resultado | Administrador o dueño con apoyo del asistente, en P2 | Pregunta, granja autorizada y período cuando corresponda | Explicación de solo lectura con las métricas y los períodos usados. [CU-06](#cu-06--preguntar-al-asistente) |

## Recorrido de la granja

```mermaid
flowchart TD
    A["Dueño configura la granja"] --> B["Dueño o administrador crea el lote"]
    B --> C["Operador registra la jornada"]
    C --> D{"¿La jornada es válida?"}
    D -->|No| E["Corregir los campos y enviar de nuevo"]
    E --> C
    D -->|Sí| F["Guardar producción y aplicar las bajas"]
    F --> G["Consultar huevos disponibles"]
    G --> H{"¿Hay stock para la venta?"}
    H -->|Sí| I["Confirmar venta y descontar existencias"]
    H -->|No| J["Revisar cantidades o clasificación"]
    J --> G
    B --> K["Registrar un gasto"]
    F --> L["Revisar el resumen"]
    I --> L
    K --> L
    L --> M["Comparar períodos o lotes en P1"]
    M --> N["Consultar al asistente en P2"]
```

Una jornada también puede alimentar el resumen cuando ese día no hay ventas. El gasto puede registrarse en paralelo. Las cifras de cada pantalla deben coincidir con el alcance que aparece en sus filtros.

## Casos de uso

### CU-01 · Preparar la granja y crear un lote

- **Quién y cuándo.** Una cuenta autenticada crea la granja y queda como dueña. El dueño o administrador crea lotes en una granja donde tiene acceso activo.
- **Flujo.** La persona crea o selecciona la granja. Ingresa el código del lote, la fecha de ingreso y las aves iniciales. Revisa el lote activo en el listado.
- **Errores y permisos.** Si el código ya existe en esa granja o los datos son inválidos, corrige la entrada. El operador puede consultar lotes y la API restringe su creación.
- **Resultado.** El lote queda listo para registrar jornadas y movimientos. [US-02](https://github.com/Camilo868/KIPEGG/issues/4) · [US-03](https://github.com/Camilo868/KIPEGG/issues/5)

### CU-02 · Registrar la jornada

- **Quién y cuándo.** El operador, administrador o dueño selecciona un lote activo de su granja. La fecha corresponde a la zona horaria de esa granja.
- **Flujo.** Ingresa alimento, huevos totales, rotos, clasificación y bajas. La API valida el envío y confirma la jornada, la clasificación y la mortalidad en una transacción.
- **Errores y permisos.** La interfaz indica qué corregir si los rotos superan los huevos totales, las bajas superan las aves disponibles o la clasificación excede los huevos buenos. Si la red cae y se desconoce el resultado, reenvía el mismo contenido con la misma clave. Si ya existe una jornada para ese lote y fecha, revisa el registro existente.
- **Resultado.** Una sola jornada por lote y fecha. Los huevos buenos restantes quedan como «Sin clasificar» y las bajas afectan el saldo una vez. [US-05](https://github.com/Camilo868/KIPEGG/issues/7) · [Validación de la jornada](specs/SPEC-06-validar-produccion.md)

### CU-03 · Registrar una venta

- **Quién y cuándo.** El administrador o dueño tiene una sesión activa y consulta el stock por clasificación.
- **Flujo.** Registra las cantidades y el precio por huevo. Distribuye cada cantidad entre lotes de la granja. La API valida las asignaciones y confirma la venta junto con el descuento de existencias.
- **Errores y permisos.** Si falta stock o las asignaciones suman una cantidad distinta, revisa la línea antes de reenviar. Para corregir una venta confirmada, el dueño anula con motivo y registra una nueva. La anulación devuelve las existencias.
- **Resultado.** La venta aparece como ingreso y el saldo refleja la salida confirmada. [US-08](https://github.com/Camilo868/KIPEGG/issues/10)

### CU-04 · Registrar un gasto

- **Quién y cuándo.** El administrador o dueño conoce la fecha, categoría e importe del gasto.
- **Flujo.** Registra el gasto y, si corresponde, lo asocia a un lote de la misma granja. Revisa el importe en el período del resumen.
- **Errores y permisos.** Corrige un importe inválido o una asociación fuera de la granja. El administrador o dueño puede corregir un gasto activo. La anulación requiere al dueño y un motivo.
- **Resultado.** El gasto general aparece al consultar toda la granja. El gasto asociado se atribuye a su lote. [US-09](https://github.com/Camilo868/KIPEGG/issues/11)

### CU-05 · Consultar el resumen y comparar períodos

- **Quién y cuándo.** El administrador o dueño tiene acceso a la granja que quiere revisar.
- **Flujo.** Selecciona el período y, si lo necesita, el lote. Revisa postura, mortalidad, alimento, inventario, ingresos, gastos y margen. En Reportes puede elegir dos períodos o lotes y revisar los filtros y la fecha de generación.
- **Errores y permisos.** Corrige rangos inválidos. Si aparecen advertencias de cobertura o conciliación, revisa los registros de origen. Un lote ajeno queda fuera del alcance.
- **Resultado.** El productor entiende qué cifras puede comparar bajo los filtros elegidos. [US-10](https://github.com/Camilo868/KIPEGG/issues/12) · [US-11](https://github.com/Camilo868/KIPEGG/issues/13)

### CU-06 · Preguntar al asistente

- **Quién y cuándo.** En P2, el administrador o dueño tiene acceso a la granja y abre su propia conversación.
- **Flujo.** Hace una pregunta, por ejemplo «¿Cuántos huevos buenos produjo este lote la semana pasada?». El asistente consulta las métricas autorizadas y explica el resultado con su período, métrica y lote cuando aplica.
- **Errores y permisos.** Si falta información, el asistente lo indica. Los datos de otra granja y las conversaciones ajenas quedan fuera del alcance.
- **Resultado.** El productor recibe una explicación basada en datos de su granja. La consulta es de solo lectura. [US-12](https://github.com/Camilo868/KIPEGG/issues/14)

### CU-07 · Registrar un movimiento de aves

- **Quién y cuándo.** El operador, administrador o dueño registra una baja ocurrida fuera de la jornada. Las adiciones y los traslados corresponden al administrador o dueño.
- **Flujo.** Selecciona el lote e ingresa la fecha, cantidad y motivo. En un traslado indica el lote de destino de la misma granja. La API guarda el movimiento y actualiza los saldos.
- **Errores y permisos.** Revisa la cantidad si el origen queda con saldo negativo. Solo el dueño puede corregir un lote cerrado con un ajuste histórico hasta la fecha de cierre.
- **Resultado.** El historial permite rastrear cómo cambió la población. Un traslado actualiza origen y destino juntos. [US-04](https://github.com/Camilo868/KIPEGG/issues/6)

### CU-08 · Consultar huevos disponibles

- **Quién y cuándo.** El administrador o dueño necesita confirmar existencias a una fecha de corte.
- **Flujo.** Selecciona la granja y la fecha, y opcionalmente un lote. Consulta producción y ventas por clasificación y el saldo acumulado al corte.
- **Errores y permisos.** Si el saldo requiere conciliación, revisa jornadas y asignaciones antes de confirmar una venta. Un usuario sin acceso a la granja queda fuera del alcance.
- **Resultado.** La persona sabe cuántos huevos tiene disponibles por clasificación antes de vender. [US-07](https://github.com/Camilo868/KIPEGG/issues/9)

La [API](API.md) define los permisos, los errores y las reglas de reintento. El [modelo de datos](DATA_MODEL.md) muestra dónde se guardan los registros. La [prueba compartida del equipo](implementacion/README.md#una-prueba-compartida-para-todo-el-equipo) conecta estos casos de uso en una sola granja de ejemplo.
