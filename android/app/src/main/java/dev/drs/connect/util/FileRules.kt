package dev.drs.connect.util

/** Reglas puras para archivos ofrecidos por el escritorio (ids, nombres, tamaños, sha256). */
object FileRules {
    const val MAX_BYTES = 2L * 1024 * 1024 * 1024
    private val ID = Regex("^[0-9a-f]{1,32}$")
    private val SHA = Regex("^[0-9a-f]{64}$")

    fun isValidId(id: String) = ID.matches(id)
    fun isValidSha(sha: String) = SHA.matches(sha)

    /** Solo el basename, sin caracteres de control ni reservados; null si queda vacío o es '.'/'..'. */
    fun sanitizeName(raw: String): String? {
        var n = raw.substringAfterLast('/').substringAfterLast('\\')
        n = n.map { if (it.code < 32 || it in ":*?\"<>|") '_' else it }.joinToString("").trim().trimEnd('.')
        if (n.isEmpty() || n.all { it == '.' } || n.contains("..")) return null
        if (n.length > 120) {
            val dot = n.lastIndexOf('.')
            val ext = if (dot > 0 && n.length - dot <= 12) n.substring(dot) else ""
            n = n.take(120 - ext.length) + ext
        }
        return n
    }

    /** "foto.jpg" -> "foto (1).jpg" -> "foto (2).jpg" hasta que [exists] diga que está libre. */
    fun uniqueName(name: String, exists: (String) -> Boolean): String {
        if (!exists(name)) return name
        val dot = name.lastIndexOf('.')
        val (stem, ext) = if (dot > 0) name.substring(0, dot) to name.substring(dot) else name to ""
        var i = 1
        while (true) {
            val c = "$stem ($i)$ext"
            if (!exists(c)) return c
            i++
        }
    }

    fun shaMatches(actual: String, expected: String) = actual.equals(expected, ignoreCase = true)

    fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(java.util.Locale.US, bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(java.util.Locale.US, bytes / 1048576.0)
        else -> "%.2f GB".format(java.util.Locale.US, bytes / 1073741824.0)
    }
}
