# drsconnect · Design Tokens y Componentes (Android)

Sistema de diseño monocromo derivado del escritorio para Jetpack Compose + Material 3 (`dev.drs.connect.ui`).

---

## Principios

- **Oscuro primero**: `#0A0A0C` es el esquema principal; existe esquema claro espejo (`DrsconnectTheme(darkTheme = false)`).
- **Selección y acción primaria por inversión**: fondo `fg`, texto `onFg`, radio píldora (`999dp`).
- **Acento único (`#F2242E`)**: reservado exclusivamente para señal real (cámara en vivo, error real, punto de aviso). Nunca decorativo.
- **Superficies planas**: sin degradados, sin sombras, sin Dynamic Color (`dynamicColor = false` siempre), `tonalElevation = 0.dp` en `Surface`, `Card`, `NavigationBar` y `ModalBottomSheet`.
- **Interacción discreta**: sin borde de foco (`focusedAlpha = 0f`), ripple suave (`~0.08`), transiciones de estado de `70 ms` y animaciones de `120–180 ms` con `CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)`.
- **Espera silenciosa**: toda carga o espera usa el spinner dot-matrix 3×3 (`Spinner()` / `DotMatrixSpinner()`), sin texto.
- **Tono de textos**: humano, técnico y corto. Sin enlaces sueltos ni botones chillones.

---

## Tokens de color

Acceso recomendado dentro de `DrsconnectTheme`: `DrsconnectTheme.colors.<token>`.
Para referencias estáticas en esquema oscuro: `DrsconnectColors.<Token>` y `res/values/colors.xml`.

| Token (`DrsconnectPalette`) | Oscuro (principal) | Claro (espejo) | Uso |
| :--- | :--- | :--- | :--- |
| `bg` | `#0A0A0C` | `#F5F5F7` | Fondo base de pantalla |
| `fg` | `#F5F5F7` | `#0A0A0C` | Texto principal / fondo invertido |
| `onFg` | `#0A0A0C` | `#F5F5F7` | Texto sobre superficie invertida |
| `fg2` | `#A3F5F5F7` (64%) | `#A30A0A0C` (64%) | Texto secundario, detalles, estado neutral |
| `fg3` | `#70F5F5F7` (44%) | `#700A0A0C` (44%) | Micro-encabezados, placeholders, deshabilitado |
| `surface1` (`s-1`) | `#0DFFFFFF` (5%) | `#0D0A0A0C` (5%) | Tarjetas, filas, botones secundarios, inputs en reposo |
| `surface2` (`s-2`) | `#17FFFFFF` (9%) | `#170A0A0C` (9%) | Hover/pulsación de `s-1`, input con foco |
| `hairline` | `#24FFFFFF` (14%) | `#240A0A0C` (14%) | Bordes y separadores de `1dp` |
| `panelGlass` | `#B80A0A0C` (72%) | `#B8F5F5F7` (72%) | Vidrio de paneles, hojas y diálogos |
| `track` | `#1AFFFFFF` (10%) | `#1A0A0A0C` (10%) | Fondo de barras de progreso/batería (`2dp`) |
| `accent` | `#F2242E` | `#F2242E` | Señal real: cámara en vivo, error, alerta |

> **Nota de compatibilidad**: `DrsconnectColors.Surface` (`#161618`) corresponde a `s-1` compuesto opaco sobre `#0A0A0C` para mantener legibles diálogos/hojas heredados hasta que migren a `DrsconnectPanel` / `DrsconnectTheme.colors`.

---

## Tipografía

Fuentes en `app/src/main/res/font/`:
- `DrsconnectMono`: `jetbrains_mono_regular` (400), `jetbrains_mono_medium` (500), `jetbrains_mono_bold` (700). **Única familia de UI**, siempre con `fontFeatureSettings = "tnum"`.
- `DrsconnectDoto`: `doto_bold` (700). **Regla estricta**: solo `>= 24sp` y solo para cifras efímeras/hero (batería `%`, código de emparejamiento, contadores). Nunca en palabras ni por debajo de `24sp`.

| Token (`DrsconnectTheme.typography`) | Familia | Tamaño / Peso | Line height | Tracking | Uso |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `micro` | JetBrains Mono | `10sp` / 500 | `14sp` | `+0.08em` | Micro-encabezados de sección (en MAYÚSCULAS) |
| `label` | JetBrains Mono | `11sp` / 500 | `15sp` | `0` | Botones, chips, subtítulos/detalles de tarjeta |
| `body` | JetBrains Mono | `13sp` / 400 | `18sp` | `0` | Cuerpo general e inputs |
| `title` | JetBrains Mono | `15sp` / 500 | `20sp` | `0` | Títulos de tarjeta, panel y pantalla |
| `heroS` | Doto | `24sp` / 700 | `28sp` | `0` | Cifras hero compactas (solo números) |
| `heroL` | Doto | `44sp` / 700 | `48sp` | `0` | Cifras hero principales: batería %, código 6 dígitos |

