package dev.drs.connect.touchpad

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** Aceleración suave: ganancia 1.0 a baja velocidad, hasta 2.5 con swipes rápidos. */
object PointerAccel {
    fun gain(distPx: Float, dtMs: Long): Float {
        val speed = distPx / maxOf(dtMs, 1L) // px/ms
        return 1f + min(speed * 0.6f, 1.5f)
    }
}

/**
 * Acumula deltas y los emite como máximo cada [intervalMs] (10 ms = ~100 Hz),
 * con tope ±[cap] por mensaje; el excedente se conserva para el siguiente.
 * Los restos fraccionarios se arrastran para no perder movimiento.
 */
class PointerThrottle(private val intervalMs: Long = 10, private val cap: Int = 200) {
    private var accX = 0f
    private var accY = 0f
    private var lastEmit = Long.MIN_VALUE / 2

    /** Devuelve (dx,dy) a enviar ahora, o null si todavía no toca o el delta entero es 0. */
    fun offer(dx: Float, dy: Float, nowMs: Long): Pair<Int, Int>? {
        accX += dx; accY += dy
        if (nowMs - lastEmit < intervalMs) return null
        return drain(nowMs)
    }

    /** Emite lo pendiente sin respetar el intervalo (al soltar el dedo). */
    fun flush(nowMs: Long): Pair<Int, Int>? = drain(nowMs)

    private fun drain(nowMs: Long): Pair<Int, Int>? {
        val ix = accX.roundToInt().coerceIn(-cap, cap)
        val iy = accY.roundToInt().coerceIn(-cap, cap)
        if (ix == 0 && iy == 0) return null
        accX -= ix; accY -= iy
        lastEmit = nowMs
        return ix to iy
    }

    fun reset() { accX = 0f; accY = 0f }

    val pending: Boolean get() = abs(accX) >= 0.5f || abs(accY) >= 0.5f
}
