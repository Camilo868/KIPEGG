# SPEC-21 — Identidad visual y mejoras UI/UX en web y móvil

## Outcome relacionado

- **ID:** `OUT-12` *(aprobado)*
- **Documento:** [OUT-12 — Identidad visual consistente y usabilidad mejorada en web y móvil](../outcomes/OUT-12-identidad-visual-y-usabilidad.md)
- **Resultado esperado:** Experiencia visual consistente con la marca KipEgg (logo oficial, tokens compartidos con **Inter** local, borde de campos `≥ 3:1`, amarillo prohibido como texto sobre claro, login web independiente, fechas controladas `DD/MM/AAAA`, confirmación al desactivar acceso y diseño responsive accesible) en panel React y app Flutter.
- **Métrica y meta:** 100 % de superficies principales con logo oficial PNG optimizado, contraste WCAG AA (`≥ 4.5:1` en texto normal, `≥ 3:1` en bordes de campos/UI), 0 overflow en `360×640`, `375×667`, `768×1024` y `1366×768`, 100 % de fechas mostradas/filtradas como `DD/MM/AAAA`, 0 dependencias nuevas sin aprobación y 0 regresiones en pruebas y Ward CI.

## Contexto

### Problema

Actualmente la interfaz web y móvil de KipEgg carece de identidad visual unificada:

- En web (`admin/`), `App.jsx` renderiza `<span className="brand-mark">K</span>`, no existe `admin/public/` ni favicon, el borde de campos `#aebdb0` solo alcanza `1.96:1` sobre blanco, el formulario `SignIn` se renderiza dentro del mismo shell que el sidebar y el título del dashboard, y los campos de fecha usan `<input type="date">` nativo cuyo formato visual depende del locale del navegador.
- En móvil (`apps/mobile/`), no existe `apps/mobile/assets/`, la sección `assets:` en `pubspec.yaml` está comentada, los íconos de lanzador son los predeterminados de Flutter y no se utiliza el logo oficial en login ni en el encabezado.
- Aunque existe afinidad cromática entre web (`#294936`, `#f4f5ed`) y móvil (`#38614D`, `#F8F7EF`), no hay tokens compartidos, tipografía **Inter** empaquetada localmente ni acento derivado del amarillo del logo.

### Alcance

La implementación se entregará en **tres PRs secuenciales** hacia `develop`, **sin agregar dependencias npm/pub sin consulta y aprobación previa**:

#### PR 1 — Identidad y tokens (archivos y entregables concretos)

1. **Renombrado del isotipo maestro:**
   - Renombrar `design/brand/4.png` → `design/brand/isotipo-transparente.png`.
   - Mantener intactos `design/brand/1.jpeg` (logo completo sobre fondo claro) y `design/brand/3.jpeg` (logo completo sobre fondo verde oscuro).
2. **Tokens compartidos:**
   - Crear `design/tokens.json` con la paleta, reglas de contraste (incluido borde de campos `≥ 3:1` y prohibición del amarillo como texto sobre claro), tipografía `Inter` local, espaciados, radios, `tabular-nums`, formato de fechas `DD/MM/AAAA` y tamaño mínimo táctil `48 dp`.
   - Crear `design/README.md` documentando el inventario de originales, reglas de uso del logo (incluyendo margen Android y fondo opaco sin esquinas redondeadas en iOS) y origen/licencia de los archivos de fuente **Inter** local.
3. **Derivados PNG optimizados para web (`admin/public/brand/`):**
   - `admin/public/brand/isotipo-64.png` (sidebar sobre contenedor claro y usos compactos).
   - `admin/public/brand/logo-claro.png` (derivado optimizado de `1.jpeg` para pantalla de login web).
   - `admin/public/favicon-32x32.png` y `admin/public/favicon-16x16.png` (**excepción autorizada solo para favicons `16×16` y `32×32`:** isotipo simplificado de huevo y flecha, trazos gruesos, color sólido `#184830` / `#F0B020` con interior blanco, sin gallina ni brillo, llenando casi todo el lienzo).
   - `admin/public/apple-touch-icon.png` (`180×180`, fondo sólido opaco `#F4F5ED`, sin esquinas redondeadas).
