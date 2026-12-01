package dev.drs.connect.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalAbsoluteTonalElevation
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.drs.connect.R

/**
 * Paleta estática del esquema oscuro (principal) y alias heredados de la API pública.
 * Para respetar también el esquema claro en pantallas nuevas, lee [DrsconnectTheme.colors].
 */
object DrsconnectColors {
    val Bg = Color(0xFF0A0A0C)
    val Fg = Color(0xFFF5F5F7)
    val OnFg = Color(0xFF0A0A0C)
    val Fg2 = Color(0xA3F5F5F7)         // #F5F5F7 al 64%
    val Fg3 = Color(0x70F5F5F7)         // #F5F5F7 al 44%
    val Surface1 = Color(0x0DFFFFFF)    // #FFFFFF al 5%
    val Surface2 = Color(0x17FFFFFF)    // #FFFFFF al 9%
    val Hairline = Color(0x24FFFFFF)    // #FFFFFF al 14%
    val PanelGlass = Color(0xB80A0A0C)  // #0A0A0C al 72%
    val Track = Color(0x1AFFFFFF)       // #FFFFFF al 10%
    val Accent = Color(0xFFF2242E)      // único acento: solo señal real (cámara en vivo, error, alerta)

    // Alias de compatibilidad con las pantallas existentes
    val Surface = Color(0xFF161618)     // s-1 opaco sobre Bg (legible incluso en hojas/diálogos heredados)
    val Outline = Hairline
    val Text = Fg
    val Muted = Fg2
}

@Immutable
data class DrsconnectPalette(
    val isDark: Boolean,
    val bg: Color,
    val fg: Color,
    val onFg: Color,
    val fg2: Color,
    val fg3: Color,
    val surface1: Color,
    val surface2: Color,
    val surface1Opaque: Color,
    val surface2Opaque: Color,
    val hairline: Color,
    val panelGlass: Color,
    val track: Color,
    val accent: Color,
    val onAccent: Color,
)

val DrsconnectDarkPalette = DrsconnectPalette(
    isDark = true,
    bg = Color(0xFF0A0A0C),
    fg = Color(0xFFF5F5F7),
    onFg = Color(0xFF0A0A0C),
    fg2 = Color(0xA3F5F5F7),
    fg3 = Color(0x70F5F5F7),
    surface1 = Color(0x0DFFFFFF),
    surface2 = Color(0x17FFFFFF),
    surface1Opaque = Color(0xFF161618),
    surface2Opaque = Color(0xFF202022),
    hairline = Color(0x24FFFFFF),
    panelGlass = Color(0xB80A0A0C),
    track = Color(0x1AFFFFFF),
    accent = Color(0xFFF2242E),
    onAccent = Color(0xFFF5F5F7),
)

val DrsconnectLightPalette = DrsconnectPalette(
    isDark = false,
    bg = Color(0xFFF5F5F7),
    fg = Color(0xFF0A0A0C),
    onFg = Color(0xFFF5F5F7),
    fg2 = Color(0xA30A0A0C),
    fg3 = Color(0x700A0A0C),
    surface1 = Color(0x0D0A0A0C),
    surface2 = Color(0x170A0A0C),
    surface1Opaque = Color(0xFFE9E9EC),
    surface2Opaque = Color(0xFFE0E0E3),
    hairline = Color(0x240A0A0C),
    panelGlass = Color(0xB8F5F5F7),
    track = Color(0x1A0A0A0C),
    accent = Color(0xFFF2242E),
    onAccent = Color(0xFFF5F5F7),
)

/** Únicos tres radios permitidos en toda la interfaz. */
object DrsconnectRadius {
    val Panel: Dp = 20.dp
    val Card: Dp = 12.dp
    val Pill: Dp = 999.dp
}

val DrsconnectHairlineWidth: Dp = 1.dp

object DrsconnectShapes {
    val Panel = RoundedCornerShape(DrsconnectRadius.Panel)
    val Card = RoundedCornerShape(DrsconnectRadius.Card)
    val Pill = RoundedCornerShape(DrsconnectRadius.Pill)
}

