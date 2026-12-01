package dev.drs.connect.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Tarjeta de nodo/lista: icono + 2 líneas (título / detalle mono en fg-2) + UNA sola acción discreta a la derecha.
 * Fondo s-1, radio 12dp, borde hairline. [subtitleSlot] reemplaza la 2.ª línea (p. ej. [Spinner]).
 * [actionSlot] permite colocar un único control discreto (p. ej. [DrsconnectSwitch]) en lugar del botón textual.
 */
@Composable
fun DrsconnectCard(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    subtitleColor: Color = Color.Unspecified,
    subtitleSlot: (@Composable () -> Unit)? = null,
    action: String? = null,
    onAction: () -> Unit = {},
    modifier: Modifier = Modifier,
    actionSlot: (@Composable () -> Unit)? = null,
) {
    val colors = DrsconnectTheme.colors
    val type = DrsconnectTheme.typography
    val resolvedSubtitleColor = if (subtitleColor == Color.Unspecified) colors.fg2 else subtitleColor

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(DrsconnectShapes.Card)
            .background(colors.surface1)
            .border(DrsconnectHairlineWidth, colors.hairline, DrsconnectShapes.Card)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.fg,
            modifier = Modifier.size(20.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = type.title,
                color = colors.fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitleSlot != null) {
                Box(
                    modifier = Modifier.heightIn(min = 16.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    subtitleSlot()
                }
            } else if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = type.label,
                    color = resolvedSubtitleColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (actionSlot != null) {
            actionSlot()
        } else if (action != null) {
            SecondaryButton(label = action, onClick = onAction)
        }
    }
}

/**
 * Botón secundario discreto: píldora, alto 32dp, fondo s-1, hover/pulsación s-2, transición de estado de 70 ms.
 */
@Composable
fun SecondaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = DrsconnectTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()

    val containerColor by animateColorAsState(
        targetValue = if (enabled && (pressed || hovered)) colors.surface2 else colors.surface1,
        animationSpec = DrsconnectMotion.stateSpec(),
        label = "secondaryBtnBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (enabled) colors.fg else colors.fg3,
        animationSpec = DrsconnectMotion.stateSpec(),
        label = "secondaryBtnFg",
    )

    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Box(
            modifier = modifier
                .height(32.dp)
                .clip(DrsconnectShapes.Pill)
                .background(containerColor)
                .border(DrsconnectHairlineWidth, colors.hairline, DrsconnectShapes.Pill)
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                )
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = DrsconnectTheme.typography.label,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Alias preservado de la API existente para [SecondaryButton]. */
@Composable
fun QuietAction(label: String, onClick: () -> Unit) {
    SecondaryButton(label = label, onClick = onClick)
}

/**
 * Botón primario por inversión: fondo fg, texto sobre-fg, radio píldora, sin sombras ni color de acento.
 */
@Composable
fun PrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = DrsconnectTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()

    val containerColor by animateColorAsState(
        targetValue = when {
            !enabled -> colors.surface2
            pressed || hovered -> colors.fg.copy(alpha = 0.88f)
            else -> colors.fg
        },
        animationSpec = DrsconnectMotion.stateSpec(),
        label = "primaryBtnBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (enabled) colors.onFg else colors.fg3,
        animationSpec = DrsconnectMotion.stateSpec(),
        label = "primaryBtnFg",
    )

    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Box(
            modifier = modifier
                .height(36.dp)
                .clip(DrsconnectShapes.Pill)
                .background(containerColor)
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                )
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = DrsconnectTheme.typography.label,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Acción principal por inversión (firma preservada para las pantallas existentes). */
@Composable
fun InvertedButton(
    label: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    PrimaryButton(label = label, onClick = onClick, modifier = modifier, enabled = enabled)
}

/** Switch liso monocromo (activo = inversión fg/onFg; inactivo = s-1 + hairline). Sin sombras ni halos. */
@Composable
fun DrsconnectSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = DrsconnectTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val thumbProgress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = DrsconnectMotion.fastSpec(),
        label = "switchThumb",
    )
    val trackColor by animateColorAsState(
        targetValue = when {
            !enabled -> colors.surface1
            checked -> colors.fg
            else -> colors.surface1
        },
        animationSpec = DrsconnectMotion.stateSpec(),
        label = "switchTrack",
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked && enabled) Color.Transparent else colors.hairline,
        animationSpec = DrsconnectMotion.stateSpec(),
        label = "switchBorder",
    )
    val thumbColor by animateColorAsState(
        targetValue = when {
            !enabled -> colors.fg3
            checked -> colors.onFg
            else -> colors.fg2
        },
        animationSpec = DrsconnectMotion.stateSpec(),
        label = "switchThumbColor",
    )

    Box(
        modifier = modifier
            .size(width = 36.dp, height = 20.dp)
            .clip(DrsconnectShapes.Pill)
            .background(trackColor)
            .border(DrsconnectHairlineWidth, borderColor, DrsconnectShapes.Pill)
            .toggleable(
                value = checked,
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            ),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val inset = 3.dp.toPx()
            val radius = (size.height - inset * 2f) / 2f
            val startX = inset + radius
            val endX = size.width - inset - radius
            val cx = startX + (endX - startX) * thumbProgress
            drawCircle(
                color = thumbColor,
                radius = radius,
                center = Offset(cx, size.height / 2f),
            )
        }
    }
}