4. **Derivados PNG optimizados para móvil (`apps/mobile/assets/brand/`):**
   - `apps/mobile/assets/brand/isotipo.png` (`512×512` RGBA transparente, optimizado desde `isotipo-transparente.png`).
   - `apps/mobile/assets/brand/logo-claro.png` (derivado optimizado de `1.jpeg` para login/bienvenida).
   - `apps/mobile/assets/brand/launcher-android-foreground.png` (`1024×1024` RGBA transparente para adaptive icon: **todo el dibujo dentro del círculo central de `66/108`** del lienzo —diámetro `≤ 625 px`— y con **`≥ 20 %` de margen por lado**).
   - `apps/mobile/assets/brand/splash-1152.png` (`1152×1152` RGBA transparente para splash: **todo el dibujo dentro de un círculo central de `768 px`** de diámetro, centrado en `(576, 576)`).
   - `apps/mobile/assets/brand/launcher-ios-1024.png` (`1024×1024` RGB opaco, fondo sólido `#F4F5ED`, **sin transparencia ni esquinas redondeadas**).
   - *Generación sin dependencias del proyecto:* todos los PNG se generan con herramientas del entorno (`python3` + Pillow) sin añadir paquetes npm/pub. Si alguna conversión no fuera posible así, se consulta antes al responsable.
5. **Tipografía Inter local (archivos `.woff2` / `.ttf`):**
   - Web: `admin/public/fonts/Inter-Regular.woff2`, `Inter-Medium.woff2`, `Inter-SemiBold.woff2`, `Inter-Bold.woff2` (o variable `Inter-Variable.woff2` si se prefiere un solo archivo) + licencia OFL.
   - Móvil: `apps/mobile/assets/fonts/Inter-Regular.ttf`, `Inter-Medium.ttf`, `Inter-SemiBold.ttf`, `Inter-Bold.ttf` + licencia OFL.
   - *(En PR 1 se dejan preparados los assets y tokens; el cableado a `index.html`, `styles.css`, `pubspec.yaml` y pantallas se realiza en PR 2 y PR 3 respectivamente.)*

#### PR 2 — Panel web (`admin/`)

- Declarar `@font-face` de **Inter** local en `admin/src/styles.css` y aplicar tokens desde `design/tokens.json` (borde de campos `#768A7B`, amarillo prohibido como texto sobre claro).
- Integrar el logo oficial en sidebar (isotipo sobre contenedor claro) y login, más favicon y `apple-touch-icon` en `admin/index.html`.
- Login web como pantalla independiente (sin menú lateral ni título de dashboard), manteniendo visible el estado de conexión con la API.
- Refinamiento visual y responsive de `styles.css`, `App.jsx`, `Dashboard.jsx`, `FarmWorkspace.jsx`, `Reports.jsx` y `Operations.jsx`.
- Componente/campo de fecha controlado `DD/MM/AAAA` en filtros y visualizaciones, con helper de conversión `DD/MM/AAAA` ↔ `YYYY-MM-DD` (sin nuevas dependencias).
- Confirmación explícita antes de ejecutar `"Desactivar acceso"`.

#### PR 3 — App móvil (`apps/mobile/`)

- Registrar `apps/mobile/assets/brand/` y `apps/mobile/assets/fonts/` en `apps/mobile/pubspec.yaml` (sin agregar paquetes pub sin aprobación).
- Aplicar los íconos de lanzador en `apps/mobile/android/` (adaptive icon con margen de zona segura) y `apps/mobile/ios/` (fondo opaco sólido `#F4F5ED`, sin canal alfa ni esquinas redondeadas) y splash con identidad de marca.
- Integrar el logo en login y encabezado principal.
- Refinar `ThemeData` Material 3 en `main.dart` (familia `Inter` local, borde de campos `#768A7B`, amarillo prohibido como texto sobre claro) y pantallas `workspace.dart` y `journal.dart`: ergonomía táctil (`≥ 48 dp`), estados claros (`loading`, éxito, error, offline/borrador), fechas `DD/MM/AAAA` y ausencia de overflow en `360×640` y `375×667`.

### Fuera de alcance

- Cambios en reglas de negocio, endpoints REST o esquema PostgreSQL.
- Regla para impedir desactivar al último dueño.
- Corrección del error de consulta en el módulo de Producción.
- Rediseño funcional de offline/idempotencia (`US-19`) o del asistente virtual (`US-12`).
- Modo oscuro completo o temas personalizables por usuario.
- Redibujar, vectorizar a SVG o alterar la geometría del logo.
- Agregar nuevas dependencias npm/pub sin consulta y aprobación previa.

