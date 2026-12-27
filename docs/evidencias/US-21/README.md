# Evidencia de US-21 — Identidad visual y UI/UX en web y móvil

- **Fecha de ejecución:** 2026-12-27
- **Issue:** [#40 — US-21](https://github.com/Camilo868/KIPEGG/issues/40)
- **Outcome:** [OUT-12](../../outcomes/OUT-12-identidad-visual-y-usabilidad.md)
- **Especificación:** [SPEC-21](../../specs/SPEC-21-identidad-visual-y-ui-ux.md)
- **PRs:** [#41](https://github.com/Camilo868/KIPEGG/pull/41) (identidad y tokens) → [#42](https://github.com/Camilo868/KIPEGG/pull/42) (panel web) → [#43](https://github.com/Camilo868/KIPEGG/pull/43) (app móvil)

## Método de captura

- **Estado "antes":** commit `3dd2dc5` de `develop`, ejecutado en un worktree temporal fuera del repositorio.
- **Estado "después":** rama `feature/US-21-app-movil-ui-ux` (`3d913c1`, que incluye los tres PRs apilados).
- **Datos:** usuario semilla `owner_a` de `Granja La Esperanza`; no se muestran credenciales en las capturas. Para que las vistas web tuvieran datos representativos se crearon en la base local, solo para estas capturas, 5 jornadas, 1 venta y 2 gastos de demostración vía API.
- **Web:** Chromium headless mediante Playwright `1.66.1` instalado temporalmente en `/tmp/opencode` (fuera del proyecto; **no** se agregó ninguna dependencia a `admin/package.json` ni a `package-lock.json`). Se levantaron `admin/` de `antes` en `:5174` y de `después` en `:5173` con proxy hacia la API local en `:8080`.
- **Móvil:** renderizado real de widgets Flutter con `flutter test --update-goldens` en un archivo de prueba temporal no versionado, cargando las fuentes locales `Inter`, `Roboto` y `MaterialIcons`; se fijaron los viewports exactos `360×640` y `375×667` con densidad `1x`. Los íconos y el splash se componen con Pillow a partir de los PNG reales de cada rama.
- **Datos sensibles:** las capturas no incluyen contraseñas, tokens, `JWT_SECRET`, `traceId` de error ni datos personales.

## Evidencia web (`admin/`)

Archivos: [`web/antes/`](web/antes/) y [`web/despues/`](web/despues/).

Para cada viewport (`360×640`, `375×667`, `768×1024`, `1366×768`) se capturaron las cuatro vistas pedidas por SPEC-21:

| Vista | Archivo (antes / después) |
| --- | --- |
| Login independiente | `login-{viewport}.png` |
| Resumen / dashboard | `dashboard-{viewport}.png` |
| Reportes (comparación) | `reportes-{viewport}.png` |
| Usuarios con diálogo `"Desactivar acceso"` | `usuarios-dialogo-{viewport}.png` |

La vista operativa se capturó en `Usuarios`, donde `owner_a` puede abrir el diálogo de confirmación de `"Desactivar acceso"`; el diálogo se cerró con `Cancelar` sin emitir la petición.

### Verificación de viewports y layout

Resultado en [`web/verificacion-viewports.json`](web/verificacion-viewports.json):

- 16 capturas `despues` (4 vistas × 4 viewports): `document.documentElement.scrollWidth === window.innerWidth` en todas.
- 0 elementos visibles fuera del viewport (sección `despues`), excluyendo el `skip-link` oculto a propósito y los elementos dentro de contenedores con scroll horizontal intencional (`.operations-scroll` y la barra de navegación móvil).
- 0 problemas detectados en la auditoría automática de bordes de campos (todos los `input`, `select` y `textarea` tienen borde visible).
- Las tablas anchas quedan contenidas en `.operations-scroll`; en móvil la navegación superior se desplaza horizontalmente sin ensanchar la página.

### Verificación de foco y teclado

Evidencia en [`web/despues/verificacion-foco.json`](web/despues/verificacion-foco.json) y capturas:

- [`foco-login-usuario-1366x768.png`](web/despues/foco-login-usuario-1366x768.png)
- [`foco-login-boton-1366x768.png`](web/despues/foco-login-boton-1366x768.png)
- [`foco-dashboard-campo-fecha-1366x768.png`](web/despues/foco-dashboard-campo-fecha-1366x768.png)
- [`foco-dashboard-skip-link-1366x768.png`](web/despues/foco-dashboard-skip-link-1366x768.png)

Resultados:

- Recorrido con `Tab` desde el login: `Usuario` → `Contraseña` → `Ingresar`, todos con `:focus-visible = true` y `outline: 2px solid rgb(56, 97, 77)` (`#38614D`).
- Recorrido en el dashboard: `skip-link` ("Saltar al contenido principal") visible al enfocar, navegación lateral con `outline: 2px solid rgb(240, 176, 32)` (`#F0B020`) sobre el verde oscuro, y campos/controles (`Granja`, `Desde`, `Hasta`, `Lote`, `Cerrar sesión`) con `outline: 2px solid rgb(56, 97, 77)`.
- El campo de fecha muestra `21/12/2026` / `27/12/2026`; las capturas `antes` muestran el formato nativo `12/21/2026` / `12/27/2026` del navegador.

## Evidencia móvil (`apps/mobile/`)

Archivos: [`mobile/antes/`](mobile/antes/), [`mobile/despues/`](mobile/despues/), [`mobile/iconos-lanzador-antes-despues.png`](mobile/iconos-lanzador-antes-despues.png) y [`mobile/splash-antes-despues.png`](mobile/splash-antes-despues.png).

### Pantallas por viewport

Para `360×640` y `375×667`:

| Vista | Archivo (antes / después) |
| --- | --- |
| Login | `login-{viewport}.png` |
| Inicio / workspace | `inicio-{viewport}.png` |
| Registro de jornada (vacío) | `jornada-{viewport}.png` |
| Registro de jornada con fecha seleccionada | `jornada-fecha-{viewport}.png` |

Observaciones directas de las capturas:

- **Antes:** login e inicio sin logo oficial; tipografía y controles por defecto; el campo de fecha muestra `2026-12-27` (ISO) tras seleccionar la fecha.
- **Después:** login con `logo-claro.png`; encabezado de inicio con `KipEggBrandMark`; tipografía Inter local; borde de campos `#768A7B`; la fecha seleccionada se muestra como `27/12/2026` (`DD/MM/AAAA`), manteniendo `YYYY-MM-DD` hacia la API.
- En ambos viewports no hay desbordamiento (`overflow`) en las pantallas capturadas; las pruebas de widgets existentes (`brand_ui_test.dart`) verifican además que no haya excepciones de layout en `360×640` y `375×667`.

### Ergonomía táctil (medición en `360×640`)

Medido con las pruebas de widgets sobre la app en modo demo:

| Control | Alto | Requisito |
| --- | --- | --- |
| `FilledButton` (`Registrar jornada`) | 54 dp | ≥ 48 dp |
| `TextButton` (`Guardar borrador`) | 48 dp | ≥ 48 dp |
| `DropdownButtonFormField` (`Lote`) | 52 dp | ≥ 48 dp |
| Campo de fecha (`recordDate`) | 48 dp | ≥ 48 dp |
| Campos numéricos (`Huevos`, `Alimento`) | 52 dp | ≥ 48 dp |
| `NavigationBar` | 80 dp | ≥ 48 dp |

### Íconos de lanzador y splash

- [`iconos-lanzador-antes-despues.png`](mobile/iconos-lanzador-antes-despues.png): Android (antes: ícono por defecto de Flutter; después: adaptive icon con fondo `#F4F5ED` bajo máscaras círculo y squircle, más ícono legado opaco) e iOS (antes: ícono por defecto; después: `AppIcon` opaco `#F4F5ED`).
- [`splash-antes-despues.png`](mobile/splash-antes-despues.png): antes fondo blanco sin imagen; después fondo `#F4F5ED` con isotipo dentro del círculo seguro de `768 px` sobre el lienzo de `1152×1152`.
- Verificación numérica de los derivados (Pillow, canal alfa):
  - `apps/mobile/assets/brand/launcher-android-foreground.png`: diámetro máximo `617,31 px` incluyendo cualquier píxel con alfa `> 0` (`617,18 px` con alfa `> 16`), inferior a `625,78 px` (`66/108` de `1024`); bounding box `(254, 241, 770, 782)`, márgenes `(254, 241, 254, 242) px` (`≥ 20 %` por lado; mínimo `23,54 %`).
  - `apps/mobile/assets/brand/splash-1152.png`: diámetro máximo `760,19 px` con alfa `> 0` (`758,84 px` con alfa `> 16`), inferior a `768 px`; bounding box `(258, 243, 893, 908)`, márgenes `(258, 243, 259, 244) px`.
  - 15 íconos de `AppIcon.appiconset`: modo `RGB`, esquina `#F4F5ED`, sin canal alfa; `launcher-ios-1024.png` también `RGB` opaco.

## Pruebas y CI

Ejecutadas el 2026-12-27 en el estado actual:

- `node --test admin/test/*.test.js` → **9/9 pruebas pasaron**.
- `npm --prefix admin run build` → **build correcto** con Vite `8.4.3`.
- `flutter analyze --no-pub` → **0 errores, 0 warnings** (10 avisos `info` preexistentes por `package:flutter/material.dart`).
- `flutter test --no-pub` → **35/35 pruebas pasaron** (se ejecutó sin el archivo temporal de captura, que no se versiona).
- **Ward CI:** `SUCCESS` en los PRs #41 (`c29ce10`), #42 (`d270719`) y #43 (`3d913c1`) al momento de la revisión; la documentación y las capturas de este directorio se agregan en un commit posterior que vuelve a disparar CI.

## Contraste y tokens verificados

Cálculos WCAG 2.x usados en la auditoría (coinciden con `design/tokens.json`):

| Combinación | Contraste | Uso |
| --- | --- | --- |
| `#768A7B` sobre `#FFFFFF` | 3,69:1 | borde de campos (≥ 3:1) |
| `#768A7B` sobre `#F4F5ED` | 3,36:1 | borde de campos (≥ 3:1) |
| `#768A7B` sobre `#F8F7EF` | 3,43:1 | borde de campos (≥ 3:1) |
| `#F0B020` sobre `#294936` | 5,21:1 | acento sobre verde oscuro |
| `#184830` sobre `#F0B020` | 5,44:1 | texto oscuro sobre botón amarillo |
| `#8E311E` sobre `#FFFFFF` | 8,05:1 | error (≥ 4,5:1) |
| `#573B14` sobre `#F8EFDB` | 9,00:1 | aviso (≥ 4,5:1) |

No se usa `#F0B020` como color de texto sobre fondos claros: en web aparece solo en `outline-color`, bordes/acentos y sobre `#294936`; en móvil se usa como icono/acento sobre verde (`workspace.dart`) y como fondo de botón con texto `#184830`.

## Cobertura de la especificación

- Reglas de negocio y criterios de aceptación de [SPEC-21](../../specs/SPEC-21-identidad-visual-y-ui-ux.md) marcados con su evidencia.
- Métricas y revisión de [OUT-12](../../outcomes/OUT-12-identidad-visual-y-usabilidad.md) actualizadas con este directorio como fuente de evidencia.
- Sin cambios en contratos REST, reglas de negocio, migraciones ni dependencias npm/pub.