/** Tiempos y curva de animación del sistema. */
object DrsconnectMotion {
    val Easing: Easing = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)
    const val StateMs: Int = 70
    const val FastMs: Int = 120
    const val DefaultMs: Int = 150
    const val SlowMs: Int = 180

    fun <T> stateSpec(): TweenSpec<T> = tween(durationMillis = StateMs, easing = Easing)
    fun <T> fastSpec(): TweenSpec<T> = tween(durationMillis = FastMs, easing = Easing)
    fun <T> defaultSpec(): TweenSpec<T> = tween(durationMillis = DefaultMs, easing = Easing)
    fun <T> slowSpec(): TweenSpec<T> = tween(durationMillis = SlowMs, easing = Easing)
}

/** Única familia tipográfica de UI (números tabulares vía tnum). */
val DrsconnectMono = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

/**
 * Familia display SOLO para cifras efímeras/hero >=24sp (batería %, código de emparejamiento, contadores).
 * Prohibida en palabras o por debajo de 24sp.
 */
val DrsconnectDoto = FontFamily(
    Font(R.font.doto_bold, FontWeight.Bold),
)

@Immutable
data class DrsconnectTypography(
    val micro: TextStyle,
    val label: TextStyle,
    val body: TextStyle,
    val title: TextStyle,
    /** Solo cifras hero >=24sp (44sp Doto 700). Nunca palabras. */
    val heroL: TextStyle,
    /** Solo cifras hero >=24sp (24sp Doto 700). Nunca palabras. */
    val heroS: TextStyle,
)

private const val TABULAR_NUMS = "tnum"

val DrsconnectTypeScale = DrsconnectTypography(
    micro = TextStyle(
        fontFamily = DrsconnectMono,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.08.em,
        fontFeatureSettings = TABULAR_NUMS,
    ),
    label = TextStyle(
        fontFamily = DrsconnectMono,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontFeatureSettings = TABULAR_NUMS,
    ),
    body = TextStyle(
        fontFamily = DrsconnectMono,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = TABULAR_NUMS,
    ),
    title = TextStyle(
        fontFamily = DrsconnectMono,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = TABULAR_NUMS,
    ),
    heroL = TextStyle(
        fontFamily = DrsconnectDoto,
        fontWeight = FontWeight.Bold,
        fontSize = 44.sp,
        lineHeight = 48.sp,
        fontFeatureSettings = TABULAR_NUMS,
    ),
    heroS = TextStyle(
        fontFamily = DrsconnectDoto,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 28.sp,
        fontFeatureSettings = TABULAR_NUMS,
    ),
)

private val DrsconnectMaterialTypography = Typography(
    displayLarge = DrsconnectTypeScale.heroL,
    displayMedium = DrsconnectTypeScale.heroS,
    displaySmall = DrsconnectTypeScale.heroS,
    headlineLarge = DrsconnectTypeScale.title,
    headlineMedium = DrsconnectTypeScale.title,
    headlineSmall = DrsconnectTypeScale.title,
    titleLarge = DrsconnectTypeScale.title,
    titleMedium = DrsconnectTypeScale.title,
    titleSmall = DrsconnectTypeScale.body.copy(fontWeight = FontWeight.Medium),
    bodyLarge = DrsconnectTypeScale.body,
    bodyMedium = DrsconnectTypeScale.body,
    bodySmall = DrsconnectTypeScale.label,
    labelLarge = DrsconnectTypeScale.label,
    labelMedium = DrsconnectTypeScale.label,
    labelSmall = DrsconnectTypeScale.micro,
)

private val DrsconnectMaterialShapes = Shapes(
    extraSmall = DrsconnectShapes.Card,
    small = DrsconnectShapes.Card,
    medium = DrsconnectShapes.Card,
    large = DrsconnectShapes.Panel,
    extraLarge = DrsconnectShapes.Panel,
)