## Historia de usuario

Como `OPERATOR`, `ADMIN` u `OWNER` de la granja, quiero que KipEgg cuente con su logo oficial y una interfaz UI/UX pulida tanto en el panel administrativo React como en la aplicación móvil Flutter, para trabajar con mayor claridad, rapidez y confianza desde cualquier dispositivo.

## Reglas de negocio

- [x] **Integridad del logo:** Todos los derivados se generan en formato PNG optimizado a partir de los originales de `design/brand/` (propuesta 01). No existe SVG ni se redibuja el diseño en ninguna superficie, **con la única excepción autorizada de los favicons `16×16` y `32×32`**, que usan una versión simplificada (huevo + flecha, trazos gruesos, color sólido, sin gallina ni brillo) para máxima legibilidad en pestañas del navegador.
- [x] **Íconos de lanzador y splash:**
  - **Android (adaptive icon):** Todo el dibujo del `foreground` debe quedar **dentro del círculo central de `66/108`** del lienzo (`≤ 625.78 px` de diámetro en `1024×1024`) y respetar **`≥ 20 %` de margen por lado** (`≥ 205 px` en cada borde de `1024×1024`), garantizando cero recorte en máscaras circulares, squircle o redondeadas. Su color de fondo (`background`) es `#F4F5ED`, **incluido el modo oscuro del sistema**.
  - **Splash (`1152×1152`):** Todo el dibujo debe quedar **dentro de un círculo central de `768 px`** de diámetro (radio `≤ 384 px` desde el centro `(576, 576)`). Su color de fondo es `#F4F5ED`, **incluido el modo oscuro del sistema**.
  - **iOS (`AppIcon`):** Fondo sólido opaco (sin transparencia/canal alfa) y **sin esquinas redondeadas** (iOS aplica su propia máscara automáticamente).
  - **Sin dependencias del proyecto:** Íconos y splash se generan sin añadir dependencias npm/pub; si no es posible con las herramientas del entorno, se consulta antes.
- [x] **Uso sobre fondo oscuro:** Mientras no exista una versión clara con transparencia, el isotipo en el menú lateral verde debe renderizarse sobre un contenedor claro que garantice legibilidad y contraste.
- [x] **Prohibición del amarillo como texto sobre claro:** El amarillo del logo (`#F0B020`) tiene contraste `1.92:1` sobre `#FFFFFF`. Queda **prohibido** usarlo como color de texto sobre fondos claros (`#FFFFFF`, `#F4F5ED`, `#F8F7EF`). Solo puede emplearse como acento gráfico, indicador decorativo, fondo con texto oscuro o elemento sobre verde oscuro (`5.21:1` vs `#294936`).
- [x] **Borde de campos `≥ 3:1`:** Todo campo de entrada (`input`, `select`, `textarea`, `TextField`/`DropdownButtonFormField`) debe usar un borde con contraste `≥ 3:1` frente a su fondo (`#768A7B`: `3.69:1` vs `#FFFFFF`, `3.36:1` vs `#F4F5ED`, `3.43:1` vs `#F8F7EF`).
- [x] **Tipografía local:** Se usa **Inter** empaquetada localmente en web y móvil, sin peticiones a CDN externos (como Google Fonts), manteniendo `tabular-nums` en KPIs y tablas numéricas.
- [x] **Separación de login web:** Cuando no hay sesión activa (`session === null`), la pantalla de inicio de sesión es independiente y no muestra el menú lateral ni el encabezado `"Resumen operativo"` / nombre de módulo. Sí debe mostrar claramente el estado de conexión con la API (`checking`, `online`, `offline`) y permitir reintentar si está sin conexión.
- [x] **Campo de fecha controlado `DD/MM/AAAA`:** Toda fecha mostrada al usuario y todo filtro de fechas en web y móvil debe presentarse en formato `DD/MM/AAAA`, utilizando un campo controlado en web que garantice ese formato independientemente del locale del navegador. Internamente hacia la API REST se mantiene `YYYY-MM-DD` (ISO-8601).
- [x] **Confirmación de "Desactivar acceso":** La acción `"Desactivar acceso"` en el módulo `Usuarios` no debe enviar la petición a la API hasta que el usuario confirme explícitamente en el diálogo de confirmación. Cancelar no ejecuta cambios.
- [x] **Cero cambios de dominio:** Ningún ajuste visual o de formato altera contratos REST, cálculos ni validaciones del backend.
- [x] **Accesibilidad mínima:** Texto normal `≥ 4.5:1`, texto grande/UI `≥ 3:1`, `:focus-visible` en web, `alt` / `aria-*` apropiados y `Semantics` en móvil. Áreas táctiles en móvil `≥ 48 dp`.
- [x] **Compatibilidad de modo demo:** La app móvil debe conservar su legibilidad y funcionamiento tanto en modo demo como con `API_BASE_URL` configurado.

