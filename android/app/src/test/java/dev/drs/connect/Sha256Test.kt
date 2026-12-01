package dev.drs.connect

import dev.drs.connect.share.Uploader
import dev.drs.connect.store.Endpoint
import dev.drs.connect.util.Sha256
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.security.MessageDigest

class Sha256Test {
    @Test fun knownVectors() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            Sha256.hex(ByteArrayInputStream("abc".toByteArray())))
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            Sha256.hex(ByteArrayInputStream(ByteArray(0))))
    }

    @Test fun streamingMatchesOneShotOnLargeInputWithoutMaterializing() {
        val size = 20L * 1024 * 1024 + 123
        // Generador que nunca materializa el archivo: lecturas de tamaño irregular.
        fun gen() = object : InputStream() {
            var pos = 0L
            override fun read(): Int = if (pos >= size) -1 else ((pos++ * 31) and 0xff).toInt()
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (pos >= size) return -1
                val n = minOf(len, 7919, (size - pos).toInt())
                for (i in 0 until n) b[off + i] = (((pos + i) * 31) and 0xff).toByte()
                pos += n; return n
            }
        }
        val md = MessageDigest.getInstance("SHA-256")
        val g = gen(); val buf = ByteArray(65536)
        while (true) { val n = g.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        val expected = md.digest().joinToString("") { "%02x".format(it) }
        var progress = 0L
        assertEquals(expected, Sha256.hex(gen()) { progress = it })
        assertEquals(size, progress)
    }

    @Test fun uploadUrlEncodesNameAndCarriesHash() {
        val u = Uploader.url(Endpoint("100.64.0.1", 7474), "mi foto ñ?.jpg", "ab12")
        assertEquals("http://100.64.0.1:7474/v1/files/mi%20foto%20%C3%B1%3F.jpg?sha256=ab12", u.toString())
    }

    @Test fun endpointParse() {
        assertEquals(Endpoint("100.64.0.1", 99), Endpoint.parse(" 100.64.0.1:99 "))
        assertEquals(7474, Endpoint.parse("100.64.0.1")!!.port)
        assertNull(Endpoint.parse("100.64.0.1:abc")); assertNull(Endpoint.parse("a/b:1")); assertNull(Endpoint.parse(":80"))
    }
}
