package dev.drs.connect.ui

import android.content.Context
import androidx.compose.ui.res.stringResource
import dev.drs.connect.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.drs.connect.net.ConnState
import dev.drs.connect.net.DrsconnectHub
import dev.drs.connect.net.PairApi
import dev.drs.connect.net.PairResult
import dev.drs.connect.service.DrsconnectService
import dev.drs.connect.store.Endpoint
import dev.drs.connect.store.Prefs
import dev.drs.connect.store.TokenStore
import kotlinx.coroutines.launch

@Composable
fun NodesScreen(paired: Boolean, onPairedChange: (Boolean) -> Unit, onPaired: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(stringResource(R.string.tab_nodes))
        if (!paired) PairCard(onPaired) else HostCard(onUnpair = { onPairedChange(false) })
    }
}

@Composable
private fun HostCard(onUnpair: () -> Unit) {
    val ctx = LocalContext.current
    val colors = DrsconnectTheme.colors
    val st by DrsconnectHub.state.collectAsStateWithLifecycle()
    val host by DrsconnectHub.host.collectAsStateWithLifecycle()
    val title = host?.host ?: stringResource(R.string.default_host_title)
    when (st) {
        ConnState.Connected -> DrsconnectCard(
            icon = Icons.Outlined.Computer,
            title = title,
            subtitleSlot = {
                HostStatusSubtitle(
                    tone = StatusDotTone.Neutral,
                    text = host?.version?.let { stringResource(R.string.node_connected_version, it) } ?: stringResource(R.string.node_connected),
                    color = colors.fg2,
                )
            },
            action = stringResource(R.string.action_unpair),
            onAction = { unpair(ctx); onUnpair() },
        )
        ConnState.Connecting, ConnState.Reconnecting -> DrsconnectCard(
            icon = Icons.Outlined.Computer,
            title = title,
            subtitleSlot = { Spinner() },
            action = stringResource(R.string.action_unpair),
            onAction = { unpair(ctx); onUnpair() },
        )
        ConnState.NoRoute -> DrsconnectCard(
            icon = Icons.Outlined.Computer,
            title = title,
            subtitleSlot = {
                HostStatusSubtitle(
                    tone = StatusDotTone.Alert,
                    text = stringResource(R.string.status_no_route),
                    color = colors.accent,
                )
            },
            action = stringResource(R.string.action_unpair),
            onAction = { unpair(ctx); onUnpair() },
        )
        ConnState.Unauthorized -> DrsconnectCard(
            icon = Icons.Outlined.Computer,
            title = title,
            subtitleSlot = {
                HostStatusSubtitle(
                    tone = StatusDotTone.Alert,
                    text = stringResource(R.string.status_unauthorized),
                    color = colors.accent,
                )
            },
            action = stringResource(R.string.action_unpair),
            onAction = { unpair(ctx); onUnpair() },
        )
        ConnState.Idle -> DrsconnectCard(
            icon = Icons.Outlined.Computer,
            title = title,
            subtitleSlot = {
                HostStatusSubtitle(
                    tone = StatusDotTone.Muted,
                    text = stringResource(R.string.node_idle),
                    color = colors.fg2,
                )
            },
            action = stringResource(R.string.action_connect),
            onAction = { DrsconnectService.start(ctx) },
        )
    }
}

@Composable
private fun HostStatusSubtitle(tone: StatusDotTone, text: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        StatusDot(tone = tone)
        Text(
            text = text,
            style = DrsconnectTheme.typography.label,
            color = color,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun unpair(ctx: Context) {
    TokenStore(ctx).clear(); Prefs(ctx).enabled = false; DrsconnectService.stop(ctx)
}

@Composable
private fun PairCard(onPaired: () -> Unit) {
    val ctx = LocalContext.current
    val colors = DrsconnectTheme.colors
    val type = DrsconnectTheme.typography
    val prefs = remember { Prefs(ctx) }
    val scope = rememberCoroutineScope()
    var addr by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(DrsconnectShapes.Card)
            .background(colors.surface1)
            .border(DrsconnectHairlineWidth, colors.hairline, DrsconnectShapes.Card)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Link, null, Modifier.size(20.dp), tint = colors.fg)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.pair_title), style = type.title, color = colors.fg)
                Text(stringResource(R.string.pair_hint), style = type.label, color = colors.fg2)
            }
        }
        OutlinedTextField(
            addr, { addr = it }, label = { Text(stringResource(R.string.pair_addr_label)) },
            placeholder = { Text(stringResource(R.string.pair_addr_placeholder)) }, singleLine = true, shape = DrsconnectShapes.Pill,
            textStyle = type.body, colors = drsconnectFieldColors(), modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        OutlinedTextField(
            code, { code = it.filter(Char::isDigit).take(6) }, label = { Text(stringResource(R.string.pair_code_label)) },
            singleLine = true, shape = DrsconnectShapes.Pill, textStyle = type.body, colors = drsconnectFieldColors(),
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            isError = error != null, supportingText = error?.let { { Text(it, style = type.label, color = colors.accent) } },
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            InvertedButton(stringResource(R.string.pair_button), enabled = !busy && code.length == 6) {
                val ep = Endpoint.parse(addr)
                if (ep == null) { error = ctx.getString(if (addr.isBlank()) R.string.pair_err_enter_addr else R.string.pair_err_addr); return@InvertedButton }
                busy = true; error = null
                scope.launch {
                    when (val r = PairApi.pair(ep, code, prefs.deviceName)) {
                        is PairResult.Ok -> {
                            prefs.endpoint = ep; TokenStore(ctx).save(r.token); prefs.enabled = true
                            DrsconnectService.start(ctx); onPaired()
                        }
                        PairResult.BadCode -> error = ctx.getString(R.string.pair_err_code)
                        PairResult.Forbidden -> error = ctx.getString(R.string.pair_err_forbidden)
                        is PairResult.Failed -> error = r.message(ctx)
                    }
                    busy = false
                }
            }
            if (busy) Spinner()
        }
    }
}
