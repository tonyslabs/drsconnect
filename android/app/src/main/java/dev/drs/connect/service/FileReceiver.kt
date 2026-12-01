package dev.drs.connect.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import dev.drs.connect.R
import dev.drs.connect.net.Http
import dev.drs.connect.protocol.Inbound
import dev.drs.connect.store.Endpoint
import dev.drs.connect.store.Prefs
import dev.drs.connect.util.FileRules
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

object ReceiveHub {
    val last: StateFlow<String?> get() = _last
    internal val _last = MutableStateFlow<String?>(null)
}

/** Descarga lo que el escritorio ofrece con file.offer. Lo invoca el servicio en primer plano (sobrevive a pantalla apagada). */
class FileReceiver(private val ctx: Context, private val endpoint: () -> Endpoint, private val token: () -> String?) {
    private val mutex = Mutex()
    private val seen = HashSet<String>()
    private val nm get() = ctx.getSystemService(NotificationManager::class.java)

    suspend fun receive(o: Inbound.FileOffer) {
        synchronized(seen) { if (!seen.add(o.id)) return }
        mutex.withLock {
            ensureChannels()
            val progressId = PROGRESS_ID
            try {
                if (o.size > FileRules.MAX_BYTES) throw IOException("más de 2 GiB")
                val tok = token() ?: throw IOException("sin token")
                val ep = endpoint()
                val url = HttpUrl.Builder().scheme("http").host(ep.host).port(ep.port)
                    .addPathSegment("v1").addPathSegment("outbox").addPathSegment(o.id).build()
                val req = Request.Builder().url(url).header("Authorization", "Bearer $tok").build()
                Http.upload.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IOException("http ${resp.code}")
                    val body = resp.body ?: throw IOException("sin cuerpo")
                    val sink = openSink(o.name)
                    var ok = false
                    try {
                        val md = MessageDigest.getInstance("SHA-256")
                        var total = 0L
                        var lastNotif = 0L
                        val buf = ByteArray(64 * 1024)
                        body.byteStream().use { ins ->
                            while (true) {
                                val n = ins.read(buf)
                                if (n < 0) break
                                total += n
                                if (total > o.size || total > FileRules.MAX_BYTES) throw IOException("excede el tamaño ofrecido")
                                md.update(buf, 0, n); sink.out.write(buf, 0, n)
                                val now = System.currentTimeMillis()
                                if (now - lastNotif > 500) { lastNotif = now; nm.notify(progressId, progress(o, total)) }
                            }
                        }
                        sink.out.flush()
                        if (total != o.size) throw IOException("tamaño incompleto")
                        val hex = md.digest().joinToString("") { "%02x".format(it) }
                        if (!FileRules.shaMatches(hex, o.sha256)) throw IOException("sha256 no coincide")
                        ok = true
                    } finally {
                        runCatching { sink.out.close() }
                        if (ok) sink.commit() else sink.discard()
                    }
                    nm.cancel(progressId)
                    Prefs(ctx).lastReceived = sink.finalName
                    ReceiveHub._last.value = sink.finalName
                    nm.notify(RESULT_BASE + counter.incrementAndGet() % 1000, done(sink.finalName, o.size, sink.openUri))
                }
            } catch (e: Exception) {
                nm.cancel(progressId)
                synchronized(seen) { seen.remove(o.id) }
                nm.notify(RESULT_BASE + counter.incrementAndGet() % 1000, failed(o.name))
            }
        }
    }

    private class Sink(
        val out: OutputStream, val finalName: String, val openUri: Uri?,
        val commit: () -> Unit, val discard: () -> Unit,
    )

    private fun openSink(rawName: String): Sink =
        if (Build.VERSION.SDK_INT >= 29) mediaStoreSink(rawName) else legacySink(rawName)

    private fun mediaStoreSink(rawName: String): Sink {
        val cr = ctx.contentResolver
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val rel = "${Environment.DIRECTORY_DOWNLOADS}/drsconnect"
        fun exists(n: String): Boolean =
            cr.query(
                collection, arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
                arrayOf(n, "$rel%"), null,
            )?.use { it.count > 0 } ?: false
        val name = FileRules.uniqueName(rawName, ::exists)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.RELATIVE_PATH, rel)
            mime(name)?.let { put(MediaStore.MediaColumns.MIME_TYPE, it) }
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = cr.insert(collection, values) ?: throw IOException("MediaStore")
        val out = cr.openOutputStream(uri) ?: throw IOException("MediaStore")
        return Sink(
            out, name, uri,
            commit = {
                cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            },
            discard = { runCatching { cr.delete(uri, null, null) } },
        )
    }

    private fun legacySink(rawName: String): Sink {
        val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "drsconnect").apply { mkdirs() }
        val name = FileRules.uniqueName(rawName) { File(dir, it).exists() || File(dir, "$it.part").exists() }
        val part = File(dir, "$name.part")
        val dest = File(dir, name)
        return Sink(
            part.outputStream(), name, null,
            commit = { if (!part.renameTo(dest)) { part.delete(); throw IOException("rename") } },
            discard = { part.delete() },
        )
    }

    private fun mime(name: String): String? =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())

    private fun progress(o: Inbound.FileOffer, done: Long): Notification {
        val pct = if (o.size > 0) (done * 100 / o.size).toInt() else 0
        return Notification.Builder(ctx, CH_PROGRESS).setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(ctx.getString(R.string.recv_progress_title)).setContentText("${o.name} · ${FileRules.formatSize(o.size)}")
            .setOngoing(true).setOnlyAlertOnce(true).setProgress(100, pct, o.size <= 0).build()
    }

    private fun done(name: String, size: Long, uri: Uri?): Notification {
        val b = Notification.Builder(ctx, CH_RESULT).setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(ctx.getString(R.string.recv_result_title)).setContentText("$name · ${FileRules.formatSize(size)}")
            .setAutoCancel(true)
        if (uri != null) {
            val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime(name) ?: "*/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            b.setContentIntent(PendingIntent.getActivity(ctx, counter.incrementAndGet(), view, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
        return b.build()
    }

    private fun failed(name: String): Notification =
        Notification.Builder(ctx, CH_RESULT).setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(ctx.getString(R.string.recv_result_title)).setContentText(ctx.getString(R.string.recv_failed, name)).setAutoCancel(true).build()

    private fun ensureChannels() {
        if (nm.getNotificationChannel(CH_PROGRESS) == null)
            nm.createNotificationChannel(NotificationChannel(CH_PROGRESS, ctx.getString(R.string.recv_channel_progress), NotificationManager.IMPORTANCE_LOW))
        if (nm.getNotificationChannel(CH_RESULT) == null)
            nm.createNotificationChannel(NotificationChannel(CH_RESULT, ctx.getString(R.string.recv_channel_result), NotificationManager.IMPORTANCE_DEFAULT))
    }

    private companion object {
        const val CH_PROGRESS = "drsconnect_recv_progress"
        const val CH_RESULT = "drsconnect_recv_result"
        const val PROGRESS_ID = 2
        const val RESULT_BASE = 4000
        val counter = AtomicInteger()
    }
}
