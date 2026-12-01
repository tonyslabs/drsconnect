package dev.drs.connect

import dev.drs.connect.protocol.*
import dev.drs.connect.service.*
import dev.drs.connect.util.FileRules
import dev.drs.connect.util.Sha256
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.Assert.*
import org.junit.Test

class FileRulesTest {
    private val sha = "a".repeat(64)
    private fun offer(body: String) = Wire.decode("""{"v":1,"id":"x","type":"file.offer","body":$body}""")

    @Test fun parseOffer() {
        assertEquals(
            Inbound.FileOffer("a1b2c3", "foto.jpg", 12, sha),
            offer("""{"id":"a1b2c3","name":"foto.jpg","size":12,"sha256":"${sha.uppercase()}"}"""),
        )
    }

    @Test fun parseOfferBasenameAndMalformed() {
        assertEquals("passwd", (offer("""{"id":"a1","name":"../../etc/passwd","size":1,"sha256":"$sha"}""") as Inbound.FileOffer).name)
        assertNull(offer("""{"id":"../x","name":"f","size":1,"sha256":"$sha"}"""))
        assertNull(offer("""{"id":"A1","name":"f","size":1,"sha256":"$sha"}"""))
        assertNull(offer("""{"id":"a1","name":"..","size":1,"sha256":"$sha"}"""))
        assertNull(offer("""{"id":"a1","name":"f","size":-1,"sha256":"$sha"}"""))
        assertNull(offer("""{"id":"a1","name":"f","size":1,"sha256":"zz"}"""))
        assertNull(offer("""{"id":"a1","name":"f"}"""))
        assertNull(offer("""{"id":"a1","name":"f","size":"1","sha256":"$sha"}""".replace("\"size\":\"1\"", "\"size\":[]")))
    }

    @Test fun parseRing() {
        assertEquals(Inbound.Ring(true), Wire.decode("""{"v":1,"id":"a","type":"ring","body":{"on":true}}"""))
        assertNull(Wire.decode("""{"v":1,"id":"a","type":"ring","body":{"on":"yes"}}"""))
        assertNull(Wire.decode("""{"v":1,"id":"a","type":"ring","body":{}}"""))
    }

    @Test fun ids() {
        assertTrue(FileRules.isValidId("0a9f")); assertTrue(FileRules.isValidId("f".repeat(32)))
        assertFalse(FileRules.isValidId("")); assertFalse(FileRules.isValidId("f".repeat(33)))
        assertFalse(FileRules.isValidId("a/b")); assertFalse(FileRules.isValidId("G1"))
    }

    @Test fun names() {
        assertEquals("a.txt", FileRules.sanitizeName("dir/sub\\a.txt"))
        assertEquals("a_b.txt", FileRules.sanitizeName("a:b.txt"))
        assertNull(FileRules.sanitizeName("..")); assertNull(FileRules.sanitizeName("a/")); assertNull(FileRules.sanitizeName("x..y"))
        assertEquals(120, FileRules.sanitizeName("a".repeat(300) + ".pdf")!!.length)
        assertTrue(FileRules.sanitizeName("a".repeat(300) + ".pdf")!!.endsWith(".pdf"))
    }

    @Test fun unique() {
        assertEquals("f.jpg", FileRules.uniqueName("f.jpg") { false })
        assertEquals("f (1).jpg", FileRules.uniqueName("f.jpg") { it == "f.jpg" })
        assertEquals("f (2).jpg", FileRules.uniqueName("f.jpg") { it == "f.jpg" || it == "f (1).jpg" })
        assertEquals("README (1)", FileRules.uniqueName("README") { it == "README" })
    }

    @Test fun shaAndSize() {
        val h = Sha256.hex("abc".byteInputStream())
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", h)
        assertTrue(FileRules.shaMatches(h.uppercase(), h)); assertFalse(FileRules.shaMatches(h, sha))
        assertEquals("512 B", FileRules.formatSize(512)); assertEquals("1.5 MB", FileRules.formatSize(1572864))
    }

    @Test fun ringIdempotent() {
        var starts = 0; var stops = 0
        val c = RingController(object : RingBackend {
            override fun start() { starts++ }
            override fun stop() { stops++ }
        }, CoroutineScope(Job() + Dispatchers.Unconfined), timeoutMs = 60_000)
        c.set(true); c.set(true)
        assertEquals(1, starts); assertTrue(RingHub.ringing.value)
        c.set(false); c.set(false)
        assertEquals(1, stops); assertFalse(RingHub.ringing.value)
    }
}