private fun DrsconnectPalette.toColorScheme(): ColorScheme = if (isDark) {
    darkColorScheme(
        primary = fg,
        onPrimary = onFg,
        primaryContainer = surface2Opaque,
        onPrimaryContainer = fg,
        inversePrimary = onFg,
        secondary = fg,
        onSecondary = onFg,
        secondaryContainer = surface1Opaque,
        onSecondaryContainer = fg,
        tertiary = fg2,
        onTertiary = onFg,
        background = bg,
        onBackground = fg,
        surface = bg,
        onSurface = fg,
        surfaceVariant = surface1Opaque,
        onSurfaceVariant = fg2,
        surfaceTint = bg, // idéntico a surface: tonalElevation nunca tiñe la superficie
        inverseSurface = fg,
        inverseOnSurface = onFg,
        surfaceContainerLowest = bg,
        surfaceContainerLow = surface1Opaque,
        surfaceContainer = surface1Opaque,
        surfaceContainerHigh = surface2Opaque,
        surfaceContainerHighest = surface2Opaque,
        outline = hairline,
        outlineVariant = hairline,
        error = accent,
        onError = onAccent,
        errorContainer = accent.copy(alpha = 0.16f),
        onErrorContainer = fg,
        scrim = Color(0xB80A0A0C),
    )
} else {
    lightColorScheme(
        primary = fg,
        onPrimary = onFg,
        primaryContainer = surface2Opaque,
        onPrimaryContainer = fg,
        inversePrimary = onFg,
        secondary = fg,
        onSecondary = onFg,
        secondaryContainer = surface1Opaque,
        onSecondaryContainer = fg,
        tertiary = fg2,
        onTertiary = onFg,
        background = bg,
        onBackground = fg,
        surface = bg,
        onSurface = fg,
        surfaceVariant = surface1Opaque,
        onSurfaceVariant = fg2,
        surfaceTint = bg, // idéntico a surface: tonalElevation nunca tiñe la superficie
        inverseSurface = fg,
        inverseOnSurface = onFg,
        surfaceContainerLowest = bg,
        surfaceContainerLow = surface1Opaque,
        surfaceContainer = surface1Opaque,
        surfaceContainerHigh = surface2Opaque,
        surfaceContainerHighest = surface2Opaque,
        outline = hairline,
        outlineVariant = hairline,
        error = accent,
        onError = onAccent,
        errorContainer = accent.copy(alpha = 0.14f),
        onErrorContainer = fg,
        scrim = Color(0x700A0A0C),
    )
}

val LocalDrsconnectColors = staticCompositionLocalOf { DrsconnectDarkPalette }
val LocalDrsconnectTypography = staticCompositionLocalOf { DrsconnectTypeScale }

/** Punto de acceso a los tokens activos de drsconnect dentro de [DrsconnectTheme]. */
object DrsconnectTheme {
    val colors: DrsconnectPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalDrsconnectColors.current

    val typography: DrsconnectTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalDrsconnectTypography.current

    val shapes: DrsconnectShapes
        get() = DrsconnectShapes

    val motion: DrsconnectMotion
        get() = DrsconnectMotion
}

/**
 * Tema raíz de drsconnect.
 * Oscuro por defecto (esquema principal), sin Dynamic Color (`dynamicColor = false` siempre),
 * sin degradados ni sombras, tonalElevation a 0dp, ripple suave (~0.08) y sin borde de foco.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DrsconnectTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val palette = if (darkTheme) DrsconnectDarkPalette else DrsconnectLightPalette
    val colorScheme = palette.toColorScheme()
    val rippleConfig = RippleConfiguration(
        color = Color.Unspecified, // hereda LocalContentColor (funciona también en superficies invertidas)
        rippleAlpha = RippleAlpha(
            draggedAlpha = 0.08f,
            focusedAlpha = 0f, // sin borde/halo de foco
            hoveredAlpha = 0.04f,
            pressedAlpha = 0.08f,
        ),
    )
    val selectionColors = TextSelectionColors(
        handleColor = palette.fg,
        backgroundColor = palette.fg.copy(alpha = 0.16f),
    )

    MaterialTheme(
        colorScheme = colorScheme,
        typography = DrsconnectMaterialTypography,
        shapes = DrsconnectMaterialShapes,
    ) {
        CompositionLocalProvider(
            LocalDrsconnectColors provides palette,
            LocalDrsconnectTypography provides DrsconnectTypeScale,
            LocalContentColor provides palette.fg,
            LocalAbsoluteTonalElevation provides 0.dp,
            LocalRippleConfiguration provides rippleConfig,
            LocalTextSelectionColors provides selectionColors,
            content = content,
        )
    }
}