## Flujo principal

1. **Acceso web:** El usuario abre el panel administrativo sin sesión. Ve una pantalla independiente con el logo oficial de KipEgg, formulario de usuario/contraseña (bordes `#768A7B`) y el indicador de estado de la API (`checking`/`online`/`offline`).
2. **Navegación web:** Al iniciar sesión, el panel muestra el sidebar con el isotipo sobre contenedor claro, el módulo activo, el selector de granja y el encabezado correspondiente. En `768×1024` y viewports móviles (`360×640`, `375×667`), la navegación se adapta sin provocar scroll horizontal en el documento.
3. **Consulta de fechas:** En `Resumen`, `Reportes`, `Producción`, `Inventario`, `Ventas` y `Gastos`, el usuario ve y edita fechas en el campo controlado `DD/MM/AAAA`; al consultar la API se envían en `YYYY-MM-DD`.
4. **Desactivación de acceso:** Un `OWNER` en `Usuarios` pulsa `"Desactivar acceso"`, visualiza el diálogo de confirmación con el nombre de usuario objetivo y solo al confirmar se ejecuta la solicitud al backend.
5. **Uso móvil:** El operador abre la app Flutter (con ícono Android con margen de zona segura, ícono iOS opaco sin esquinas redondeadas y splash de KipEgg), ve el logo en login/encabezado, navega con controles `≥ 48 dp`, visualiza fechas como `DD/MM/AAAA` y recibe feedback claro de carga, éxito, error y borrador/offline.

## Casos alternos y errores

- **API sin conexión antes de iniciar sesión (web):** El login independiente muestra `"API sin conexión"` y ofrece `"Volver a comprobar"` sin ocultar el formulario ni romper el layout.
- **Credenciales inválidas (web/móvil):** El mensaje de error es visible con contraste WCAG AA (`#8E311E` sobre claro) y `role="alert"` / feedback accesible, manteniendo los botones y campos alineados sin desbordar.
- **Tablas anchas en móvil/tablet (web):** La tabla se desplaza horizontalmente dentro de su propio contenedor (`.operations-scroll`), nunca empujando el ancho total de la página.
- **Cancelación de diálogo "Desactivar acceso":** Al cerrar o cancelar el diálogo, no se emite ninguna petición HTTP y la fila permanece sin cambios.
- **Fechas inválidas o rango invertido (`desde > hasta`):** El campo controlado `DD/MM/AAAA` rechaza fechas imposibles (ej. `31/02/2026`) o rangos invertidos, bloquea el envío y muestra un mensaje claro.
- **Nombres largos o cifras grandes en KPIs/móvil:** Se ajustan con `overflow-wrap: anywhere` / `Flexible` / `Expanded` para evitar overflow en `360×640` y `375×667`.

## Contrato técnico

### API, evento o pantalla

- **API REST:** Sin cambios. Las fechas siguen viajando como `YYYY-MM-DD` según `docs/api/openapi.yaml`.
- **Activos de marca en `design/brand/`:**

| Archivo en `design/brand/` | Formato y tamaño | Contenido | Colores dominantes aprox. |
| --- | --- | --- | --- |
| `design/brand/1.jpeg` | JPEG RGB `1024×1024` | Logo completo (isotipo + wordmark `KipEgg`) sobre fondo claro | Fondo `#f8f8f8`, verde `#185040` / `#184840`, amarillo `#f8c048` |
| `design/brand/3.jpeg` | JPEG RGB `1024×1024` | Logo completo sobre fondo verde oscuro (letras blancas) | Fondo `#284830` / `#284838`, blanco `#f8f8f8`, amarillo `#f0c050` |
| `design/brand/isotipo-transparente.png` *(renombrado desde `4.png` en PR 1)* | PNG RGBA `1024×1024` (fondo transparente, ~79 % px α<250) | Isotipo maestro (gallina/huevo/flecha) | Verde `#184830` / `#104830`, amarillo `#f0b020` / `#f0c048` |

