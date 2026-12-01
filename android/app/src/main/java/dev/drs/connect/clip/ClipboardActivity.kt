package dev.drs.connect.clip

import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import dev.drs.connect.net.ConnState
import dev.drs.connect.net.DrsconnectHub
import dev.drs.connect.protocol.Outbound
import dev.drs.connect.service.DrsconnectService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Activity transparente sin UI. Android 10+ solo deja leer el portapapeles con foco,
 * por eso se espera a onWindowFocusChanged(true) antes de leer. Un solo envío por apertura.
 */
class ClipboardActivity : ComponentActivity() {
    private var handled = false

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || handled) return
        handled = true
        val cm = getSystemService(ClipboardManager::class.java)
        val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        if (text.isEmpty() || !Outbound.ClipboardPush.fits(text)) { pulse(false); finish(); return }

        if (DrsconnectHub.client == null) DrsconnectService.start(this)
        lifecycleScope.launch {
            val connected = DrsconnectHub.state.value == ConnState.Connected ||
                withTimeoutOrNull(3000) { DrsconnectHub.state.first { it == ConnState.Connected } } != null
            pulse(connected && DrsconnectHub.send(Outbound.ClipboardPush(text)))
            finish()
        }
    }

    private fun pulse(ok: Boolean) {
        val v: Vibrator = if (Build.VERSION.SDK_INT >= 31)
            getSystemService(VibratorManager::class.java).defaultVibrator
        else @Suppress("DEPRECATION") getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        val effect = if (ok) VibrationEffect.createOneShot(30, VibrationEffect.DEFAULT_AMPLITUDE)
        else VibrationEffect.createWaveform(longArrayOf(0, 40, 80, 40), -1)
        v.vibrate(effect)
    }

    override fun finish() { super.finish(); overridePendingTransition(0, 0) }
}
