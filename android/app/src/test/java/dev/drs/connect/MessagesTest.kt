package dev.drs.connect

import dev.drs.connect.protocol.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class MessagesTest {
    private fun enc(m: Outbound): JsonObject = Json.parseToJsonElement(Wire.encode(m, "k3f9")).jsonObject
    private fun body(m: Outbound) = enc(m)["body"]!!.jsonObject

    @Test fun envelope() {
        val o = enc(Outbound.Battery(83, true))
        assertEquals(1, o["v"]!!.jsonPrimitive.int)
        assertEquals("k3f9", o["id"]!!.jsonPrimitive.content)
        assertEquals("battery", o["type"]!!.jsonPrimitive.content)
    }

    @Test fun hello() {
        val m = Outbound.Hello("phone", 84, false, "0.1.0")
        assertEquals("hello", enc(m)["type"]!!.jsonPrimitive.content)
        val b = body(m)
        assertEquals("phone", b["name"]!!.jsonPrimitive.content)
        assertEquals(84, b["battery"]!!.jsonPrimitive.int)
        assertFalse(b["charging"]!!.jsonPrimitive.boolean)
        assertEquals("0.1.0", b["app"]!!.jsonPrimitive.content)
    }

    @Test fun battery() {
        val b = body(Outbound.Battery(83, true))
        assertEquals(83, b["battery"]!!.jsonPrimitive.int)
        assertTrue(b["charging"]!!.jsonPrimitive.boolean)
    }

    @Test fun notificationPosted() {
        val m = Outbound.NotificationPosted("0|com.wa|12", "WhatsApp", "com.whatsapp", "Ana", "Llego en 15", 1764542000000)
        assertEquals("notification.posted", enc(m)["type"]!!.jsonPrimitive.content)
        val b = body(m)
        assertEquals("0|com.wa|12", b["key"]!!.jsonPrimitive.content)
        assertEquals("WhatsApp", b["app"]!!.jsonPrimitive.content)
        assertEquals("com.whatsapp", b["pkg"]!!.jsonPrimitive.content)
        assertEquals("Ana", b["title"]!!.jsonPrimitive.content)
        assertEquals("Llego en 15", b["text"]!!.jsonPrimitive.content)
        assertEquals(1764542000000, b["when"]!!.jsonPrimitive.long)
    }

    @Test fun notificationTextTruncatedToFitFrame() {
        val m = Outbound.NotificationPosted("k", "a", "p", "t", "x".repeat(100_000), 1)
        assertTrue(Wire.encode(m, "id").toByteArray().size < Limits.FRAME_MAX_BYTES)
    }

    @Test fun notificationRemoved() {
        val m = Outbound.NotificationRemoved("0|com.wa|12")
        assertEquals("notification.removed", enc(m)["type"]!!.jsonPrimitive.content)
        assertEquals("0|com.wa|12", body(m)["key"]!!.jsonPrimitive.content)
    }

    @Test fun clipboardPush() {
        val m = Outbound.ClipboardPush("hola ñandú \"x\"\n")
        assertEquals("clipboard.push", enc(m)["type"]!!.jsonPrimitive.content)
        assertEquals("hola ñandú \"x\"\n", body(m)["text"]!!.jsonPrimitive.content)
    }

    @Test fun clipboardLimit() {
        assertTrue(Outbound.ClipboardPush.fits("a".repeat(32 * 1024)))
        assertFalse(Outbound.ClipboardPush.fits("a".repeat(32 * 1024 + 1)))
        assertFalse(Outbound.ClipboardPush.fits("ñ".repeat(20_000))) // 2 bytes por char
        try { Outbound.ClipboardPush("a".repeat(40_000)); fail() } catch (_: IllegalArgumentException) {}
    }

    @Test fun pointerMoveClamped() {
        assertEquals(4, body(Outbound.PointerMove(4, -2))["dx"]!!.jsonPrimitive.int)
        assertEquals(-2, body(Outbound.PointerMove(4, -2))["dy"]!!.jsonPrimitive.int)
        val c = body(Outbound.PointerMove(900, -900))
        assertEquals(200, c["dx"]!!.jsonPrimitive.int)
        assertEquals(-200, c["dy"]!!.jsonPrimitive.int)
        assertEquals("pointer.move", enc(Outbound.PointerMove(1, 1))["type"]!!.jsonPrimitive.content)
    }

    @Test fun pointerClick() {
        val b = body(Outbound.PointerClick(Button.RIGHT, 2))
        assertEquals("right", b["button"]!!.jsonPrimitive.content)
        assertEquals(2, b["count"]!!.jsonPrimitive.int)
        assertEquals(1, body(Outbound.PointerClick(Button.LEFT))["count"]!!.jsonPrimitive.int)
        assertEquals(2, body(Outbound.PointerClick(Button.MIDDLE, 9))["count"]!!.jsonPrimitive.int)
        assertEquals("pointer.click", enc(Outbound.PointerClick(Button.LEFT))["type"]!!.jsonPrimitive.content)
    }

    @Test fun pointerDownUp() {
        assertEquals("pointer.down", enc(Outbound.PointerDown())["type"]!!.jsonPrimitive.content)
        assertEquals("left", body(Outbound.PointerDown())["button"]!!.jsonPrimitive.content)
        assertEquals("pointer.up", enc(Outbound.PointerUp(Button.MIDDLE))["type"]!!.jsonPrimitive.content)
        assertEquals("middle", body(Outbound.PointerUp(Button.MIDDLE))["button"]!!.jsonPrimitive.content)
    }

    @Test fun pointerScroll() {
        val m = Outbound.PointerScroll(0, -3)
        assertEquals("pointer.scroll", enc(m)["type"]!!.jsonPrimitive.content)
        assertEquals(0, body(m)["dx"]!!.jsonPrimitive.int)
        assertEquals(-3, body(m)["dy"]!!.jsonPrimitive.int)
    }

    @Test fun keyPressWhitelist() {
        for (k in Keys.WHITELIST) assertEquals(k, body(Outbound.KeyPress(k))["key"]!!.jsonPrimitive.content)
        assertEquals(36, Keys.WHITELIST.size)
        for (k in listOf("ctrl+c", "alt+Tab", "ctrl+shift+t", "super+d", "F5")) assertEquals(k, body(Outbound.KeyPress(k))["key"]!!.jsonPrimitive.content)
        for (k in listOf("ctrl+alt+F1", "c", "ctrl+", "meta+c", "ctrl+ctrl+c", "F13")) try { Outbound.KeyPress(k); fail(k) } catch (_: IllegalArgumentException) {}
        assertEquals("key.press", enc(Outbound.KeyPress("Return"))["type"]!!.jsonPrimitive.content)
        try { Outbound.KeyPress("ctrl+alt+Delete"); fail() } catch (_: IllegalArgumentException) {}
    }

    @Test fun textType() {
        val m = Outbound.TextType("hola")
        assertEquals("text.type", enc(m)["type"]!!.jsonPrimitive.content)
        assertEquals("hola", body(m)["text"]!!.jsonPrimitive.content)
        assertEquals(256, body(Outbound.TextType("a".repeat(500)))["text"]!!.jsonPrimitive.content.length)
    }

    @Test fun decodeInbound() {
        assertEquals(Inbound.HelloAck("desktop", "0.1.0"),
            Wire.decode("""{"v":1,"id":"a","type":"hello.ack","body":{"host":"desktop","version":"0.1.0"}}"""))
        assertEquals(Inbound.Error("k3f9", "rate_limited", "lento"),
            Wire.decode("""{"v":1,"id":"a","type":"error","body":{"in_reply_to":"k3f9","code":"rate_limited","message":"lento"}}"""))
        assertEquals(Inbound.ClipboardSet, Wire.decode("""{"v":1,"id":"a","type":"clipboard.set","body":{"text":"x"}}"""))
        assertEquals(Inbound.Ring(false), Wire.decode("""{"v":1,"id":"a","type":"ring","body":{"on":false}}"""))
        assertEquals(Inbound.Unknown("zzz"), Wire.decode("""{"v":1,"id":"a","type":"zzz","body":{}}"""))
    }

    @Test fun decodeRejectsGarbage() {
        assertNull(Wire.decode("no es json"))
        assertNull(Wire.decode("""{"v":2,"type":"ring"}"""))
        assertNull(Wire.decode("""[1,2]"""))
    }

    @Test fun idsAreShortAndDistinct() {
        val ids = (1..200).map { IdGen.next() }.toSet()
        assertTrue(ids.size > 190); assertTrue(ids.all { it.length == 6 })
    }
}
