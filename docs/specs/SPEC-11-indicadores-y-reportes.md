# SPEC-11 · Indicadores y reportes históricos

El dueño o administrador compara dos períodos o dos lotes para revisar la postura, la mortalidad, el consumo y el resultado económico de una granja. [US-11](https://github.com/Camilo868/KIPEGG/issues/13)

## Comparación

- El panel abre **Reportes** con los últimos siete días y los siete días anteriores según la zona horaria de la granja. Cada período admite un rango y un lote. Si el lote comparado se deja en «Mismo lote del período base», se usa el primer alcance.
- `GET /api/v1/farms/{farmId}/reports/comparison` responde con `generatedAt` en UTC y las filas `baseline` y `comparison`, que identifican sus fechas, lote, valores y advertencias. El panel muestra la fecha de generación en la zona de la granja.
- Las dos lecturas se hacen en una misma instantánea de PostgreSQL. Cada una aplica el cálculo de US-10 y la autorización de la granja. Se conservan los importes decimales y los valores sin dato. Las diferencias entre períodos quedan visibles sin estimar cifras faltantes.
- Los ingresos y gastos siguen el alcance de cada columna. Si se elige un lote, los importes provienen de ventas y gastos atribuidos a ese lote. Los gastos generales se advierten en el alcance filtrado.

## Criterios de prueba

El caso de integración compara dos jornadas del mismo lote. La primera tiene 410 huevos, 82 % de postura y 4.000 COP de margen. La segunda tiene 50 huevos y 10,0200 % de postura, calculada sobre las 499 aves que quedaron vivas el día anterior. También se comprueba el filtro entre dos lotes de la granja, los avisos por falta de cobertura, el rechazo de un lote ajeno y el acceso según el rol. [Fórmulas compartidas](../API.md#indicadores-compartidos)

La suite local pasó 57 pruebas con PostgreSQL 16. React compiló y el flujo en navegador mostró 410 y 450 huevos, con 82 % y 90 % de postura, al comparar dos días del mismo lote con datos de prueba.

## Exportación

La forma de descarga queda definida en un OpenAPI separado y versionado como `1.0.0-draft.1`. Es un CSV con dos filas, versión de formato, fecha de generación, filtros, indicadores y advertencias. La descarga se implementará y revisará en su propia entrega. [Contrato de exportación v1](../api/report-comparison-export-v1.yaml)
