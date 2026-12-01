package dev.drs.connect.ui

import androidx.compose.foundation.background
import androidx.compose.ui.res.stringResource
import dev.drs.connect.R
import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.drs.connect.net.DrsconnectHub
import dev.drs.connect.protocol.Button
import dev.drs.connect.protocol.Limits
import dev.drs.connect.protocol.Outbound
import dev.drs.connect.touchpad.PointerAccel
import dev.drs.connect.touchpad.PointerThrottle
import kotlin.math.abs

/** Una tecla del panel. `mod` marca un modificador "pegajoso" (se aplica a la siguiente tecla y se suelta). */
private data class Cap(val text: String?, @StringRes val res: Int, val key: String, val mod: Boolean = false)
private fun cap(text: String, key: String, mod: Boolean = false) = Cap(text, 0, key, mod)
private fun cap(@StringRes res: Int, key: String, mod: Boolean = false) = Cap(null, res, key, mod)

private enum class KeyPage(@StringRes val label: Int, val rows: List<List<Cap>>) {
    // Solo lo que el teclado del teléfono no tiene: nada de flechas, espacio ni borrar.
    KEYS(R.string.page_keys, listOf(
        listOf(cap("Esc", "Escape"), cap("Tab", "Tab"), cap("Ctrl", "ctrl", true), cap("Alt", "alt", true)),
        listOf(cap("Super", "super", true), cap("Shift", "shift", true), cap(R.string.key_del, "Delete"), cap(R.string.key_prtsc, "Print")),
        listOf(cap(R.string.key_home, "Home"), cap(R.string.key_end, "End"), cap(R.string.key_pgup, "Prior"), cap(R.string.key_pgdn, "Next")),
    )),
    FN(R.string.page_fn, listOf(
        listOf(cap("F1", "F1"), cap("F2", "F2"), cap("F3", "F3"), cap("F4", "F4")),
        listOf(cap("F5", "F5"), cap("F6", "F6"), cap("F7", "F7"), cap("F8", "F8")),
        listOf(cap("F9", "F9"), cap("F10", "F10"), cap("F11", "F11"), cap("F12", "F12")),
    )),
    SHORTCUTS(R.string.page_shortcuts, listOf(
        listOf(cap(R.string.sc_copy, "ctrl+c"), cap(R.string.sc_paste, "ctrl+v"), cap(R.string.sc_cut, "ctrl+x"), cap(R.string.sc_all, "ctrl+a")),
        listOf(cap(R.string.sc_undo, "ctrl+z"), cap(R.string.sc_redo, "ctrl+shift+z"), cap(R.string.sc_find, "ctrl+f"), cap(R.string.sc_save, "ctrl+s")),
        listOf(cap("Alt+Tab", "alt+Tab"), cap(R.string.action_close, "ctrl+w"), cap(R.string.sc_new, "ctrl+t"), cap("Super", "Super_L")),
    )),
    MEDIA(R.string.page_media, listOf(
        listOf(cap("⏮", "XF86AudioPrev"), cap("⏯", "XF86AudioPlay"), cap("⏭", "XF86AudioNext"), cap("Mute", "XF86AudioMute")),
        listOf(cap("Vol −", "XF86AudioLowerVolume"), cap("Vol +", "XF86AudioRaiseVolume"), cap(R.string.media_bright_down, "XF86MonBrightnessDown"), cap(R.string.media_bright_up, "XF86MonBrightnessUp")),
    )),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TouchpadScreen() {
    val colors = DrsconnectTheme.colors
    val type = DrsconnectTheme.typography
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val typing = WindowInsets.isImeVisible
    var text by remember { mutableStateOf("") }
    var page by remember { mutableStateOf(KeyPage.KEYS) }
    var mods by remember { mutableStateOf(setOf<String>()) }

    fun sendText() {
        val t = text.filterNot { it.isISOControl() }
        if (t.isNotEmpty()) DrsconnectHub.send(Outbound.TextType(t))
        text = ""
        focus.clearFocus(); keyboard?.hide() // al enviar, el teclado baja
    }

    fun press(cap: Cap) {
        if (cap.mod) { mods = if (cap.key in mods) mods - cap.key else mods + cap.key; return }
        val isCombo = '+' in cap.key || cap.key.startsWith("XF86")
        val key = if (mods.isEmpty() || isCombo) cap.key else (listOf("ctrl", "alt", "super", "shift").filter { it in mods } + cap.key).joinToString("+")
        mods = emptySet()
        try { DrsconnectHub.send(Outbound.KeyPress(key)) } catch (_: IllegalArgumentException) { /* combinación no permitida (ctrl+alt) */ }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Escribiendo: el panel sube con el teclado y el pad se oculta para dejar sitio.
        if (!typing) {
            SectionHeader(stringResource(R.string.tab_touchpad))
            Pad(Modifier.weight(1f).fillMaxWidth())
        } else {
            Spacer(Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyPage.entries.forEach { p ->
                DrsconnectChip(stringResource(p.label), onClick = { page = p }, selected = p == page, modifier = Modifier.weight(1f), horizontalPadding = 4.dp)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            page.rows.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { cap ->
                        DrsconnectChip(
                            label = cap.text ?: stringResource(cap.res), onClick = { press(cap) }, selected = cap.mod && cap.key in mods,
                            modifier = Modifier.weight(1f).height(48.dp), horizontalPadding = 4.dp,
                        )
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                text, { text = it.take(Limits.TEXT_TYPE_MAX_CHARS) }, singleLine = true, label = { Text(stringResource(R.string.type_label)) },
                shape = DrsconnectShapes.Pill, textStyle = type.body, colors = drsconnectFieldColors(),
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { sendText() }),
            )
            IconButton(onClick = { sendText() }) {
                Icon(Icons.AutoMirrored.Outlined.Send, stringResource(R.string.cd_send), tint = colors.fg)
            }
        }
    }
}

private class PadState {
    val throttle = PointerThrottle()
    var lastTapUp = 0L
}

@Composable
private fun Pad(modifier: Modifier) {
    val colors = DrsconnectTheme.colors
    val type = DrsconnectTheme.typography
    val slop = LocalViewConfiguration.current.touchSlop
    val st = remember { PadState() }
    Box(
        modifier
            .clip(DrsconnectShapes.Panel)
            .background(colors.surface1)
            .border(DrsconnectHairlineWidth, colors.hairline, DrsconnectShapes.Panel)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val t0 = down.uptimeMillis
                    val doubleTapDrag = t0 - st.lastTapUp < 300
                    var dragging = false
                    var moved = false
                    var maxPointers = 1
                    var totalMove = 0f
                    var scrollY = 0f; var scrollX = 0f
                    var lastT = t0
                    st.throttle.reset()
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Main)
                        val pressed = ev.changes.filter { it.pressed }
                        if (pressed.isEmpty()) { lastT = ev.changes.maxOf { it.uptimeMillis }; break }
                        maxPointers = maxOf(maxPointers, pressed.size)
                        val now = pressed[0].uptimeMillis
                        if (pressed.size >= 2) {
                            val dx = pressed.map { it.positionChange().x }.average().toFloat()
                            val dy = pressed.map { it.positionChange().y }.average().toFloat()
                            totalMove += abs(dx) + abs(dy)
                            scrollX += dx; scrollY += dy
                            val sy = (scrollY / SCROLL_STEP_PX).toInt(); val sx = (scrollX / SCROLL_STEP_PX).toInt()
                            if (sy != 0 || sx != 0) {
                                // desplazamiento natural: dedos hacia arriba -> dy positivo (rueda hacia abajo)
                                DrsconnectHub.send(Outbound.PointerScroll(-sx, -sy))
                                scrollY -= sy * SCROLL_STEP_PX; scrollX -= sx * SCROLL_STEP_PX
                            }
                        } else if (maxPointers == 1) {
                            val d = pressed[0].positionChange()
                            totalMove += d.getDistance()
                            if (totalMove > slop) moved = true
                            if (moved) {
                                if (doubleTapDrag && !dragging) { DrsconnectHub.send(Outbound.PointerDown(Button.LEFT)); dragging = true }
                                val gain = PointerAccel.gain(d.getDistance(), now - lastT)
                                st.throttle.offer(d.x * gain, d.y * gain, now)?.let { DrsconnectHub.send(Outbound.PointerMove(it.first, it.second)) }
                            }
                        }
                        lastT = now
                        ev.changes.forEach { if (it.positionChange() != androidx.compose.ui.geometry.Offset.Zero) it.consume() }
                    }
                    st.throttle.flush(lastT)?.let { DrsconnectHub.send(Outbound.PointerMove(it.first, it.second)) }
                    val dur = lastT - t0
                    when {
                        dragging -> { DrsconnectHub.send(Outbound.PointerUp(Button.LEFT)); st.lastTapUp = 0 }
                        maxPointers == 2 && totalMove < slop * 3 && dur < 300 -> {
                            DrsconnectHub.send(Outbound.PointerClick(Button.RIGHT)); st.lastTapUp = 0
                        }
                        maxPointers == 1 && !moved && dur < 250 -> {
                            DrsconnectHub.send(Outbound.PointerClick(Button.LEFT)); st.lastTapUp = lastT
                        }
                        else -> st.lastTapUp = 0
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(stringResource(R.string.pad_hint), style = type.label, color = colors.fg2)
    }
}

private const val SCROLL_STEP_PX = 24f
