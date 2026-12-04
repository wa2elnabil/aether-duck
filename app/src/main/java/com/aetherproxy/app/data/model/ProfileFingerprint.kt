package com.aetherproxy.app.data.model

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Stable identity for deduplicating the same configured proxy across subscriptions.
 * Every connection-affecting field is included; presentation and measurement fields are not.
 */
object ProfileFingerprint {
    fun of(profile: ProxyProfile): String {
        val fields = listOf(
            profile.protocol.name,
            profile.server.trim().lowercase(),
            profile.port.toString(),
            profile.uuid.orEmpty(),
            profile.password.orEmpty(),
            profile.method.orEmpty(),
            profile.security.orEmpty().lowercase(),
            profile.sni.orEmpty().lowercase(),
            profile.network.orEmpty().lowercase(),
            profile.path.orEmpty(),
            profile.host.orEmpty().lowercase(),
            profile.alpn.orEmpty(),
            profile.fingerprint.orEmpty(),
            profile.publicKey.orEmpty(),
            profile.shortId.orEmpty(),
            profile.flow.orEmpty(),
            profile.allowInsecure.toString(),
            profile.obfs.orEmpty(),
            profile.obfsPassword.orEmpty(),
            profile.plugin.orEmpty(),
            profile.upMbps?.toString().orEmpty(),
            profile.downMbps?.toString().orEmpty(),
            profile.customSni.orEmpty().lowercase(),
            profile.customHost.orEmpty().lowercase(),
            profile.customPath.orEmpty(),
            profile.customPinnedCert.orEmpty()
        )
        // Length-prefixing prevents delimiter collisions between arbitrary user values.
        val canonical = buildString {
            fields.forEach { value -> append(value.length).append(':').append(value) }
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString(separator = "") { byte ->
            "%02x".format(byte.toInt() and 0xff)
        }
    }
}