### Tokens visuales base (`design/tokens.json` en PR 1)

```json
{
  "color": {
    "brandPrimary": "#294936",
    "brandPrimaryStrong": "#184830",
    "brandPrimaryInteractive": "#38614D",
    "brandAccent": "#F0B020",
    "brandAccentSoft": "#F8E6B5",
    "brandAccentUsageNote": "PROHIBIDO como color de texto sobre fondos claros (1.92:1 vs #FFFFFF). Solo acento grafico, indicador o sobre #294936 (5.21:1).",
    "surfaceBackground": "#F4F5ED",
    "surfaceBackgroundMobile": "#F8F7EF",
    "surfaceCard": "#FFFFFF",
    "surfaceBorder": "#DCE4D8",
    "inputBorder": "#768A7B",
    "inputBorderContrast": {
      "vsWhite": 3.69,
      "vsSurfaceBackground": 3.36,
      "vsSurfaceBackgroundMobile": 3.43
    },
    "textPrimary": "#24372C",
    "textSecondary": "#48634D",
    "danger": "#8E311E",
    "warningBg": "#F8EFDB",
    "warningBorder": "#AD7D31"
  },
  "typography": {
    "family": "Inter",
    "source": "local (woff2 en web, ttf en movil; sin CDN)",
    "fallbackWeb": "ui-sans-serif, system-ui, sans-serif",
    "numeric": "tabular-nums"
  },
  "dateFormat": {
    "display": "DD/MM/AAAA",
    "apiWire": "YYYY-MM-DD",
    "webControl": "campo controlado DD/MM/AAAA con validacion"
  },
  "launcherIcons": {
    "androidAdaptiveBackground": "#F4F5ED",
    "androidAdaptiveBackgroundDarkMode": "#F4F5ED",
    "androidAdaptiveSafeZoneRatio": "66/108",
    "androidAdaptiveMinMarginPctPerSide": 20,
    "splashBackground": "#F4F5ED",
    "splashBackgroundDarkMode": "#F4F5ED",
    "splashSizePx": 1152,
    "splashSafeCircleDiameterPx": 768,
    "iosBackground": "#F4F5ED",
    "iosOpaque": true,
    "iosRoundedCorners": false,
    "generatedWithoutProjectDeps": true
  },
  "faviconException": {
    "appliesOnlyTo": ["admin/public/favicon-16x16.png", "admin/public/favicon-32x32.png"],
    "description": "Isotipo simplificado (huevo y flecha, trazos gruesos, color solido, interior blanco, sin gallina ni brillo) llenando casi todo el lienzo. Prohibido alterar el logo en cualquier otra superficie."
  },
  "viewports": {
    "web": ["360x640", "375x667", "768x1024", "1366x768"],
    "mobile": ["360x640", "375x667"]
  }
}
```

### Request / estado de entrada

No aplica nuevo payload REST. Para la conversión de fechas en cliente:

- Entrada de UI (campo controlado): cadena `"DD/MM/AAAA"` (ej. `"27/12/2026"`).
- Salida hacia API: cadena `"YYYY-MM-DD"` (ej. `"2026-12-27"`).

### Response / estado de salida

- Respuesta de API: sin cambios (`YYYY-MM-DD`).
- Render en UI: formateado como `"DD/MM/AAAA"` (ej. `"27/12/2026"`).

## Datos y seguridad

- **Entidades o migraciones afectadas:** Ninguna.
- **Roles autorizados:**
  - App móvil: `OPERATOR` (y uso en modo demo para desarrollo/pruebas).
  - Panel web: `ADMIN` y `OWNER` (la acción `"Desactivar acceso"` sigue restringida al `OWNER` según `SPEC-14`).
- **Datos sensibles:** Ninguno nuevo. No incluir credenciales en capturas de evidencia de PR.
- **Auditoría requerida:** Sin cambios en auditoría de backend.

## Criterios de aceptación

