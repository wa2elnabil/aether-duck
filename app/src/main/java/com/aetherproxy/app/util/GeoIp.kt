package com.aetherproxy.app.util

import android.content.Context
import java.nio.ByteBuffer

/** Offline IPv4 -> country lookup over the bundled DB-IP Lite table (no network needed). */
object GeoIp {
    private class Table(val codes: Array<String>, val starts: IntArray, val index: ByteArray)

    @Volatile
    private var table: Table? = null

    private fun load(context: Context): Table? {
        table?.let { return it }
        return synchronized(this) {
            table ?: runCatching {
                val bytes = context.applicationContext.assets.open("geoip-v4.bin").use { it.readBytes() }
                val buffer = ByteBuffer.wrap(bytes)
                val count = buffer.int
                val codes = Array(256) { i -> String(bytes, 4 + i * 2, 2, Charsets.US_ASCII) }
                buffer.position(4 + 512)
                val starts = IntArray(count)
                buffer.asIntBuffer().get(starts)
                val index = bytes.copyOfRange(4 + 512 + count * 4, 4 + 512 + count * 5)
                Table(codes, starts, index)
            }.getOrNull()?.also { table = it }
        }
    }

    fun lookup(context: Context, ipv4: String): String? {
        val t = load(context) ?: return null
        val parts = ipv4.split('.')
        if (parts.size != 4) return null
        var value = 0L
        for (part in parts) {
            val n = part.toIntOrNull() ?: return null
            if (n !in 0..255) return null
            value = value * 256 + n
        }
        var low = 0
        var high = t.starts.size - 1
        var found = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val start = t.starts[mid].toLong() and 0xFFFFFFFFL
            if (start <= value) {
                found = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        if (found < 0) return null
        val i = t.index[found].toInt() and 0xFF
        val code = t.codes[i]
        return if (i == 0 || code == "??") null else code
    }
}
