# Probar un cambio con Ward y GitHub Actions

[US-18](https://github.com/Camilo868/KIPEGG/issues/20) define las validaciones que debe pasar cada entrega. Ward lee [ward.toml](../../ward.toml) desde la raíz, selecciona los comandos del perfil y devuelve el resultado conjunto. Las pruebas funcionales siguen en Flutter y Maven.

| Momento | Comando desde la raíz | Qué comprueba |
| --- | --- | --- |
| Mientras editas | `ward check` | Análisis Flutter y espacios en cambios rastreados respecto de HEAD, incluidos los preparados para commit. |
| Antes del commit | `ward check --profile pre-commit` | Las mismas comprobaciones rápidas. |
| Al trabajar en US-13 | `ward check --gate mobile-analyze,mobile-tests` | Análisis y pruebas móviles sin levantar la base. |
| Antes de subir | `ward check --profile pre-push` | Análisis, widgets, diff, OpenAPI 3.1, build de React y Maven con PostgreSQL. |
| Para reproducir CI | `ward check --profile ci --format json --output ward-report.json` | Los seis controles y un informe con los comandos, tiempos, estados y códigos de salida. |

Los perfiles locales se invocan manualmente. El repositorio no instala hooks. Si una prueba falla, busca el nombre del control, corrige el primer error y repítelo con `ward check --gate mobile-tests` o el nombre correspondiente. El código 0 indica éxito, 1 indica fallo de un control y 2 indica un error de Ward.

## Preparar el entorno

Para los widgets necesitas [Ward 0.13.0](https://github.com/RicardoRB/ward-ai/releases/tag/v0.13.0), Python 3 y Flutter estable 3.44.9 en el PATH. En Windows x64 extrae `ward-windows-x86_64.zip` y añade el directorio que contiene `ward.exe` al PATH de la terminal. Compara el SHA-256 de la descarga con el publicado en la versión.

```powershell
ward --version
flutter --version
Push-Location apps/mobile
flutter pub get --enforce-lockfile
Pop-Location
ward check --gate mobile-analyze,mobile-tests
```

El [script móvil](../../scripts/mobile.py) cambia al directorio de `pubspec.yaml` y ejecuta `flutter analyze --no-pub` o `flutter test --no-pub`. Repite la instalación de paquetes cuando cambie el archivo de bloqueo.

Para los perfiles completos agrega Java 21, Maven 3.9, Node 24 y una base de prueba PostgreSQL 16. El siguiente ejemplo de PowerShell usa un entorno virtual para el validador y presupone que la base local de Compose está dedicada a pruebas.

```powershell
python -m venv "$env:TEMP\kipegg-api-check"
$env:Path = "$env:TEMP\kipegg-api-check\Scripts;$env:Path"
python -m pip install openapi-spec-validator==0.8.2
npm --prefix admin ci
docker compose up -d --wait postgres
ward check --profile pre-push
```

Revisa `DATABASE_URL`, `DATABASE_USERNAME` y `DATABASE_PASSWORD` antes de ejecutar Maven. Las variables del proceso tienen prioridad sobre el archivo local `.env`. Usa una base de pruebas porque Flyway aplica migraciones y las pruebas escriben datos. [DatabaseMigrationContractTest](../../backend/src/test/java/com/kipegg/db/DatabaseMigrationContractTest.java) comprueba la instalación limpia, la actualización de V1 a V2 y ejecuta [operational_contract.sql](../../backend/src/test/sql/operational_contract.sql) en un esquema aislado. `mvn -B -ntp -f backend/pom.xml verify` también empaqueta la API.

## Qué revisar en GitHub

El [workflow CI](../../.github/workflows/ci.yml) ejecuta **Ward CI** en PR hacia `develop` y `main`, en push a esas ramas y mediante ejecución manual. Prepara una base temporal, verifica el SHA-256 de Ward y ejecuta el perfil completo. Además compara los commits del PR o del push con `git diff --check` porque el directorio de Actions empieza limpio.

En la ejecución de Actions abre el paso **Ejecutar Ward**. El artefacto `ward-…` conserva durante 14 días el informe JSON y los XML de Surefire que se hayan generado, incluso si falla un control. Si falla la preparación, revisa el log del paso que se detuvo. Enlaza la ejecución en el PR junto con la HU, el outcome y la especificación.

**Bloqueo de integración.** Después de la primera ejecución, quien administre las reglas de las ramas debe verificar que **Ward CI** figure como comprobación obligatoria para fusionar en `develop` y `main`. El YAML marca el job como fallido. La regla del repositorio determina si GitHub impide la fusión.

## Evidencia local del 16 de diciembre de 2026

En Windows, con Ward 0.13.0, pasaron `default` y `pre-commit` (2/2), y `pre-push` y `ci` (6/6). Maven verificó 24 pruebas con PostgreSQL 16.16 temporal, incluidas las tres de migración, y generó el JAR. También pasaron OpenAPI 3.1, el build de React, el análisis Flutter, tres pruebas de widgets y la revisión del diff. `actionlint .github/workflows/ci.yml` terminó sin errores.

Para comprobar el fallo, en una copia temporal se cambió la expectativa del resumen a un texto inexistente. Con `ward check --gate mobile-tests` pasaron dos pruebas y falló una. Ward devolvió 1 y registró `FAILED` en el JSON. La ejecución en GitHub y la comprobación de las reglas de rama quedan pendientes.
