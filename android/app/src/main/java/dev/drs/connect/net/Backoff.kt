package dev.drs.connect.net

/** Backoff de reconexión: 1, 2, 4, 8, 16, 30, 30... segundos. */
class Backoff(private val maxSeconds: Long = 30) {
    private var next = 1L

    fun nextDelayMs(): Long {
        val d = next
        next = minOf(next * 2, maxSeconds)
        return d * 1000
    }

    fun reset() { next = 1 }
}
