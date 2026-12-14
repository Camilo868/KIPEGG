# Danilo · Aves, inventario, ventas y gastos

Tu trabajo conecta lo que sale del galpón con lo que se vende y lo que cuesta producirlo. Puedes empezar con los lotes y las jornadas de prueba del equipo. [Guía del equipo](README.md)

## En qué orden trabajar

1. **[US-04 · Movimientos de población](https://github.com/Camilo868/KIPEGG/issues/6).** Acuerda con Stevens el lote activo y con Santiago el punto donde se aplica la mortalidad. Registra movimiento y cambio de población en una sola transacción. Verifica altas, bajas, transferencias válidas y salidas que exceden las aves disponibles. La migración V1 admite mortalidad, ingresos por adición y salidas por traslado. Coordina con Camilo cómo incluir `TRANSFER_IN` antes de integrar la historia.
2. **[US-07 · Inventario](https://github.com/Camilo868/KIPEGG/issues/9).** Empieza con jornadas confirmadas de prueba. Expón el inventario por clasificación y los filtros acordados. Define con Santiago cuándo cuenta una jornada y con Camilo cómo se asigna una venta a lotes. Esa relación requiere un ajuste del esquema inicial.
3. **[US-08 · Ventas](https://github.com/Camilo868/KIPEGG/issues/10).** Conecta la venta al inventario. Aclara el precio unitario, la conversión de cartones a unidades y el comportamiento al corregir o anular una venta. Prueba dos ventas simultáneas que compiten por las mismas existencias y confirma que la operación aceptada y el descuento quedan juntos.
4. **[US-09 · Gastos y costos](https://github.com/Camilo868/KIPEGG/issues/11).** Avanza en paralelo después de acordar los identificadores de granja y lote. Implementa categorías, fecha, monto decimal y auditoría. La asociación opcional al lote y el tratamiento del monto cero requieren una decisión de contrato y esquema antes de integrar la historia.

## Coordinación y entrega

- **Santiago y Stevens** acuerdan contigo los movimientos permitidos y las reglas de cierre del lote. **Camilo** revisa transacciones, restricciones y cambios de Flyway.
- Entrega a **Andrea** datos que se puedan conciliar, con clasificación, período, unidades y montos comparables.
- Tu entrega se verifica con el caso compartido de 403 huevos buenos, venta de 30 y saldo de 373. Incluye una baja que se aplica una sola vez, una venta rechazada por stock y el gasto auditado. Adjunta en el PR los resultados de la API y los eventos redactados.
- En staging de AWS repite la conciliación y la prueba de ventas concurrentes sobre RDS. Coordina con **Camilo** los cambios de esquema que deben funcionar durante la transición de versión y las consultas que comprueban que la migración conservó los saldos. [Despliegue en AWS](despliegue-aws.md)