- [x] PR 1 entrega `design/brand/isotipo-transparente.png` (renombrado desde `4.png`), `design/tokens.json`, `design/README.md`, derivados PNG optimizados en `admin/public/brand/` y `apps/mobile/assets/brand/` (incluyendo `splash-1152.png` con dibujo dentro de círculo de `768 px` y `launcher-android-foreground.png` dentro de `66/108` con `≥ 20 %` de margen por lado), y archivos locales de **Inter** en `admin/public/fonts/` y `apps/mobile/assets/fonts/`, sin añadir dependencias al proyecto.
- [x] El logo oficial de KipEgg (PNG optimizado desde `design/brand/`) se visualiza en sidebar (sobre contenedor claro), login y favicon/`apple-touch-icon` del panel web.
- [x] El logo oficial de KipEgg se visualiza en login/encabezado de la app Flutter y en los íconos de lanzador: **Android** con margen de zona segura (adaptive icon) e **iOS** con fondo sólido opaco sin esquinas redondeadas.
- [x] Se utiliza **Inter** empaquetada localmente en web y móvil, con `tabular-nums` en cifras, y el resto de tokens son consistentes entre ambas plataformas.
- [x] El amarillo (`#F0B020`) no se usa como texto sobre fondos claros en ninguna vista web o móvil.
- [x] Todos los campos de entrada usan un borde con contraste `≥ 3:1` (`#768A7B` o equivalente verificado).
- [x] El login web es una pantalla independiente: no muestra el menú lateral ni el título del dashboard, y mantiene visible el estado de conexión de la API.
- [x] El panel admin mejora la jerarquía visual de KPIs, tablas, filtros, modales y estados (`loading`, vacío, error, offline/online).
- [x] La app móvil mejora la ergonomía táctil (`≥ 48 dp`), espaciados y claridad de estados (`loading`, éxito, error, offline/borrador).
- [x] Las fechas se muestran como `DD/MM/AAAA` en web y móvil, incluidos los campos de filtro controlados en web, manteniendo `YYYY-MM-DD` hacia la API.
- [x] `"Desactivar acceso"` solo se ejecuta después de confirmar en el diálogo; cancelar no dispara la petición.
- [x] Sin overflow en `360×640` y `375×667` (web y móvil), ni en `768×1024` y `1366×768` (web).
- [x] Se cumple contraste WCAG AA (`≥ 4.5:1` en texto normal), foco visible (`:focus-visible`), `alt`/`aria-*` en web y `Semantics` en móvil.
- [x] No se agregan dependencias npm/pub sin aprobación previa, todas las pruebas pasan sin regresiones y no se modifica ninguna regla de negocio del backend.

## Pruebas y evidencia

*Alineadas con [OUT-12](../outcomes/OUT-12-identidad-visual-y-usabilidad.md), sin agregar dependencias nuevas sin consulta previa:*

- **Web (`admin/`):**
  - `node --test admin/test/*.test.js` (contratos de cliente en `operations.test.js` + pruebas unitarias del helper de fechas `DD/MM/AAAA` ↔ `YYYY-MM-DD`).
  - `npm --prefix admin run build` (compilación de Vite sin errores).
  - Verificación manual en navegador con capturas antes/después en `360×640`, `375×667`, `768×1024` y `1366×768` (login independiente, resumen/dashboard, reportes y una vista operativa incluyendo el diálogo de confirmación de `"Desactivar acceso"`), más comprobación de foco por teclado (`Tab` / `:focus-visible`).
  - *Restricción:* no se instalan librerías adicionales de testing UI (Playwright, Vitest, Testing Library, etc.) sin consulta y aprobación previa.
- **Móvil (`apps/mobile/`):**
  - `flutter analyze` y `flutter test` (incluyendo pruebas de widgets verificando render sin overflow en `360×640` y `375×667`, presencia del logo y formato de fecha `DD/MM/AAAA`).
  - Capturas antes/después (login, inicio/workspace, registro de jornada e ícono de lanzador Android/iOS).
- **Evaluación de agente:** Si se usa un agente para implementar, adjuntar en cada PR resumen verificable de cambios y resultados de pruebas (sin credenciales ni datos personales).
- **CI:** Ejecución de Ward CI (`ward.toml`) enlazada desde cada PR hacia `develop`.

### Evidencia ejecutada (2026-12-27)

Evidencia completa y reproducible en [`docs/evidencias/US-21/`](../evidencias/US-21/README.md):

