package dev.drs.connect

import dev.drs.connect.touchpad.PointerAccel
import dev.drs.connect.touchpad.PointerThrottle
import org.junit.Assert.*
import org.junit.Test

class PointerThrottleTest {
    @Test fun emitsAtMost100Hz() {
        val t = PointerThrottle()
        var emitted = 0
        for (ms in 0..999L) if (t.offer(1f, 0f, ms) != null) emitted++
        assertTrue("emitidos=$emitted", emitted in 95..101)
    }

    @Test fun conservesTotalMovement() {
        val t = PointerThrottle()
        var sx = 0; var sy = 0
        for (ms in 0..500L) t.offer(1f, -2f, ms)?.let { sx += it.first; sy += it.second }
        t.flush(501)?.let { sx += it.first; sy += it.second }
        assertEquals(501, sx); assertEquals(-1002, sy)
    }

    @Test fun capsAt200AndKeepsRemainder() {
        val t = PointerThrottle()
        val a = t.offer(500f, -350f, 0)!!
        assertEquals(200 to -200, a)
        val b = t.offer(0f, 0f, 10)!!
        assertEquals(200 to -150, b)
        val c = t.offer(0f, 0f, 20)!!
        assertEquals(100 to 0, c)
        assertNull(t.offer(0f, 0f, 30))
    }

    @Test fun withinIntervalReturnsNullAndZeroIsNull() {
        val t = PointerThrottle()
        assertNotNull(t.offer(5f, 0f, 100))
        assertNull(t.offer(5f, 0f, 105))
        assertNull(PointerThrottle().offer(0.2f, 0.2f, 0))
    }

    @Test fun accelerationIsSmoothAndBounded() {
        val slow = PointerAccel.gain(1f, 16)
        val fast = PointerAccel.gain(80f, 16)
        assertTrue(slow in 1f..1.1f)
        assertTrue(fast > slow)
        assertEquals(2.5f, PointerAccel.gain(10_000f, 1), 0.001f)
    }
}
