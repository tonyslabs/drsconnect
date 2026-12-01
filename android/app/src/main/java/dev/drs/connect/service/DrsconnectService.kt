package dev.drs.connect.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import dev.drs.connect.BuildConfig
import dev.drs.connect.MainActivity
import dev.drs.connect.R
import dev.drs.connect.net.ConnState
import dev.drs.connect.net.Http
import dev.drs.connect.net.DrsconnectClient
import dev.drs.connect.net.DrsconnectHub
import dev.drs.connect.protocol.Inbound
import dev.drs.connect.protocol.Outbound
import dev.drs.connect.store.Prefs
import dev.drs.connect.store.TokenStore
import kotlinx.coroutines.*

class DrsconnectService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var client: DrsconnectClient? = null
    private val ring by lazy { RingController(AndroidRingBackend(this), scope).also { RingHub.controller = it } }
    private var netCb: ConnectivityManager.NetworkCallback? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel(this)
        val n = buildNotification(this, DrsconnectHub.state.value)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else startForeground(NOTIF_ID, n)

        if (client == null) start()
        return START_STICKY
    }

    private fun start() {
        val prefs = Prefs(this)
        val tokens = TokenStore(this)
        val cm = getSystemService(ConnectivityManager::class.java)
        val receiver = FileReceiver(this, { prefs.requireEndpoint() }, { tokens.load() })
        val c = DrsconnectClient(
            scope, Http.base,
            endpoint = { prefs.requireEndpoint() },
            token = { tokens.load() },
            hello = { val b = battery(); Outbound.Hello(prefs.deviceName, b.first, b.second, BuildConfig.VERSION_NAME) },
            hasNetwork = {
                val caps = cm.getNetworkCapabilities(cm.activeNetwork)
                caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            },
            onInbound = { m ->
                when (m) {
                    is Inbound.Ring -> ring.set(m.on)
                    is Inbound.FileOffer -> scope.launch(Dispatchers.IO) { receiver.receive(m) }
                    else -> {}
                }
            },
        )
        client = c
        DrsconnectHub.client = c
        c.start()

        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { c.kick() }
        }
        netCb = cb
        cm.registerDefaultNetworkCallback(cb)

        // notificación persistente refleja el estado
        scope.launch {
            DrsconnectHub.state.collect { st ->
                getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(this@DrsconnectService, st))
            }
        }
        // batería: cada 60 s y cuando cambia el nivel/carga
        scope.launch {
            var last: Pair<Int, Boolean>? = null
            var tick = 0
            while (isActive) {
                val b = battery()
                if (b != last || tick % 6 == 0) { c.send(Outbound.Battery(b.first, b.second)); last = b }
                tick++
                delay(10_000)
            }
        }
    }

    private fun battery(): Pair<Int, Boolean> {
        val i = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val st = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else 0
        val charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        return pct to charging
    }

    override fun onDestroy() {
        netCb?.let { runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) } }
        runCatching { ring.stop() }; RingHub.controller = null
        client?.stop(); client = null; DrsconnectHub.client = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "drsconnect_service"
        const val NOTIF_ID = 1

        fun ensureChannel(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, ctx.getString(R.string.notif_conn_channel), NotificationManager.IMPORTANCE_LOW).apply {
                        setShowBadge(false)
                    },
                )
            }
        }

        fun buildNotification(ctx: Context, st: ConnState): Notification {
            val text = when (st) {
                ConnState.Connected -> ctx.getString(R.string.notif_connected)
                ConnState.Connecting, ConnState.Reconnecting -> ctx.getString(R.string.notif_reconnecting)
                ConnState.NoRoute -> ctx.getString(R.string.status_no_route)
                ConnState.Unauthorized -> ctx.getString(R.string.status_unauthorized)
                ConnState.Idle -> ctx.getString(R.string.notif_idle)
            }
            val pi = PendingIntent.getActivity(
                ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_tile)
                .setContentTitle(ctx.getString(R.string.app_name))
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(pi)
                .build()
        }

        fun start(ctx: Context) {
            try {
                ctx.startForegroundService(Intent(ctx, DrsconnectService::class.java))
            } catch (e: Exception) { /* arranque en segundo plano no permitido: se reintenta al abrir la app */ }
        }

        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, DrsconnectService::class.java)) }
    }
}
