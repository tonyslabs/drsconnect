package dev.drs.connect.net

import dev.drs.connect.protocol.IdGen
import dev.drs.connect.protocol.Inbound
import dev.drs.connect.protocol.Outbound
import dev.drs.connect.protocol.Wire
import dev.drs.connect.store.Endpoint
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

sealed interface ConnState {
    data object Idle : ConnState          // sin emparejar / apagado
    data object Connecting : ConnState    // primer intento
    data object Connected : ConnState
    data object Reconnecting : ConnState  // spinner sin texto en la UI
    data object NoRoute : ConnState       // sin red o varios intentos fallidos
    data object Unauthorized : ConnState  // token rechazado (revocado)
}

data class HostInfo(val host: String, val version: String)

/** Punto único de acceso al socket para servicios y UI. Nunca loguea contenido. */
object DrsconnectHub {
    val state: StateFlow<ConnState> get() = _state
    val host: StateFlow<HostInfo?> get() = _host
    internal val _state = MutableStateFlow<ConnState>(ConnState.Idle)
    internal val _host = MutableStateFlow<HostInfo?>(null)
    @Volatile var client: DrsconnectClient? = null

    fun send(msg: Outbound): Boolean = client?.send(msg) ?: false
}

class DrsconnectClient(
    private val scope: CoroutineScope,
    private val http: OkHttpClient,
    private val endpoint: () -> Endpoint,
    private val token: () -> String?,
    private val hello: () -> Outbound.Hello,
    private val hasNetwork: () -> Boolean,
    private val onInbound: (Inbound) -> Unit = {},
) {
    private val backoff = Backoff()
    private val kickCh = Channel<Unit>(Channel.CONFLATED)
    @Volatile private var ws: WebSocket? = null
    @Volatile private var open = false
    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch { loop() }
    }

    fun stop() {
        job?.cancel(); job = null
        ws?.close(1000, null); ws = null; open = false
        DrsconnectHub._state.value = ConnState.Idle
        DrsconnectHub._host.value = null
    }

    /** Despierta el backoff (p. ej. volvió la red) y reintenta ya. */
    fun kick() { backoff.reset(); kickCh.trySend(Unit) }

    fun send(msg: Outbound): Boolean {
        val s = ws ?: return false
        if (!open) return false
        if (msg is Outbound.PointerMove && s.queueSize() > 128 * 1024) return true // descarta si hay cola
        return s.send(Wire.encode(msg, IdGen.next()))
    }

    private suspend fun loop() {
        var failures = 0
        var everOpened = false
        while (currentCoroutineContext().isActive) {
            val tok = token()
            if (tok == null) {
                DrsconnectHub._state.value = ConnState.Idle
                kickCh.receive(); continue
            }
            DrsconnectHub._state.value =
                if (!hasNetwork()) ConnState.NoRoute
                else if (everOpened || failures > 0) ConnState.Reconnecting else ConnState.Connecting

            var unauthorized = false
            if (hasNetwork()) {
                val closed = CompletableDeferred<Int?>()
                var opened = false
                val ep = endpoint()
                val req = Request.Builder()
                    .url("http://${ep.host}:${ep.port}/v1/ws")
                    .header("Authorization", "Bearer $tok")
                    .build()
                val socket = http.newWebSocket(req, object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        opened = true; open = true
                        backoff.reset()
                        DrsconnectHub._state.value = ConnState.Connected
                        webSocket.send(Wire.encode(hello(), IdGen.next()))
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        val m = Wire.decode(text)
                        if (m is Inbound.HelloAck) DrsconnectHub._host.value = HostInfo(m.host, m.version)
                        else if (m != null) try { onInbound(m) } catch (_: Exception) {}
                    }

                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        webSocket.close(1000, null)
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { closed.complete(null) }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        closed.complete(response?.code)
                    }
                })
                ws = socket
                val code = try { closed.await() } catch (e: CancellationException) { socket.cancel(); throw e }
                open = false; ws = null
                if (opened) { everOpened = true; failures = 0 } else failures++
                if (code == 401 || code == 403) unauthorized = true
                DrsconnectHub._host.value = null
            }

            DrsconnectHub._state.value = when {
                unauthorized -> ConnState.Unauthorized
                !hasNetwork() || failures >= 3 -> ConnState.NoRoute
                else -> ConnState.Reconnecting
            }
            val wait = if (unauthorized) 30_000L else backoff.nextDelayMs()
            withTimeoutOrNull(wait) { kickCh.receive() }
        }
    }
}

object Http {
    val base: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }
    val upload: OkHttpClient by lazy {
        base.newBuilder().pingInterval(0, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS).build()
    }
}
