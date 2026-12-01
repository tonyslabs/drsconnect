package dev.drs.connect.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.VibrationEffect
import android.os.Vibrator
import dev.drs.connect.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Acceso a hardware del timbre; se sustituye en pruebas. */
interface RingBackend {
    fun start()
    fun stop()
}

/** Estado de sonido compartido con la UI y el botón Silenciar. */
object RingHub {
    val ringing: StateFlow<Boolean> get() = _ringing
    internal val _ringing = MutableStateFlow(false)
    @Volatile var controller: RingController? = null
}

/** Idempotente: on repetido no duplica; se apaga solo a los [timeoutMs]. */
class RingController(
    private val backend: RingBackend,
    private val scope: CoroutineScope,
    private val timeoutMs: Long = 5 * 60_000L,
) {
    private var timer: Job? = null
    private val lock = Any()

    val isRinging: Boolean get() = RingHub._ringing.value

    fun set(on: Boolean) { if (on) start() else stop() }

    fun start() = synchronized(lock) {
        if (RingHub._ringing.value) return
        RingHub._ringing.value = true
        try { backend.start() } catch (_: Exception) {}
        timer = scope.launch { delay(timeoutMs); stop() }
    }

    fun stop() = synchronized(lock) {
        if (!RingHub._ringing.value) return
        RingHub._ringing.value = false
        timer?.cancel(); timer = null
        try { backend.stop() } catch (_: Exception) {}
    }
}

class RingStopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { RingHub.controller?.stop() }
}

class AndroidRingBackend(private val ctx: Context) : RingBackend {
    private var player: MediaPlayer? = null
    private var savedVolume: Int? = null
    private val audio get() = ctx.getSystemService(AudioManager::class.java)
    private val nm get() = ctx.getSystemService(NotificationManager::class.java)

    override fun start() {
        val am = audio
        savedVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
        try { am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0) } catch (_: Exception) {}

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val uri = RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        player = MediaPlayer().apply {
            setAudioAttributes(attrs)
            setDataSource(ctx, uri)
            isLooping = true
            prepare()
            start()
        }
        val vib = ctx.getSystemService(Vibrator::class.java)
        @Suppress("DEPRECATION")
        vib?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 400), 0), attrs)

        ensureChannel(ctx)
        nm.notify(NOTIF_ID, notification())
    }

    override fun stop() {
        try { player?.stop() } catch (_: Exception) {}
        try { player?.release() } catch (_: Exception) {}
        player = null
        ctx.getSystemService(Vibrator::class.java)?.cancel()
        savedVolume?.let { try { audio.setStreamVolume(AudioManager.STREAM_ALARM, it, 0) } catch (_: Exception) {} }
        savedVolume = null
        nm.cancel(NOTIF_ID)
    }

    private fun notification(): Notification {
        val stop = PendingIntent.getBroadcast(
            ctx, 0, Intent(ctx, RingStopReceiver::class.java).setPackage(ctx.packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(ctx.getString(R.string.ring_title))
            .setOngoing(true).setCategory(Notification.CATEGORY_ALARM)
            .addAction(Notification.Action.Builder(null, ctx.getString(R.string.action_silence), stop).build())
            .build()
    }

    companion object {
        const val CHANNEL = "drsconnect_ring"
        const val NOTIF_ID = 3
        fun ensureChannel(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, ctx.getString(R.string.ring_channel), NotificationManager.IMPORTANCE_HIGH).apply {
                        setSound(null, null); enableVibration(false)
                    },
                )
            }
        }
    }
}
