# KipEgg — visión, procesos y MVP

## Problema y propuesta de valor

Los pequeños avicultores suelen operar con cuadernos y hojas de cálculo separadas. KipEgg permite registrar la jornada desde el celular y convertir esos datos en inventario, costos, ventas e indicadores accionables desde un solo lugar.

## Procesos de negocio

1. **Configuración:** registrar granja, usuarios, roles, lotes y aves iniciales.
2. **Operación diaria:** registrar alimento, producción, clasificación, mortalidad y observaciones.
3. **Inventario:** consolidar huevos disponibles por clasificación y descontar ventas.
4. **Comercialización:** registrar clientes, pedidos, cubetas, precios y pagos.
5. **Finanzas:** registrar compras, gastos y costos asociados a lotes.
6. **Análisis:** calcular postura, mortalidad, conversión de alimento, ingresos y margen.
7. **Asistencia:** responder preguntas y generar recomendaciones con base en datos de la granja.

## MVP

### P0 — operación mínima viable

- Autenticación y roles: operador, administrador y dueño.
- Configuración de granja y lotes.
- Aves iniciales, aves actuales y movimientos de población.
- Registro diario por lote: alimento, huevos, clasificación, mortalidad y notas.
- Inventario automático, ventas y gastos.
- Dashboard operativo y auditoría.

### P1 — control de gestión

- Costos por lote y costo por huevo.
- Reportes por rango de fechas.
- Alertas de mortalidad, producción e inventario.
- Exportación de reportes.
- Compras de alimento e inventario de insumos.

### P2 — inteligencia y movilidad avanzada

- Asistente virtual de consulta.
- PWA/offline para jornadas sin conectividad.
- Notificaciones y recomendaciones explicables.

## Roles

| Rol | Responsabilidad |
|---|---|
| Operador | Registrar la jornada diaria del lote asignado |
| Administrador | Consultar y corregir operación, ventas, gastos e indicadores |
| Dueño | Administrar usuarios, configuración, auditoría y eliminaciones |

## Métricas de éxito

- Una jornada registrada en menos de 2 minutos.
- 100% de registros diarios asociados a un lote.
- Inventario conciliable contra producción y ventas.
- Visibilidad de costo por huevo y margen por período.
- Reducción de registros incompletos mediante validaciones.
