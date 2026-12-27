# OUT-12 — Identidad visual consistente y usabilidad mejorada en web y móvil

Los usuarios de KipEgg —operadores (`OPERATOR`) en el galpón y administradores/dueños (`ADMIN`/`OWNER`) en escritorio— necesitan reconocer la aplicación de inmediato y operar con claridad visual en pantallas de distintos tamaños. Hoy el panel web usa una inicial `"K"` en `.brand-mark` sin `admin/public/`, y la app móvil no declara `assets/` en `pubspec.yaml` ni muestra la marca de forma consistente, además de carecer de un formato de fechas uniforme (`DD/MM/AAAA`), un borde de campos con contraste suficiente y una pantalla de inicio de sesión independiente en web.

**Hipótesis.** Si integramos el logo oficial de KipEgg desde `design/brand/` (propuesta 01) junto con tokens visuales compartidos (paleta verde bosque, crema, acento amarillo del logo restringido, borde de campos `≥ 3:1` y tipografía **Inter** local), un login web independiente, fechas controladas en formato `DD/MM/AAAA`, confirmación explícita al desactivar accesos y mejoras de ergonomía/responsive en React y Flutter, reduciremos fricción visual y errores de interpretación sin alterar reglas de negocio ni contratos de la API.

## Resultado esperado

Como `OPERATOR`, `ADMIN` u `OWNER`, queremos una experiencia visual consistente con la marca KipEgg (logo oficial, paleta, contraste y tipografía **Inter** local coherentes, navegación clara y estados visibles) para reconocer la aplicación de inmediato, reducir fricción en tareas frecuentes y mejorar la legibilidad en campo y escritorio.

## Métrica

| Medida | Línea base | Meta y evidencia |
| --- | --- | --- |
| Cobertura de identidad de marca en superficies principales | 0 %. El panel web (`admin/src/App.jsx`) muestra `<span className="brand-mark">K</span>` y no existe `admin/public/`. La app móvil (`apps/mobile/pubspec.yaml`) no declara `assets/` y usa íconos de lanzador por defecto. | 100 % de superficies principales (sidebar y login web, favicon/`apple-touch-icon`, login/encabezado móvil, splash `1152×1152` con dibujo dentro de un círculo central de `768 px`, e íconos de lanzador Android con todo el dibujo dentro del círculo central de `66/108` (`≥ 20 %` de margen por lado) e iOS opaco sin esquinas redondeadas) usando derivados PNG de `design/brand/` sin redibujar el logo ni añadir dependencias. Evidencia: capturas antes/después en los PRs. |
| Contraste y accesibilidad básica | No auditado formalmente. El borde de campos actual (`#aebdb0`) tiene `1.96:1` sobre blanco (`< 3:1`). | Contraste mínimo WCAG AA: texto normal `≥ 4.5:1`, texto grande y bordes de campos/componentes UI `≥ 3:1` (`#768A7B`: `3.69:1` vs `#FFFFFF`, `3.36:1` vs `#F4F5ED`, `3.43:1` vs `#F8F7EF`). Amarillo `#F0B020` prohibido como texto sobre fondos claros (`1.92:1` vs `#FFFFFF`). Foco visible (`:focus-visible`) y `alt`/`aria-*` en web; `Semantics` y áreas táctiles `≥ 48 dp` en móvil. Evidencia: verificación de contraste y revisión de teclado/foco en PR. |
| Adaptabilidad sin overflow en viewports objetivo | Sin verificación documentada para `360×640`, `375×667`, `768×1024` y `1366×768`. El login web actualmente comparte shell con el menú lateral. | 0 errores de overflow o recorte en `360×640` y `375×667` (web y móvil), y en `768×1024` y `1366×768` (web). Login web independiente sin menú lateral ni título del dashboard. Evidencia: capturas en cada viewport y pruebas de widgets/UI. |
| Consistencia de fechas y acciones sensibles | Filtros `<input type="date">` sujetos al locale del navegador en web y selector sin garantía de `DD/MM/AAAA` en ambas apps. | 100 % de fechas visibles y filtros controlados en formato `DD/MM/AAAA` en web y móvil (enviando `YYYY-MM-DD` a la API), y `"Desactivar acceso"` ejecutado solo tras confirmación explícita. Evidencia: pruebas automatizadas de lógica/cliente y recorrido manual documentado en PR. |
| Regresión funcional y de CI | Suite base actual sin nuevas dependencias (`admin/test/operations.test.js`, `npm --prefix admin run build`, `flutter analyze`, `flutter test`, `ward.toml`). | 0 regresiones en pruebas de web/móvil y Ward CI en verde; 0 dependencias nuevas sin aprobación previa; 0 cambios en contratos REST, reglas de negocio o esquema PostgreSQL. Evidencia: enlaces a ejecuciones de CI en los 3 PRs. |

## Pruebas y evidencia alineadas (sin agregar dependencias nuevas)

