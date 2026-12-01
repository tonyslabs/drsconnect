package dev.drs.connect.ui

import android.Manifest
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import dev.drs.connect.R
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.drs.connect.service.ReceiveHub
import dev.drs.connect.service.RingHub
import dev.drs.connect.store.Prefs

fun notificationAccessGranted(ctx: Context): Boolean =
    Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners")?.contains(ctx.packageName) == true

fun batteryUnrestricted(ctx: Context): Boolean =
    ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)

fun postNotificationsGranted(ctx: Context): Boolean =
    Build.VERSION.SDK_INT < 33 ||
        ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED

@Composable
fun SystemScreen(refreshKey: Int) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var muted by remember { mutableStateOf(prefs.muted) }
    var showMuted by remember { mutableStateOf(false) }
    var bump by remember { mutableIntStateOf(0) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { bump++ }

    key(refreshKey, bump) {
        val nAccess = notificationAccessGranted(ctx)
        val bat = batteryUnrestricted(ctx)
        val post = postNotificationsGranted(ctx)
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeader(stringResource(R.string.tab_system))
            val ringing by RingHub.ringing.collectAsState()
            val lastRecv by ReceiveHub.last.collectAsState()
            val lastName = lastRecv ?: prefs.lastReceived
            if (ringing) DrsconnectCard(
                Icons.Outlined.NotificationsActive, stringResource(R.string.sys_ringing), stringResource(R.string.sys_ringing_sub),
                action = stringResource(R.string.action_silence), onAction = { RingHub.controller?.stop() },
            )
            if (lastName != null) DrsconnectCard(
                Icons.Outlined.Download, stringResource(R.string.sys_last_received), lastName,
            )
            DrsconnectCard(
                Icons.Outlined.Notifications, stringResource(R.string.sys_notif_access),
                if (nAccess) stringResource(R.string.sys_granted) else stringResource(R.string.sys_notif_needed),
                action = if (nAccess) stringResource(R.string.action_settings) else stringResource(R.string.action_grant),
                onAction = { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
            )
            DrsconnectCard(
                Icons.Outlined.BatteryChargingFull, stringResource(R.string.sys_battery),
                if (bat) stringResource(R.string.sys_active) else stringResource(R.string.sys_battery_hint),
                action = if (bat) null else stringResource(R.string.action_allow),
                onAction = {
                    val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
                    try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {
                        ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                },
            )
            if (Build.VERSION.SDK_INT >= 33) DrsconnectCard(
                Icons.Outlined.NotificationsActive, stringResource(R.string.sys_alerts),
                if (post) stringResource(R.string.sys_granted) else stringResource(R.string.sys_alerts_hint),
                action = if (post) null else stringResource(R.string.action_grant),
                onAction = { permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
            )
            DrsconnectCard(
                Icons.Outlined.NotificationsOff, stringResource(R.string.sys_muted),
                if (muted.isEmpty()) stringResource(R.string.sys_none) else pluralStringResource(R.plurals.sys_muted_count, muted.size, muted.size),
                action = stringResource(R.string.action_edit), onAction = { showMuted = true },
            )
        }
    }
    if (showMuted) MutedDialog(muted, onChange = { muted = it; prefs.muted = it }, onClose = { showMuted = false })
}

@Composable
private fun MutedDialog(muted: Set<String>, onChange: (Set<String>) -> Unit, onClose: () -> Unit) {
    val colors = DrsconnectTheme.colors
    val type = DrsconnectTheme.typography
    var input by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onClose) {
        DrsconnectPanel(
            modifier = Modifier.fillMaxWidth(),
            glass = true,
        ) {
            Text(stringResource(R.string.sys_muted), style = type.title, color = colors.fg)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    input, { input = it.trim() }, label = { Text(stringResource(R.string.muted_pkg_label)) }, singleLine = true,
                    shape = DrsconnectShapes.Pill, textStyle = type.body, colors = drsconnectFieldColors(),
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { if (input.isNotBlank()) { onChange(muted + input); input = "" } }) {
                    Icon(Icons.Outlined.Add, stringResource(R.string.cd_add), tint = colors.fg)
                }
            }
            LazyColumn(Modifier.heightIn(max = 280.dp)) {
                items(muted.sorted()) { pkg ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            pkg,
                            Modifier.weight(1f),
                            style = type.label,
                            color = colors.fg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        IconButton(onClick = { onChange(muted - pkg) }) {
                            Icon(Icons.Outlined.Close, stringResource(R.string.cd_remove), tint = colors.fg2)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { QuietAction(stringResource(R.string.action_close), onClose) }
        }
    }
}
