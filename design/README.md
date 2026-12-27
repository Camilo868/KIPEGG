# Identidad visual y tokens de KipEgg (`OUT-12` / `SPEC-21`)

Este directorio contiene los originales aprobados de marca (propuesta 01) y los tokens compartidos entre el panel web React (`admin/`) y la aplicación móvil Flutter (`apps/mobile/`).

## Originales en `design/brand/`

| Archivo | Formato | Uso |
| --- | --- | --- |
| `design/brand/1.jpeg` | JPEG RGB `1024×1024` | Logo completo (isotipo + wordmark `KipEgg`) sobre fondo claro |
| `design/brand/3.jpeg` | JPEG RGB `1024×1024` | Logo completo sobre fondo verde oscuro (referencia de marca) |
| `design/brand/isotipo-transparente.png` | PNG RGBA `1024×1024` | Isotipo maestro con transparencia (renombrado desde `4.png`) |

> No existe SVG. No redibujar ni alterar la geometría del logo; todos los derivados se generan como PNG optimizados desde estos originales. **Excepción única autorizada:** `admin/public/favicon-16x16.png` y `admin/public/favicon-32x32.png` usan un isotipo simplificado (huevo + flecha, trazos gruesos, color sólido, sin gallina ni brillo) que llena casi todo el lienzo para asegurar legibilidad en pestañas del navegador.

## Reglas de uso y contraste

- **Tokens compartidos:** ver [`design/tokens.json`](tokens.json).
- **Isotipo sobre fondo verde oscuro:** mientras no exista una versión clara con transparencia, renderizar `isotipo-64.png` / `isotipo.png` sobre un contenedor claro.
- **Amarillo `#F0B020`:** **prohibido como color de texto sobre fondos claros** (`1.92:1` vs `#FFFFFF`). Usar solo como acento gráfico, indicador decorativo, fondo con texto oscuro o elemento sobre `#294936` (`5.21:1`).
- **Borde de campos:** `#768A7B` (`3.69:1` vs `#FFFFFF`, `3.36:1` vs `#F4F5ED`, `3.43:1` vs `#F8F7EF`, cumpliendo WCAG AA `≥ 3:1`).
- **Ícono adaptativo Android:** todo el dibujo queda dentro del círculo central de `66/108` (`≤ 625.78 px` de diámetro en `1024×1024`) y con **`≥ 20 %` de margen por lado**.
- **Splash `1152×1152`:** todo el dibujo queda dentro de un círculo central de `768 px` de diámetro.
- **Ícono iOS:** PNG RGB opaco (`1024×1024`, fondo `#F4F5ED`), sin canal alfa ni esquinas redondeadas.

## Derivados generados en PR 1

Generados sin añadir dependencias al proyecto (`python3` + Pillow `12.1.1`):

### Web (`admin/public/`)
- `admin/public/brand/isotipo-64.png` (`64×64` RGBA)
- `admin/public/brand/logo-claro.png` (`394×512` RGB)
- `admin/public/favicon-32x32.png` (`32×32` RGBA — **excepción favicon**: huevo + flecha en zigzag, trazos gruesos, color sólido `#184830` / `#F0B020`, interior blanco, sin gallina ni brillo)
- `admin/public/favicon-16x16.png` (`16×16` RGBA — **excepción favicon**: huevo + flecha recta ascendente, trazos gruesos, color sólido `#184830` / `#F0B020`, interior blanco, sin gallina ni brillo)
- `admin/public/apple-touch-icon.png` (`180×180` RGB opaco `#F4F5ED`)

### Móvil (`apps/mobile/assets/brand/`)
- `apps/mobile/assets/brand/isotipo.png` (`512×512` RGBA)
- `apps/mobile/assets/brand/logo-claro.png` (`493×640` RGB)
- `apps/mobile/assets/brand/launcher-android-foreground.png` (`1024×1024` RGBA; diámetro máximo `617.18 px ≤ 625.78 px`, margen mínimo `23.54 % ≥ 20 %`)
- `apps/mobile/assets/brand/splash-1152.png` (`1152×1152` RGBA; diámetro máximo `759.96 px ≤ 768 px`, margen mínimo `21.09 %`)
- `apps/mobile/assets/brand/launcher-ios-1024.png` (`1024×1024` RGB opaco `#F4F5ED`, sin esquinas redondeadas)

## Tipografía Inter local

Origen: release oficial [`rsms/inter` v4.1](https://github.com/rsms/inter/releases/tag/v4.1) bajo licencia SIL Open Font License 1.1 (`OFL.txt` incluido en ambos directorios).

- Web: `admin/public/fonts/Inter-{Regular,Medium,SemiBold,Bold}.woff2` + `OFL.txt` (extraídos de `extras/woff-hinted/`).
- Móvil: `apps/mobile/assets/fonts/Inter-{Regular,Medium,SemiBold,Bold}.ttf` + `OFL.txt` (extraídos de `extras/ttf/`).

Sin uso de CDN externos. El cableado a `admin/index.html`, `admin/src/styles.css`, `apps/mobile/pubspec.yaml` y pantallas corresponde a los PR 2 y PR 3.