- **Web (`admin/`):**
  - `node --test admin/test/*.test.js` (pruebas con `node:test` nativo: contratos de cliente en `operations.test.js` + pruebas unitarias del helper de fechas `DD/MM/AAAA` ↔ `YYYY-MM-DD`).
  - `npm --prefix admin run build` (compilación de Vite sin errores).
  - Verificación manual en navegador con capturas antes/después en `360×640`, `375×667`, `768×1024` y `1366×768` (login independiente, resumen/dashboard, reportes y una vista operativa incluyendo el diálogo de confirmación de `"Desactivar acceso"`), más comprobación de foco por teclado (`Tab` / `:focus-visible`).
  - *Restricción:* no se instalan librerías adicionales de testing UI (Playwright, Vitest, Testing Library, etc.) ni paquetes npm/pub sin consulta y aprobación previa.
- **Móvil (`apps/mobile/`):**
  - `flutter analyze` y `flutter test` (incluyendo pruebas de widgets sin overflow en `360×640` y `375×667`, presencia del logo y formato `DD/MM/AAAA`).
  - Capturas antes/después (login, inicio/workspace, registro de jornada e ícono de lanzador Android/iOS).
- **CI:** Ejecución de Ward CI (`ward.toml`) enlazada desde cada PR hacia `develop`.
- **Fuente de evidencia:** PRs de las 3 entregas de [US-21](https://github.com/Camilo868/KIPEGG/issues/40).
- **Fecha de revisión:** Al cerrar el tercer PR (app móvil) de [US-21](https://github.com/Camilo868/KIPEGG/issues/40).

## Riesgos y supuestos

- **Riesgo — Ausencia de SVG:** Los originales en `design/brand/` son rasterizados (JPEG/PNG de `1024×1024`). *Mitigación:* generar derivados PNG optimizados a resoluciones exactas (incluyendo densidades `@1x/@2x/@3x`) sin redibujar ni alterar el logo. **Excepción autorizada únicamente para favicons `16×16` y `32×32`:** isotipo simplificado (huevo + flecha, trazos gruesos, color sólido, sin gallina ni brillo) que llena casi todo el lienzo para preservar legibilidad en pestañas del navegador; no se modifica el logo en ninguna otra superficie.
- **Riesgo — Variante sobre fondo verde:** El isotipo transparente (`design/brand/isotipo-transparente.png`, renombrado desde `4.png` en PR 1) tiene trazos verde oscuro pensados para fondo claro. *Mitigación:* mientras no exista una versión clara con transparencia, mostrarlo sobre un contenedor claro.
- **Riesgo — Uso incorrecto del amarillo:** El amarillo del logo (`#F0B020`) no alcanza contraste legible sobre fondos claros (`1.92:1` vs `#FFFFFF`). *Mitigación:* prohibir su uso como color de texto sobre superficies claras; reservarlo para acentos gráficos, bordes decorativos o texto/ícono sobre verde oscuro (`5.21:1` vs `#294936`).
- **Riesgo — Recorte de íconos y splash en Android/iOS:** Si el isotipo ocupa demasiado del lienzo en Android, las máscaras adaptativas recortan la flecha y la cresta; en Android 12+ el splash circular puede recortar bordes fuera de `768 px` en un lienzo de `1152×1152`; en iOS, transparencia o esquinas redondeadas generan bordes negros o rechazo. *Mitigación:* en el ícono adaptativo Android todo el dibujo queda dentro del círculo central de `66/108` (`≥ 20 %` de margen por lado); en el splash `1152×1152` todo el dibujo queda dentro de un círculo central de `768 px`; en iOS se usa fondo sólido opaco sin esquinas redondeadas. Todos los derivados se generan sin añadir dependencias al proyecto.
- **Supuesto:** Se utiliza **Inter** empaquetada localmente en web y móvil (sin depender de CDN externos) y la entrega se divide en 3 PRs secuenciales (identidad y tokens, panel web, app móvil) sin agregar dependencias npm/pub sin aprobación.

## Issues o especificaciones relacionadas

- Issue principal: [US-21 — Integrar logo oficial y mejorar diseño UI/UX en admin y app móvil](https://github.com/Camilo868/KIPEGG/issues/40)
- Especificación SDD: [SPEC-21 — Identidad visual y mejoras UI/UX en web y móvil](../specs/SPEC-21-identidad-visual-y-ui-ux.md)
- Historias relacionadas: `#15` (US-13 — App móvil Flutter), `#16` (US-14 — Panel administrativo React), `#12` (US-10 — Dashboard operativo), `#20` (US-18 — Calidad y pruebas).
- Nota de numeración: en `docs/outcomes/` existen actualmente dos archivos con prefijo `OUT-11` (`OUT-11-auditoria-trazable-sin-secretos.md` y `OUT-11-gastos-trazables-y-costos-por-lote.md`). `OUT-12` queda aprobado como siguiente ID correlativo sin modificar los existentes.
