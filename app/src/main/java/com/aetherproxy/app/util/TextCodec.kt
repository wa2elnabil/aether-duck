package com.aetherproxy.app.util

import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest

object TextCodec {
    /** Percent-decodes a URI component. Unlike URLDecoder, '+' is preserved. */
    fun percentDecode(value: String): String {
        if ('%' !in value) return value
        return try {
            // URLDecoder treats '+' as space, so protect literal plus signs first.
            URLDecoder.decode(value.replace("+", "%2B"), Charsets.UTF_8.name())
        } catch (_: IllegalArgumentException) {
            value
        }
    }

    fun percentEncode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    fun stableProfileId(subscriptionId: String, rawLink: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$subscriptionId\n$rawLink".toByteArray(Charsets.UTF_8))
        return "p_" + digest.take(12).joinToString("") { "%02x".format(it) }
    }

    fun shortHash(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
        return digest.take(6).joinToString("") { "%02x".format(it) }
    }
}
