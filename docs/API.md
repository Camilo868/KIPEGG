# KipEgg · Contratos de API

[OpenAPI 3.1.1](api/openapi.yaml) es la referencia versionada para Flutter, React y Spring Boot. Contiene 33 operaciones con rutas, parámetros, campos y respuestas. Ya existen controladores para salud, inicio de sesión, selectores de granjas y lotes, movimientos de población, registro de jornadas, inventario y dashboard. [Modelo PostgreSQL](DATA_MODEL.md)

| Área | Contrato | Historias |
| --- | --- | --- |
| Sesión y permisos | `/auth/login`, `/farms`, `/farms/{farmId}/members` | US-01, US-02 |
| Lotes y aves | `/farms/{farmId}/lots`, `/lots/{lotId}/population-events`, `/population-transfers` | US-03, US-04 |
| Jornada | `/lots/{lotId}/daily-records`, validación y reintentos | US-05, US-06, US-19 |
| Comercio | `/inventory`, `/sales`, `/expenses` y anulación | US-07, US-08, US-09 |
| Gestión | `/dashboard`, `/reports/comparison`, `/audit-events` | US-10, US-11, US-17 |
| Asistente | `/assistant/threads` y mensajes de solo consulta | US-12 |

La tabla abrevia las rutas. Todas empiezan en `/api/v1`. A partir de la selección de granja los recursos operativos van bajo `/farms/{farmId}`.

## Registrar una jornada

Flutter y el panel usan `POST /api/v1/farms/{farmId}/lots/{lotId}/daily-records`. Enviar `feedKg` como texto con dos decimales y `grades` como lista, incluso si está vacía. Omitir `notes` si no hay notas. La respuesta 201 incluye `goodEggs` y las clasificaciones completas. Ante un fallo de red conservar el UUID de `Idempotency-Key` y el cuerpo original. [Ejemplo y errores de US-06](specs/SPEC-06-validar-produccion.md)

## Lo que Flutter y React comparten

- **Acceso.** Bearer JWT para las rutas protegidas. El token identifica al usuario. Cada operación comprueba la membresía activa y el rol de la granja solicitada. Un recurso ajeno se trata como inexistente. La API define permisos por operación, incluso cuando una interfaz oculta la acción.
- **Datos.** Identificadores UUID, fechas operativas `YYYY-MM-DD` en la zona de la granja y marcas UTC en ISO 8601. Cantidades de aves y huevos como enteros. Dinero y alimento como cadenas decimales para mantener precisión. Las operaciones de lista devuelven `items` y `nextCursor` opaco, con `limit` por defecto de 25. Rango inclusivo y límite de 366 días para las consultas con `from` y `to`. Un cursor se usa con los mismos filtros y granja.
- **Errores.** Todos los errores llevan `code`, `message` y `traceId`. La validación puede incluir `fields` con el nombre del campo. Las interfaces toman decisiones con `code`. El texto puede cambiar.

| HTTP | Cuándo se usa | Ejemplos de `code` |
| --- | --- | --- |
| 400 | JSON, filtros o parámetros incorrectos | `BAD_REQUEST`, `INVALID_DATE_RANGE` |
| 401 | Login fallido, token ausente o expirado | `UNAUTHENTICATED` |
| 403 / 404 | Rol insuficiente o granja/recurso fuera del alcance | `FORBIDDEN`, `NOT_FOUND` |
| 409 | Conflicto con un registro, inventario, lote, dueño activo o reintento | `DAILY_RECORD_EXISTS`, `LOT_CLOSED`, `LAST_ACTIVE_OWNER_REQUIRED`, `INSUFFICIENT_STOCK`, `IDEMPOTENCY_KEY_REUSED`, `INVENTORY_RECONCILIATION_REQUIRED` |
| 422 | El cuerpo es válido como JSON, pero incumple una regla funcional | `VALIDATION_ERROR` con campos |
| 429 / 503 | Límite temporal o dependencia no disponible | `RATE_LIMITED`, `SERVICE_UNAVAILABLE` |

## Reintentos, permisos y correcciones

