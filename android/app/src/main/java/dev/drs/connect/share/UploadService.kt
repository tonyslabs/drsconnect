package dev.drs.connect.share

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import dev.drs.connect.R
import dev.drs.connect.net.DrsconnectHub
import dev.drs.connect.protocol.Outbound
import dev.drs.connect.store.Prefs
import dev.drs.connect.store.TokenStore
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface UploadState {
    data object Idle : UploadState
    data class Running(val index: Int, val total: Int, val name: String, val fraction: Float) : UploadState
    data class Done(val ok: Int, val failed: Int) : UploadState
}

object UploadHub {
    val state: StateFlow<UploadState> get() = _state
    internal val _state = MutableStateFlow<UploadState>(UploadState.Idle)
}

class UploadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var pending = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        val n = notif(getString(R.string.upload_sending), 0, true)
        if (Build.VERSION.SDK_INT >= 29) startForeground(NID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(NID, n)

        val uris = ArrayList<Uri>()
        intent?.clipData?.let { cd -> for (i in 0 until cd.itemCount) cd.getItemAt(i).uri?.let { uris.add(it) } }
        if (uris.isEmpty()) { finishIfIdle(); return START_NOT_STICKY }
        pending++
        scope.launch { mutex.withLock { run(uris) }; pending--; finishIfIdle() }
        return START_NOT_STICKY
    }

    private suspend fun run(uris: List<Uri>) {
        val prefs = Prefs(this); val token = TokenStore(this).load()
        var ok = 0; var failed = 0
        val nm = getSystemService(NotificationManager::class.java)
        for ((i, uri) in uris.withIndex()) {
            if (token == null) { failed++; continue }
            val name = Uploader.meta(contentResolver, uri).name
            UploadHub._state.value = UploadState.Running(i + 1, uris.size, name, 0f)
            var lastTick = 0L
            val r = Uploader.upload(contentResolver, uri, prefs.requireEndpoint(), token) { sent, total ->
                val now = System.currentTimeMillis()
                if (now - lastTick > 250) {
                    lastTick = now
                    val f = if (total > 0) (sent.toFloat() / total).coerceIn(0f, 1f) else 0f
                    UploadHub._state.value = UploadState.Running(i + 1, uris.size, name, f)
                    nm.notify(NID, notif("${i + 1}/${uris.size} · $name", (f * 100).toInt(), total <= 0))
                }
            }
            if (r.isSuccess) ok++ else failed++
        }
        UploadHub._state.value = UploadState.Done(ok, failed)
        nm.notify(NID + 1, doneNotif(ok, failed))
    }

    private fun finishIfIdle() {
        if (pending <= 0) stopForeground(STOP_FOREGROUND_REMOVE).also { stopSelf() }
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CH) == null)
            nm.createNotificationChannel(NotificationChannel(CH, getString(R.string.upload_channel), NotificationManager.IMPORTANCE_LOW))
    }

    private fun notif(text: String, pct: Int, indeterminate: Boolean): Notification =
        Notification.Builder(this, CH).setSmallIcon(R.drawable.ic_tile).setContentTitle(getString(R.string.app_name))
            .setContentText(text).setOngoing(true).setOnlyAlertOnce(true)
            .setProgress(100, pct, indeterminate).build()

    private fun doneNotif(ok: Int, failed: Int): Notification =
        Notification.Builder(this, CH).setSmallIcon(R.drawable.ic_tile).setContentTitle(getString(R.string.app_name))
            .setContentText(if (failed == 0) getString(R.string.upload_done, ok) else getString(R.string.upload_failed, failed))
            .setAutoCancel(true).setTimeoutAfter(5000).build()

    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    companion object {
        private const val CH = "drsconnect_upload"
        private const val NID = 2

        fun start(ctx: Context, forward: Intent) { ctx.startForegroundService(forward) }
    }
}
