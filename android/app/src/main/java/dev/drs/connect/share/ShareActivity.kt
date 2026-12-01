package dev.drs.connect.share

import android.content.ClipData
import androidx.compose.ui.res.stringResource
import dev.drs.connect.R
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.drs.connect.net.DrsconnectHub
import dev.drs.connect.protocol.Outbound
import dev.drs.connect.store.TokenStore
import dev.drs.connect.ui.DrsconnectPanel
import dev.drs.connect.ui.DrsconnectProgressBar
import dev.drs.connect.ui.DrsconnectTheme
import dev.drs.connect.ui.Spinner
import kotlinx.coroutines.delay

/** Receptor de compartir: sube en UploadService y muestra una hoja mínima que se cierra sola. */
class ShareActivity : ComponentActivity() {

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uris = ArrayList<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val u = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
                if (u != null) uris.add(u)
                else intent.getStringExtra(Intent.EXTRA_TEXT)?.let { t ->
                    // texto/enlace compartido: contrato existente clipboard.push (si cabe)
                    if (Outbound.ClipboardPush.fits(t)) DrsconnectHub.send(Outbound.ClipboardPush(t))
                    finish(); return
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val l = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                l?.let { uris.addAll(it) }
            }
        }
        if (uris.isEmpty() || TokenStore(this).load() == null) { finish(); return }

        UploadHub._state.value = UploadState.Idle
        val fwd = Intent(this, UploadService::class.java).apply {
            clipData = ClipData.newRawUri("files", uris.first()).also { cd -> uris.drop(1).forEach { cd.addItem(ClipData.Item(it)) } }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        UploadService.start(this, fwd)

        setContent {
            DrsconnectTheme {
                val colors = DrsconnectTheme.colors
                val type = DrsconnectTheme.typography
                val st by UploadHub.state.collectAsStateWithLifecycle()
                LaunchedEffect(st) {
                    if (st is UploadState.Done && (st as UploadState.Done).failed == 0) { delay(700); finish() }
                }
                Box(
                    Modifier.fillMaxSize().clickable { finish() },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    DrsconnectPanel(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(12.dp)
                            .clickable(enabled = false) {},
                        glass = true,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        when (val s = st) {
                            is UploadState.Running -> {
                                Text(s.name, style = type.title, color = colors.fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${s.index}/${s.total}", style = type.label, color = colors.fg2)
                                DrsconnectProgressBar(progress = s.fraction)
                            }
                            is UploadState.Done -> {
                                Text(
                                    if (s.failed == 0) stringResource(R.string.share_sent) else stringResource(R.string.share_failed),
                                    style = type.title,
                                    color = colors.fg,
                                )
                                Text(
                                    if (s.failed == 0) stringResource(R.string.share_ok_count, s.ok) else stringResource(R.string.share_err_count, s.failed),
                                    style = type.label,
                                    color = if (s.failed == 0) colors.fg2 else colors.accent,
                                )
                            }
                            UploadState.Idle -> {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Spinner()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
