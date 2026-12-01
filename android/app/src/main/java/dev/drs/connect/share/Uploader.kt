package dev.drs.connect.share

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import dev.drs.connect.net.Http
import dev.drs.connect.store.Endpoint
import dev.drs.connect.util.Sha256
import kotlinx.coroutines.delay
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source
import java.io.IOException

object Uploader {
    data class Meta(val name: String, val size: Long)

    fun meta(cr: ContentResolver, uri: Uri): Meta {
        var name: String? = null
        var size = -1L
        try {
            cr.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0) name = c.getString(ni)
                    if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                }
            }
        } catch (_: Exception) {}
        val n = (name ?: uri.lastPathSegment ?: "archivo").replace('/', '_').replace('\u0000', '_').ifBlank { "archivo" }
        return Meta(n, size)
    }

    fun url(ep: Endpoint, name: String, sha: String): HttpUrl =
        HttpUrl.Builder().scheme("http").host(ep.host).port(ep.port)
            .addPathSegment("v1").addPathSegment("files").addPathSegment(name)
            .addQueryParameter("sha256", sha).build()

    /**
     * Hash en streaming y luego PUT en streaming (dos pasadas por el archivo; nada en memoria).
     * [onProgress] recibe bytes enviados del PUT. Reintenta 3 veces con 1, 2 s.
     */
    suspend fun upload(
        cr: ContentResolver, uri: Uri, ep: Endpoint, token: String,
        onProgress: (sent: Long, total: Long) -> Unit,
    ): Result<Unit> {
        val meta = meta(cr, uri)
        val sha = try {
            cr.openInputStream(uri)!!.use { Sha256.hex(it) }
        } catch (e: Exception) { return Result.failure(e) }

        var last: Throwable = IOException("sin intento")
        for (attempt in 0 until 3) {
            if (attempt > 0) delay(1000L shl (attempt - 1))
            try {
                val body = object : RequestBody() {
                    override fun contentType() = "application/octet-stream".toMediaType()
                    override fun contentLength() = meta.size
                    override fun writeTo(sink: BufferedSink) {
                        cr.openInputStream(uri)!!.use { ins ->
                            val src = ins.source()
                            var sent = 0L
                            while (true) {
                                val n = src.read(sink.buffer, 64 * 1024)
                                if (n < 0) break
                                sent += n
                                sink.emitCompleteSegments()
                                onProgress(sent, meta.size)
                            }
                        }
                    }
                }
                val req = Request.Builder().url(url(ep, meta.name, sha)).put(body)
                    .header("Authorization", "Bearer $token").build()
                val code = Http.upload.newCall(req).execute().use { it.code }
                if (code == 201) return Result.success(Unit)
                last = IOException("http $code")
                if (code in 400..499 && code != 408 && code != 429) break // no reintentar errores del cliente
            } catch (e: Exception) { last = e }
        }
        return Result.failure(last)
    }
}