/**
 * Barra de progreso o batería lisa de 2dp con esquinas píldora (track blanco 10%, fill fg).
 * Para esperas indeterminadas usa siempre [Spinner] / [DotMatrixSpinner].
 */
@Composable
fun DrsconnectProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    trackColor: Color = Color.Unspecified,
    height: Dp = 2.dp,
) {
    val colors = DrsconnectTheme.colors
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = DrsconnectMotion.defaultSpec(),
        label = "progressFill",
    )
    val fill = if (color == Color.Unspecified) colors.fg else color
    val track = if (trackColor == Color.Unspecified) colors.track else trackColor

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val corner = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(
            color = track,
            cornerRadius = corner,
        )
        if (animated > 0f) {
            val fillWidth = (size.width * animated).coerceAtLeast(size.height).coerceAtMost(size.width)
            drawRoundRect(
                color = fill,
                size = Size(fillWidth, size.height),
                cornerRadius = corner,
            )
        }
    }
}

/** Semántica del punto de estado de 6dp. */
enum class StatusDotTone {
    /** Conectado / estable / neutral (gris fg-2). */
    Neutral,
    /** Inactivo / reposo atenuado (fg-3). */
    Muted,
    /** SOLO señal viva (p. ej. cámara en vivo) o alerta/error real (rojo #F2242E). */
    Alert,
}

/** Punto de estado de 6dp: gris para conectado/neutral, rojo SOLO para señal viva o alerta real. */
@Composable
fun StatusDot(
    tone: StatusDotTone = StatusDotTone.Neutral,
    modifier: Modifier = Modifier,
    size: Dp = 6.dp,
    contentDescription: String? = null,
) {
    val colors = DrsconnectTheme.colors
    val dotColor by animateColorAsState(
        targetValue = when (tone) {
            StatusDotTone.Neutral -> colors.fg2
            StatusDotTone.Muted -> colors.fg3
            StatusDotTone.Alert -> colors.accent
        },
        animationSpec = DrsconnectMotion.stateSpec(),
        label = "statusDotColor",
    )
    val semanticModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .size(size)
            .then(semanticModifier)
            .background(dotColor, CircleShape),
    )
}

// Perímetro horario de una matriz 3×3 (8 pasos × 80 ms = 640 ms por ciclo).
private val DOT_MATRIX_RING = arrayOf(
    0 to 0, 1 to 0, 2 to 0,
    2 to 1, 2 to 2, 1 to 2,
    0 to 2, 0 to 1,
)
private val DOT_MATRIX_TRAIL = floatArrayOf(1.0f, 0.72f, 0.44f, 0.22f)
private const val DOT_MATRIX_STEP_MS = 80L

/**
 * Spinner dot-matrix silencioso de 3×3 con 4 puntos rotando en pasos de 80 ms (ciclo 640 ms).
 * Indicador único para toda espera; siempre sin texto.
 */
@Composable
fun DotMatrixSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 15.dp,
    color: Color = Color.Unspecified,
) {
    val baseColor = if (color == Color.Unspecified) DrsconnectTheme.colors.fg2 else color
    var step by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(DOT_MATRIX_STEP_MS)
            step = (step + 1) % DOT_MATRIX_RING.size
        }
    }

    Canvas(modifier = modifier.size(size)) {
        val cell = this.size.minDimension / 3f
        val dotRadius = cell * 0.30f
        for (i in DOT_MATRIX_RING.indices) {
            val (col, row) = DOT_MATRIX_RING[i]
            val dist = (step - i + DOT_MATRIX_RING.size) % DOT_MATRIX_RING.size
            val alpha = if (dist < DOT_MATRIX_TRAIL.size) DOT_MATRIX_TRAIL[dist] else 0.08f
            drawCircle(
                color = baseColor.copy(alpha = baseColor.alpha * alpha),
                radius = dotRadius,
                center = Offset(col * cell + cell / 2f, row * cell + cell / 2f),
            )
        }
    }
}

/** Indicador de espera silencioso (firma preservada; renderiza [DotMatrixSpinner]). */
@Composable
fun Spinner(
    modifier: Modifier = Modifier,
    size: Dp = 15.dp,
    color: Color = Color.Unspecified,
) {
    DotMatrixSpinner(modifier = modifier, size = size, color = color)
}