En los envíos que declaran `Idempotency-Key`, el cliente genera un UUID y conserva tanto esa clave como el mismo contenido hasta conocer el resultado. El servidor asocia la clave con la granja, el usuario y la operación, y compara un hash de ruta y cuerpo normalizados. La respuesta exitosa y el cambio se confirman en la misma transacción. Repetir devuelve el mismo código de éxito y cuerpo. Un contenido distinto con la misma clave devuelve `409 IDEMPOTENCY_KEY_REUSED`. La autenticación y los permisos se verifican también al reproducir una respuesta. El cliente conserva el borrador tras un fallo transitorio y solicita intervención si hay conflicto. La persistencia se conserva al menos mientras exista la operación que protege.

La corrección de una venta se hace mediante anulación por el dueño y registro de una nueva venta. Un gasto activo puede actualizarse y el dueño puede anularlo. Los movimientos manuales de aves registran ajustes justificados. La edición o eliminación de jornadas confirmadas queda para un contrato posterior que contemple el stock vendido y la mortalidad ya aplicada.

## Indicadores compartidos

Calcula con el mismo filtro de granja, lote y período. Al filtrar por lote, los ingresos se atribuyen por unidades asignadas y los gastos por `expense.lot_id`. Los gastos generales se incluyen solo para la granja y se señalan al filtrar por lote. El margen es ingresos menos gastos según ese alcance. Al consultar se excluyen los importes de las ventas y los gastos anulados.

| Indicador | Cálculo |
| --- | --- |
| Postura | Huevos totales / aves-día × 100. Usa aves vivas al comienzo del día por lote con jornada registrada. |
| Mortalidad | Bajas de todas las fuentes válidas / aves-día × 100 en la misma cobertura. Cada baja cuenta a partir del evento de población una sola vez. |
| Alimento por huevo bueno | Kg registrados / huevos buenos registrados. |
| Costo de alimento por huevo bueno | Gastos de categoría `FEED` confirmados / huevos buenos registrados. |
| Disponibilidad | Producción por lote y clasificación hasta `asOf`, menos ventas vigentes asignadas hasta esa fecha. Si se envía `from`, las columnas de producción y ventas se limitan al período. El saldo sigue siendo acumulado. |
| Aves vivas | Población al final de `to`, calculada desde el ingreso y los movimientos vigentes. |

Los indicadores por aves-día se devuelven como `null` si faltan jornadas esperadas o no se puede reconstruir la población de apertura con confianza. El dashboard avisa con `INCONSISTENT_POPULATION` si los movimientos, las bajas de jornada o el saldo de aves requieren conciliación. `INCONSISTENT_PRODUCTION` identifica jornadas con datos contradictorios. Los cocientes afectados o con denominador cero van como `null`. El dashboard devuelve `availableEggs: null` cuando el inventario requiere conciliación y `liveBirds: null` cuando no se puede reconstruir el saldo de aves. Los lotes cerrados aportan población hasta el día de cierre, pero sus huevos pueden seguir disponibles para venta. Las métricas decimales van con cuatro posiciones y los importes con dos. Los cocientes se redondean a la precisión de salida con HALF_UP.

## Comparar períodos y lotes

`GET /api/v1/farms/{farmId}/reports/comparison` usa `from`, `to` y el `lotId` opcional como base. `compareFrom` y `compareTo` definen el segundo período. Si se omite `compareLotId`, se reutiliza el alcance base. El resultado incluye `generatedAt` en UTC y los dos conjuntos de métricas con sus filtros y avisos. Ambos se calculan en la misma instantánea de PostgreSQL. La futura descarga tiene un contrato separado. [SPEC-11](specs/SPEC-11-indicadores-y-reportes.md) · [Contrato de exportación CSV](api/report-comparison-export-v1.yaml)

En P2 el asistente responde con consultas de solo lectura. Si no hay datos suficientes, lo indica sin inventar cifras. Cada fuente registra el período, la métrica y el lote si aplica. Los hilos pertenecen al usuario que los abrió dentro de la granja.

[Especificación OpenAPI 3.1.1](https://spec.openapis.org/oas/v3.1.1.html)