---

## Radios y bordes

Únicos tres radios permitidos (`DrsconnectShapes` / `DrsconnectRadius`):

- `Panel` = `20.dp` — paneles, hojas (`ModalBottomSheet`), diálogos, touchpad.
- `Card` = `12.dp` — tarjetas, tiles, filas.
- `Pill` = `999.dp` — píldoras, botones, chips, inputs, switches, barras de progreso.
- `DrsconnectHairlineWidth` = `1.dp` en color `hairline`.

---

## Movimiento (`DrsconnectMotion`)

- Curva única: `CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)`.
- `StateMs = 70` (`stateSpec()`): cambios de estado (hover, pulsación, color de punto/botón/switch).
- `FastMs = 120` (`fastSpec()`): desplazamiento del thumb del switch y micro-transiciones.
- `DefaultMs = 150` (`defaultSpec()`): barras de progreso/batería y cambios de vista.
- `SlowMs = 180` (`slowSpec()`): paneles y transiciones más amplias.
- Ripple global (`LocalRippleConfiguration`): `pressedAlpha = 0.08f`, `draggedAlpha = 0.08f`, `hoveredAlpha = 0.04f`, `focusedAlpha = 0f`.

---

## Componentes compartidos (`Components.kt`)

| Componente | Firma resumida | Descripción |
| :--- | :--- | :--- |
| `DrsconnectCard` | `(icon, title, subtitle?, subtitleColor, subtitleSlot?, action?, onAction, modifier, actionSlot?)` | Tarjeta de nodo/lista: icono + 2 líneas (`title` / `label` en `fg2`) + una sola acción discreta a la derecha. Fondo `s-1`, radio `12dp`, `hairline`. |
| `SecondaryButton` | `(label, onClick, modifier, enabled)` | Botón secundario píldora, alto `32dp`, fondo `s-1`, hover/press `s-2`, borde `hairline`, transición `70ms`. |
| `QuietAction` | `(label, onClick)` | Alias preservado de `SecondaryButton`. |
| `PrimaryButton` | `(label, onClick, modifier, enabled)` | Botón primario por inversión (`fg` / `onFg`), píldora, alto `36dp`, sin sombras. |
| `InvertedButton` | `(label, enabled, modifier, onClick)` | Alias preservado de `PrimaryButton`. |
| `DrsconnectSwitch` | `(checked, onCheckedChange, modifier, enabled)` | Switch plano monocromo (`36×20dp`, píldora). Activo por inversión (`fg`/`onFg`), inactivo en `s-1` + `hairline`. |
| `DrsconnectProgressBar` | `(progress, modifier, color, trackColor, height = 2.dp)` | Barra lisa de `2dp` con esquinas píldora (track blanco `10%`, fill `fg`). Solo progreso determinado. |
| `StatusDot` | `(tone = StatusDotTone.Neutral, modifier, size = 6.dp, contentDescription?)` | Punto de estado de `6dp`: `Neutral` (`fg2`), `Muted` (`fg3`), `Alert` (`#F2242E` solo señal viva/alerta). |
| `DotMatrixSpinner` | `(modifier, size = 15.dp, color)` | Spinner silencioso dot-matrix 3×3 con 4 puntos rotando (pasos de `80ms`, ciclo `640ms`), sin texto. |
| `Spinner` | `(modifier, size = 15.dp, color)` | Alias preservado de `DotMatrixSpinner`. |
| `SectionHeader` | `(title, modifier, trailing?)` | Micro-encabezado en mayúsculas (`10sp/500`, `+0.08em`, `fg3`) con semántica `heading()`. |
| `HeroMetric` | `(value, modifier, size = HeroMetricSize.Large, color)` | Cifra hero en Doto (`44sp` o `24sp`). Uso exclusivo para números. |
| `DrsconnectPanel` | `(modifier, glass = true, contentPadding, verticalArrangement, content)` | Contenedor de panel/hoja radio `20dp`, fondo `panelGlass` (72%) o `s-1`, borde `hairline`, elevación `0dp`. |
| `DrsconnectChip` | `(label, onClick, modifier, selected, enabled)` | Píldora de `32dp` (teclas, filtros, segmentos). Selección por inversión (`fg`/`onFg`). |
| `DrsconnectHairline` | `(modifier)` | Separador horizontal de `1dp` en color `hairline`. |
| `drsconnectFieldColors()` | `(): TextFieldColors` | Colores para `OutlinedTextField`: hairline estable sin borde de foco llamativo, `s-1 -> s-2` al enfocar, rojo solo en error. |
