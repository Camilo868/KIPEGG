# KipEgg para Android e iOS

[Base Flutter](../../docs/specs/US-13-base-flutter.md) · [Registro de la jornada](../../docs/specs/SPEC-05-registro-movil.md) · [Contrato REST](../../docs/API.md)

## Probar sin servidor

Desde `apps/mobile` con Flutter 3.44.9, ejecuta estos comandos.

```sh
flutter pub get --enforce-lockfile
flutter analyze --no-pub
flutter test --no-pub
flutter run
```

En depuración, sin URL configurada, la etiqueta **Demo** indica que usas datos de ejemplo. Entra a Jornada desde Inicio, escribe 410 huevos, 42.50 kg y una baja. Guarda el borrador y vuelve a Jornada. En Más puedes cambiar de granja y comprobar que los valores pertenecen a la granja inicial.

La demo conserva el borrador en memoria y termina al cerrar la app. El envío solo se habilita con una API configurada y una sesión autenticada.

## Usar la API

Define la URL HTTPS completa del ambiente, incluido el prefijo de la API. Sustituye el dominio de ejemplo por el del entorno de pruebas.

```sh
flutter run --dart-define=API_BASE_URL=https://api.example.org/api/v1
```

Las compilaciones de distribución requieren la misma variable. Una URL ausente en distribución o una dirección inválida muestra un aviso de configuración. No se incluyen credenciales en la compilación.

Ingresa con una cuenta de prueba y elige la granja si tienes varias. La app requiere las rutas de inicio de sesión, granjas y lotes de US-01 a US-03. [FarmApi](lib/api.dart) mantiene el token en memoria, sigue los cursores de las listas y limita cada petición a 15 segundos. La pantalla Más permite cerrar la sesión.

Las [pruebas de sesión](test/session_test.dart) simulan respuestas HTTP de éxito, errores y cortes de red sin depender de esos servicios. Para validar el recorrido real, repite las pruebas de aceptación en ambos sistemas con una API de pruebas disponible.

## Registrar la jornada

1. En Jornada, selecciona el lote y la fecha de operación de la granja. Completa huevos producidos, alimento, rotos y mortalidad. Si no hubo rotos ni bajas escribe cero en esos campos.
2. Añade las cantidades por clasificación que conozcas y las notas opcionales. Puedes escribir el alimento con coma o punto y hasta dos decimales.
3. Pulsa **Guardar borrador** si deseas completarlo después. **Enviar jornada** guarda una copia local y llama a la API de [US-06](https://github.com/Camilo868/KIPEGG/pull/27). La confirmación muestra el ID del servidor y la cantidad de huevos buenos.
4. Si la respuesta se pierde, vuelve a Jornada con la misma cuenta y granja y pulsa **Reintentar envío**. La app conserva la clave y el contenido originales. Descarta la copia solo después de verificar el resultado con el responsable de la granja.

En Android e iOS la app usa `flutter_secure_storage` para un borrador por cuenta, granja y ambiente. El cierre de sesión borra el token y conserva la copia guardada. El acceso inicial y la consulta de granjas y lotes requieren conexión. La cola de múltiples jornadas y la sincronización sin conexión corresponden a US-19.

Las [pruebas del formulario](test/journal_test.dart) y [del borrador](test/draft_test.dart) usan almacenamiento simulado. En Windows sin soporte para enlaces simbólicos, se puede ejecutar la preparación y las pruebas móviles en una terminal de PowerShell con `$env:FLUTTER_WINDOWS='false'`.
