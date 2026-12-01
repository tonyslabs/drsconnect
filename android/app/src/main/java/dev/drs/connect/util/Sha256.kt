package dev.drs.connect.util

import java.io.InputStream
import java.security.MessageDigest

object Sha256 {
    /** Hash en streaming con buffer fijo de 64 KiB: nunca carga el archivo en memoria. */
    fun hex(input: InputStream, onBytes: (Long) -> Unit = {}): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            md.update(buf, 0, n)
            total += n
            onBytes(total)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