- **Web (`admin/`):** 16 capturas `antes` y 16 `después` (login independiente, resumen/dashboard, reportes y Usuarios con diálogo `"Desactivar acceso"` en `360×640`, `375×667`, `768×1024` y `1366×768`), más 4 capturas de foco. Medición automática en [`verificacion-viewports.json`](../evidencias/US-21/web/verificacion-viewports.json): `scrollWidth === innerWidth` y 0 elementos visibles fuera del viewport en las 16 vistas `después`; auditoría de bordes de campos sin hallazgos. Recorrido `Tab` en [`verificacion-foco.json`](../evidencias/US-21/web/despues/verificacion-foco.json): `:focus-visible` y `outline` visible en login, skip-link, navegación y filtros.
- **Móvil (`apps/mobile/`):** 8 capturas `antes` y 8 `después` (login, inicio/workspace, registro de jornada y fecha seleccionada en `360×640` y `375×667`), más composiciones de íconos de lanzador Android/iOS y splash antes/después en [`docs/evidencias/US-21/mobile/`](../evidencias/US-21/mobile/).
- **Pruebas y compilación:** `node --test admin/test/*.test.js` 9/9; `npm --prefix admin run build` correcto; `flutter analyze --no-pub` 0 errores y 0 warnings; `flutter test --no-pub` 35/35. Ward CI en estado `SUCCESS` para los PRs #41, #42 y #43 antes del commit de evidencia.
- **Mediciones táctiles móviles (`360×640`):** botón principal 54 dp, `TextButton` 48 dp, selector `Lote` 52 dp, campo de fecha 48 dp, campos numéricos 52 dp y `NavigationBar` 80 dp (todos `≥ 48 dp`).
- **Sin datos sensibles:** las capturas no muestran contraseñas, tokens ni datos personales; la app se ejecutó con el usuario semilla `owner_a` y datos de demostración solo en la base local.

## Decisiones y preguntas abiertas

### Decisiones aprobadas

- **IDs:** `OUT-12` y `SPEC-21`.
- **Logo:** propuesta 01; originales en `design/brand/`. Renombrar `4.png` a `isotipo-transparente.png` en PR 1. No hay SVG; se usa PNG optimizado sin redibujar ni alterar el diseño. **Excepción única autorizada:** favicons `16×16` y `32×32` simplificados (huevo + flecha, trazos gruesos, color sólido, sin gallina ni brillo).
- **Íconos de lanzador y splash:** Android adaptive icon con todo el dibujo dentro del círculo central de `66/108` (`≥ 20 %` de margen por lado); splash `1152×1152` con todo el dibujo dentro de un círculo central de `768 px`; iOS `AppIcon` con fondo sólido opaco sin esquinas redondeadas. Generación sin añadir dependencias al proyecto.
- **Tipografía:** **Inter** empaquetada localmente en web (`.woff2`) y móvil (`.ttf`), sin CDN externos, con `tabular-nums` en cifras.
- **Paleta y contraste:** verde y crema actuales, amarillo del logo (`#F0B020`) como acento pero **prohibido como texto sobre fondos claros**; borde de campos `#768A7B` (`≥ 3:1` contra blanco y crema).
- **Isotipo en menú verde:** sobre contenedor claro mientras no exista variante clara transparente.
- **Login web:** pantalla independiente, sin menú lateral ni título de dashboard.
- **Fechas:** formato `DD/MM/AAAA` mediante campo controlado en web y conversión a `YYYY-MM-DD` hacia la API.
- **Confirmación:** `"Desactivar acceso"` requiere confirmación explícita.
- **Entrega y dependencias:** 3 PRs (identidad y tokens, panel web, app móvil); prohibido agregar dependencias npm/pub sin aprobación previa.
- **Fuera de alcance:** regla del último dueño y error de consulta en Producción.

### Preguntas abiertas

Ninguna pendiente. Implementación entregada en los PRs [#41](https://github.com/Camilo868/KIPEGG/pull/41), [#42](https://github.com/Camilo868/KIPEGG/pull/42) y [#43](https://github.com/Camilo868/KIPEGG/pull/43), con evidencia ejecutada en [docs/evidencias/US-21/](../evidencias/US-21/README.md); pendiente revisión y merge en orden #41 → #42 → #43.
