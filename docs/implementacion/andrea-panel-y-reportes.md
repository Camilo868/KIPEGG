# Andrea · Producto, panel y reportes

Tu recorrido va de la base de React al dashboard conectado y después a los reportes. También mantienes el mapa de trabajo en la épica y el documento de procesos. [Guía del equipo](README.md)

## En qué orden trabajar

1. **[EPIC-00](https://github.com/Camilo868/KIPEGG/issues/1) y [DOC-01](https://github.com/Camilo868/KIPEGG/issues/2).** Alinea con el equipo el recorrido de aceptación del MVP. Deja en la épica los acuerdos entre historias y vincula en cada US la regla o la especificación que necesita el equipo.
2. **[US-14 · Panel React](https://github.com/Camilo868/KIPEGG/issues/16).** Parte de la base en `admin`. Implementa navegación y estados con respuestas simuladas. Aclara con Stevens qué acciones puede ver cada rol y con Camilo cómo leer el estado de la API. Integra los módulos cuando tengan endpoints y prueba los permisos también con la API real.
3. **[US-10 · Dashboard](https://github.com/Camilo868/KIPEGG/issues/12).** Usa primero un conjunto de datos conocido. Acordar con Danilo y Santiago las fórmulas y unidades temprano te permite montar las vistas antes de recibir la API final. Conecta los filtros y verifica los casos con datos, sin datos y con error de conexión.
4. **[US-11 · Reportes históricos](https://github.com/Camilo868/KIPEGG/issues/13).** Completa en P1 la comparación por lote y período. Reutiliza las definiciones del dashboard y publica con Camilo el contrato de reportes y exportación. Entrega a Stevens ejemplos que el asistente pueda consultar y citar.

## Coordinación y entrega

- **Camilo y Stevens** acuerdan contigo roles, errores y permisos de navegación. Los ejemplos de respuesta permiten avanzar desde US-14.
- **Danilo y Santiago** entregan datos de población, producción, ventas y gastos. Usa las [fórmulas del contrato](../API.md#indicadores-compartidos) y valida períodos, unidades, resultados nulos y advertencias de cobertura.
- Tu entrega P0 se verifica con `npm ci` y `npm run build` desde `admin`, y abriendo el panel contra staging. Muestra el dashboard con los datos del recorrido común y revisa el acceso por rol. En P1 agrega una comparación reproducible entre dos períodos y deja en el PR los filtros, resultados esperados y evidencia visual.
- En AWS valida con **Camilo** el panel servido por CloudFront, una ruta directa de React y la llamada autenticada a `/api/*`. Comprueba que el panel muestra la versión publicada y que las respuestas de API de una granja no se sirven a otra. [Despliegue en AWS](despliegue-aws.md)
