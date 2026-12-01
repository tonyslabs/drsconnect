package dev.drs.connect

import dev.drs.connect.net.Backoff
import org.junit.Assert.assertEquals
import org.junit.Test

class BackoffTest {
    @Test fun sequenceCapsAt30() {
        val b = Backoff()
        assertEquals(listOf(1000L, 2000, 4000, 8000, 16000, 30000, 30000, 30000), List(8) { b.nextDelayMs() })
    }

    @Test fun resetRestartsAtOne() {
        val b = Backoff()
        repeat(5) { b.nextDelayMs() }
        b.reset()
        assertEquals(1000L, b.nextDelayMs())
        assertEquals(2000L, b.nextDelayMs())
    }
}
