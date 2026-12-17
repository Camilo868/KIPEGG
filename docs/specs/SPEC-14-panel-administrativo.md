# SPEC-14 · Panel administrativo React

Dueños y administradores pueden navegar a Resumen, Lotes, Producción, Inventario, Ventas, Gastos y Usuarios desde la granja activa. El panel usa sesiones Bearer y peticiones relativas a `/api/v1`. [US-14](https://github.com/Camilo868/KIPEGG/issues/16) · [OpenAPI](../api/openapi.yaml)

La API de la versión base responde para Resumen, Lotes e Inventario. Los demás módulos consumen sus rutas de lectura de OpenAPI. Una ruta pendiente muestra el estado de disponibilidad y permite reintentar. Producción filtra por lote y fechas. Ventas y Gastos filtran por fechas. Inventario usa la fecha de corte.

Los roles OWNER y ADMIN pueden cerrar un lote activo con un motivo. Anular ventas o gastos y desactivar usuarios están reservados al OWNER. Cada acción abre un diálogo de confirmación. El panel espera la respuesta exitosa del servidor antes de actualizar la lista. Las anulaciones conservan su clave de idempotencia en un reintento desde el mismo diálogo. Los permisos y las escrituras definitivas pertenecen a la API de cada módulo.

El panel ofrece estados de carga, lista vacía, error con reintento y salud de la API. En pantallas estrechas, el menú y las tablas permiten desplazamiento dentro de su propia región. Las pruebas de contrato del cliente se ejecutan con `node --test admin/test/operations.test.js`.

La validación local pasó cuatro pruebas del cliente y la compilación de React. En el navegador, con Spring Boot y PostgreSQL 16, se comprobó el acceso a Lotes, la solicitud de un motivo antes del cierre, la cancelación, el inventario vacío y el aviso cuando Ventas carece de una API disponible.
