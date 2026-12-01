package dev.drs.connect

import dev.drs.connect.R
import dev.drs.connect.net.PairResult
import dev.drs.connect.store.Endpoint
import dev.drs.connect.store.isTailnetHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TailnetHostTest {
    @Test fun aceptaRangoTailscale() {
        for (h in listOf("100.64.0.0", "100.100.100.100", "100.127.255.255", "host.example-tailnet.ts.net", "HOST.ts.net.", "a-b.c.ts.net")) {
            assertTrue(h, isTailnetHost(h))
        }
    }

    @Test fun rechazaTodoLoDemas() {
        for (h in listOf(
            "100.63.255.255", "100.128.0.1", "10.0.0.5", "192.168.1.10", "127.0.0.1", "8.8.8.8", "0.0.0.0",
            "100.64.0.256", "100.64.0", "100.64.0.1.5", "example.com", "ts.net", ".ts.net", "evil.ts.net.example.com",
            "evil-ts.net", "a_b.ts.net", "",
        )) {
            assertFalse(h, isTailnetHost(h))
        }
    }

    @Test fun parseRechazaFueraDelTailnet() {
        assertNull(Endpoint.parse("192.168.1.22:7474"))
        assertNull(Endpoint.parse("example.com"))
        assertEquals(Endpoint("100.100.100.100", 7474), Endpoint.parse("100.100.100.100:7474"))
        assertEquals(Endpoint("host.example-tailnet.ts.net", 7474), Endpoint.parse("host.example-tailnet.ts.net"))
    }

    @Test fun mensajesDeErrorConCausaReal() {
        assertEquals(R.string.pair_fail_unreachable, PairResult.Failed("SocketTimeoutException").messageSpec().first)
        assertEquals(R.string.pair_fail_unreachable, PairResult.Failed("ConnectException").messageSpec().first)
        assertEquals(R.string.pair_fail_dns, PairResult.Failed("UnknownHostException").messageSpec().first)
        assertEquals(R.string.pair_fail_rate, PairResult.Failed("http 429").messageSpec().first)
        assertEquals(R.string.pair_fail_http to listOf("500"), PairResult.Failed("http 500").messageSpec())
        assertEquals(R.string.pair_fail_network to listOf("Foo"), PairResult.Failed("Foo").messageSpec())
    }

    @Test fun nombreDeDispositivoSaneado() {
        assertEquals("Pixel 7 Pro", dev.drs.connect.store.sanitizeDeviceName("Pixel 7 Pro"))
        assertEquals("phone", dev.drs.connect.store.sanitizeDeviceName(""))
        assertEquals("phone", dev.drs.connect.store.sanitizeDeviceName(null))
        assertEquals("a b", dev.drs.connect.store.sanitizeDeviceName("a\"<>/b"))
        assertEquals(32, dev.drs.connect.store.sanitizeDeviceName("x".repeat(80)).length)
    }
}
