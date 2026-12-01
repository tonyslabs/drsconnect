package dev.drs.connect.net

import dev.drs.connect.store.Endpoint
import dev.drs.connect.R
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

sealed interface PairResult {
    data class Ok(val token: String) : PairResult
    data object BadCode : PairResult
    data object Forbidden : PairResult
    data class Failed(val reason: String) : PairResult {
        /** Causa real del fallo como (recurso, argumentos): en una línea y sin jerga. */
        fun messageSpec(): Pair<Int, List<String>> = when {
            reason == "SocketTimeoutException" || reason == "ConnectException" || reason == "NoRouteToHostException" ->
                R.string.pair_fail_unreachable to emptyList()
            reason == "UnknownHostException" -> R.string.pair_fail_dns to emptyList()
            reason == "http 429" -> R.string.pair_fail_rate to emptyList()
            reason.startsWith("http ") -> R.string.pair_fail_http to listOf(reason.removePrefix("http "))
            reason == "respuesta" -> R.string.pair_fail_response to emptyList()
            else -> R.string.pair_fail_network to listOf(reason)
        }

        fun message(ctx: Context): String = messageSpec().let { (res, args) -> ctx.getString(res, *args.toTypedArray()) }
    }
}

object PairApi {
    suspend fun pair(ep: Endpoint, code: String, name: String): PairResult = withContext(Dispatchers.IO) {
        try {
            val body = buildJsonObject { put("code", code); put("name", name) }.toString()
                .toRequestBody("application/json".toMediaType())
            val req = Request.Builder().url("http://${ep.host}:${ep.port}/v1/pair").post(body).build()
            Http.base.newCall(req).execute().use { r ->
                when (r.code) {
                    200 -> {
                        val t = Json.parseToJsonElement(r.body?.string().orEmpty())
                            .jsonObject["token"]?.jsonPrimitive?.contentOrNull
                        if (t.isNullOrEmpty()) PairResult.Failed("respuesta") else PairResult.Ok(t)
                    }
                    401 -> PairResult.BadCode
                    403 -> PairResult.Forbidden
                    else -> PairResult.Failed("http ${r.code}")
                }
            }
        } catch (e: Exception) {
            PairResult.Failed(e.javaClass.simpleName)
        }
    }
}
