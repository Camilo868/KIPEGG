# Danilo · Aves, inventario, ventas y gastos

Tu trabajo conecta lo que sale del galpón con lo que se vende y lo que cuesta producirlo. Puedes empezar con los lotes y las jornadas de prueba del equipo. [Guía del equipo](README.md)

## En qué orden trabajar

1. **[US-04 · Movimientos de población](https://github.com/Camilo868/KIPEGG/issues/6).** Usa la relación única con la jornada para que cada baja se aplique una vez. Un traslado registra `TRANSFER_OUT` y `TRANSFER_IN` con el mismo identificador y la misma transacción.
2. **[US-07 · Inventario](https://github.com/Camilo868/KIPEGG/issues/9).** Emplea jornadas confirmadas y asignaciones de ventas por lote y clasificación. El saldo se calcula con fecha de corte `asOf`. Coordina la conciliación de ventas antiguas con Camilo.
3. **[US-08 · Ventas](https://github.com/Camilo868/KIPEGG/issues/10).** Aplica el precio por huevo, asigna todas las unidades a lotes y guarda la capacidad vigente de cartón. El dueño corrige mediante anulación auditada y nueva venta. Prueba dos ventas simultáneas que compitan por las mismas existencias.
4. **[US-09 · Gastos y costos](https://github.com/Camilo868/KIPEGG/issues/11).** Registra montos positivos como decimales y usa el lote opcional de la misma granja. Aplica el alcance de gastos generales al calcular costo y margen. [Modelo de datos](../DATA_MODEL.md) · [Contrato REST](../API.md)

## Coordinación y entrega

- **Santiago y Stevens** acuerdan contigo los movimientos permitidos y las reglas de cierre del lote. **Camilo** revisa transacciones, restricciones y cambios de Flyway.
- Entrega a **Andrea** datos que se puedan conciliar, con clasificación, período, unidades y montos comparables.
- Tu entrega se verifica con el caso compartido de 403 huevos buenos, venta de 30 y saldo de 373. Incluye una baja que se aplica una sola vez, una venta rechazada por stock y el gasto auditado. Adjunta en el PR los resultados de la API y los eventos redactados.
- En staging de AWS repite la conciliación y la prueba de ventas concurrentes sobre RDS. Coordina con **Camilo** los cambios de esquema que deben funcionar durante la transición de versión y las consultas que comprueban que la migración conservó los saldos. [Despliegue en AWS](despliegue-aws.md)
