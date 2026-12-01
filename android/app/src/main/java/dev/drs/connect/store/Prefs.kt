package dev.drs.connect.store

import android.content.Context

data class Endpoint(val host: String, val port: Int) {
    override fun toString() = "$host:$port"
    companion object {
        fun parse(s: String): Endpoint? {
            val t = s.trim()
            val i = t.lastIndexOf(':')
            val host = if (i < 0) t else t.substring(0, i)
            val port = if (i < 0) 7474 else t.substring(i + 1).toIntOrNull() ?: return null
            if (host.isEmpty() || host.any { it.isWhitespace() || it == '/' } || port !in 1..65535) return null
            // El tráfico va en HTTP/WS plano: solo se acepta el rango del tailnet (WireGuard cifra el tramo).
            if (!isTailnetHost(host)) return null
            return Endpoint(host, port)
        }
    }
}

private val IPV4 = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")
private val MAGIC_DNS = Regex("""^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)*\.ts\.net$""")

/** IPv4 de Tailscale (100.64.0.0/10, CGNAT) o nombre MagicDNS (`*.ts.net`). Nada más. */
fun isTailnetHost(host: String): Boolean {
    val h = host.trim().lowercase().trimEnd('.')
    IPV4.matchEntire(h)?.let { m ->
        val o = m.groupValues.drop(1).map { it.toInt() }
        return o.all { it in 0..255 } && o[0] == 100 && o[1] in 64..127
    }
    return MAGIC_DNS.matches(h)
}

/** Nombre por defecto: el modelo del teléfono, saneado (máx. 32, solo caracteres seguros, "phone" si queda vacío). */
fun sanitizeDeviceName(raw: String?): String {
    val cleaned = (raw ?: "").map { if (it.isLetterOrDigit() && it.code < 128 || it in " -_.") it else ' ' }
        .joinToString("").replace(Regex("\\s+"), " ").trim().take(32).trim()
    return cleaned.ifEmpty { "phone" }
}

private fun defaultDeviceName(): String = sanitizeDeviceName(android.os.Build.MODEL)

class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("drsconnect", Context.MODE_PRIVATE)

    var endpoint: Endpoint?
        get() = sp.getString("endpoint", null)?.let { Endpoint.parse(it) }
        set(v) { sp.edit().putString("endpoint", v?.toString()).apply() }

    /** Dirección guardada al emparejar; solo se usa con el teléfono ya emparejado. */
    fun requireEndpoint(): Endpoint = endpoint ?: error("sin dirección guardada")

    var deviceName: String
        get() = sp.getString("device_name", null) ?: defaultDeviceName()
        set(v) { sp.edit().putString("device_name", v).apply() }

    var muted: Set<String>
        get() = sp.getStringSet("muted", emptySet()) ?: emptySet()
        set(v) { sp.edit().putStringSet("muted", v.toSet()).apply() }

    /** El usuario quiere la conexión activa (se pone en true al emparejar). */
    var enabled: Boolean
        get() = sp.getBoolean("enabled", false)
        set(v) { sp.edit().putBoolean("enabled", v).apply() }

    /** Nombre del último archivo recibido del escritorio. */
    var lastReceived: String?
        get() = sp.getString("last_received", null)
        set(v) { sp.edit().putString("last_received", v).apply() }
}
