package dev.drs.connect.protocol

import dev.drs.connect.util.FileRules
import kotlinx.serialization.json.*

/** Lista blanca de teclas del contrato (docs/PROTOCOL.md §4). */
object Keys {
    val WHITELIST = listOf(
        "Return", "BackSpace", "Escape", "Tab", "space", "Up", "Down", "Left", "Right", "Home", "End",
        "Prior", "Next", "Delete", "XF86AudioPlay", "XF86AudioNext", "XF86AudioPrev",
        "XF86AudioRaiseVolume", "XF86AudioLowerVolume", "XF86AudioMute",
        "XF86MonBrightnessUp", "XF86MonBrightnessDown", "Print", "Super_L",
        "F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "F9", "F10", "F11", "F12",
    )
    private val MODIFIERS = setOf("ctrl", "alt", "super", "shift")

    /** Misma regla que el agente: tecla de la lista, sola o con modificadores; ctrl+alt no. */
    fun isValid(key: String): Boolean {
        val parts = key.split("+")
        val base = parts.last()
        val mods = parts.dropLast(1)
        if (mods.any { it !in MODIFIERS } || mods.toSet().size != mods.size) return false
        if ("ctrl" in mods && "alt" in mods) return false
        if (base in WHITELIST) return true
        return mods.isNotEmpty() && base.length == 1 && (base[0] in 'a'..'z' || base[0] in '0'..'9')
    }
}

object Limits {
    const val FRAME_MAX_BYTES = 64 * 1024
    const val CLIPBOARD_MAX_BYTES = 32 * 1024
    const val TEXT_TYPE_MAX_CHARS = 256
    const val POINTER_MAX = 200
    const val NOTIF_TEXT_MAX = 2000
}

enum class Button(val wire: String) { LEFT("left"), RIGHT("right"), MIDDLE("middle") }

/** Mensajes teléfono -> agente. */
sealed class Outbound(val type: String) {
    abstract fun body(): JsonObject

    data class Hello(val name: String, val battery: Int, val charging: Boolean, val app: String) : Outbound("hello") {
        override fun body() = buildJsonObject {
            put("name", name); put("battery", battery); put("charging", charging); put("app", app)
        }
    }

    data class Battery(val battery: Int, val charging: Boolean) : Outbound("battery") {
        override fun body() = buildJsonObject { put("battery", battery); put("charging", charging) }
    }

    data class NotificationPosted(
        val key: String, val app: String, val pkg: String, val title: String, val text: String, val whenMs: Long,
    ) : Outbound("notification.posted") {
        override fun body() = buildJsonObject {
            put("key", key); put("app", app); put("pkg", pkg)
            put("title", title.take(Limits.NOTIF_TEXT_MAX)); put("text", text.take(Limits.NOTIF_TEXT_MAX))
            put("when", whenMs)
        }
    }

    data class NotificationRemoved(val key: String) : Outbound("notification.removed") {
        override fun body() = buildJsonObject { put("key", key) }
    }

    data class ClipboardPush(val text: String) : Outbound("clipboard.push") {
        init { require(fits(text)) { "clipboard > 32 KiB" } }
        override fun body() = buildJsonObject { put("text", text) }
        companion object {
            fun fits(text: String) = text.toByteArray(Charsets.UTF_8).size <= Limits.CLIPBOARD_MAX_BYTES
        }
    }

    data class PointerMove(val dx: Int, val dy: Int) : Outbound("pointer.move") {
        override fun body() = buildJsonObject {
            put("dx", dx.coerceIn(-Limits.POINTER_MAX, Limits.POINTER_MAX))
            put("dy", dy.coerceIn(-Limits.POINTER_MAX, Limits.POINTER_MAX))
        }
    }

    data class PointerClick(val button: Button, val count: Int = 1) : Outbound("pointer.click") {
        override fun body() = buildJsonObject { put("button", button.wire); put("count", count.coerceIn(1, 2)) }
    }

    data class PointerDown(val button: Button = Button.LEFT) : Outbound("pointer.down") {
        override fun body() = buildJsonObject { put("button", button.wire) }
    }

    data class PointerUp(val button: Button = Button.LEFT) : Outbound("pointer.up") {
        override fun body() = buildJsonObject { put("button", button.wire) }
    }

    data class PointerScroll(val dx: Int, val dy: Int) : Outbound("pointer.scroll") {
        override fun body() = buildJsonObject { put("dx", dx); put("dy", dy) }
    }

    data class KeyPress(val key: String) : Outbound("key.press") {
        init { require(Keys.isValid(key)) { "tecla fuera de la lista blanca" } }
        override fun body() = buildJsonObject { put("key", key) }
    }

    data class TextType(val text: String) : Outbound("text.type") {
        override fun body() = buildJsonObject { put("text", text.take(Limits.TEXT_TYPE_MAX_CHARS)) }
    }
}

/** Mensajes agente -> teléfono. */
sealed class Inbound {
    data class HelloAck(val host: String, val version: String) : Inbound()
    data class Error(val inReplyTo: String?, val code: String, val message: String) : Inbound()
    data object ClipboardSet : Inbound()
    data class Ring(val on: Boolean) : Inbound()
    data class FileOffer(val id: String, val name: String, val size: Long, val sha256: String) : Inbound()
    data class Unknown(val type: String) : Inbound()
}

object Wire {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(msg: Outbound, id: String): String {
        val obj = buildJsonObject {
            put("v", 1); put("id", id); put("type", msg.type); put("body", msg.body())
        }
        val s = json.encodeToString(JsonObject.serializer(), obj)
        check(s.toByteArray(Charsets.UTF_8).size <= Limits.FRAME_MAX_BYTES) { "frame > 64 KiB" }
        return s
    }

    /** Devuelve null si el frame está mal formado o no es v1. */
    fun decode(text: String): Inbound? {
        val obj = try { json.parseToJsonElement(text) as? JsonObject } catch (e: Exception) { null } ?: return null
        if (obj["v"]?.jsonPrimitive?.intOrNull != 1) return null
        val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: return null
        val body = obj["body"] as? JsonObject ?: JsonObject(emptyMap())
        fun s(k: String) = body[k]?.jsonPrimitive?.contentOrNull
        return when (type) {
            "hello.ack" -> Inbound.HelloAck(s("host") ?: "", s("version") ?: "")
            "error" -> Inbound.Error(s("in_reply_to"), s("code") ?: "", s("message") ?: "")
            "clipboard.set" -> Inbound.ClipboardSet
            "ring" -> (body["on"] as? JsonPrimitive)?.booleanOrNull?.let { Inbound.Ring(it) }
            "file.offer" -> {
                val id = s("id")?.takeIf { FileRules.isValidId(it) } ?: return null
                val name = FileRules.sanitizeName(s("name") ?: return null) ?: return null
                val size = (body["size"] as? JsonPrimitive)?.longOrNull?.takeIf { it >= 0 } ?: return null
                val sha = s("sha256")?.lowercase()?.takeIf { FileRules.isValidSha(it) } ?: return null
                Inbound.FileOffer(id, name, size, sha)
            }
            else -> Inbound.Unknown(type)
        }
    }
}

object IdGen {
    private val alphabet = "0123456789abcdefghijklmnopqrstuvwxyz"
    private val rnd = java.security.SecureRandom()
    fun next(): String = buildString { repeat(6) { append(alphabet[rnd.nextInt(alphabet.length)]) } }
}