/** Micro-encabezado de sección: 10sp/500 en mayúsculas, tracking +0.08em, fg-3. */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title.uppercase(Locale.getDefault()),
            style = DrsconnectTheme.typography.micro,
            color = DrsconnectTheme.colors.fg3,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trailing != null) trailing()
    }
}

enum class HeroMetricSize {
    /** 44sp Doto 700. */
    Large,
    /** 24sp Doto 700. */
    Small,
}

/**
 * Cifra efímera/hero en Doto (>=24sp).
 * REGLA: usar exclusivamente para números (batería %, código de emparejamiento, contadores).
 * Nunca en palabras ni por debajo de 24sp.
 */
@Composable
fun HeroMetric(
    value: String,
    modifier: Modifier = Modifier,
    size: HeroMetricSize = HeroMetricSize.Large,
    color: Color = Color.Unspecified,
) {
    val resolvedColor = if (color == Color.Unspecified) DrsconnectTheme.colors.fg else color
    val style = when (size) {
        HeroMetricSize.Large -> DrsconnectTheme.typography.heroL
        HeroMetricSize.Small -> DrsconnectTheme.typography.heroS
    }
    Text(
        text = value,
        style = style,
        color = resolvedColor,
        maxLines = 1,
        modifier = modifier,
    )
}

/**
 * Contenedor de panel/hoja con radio 20dp, borde hairline y elevación tonal 0dp.
 * [glass] usa el fondo de vidrio (72% opacidad) para diálogos y hojas flotantes; en falso usa s-1.
 */
@Composable
fun DrsconnectPanel(
    modifier: Modifier = Modifier,
    glass: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(12.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = DrsconnectTheme.colors
    val bg = if (glass) colors.panelGlass else colors.surface1
    Column(
        modifier = modifier
            .clip(DrsconnectShapes.Panel)
            .background(bg)
            .border(DrsconnectHairlineWidth, colors.hairline, DrsconnectShapes.Panel)
            .padding(contentPadding),
        verticalArrangement = verticalArrangement,
        content = content,
    )
}

/**
 * Píldora interactiva (teclas de touchpad, filtros, segmentos de navegación).
 * Selección por inversión (fg / onFg), alto 32dp, transición de estado de 70 ms.
 */
@Composable
fun DrsconnectChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    horizontalPadding: Dp = 14.dp,
) {
    val colors = DrsconnectTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()

    val containerColor by animateColorAsState(
        targetValue = when {
            selected -> if (pressed || hovered) colors.fg.copy(alpha = 0.88f) else colors.fg
            enabled && (pressed || hovered) -> colors.surface2
            else -> colors.surface1
        },
        animationSpec = DrsconnectMotion.stateSpec(),
        label = "chipBg",
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            !enabled -> colors.fg3
            selected -> colors.onFg
            else -> colors.fg
        },
        animationSpec = DrsconnectMotion.stateSpec(),
        label = "chipFg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) Color.Transparent else colors.hairline,
        animationSpec = DrsconnectMotion.stateSpec(),
        label = "chipBorder",
    )

    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Box(
            modifier = modifier
                .height(32.dp)
                .clip(DrsconnectShapes.Pill)
                .background(containerColor)
                .border(DrsconnectHairlineWidth, borderColor, DrsconnectShapes.Pill)
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                )
                .padding(horizontal = horizontalPadding),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = DrsconnectTheme.typography.label,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Separador horizontal de 1dp en tono hairline. */
@Composable
fun DrsconnectHairline(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(DrsconnectHairlineWidth)
            .background(DrsconnectTheme.colors.hairline),
    )
}

/**
 * Colores para campos de texto: sin borde de foco llamativo (hairline estable y cambio sutil s-1 -> s-2),
 * rojo acento únicamente en error real.
 */
@Composable
fun drsconnectFieldColors(): TextFieldColors {
    val colors = DrsconnectTheme.colors
    return OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.hairline,
        unfocusedBorderColor = colors.hairline,
        disabledBorderColor = colors.hairline.copy(alpha = 0.5f),
        errorBorderColor = colors.accent,
        focusedTextColor = colors.fg,
        unfocusedTextColor = colors.fg,
        disabledTextColor = colors.fg3,
        errorTextColor = colors.fg,
        cursorColor = colors.fg,
        errorCursorColor = colors.accent,
        focusedLabelColor = colors.fg2,
        unfocusedLabelColor = colors.fg3,
        disabledLabelColor = colors.fg3,
        errorLabelColor = colors.accent,
        focusedPlaceholderColor = colors.fg3,
        unfocusedPlaceholderColor = colors.fg3,
        focusedSupportingTextColor = colors.fg2,
        unfocusedSupportingTextColor = colors.fg2,
        errorSupportingTextColor = colors.accent,
        focusedContainerColor = colors.surface2,
        unfocusedContainerColor = colors.surface1,
        disabledContainerColor = colors.surface1,
        errorContainerColor = colors.surface1,
    )
}
