# SPEC-10 · Dashboard operativo

Un dueño o administrador puede revisar producción, parvada, existencias e ingresos para un rango de fechas y un lote opcional. El panel identifica el período, presenta unidades y muestra cuándo un valor requiere conciliación. [US-10](https://github.com/Camilo868/KIPEGG/issues/12) · [Contrato OpenAPI](../api/openapi.yaml)

## Alcance de la entrega

- El panel inicia sesión con el token Bearer de la API y muestra únicamente las granjas donde el usuario puede consultar el dashboard. Los selectores usan `GET /api/v1/farms` y `GET /api/v1/farms/{farmId}/lots` con paginación. La API valida el rol y la membresía en cada consulta.
- `GET /api/v1/farms/{farmId}/dashboard?from=YYYY-MM-DD&to=YYYY-MM-DD&lotId=UUID` entrega los indicadores calculados en el servidor. Los días son inclusivos, del calendario local de la granja, y el rango puede cubrir hasta 366 días. El filtro de lote es opcional.
- La consulta usa la misma lectura de inventario que US-07. El panel conserva los indicadores disponibles cuando existen ventas por conciliar. En ese caso el inventario queda sin dato y aparece un aviso.
- Los ingresos de la granja usan el total de ventas confirmadas, los ingresos por lote usan las unidades asignadas y los gastos generales se contabilizan en el alcance de granja. El servidor aplica las fórmulas versionadas de [API.md](../API.md#indicadores-compartidos).
- El rango inicial incluye los últimos siete días del calendario de la granja. El panel conserva navegación, filtros y estado de la API cuando el backend no responde. Al cambiar de granja se reinician el alcance y los resultados.

## Caso de aceptación

En un lote de 500 aves con una jornada de 410 huevos, 7 rotos, 42,50 kg de alimento y una baja, registra una venta de 30 huevos a 800 COP y un gasto de alimento de 20.000 COP asignado al lote. El dashboard de ese día muestra 410 huevos producidos, 82 % de postura, 499 aves vivas, 0,2 % de mortalidad, 373 huevos disponibles y 4.000 COP de margen. Una venta histórica sin asignaciones deja el inventario sin dato. Un lote externo recibe 404 y el rol OPERATOR recibe 403.

El caso de PostgreSQL queda en `DashboardIntegrationTest`. El panel usa el flujo de login y los selectores existentes en el contrato de la API. El alcance de escritura y administración completa de granjas y lotes permanece en sus historias.

La validación local pasó con 54 pruebas de Maven sobre PostgreSQL 16 y con `npm --prefix admin run build`. En el navegador se comprobó el inicio de sesión, el aviso por jornadas faltantes y el cambio de período y lote hasta mostrar 82 % de postura.
