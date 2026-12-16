# KipEgg para Android e iOS

[US-13 y pruebas de aceptación](../../docs/specs/US-13-base-flutter.md) · [Contrato REST](../../docs/API.md)

## Probar sin servidor

Desde `apps/mobile` con Flutter 3.44.9, ejecuta estos comandos.

```sh
flutter pub get --enforce-lockfile
flutter analyze --no-pub
flutter test --no-pub
flutter run
```

En depuración, sin URL configurada, la etiqueta **Demo** indica que usas datos de ejemplo. Entra a Jornada desde Inicio, escribe 410 huevos, 42.50 kg y una baja. Guarda el borrador y vuelve a Jornada. En Más puedes cambiar de granja y comprobar que los valores pertenecen a la granja inicial.

El borrador se conserva en memoria al navegar. Se pierde al cerrar la sesión o terminar la app. Esta entrega no envía jornadas al servidor.

## Usar la API

Define la URL HTTPS completa del ambiente, incluido el prefijo de la API. Sustituye el dominio de ejemplo por el del entorno de pruebas.

```sh
flutter run --dart-define=API_BASE_URL=https://api.example.org/api/v1
```

Las compilaciones de distribución requieren la misma variable. Una URL ausente en distribución o una dirección inválida muestra un aviso de configuración. No se incluyen credenciales en la compilación.

Ingresa con una cuenta de prueba y elige la granja si tienes varias. La app requiere las rutas de inicio de sesión, granjas y lotes de US-01 a US-03. [FarmApi](lib/api.dart) mantiene el token en memoria, sigue los cursores de las listas y limita cada petición a 15 segundos. La pantalla Más permite cerrar la sesión.

Las [pruebas de sesión](test/session_test.dart) simulan respuestas HTTP de éxito, errores y cortes de red sin depender de esos servicios. Para validar el recorrido real, repite las pruebas de aceptación en ambos sistemas con una API de pruebas disponible.
