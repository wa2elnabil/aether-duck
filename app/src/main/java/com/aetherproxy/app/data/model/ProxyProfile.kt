package com.aetherproxy.app.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class ProxyProtocol(val scheme: String, val displayName: String, val shortName: String) {
    VLESS("vless", "VLESS", "VL"),
    TROJAN("trojan", "Trojan", "TR"),
    SHADOWSOCKS("ss", "Shadowsocks", "SS"),
    HYSTERIA2("hysteria2", "Hysteria2", "HY");

    companion object {
        fun fromScheme(scheme: String): ProxyProtocol? = when (scheme.lowercase()) {
            "vless" -> VLESS
            "trojan" -> TROJAN
            "ss" -> SHADOWSOCKS
            "hysteria2", "hy2" -> HYSTERIA2
            else -> null
        }
    }
}

@Serializable
data class ProxyProfile(
    val id: String,
    val subscriptionId: String,
    val name: String,
    val protocol: ProxyProtocol,
    val server: String,
    val port: Int,
    val rawLink: String,
    val uuid: String? = null,
    val password: String? = null,
    val method: String? = null,
    val security: String? = null,
    val sni: String? = null,
    val network: String? = null,
    val path: String? = null,
    val host: String? = null,
    val alpn: String? = null,
    val fingerprint: String? = null,
    val publicKey: String? = null,
    val shortId: String? = null,
    val flow: String? = null,
    val allowInsecure: Boolean = false,
    val obfs: String? = null,
    val obfsPassword: String? = null,
    val plugin: String? = null,
    val upMbps: Int? = null,
    val downMbps: Int? = null,
    val sortOrder: Int = 0,
    val addedAt: Long = System.currentTimeMillis(),
    /** Legacy field; retained so existing MMKV data still deserializes. */
    val lastLatencyMs: Long? = null,
    val lastTcpLatencyMs: Long? = null,
    /** DNS resolution time measured separately from the TCP socket connect. */
    val lastDnsLatencyMs: Long? = null,
    val lastHttpLatencyMs: Long? = null,
    /** Independent timestamps prevent a TCP-only run from implying HTTP timed out. */
    val lastTcpTestedAt: Long? = null,
    val lastProxyTestedAt: Long? = null,
    /** Consecutive proxy failures, counted only across spaced-out test rounds. */
    val consecutiveProxyFailures: Int = 0,
    val lastProxyFailureAt: Long? = null,
    val lastTestedAt: Long? = null,
    /** User tweaks layered over the share link (SNI fronting / HTTP injection). */
    val customSni: String? = null,
    val customHost: String? = null,
    val customPath: String? = null,
    /** Obsolete: Xray removed allowInsecure. Kept so old backups still load; never applied. */
    val customAllowInsecure: Boolean = false,
    /** SHA-256 of the server certificate to pin (hex, comma separated for several). */
    val customPinnedCert: String? = null,
    /** ISO country of the server IP. null = not detected yet, "" = detection found nothing. */
    val countryCode: String? = null
) {
    val hasOverrides: Boolean
        get() = !customSni.isNullOrBlank() || !customHost.isNullOrBlank() ||
            !customPath.isNullOrBlank() || !customPinnedCert.isNullOrBlank()

    val endpoint: String
        get() = if (server.contains(':')) "[$server]:$port" else "$server:$port"

    val securityLabel: String
        get() = when {
            security.isNullOrBlank() -> "none"
            security.equals("reality", true) -> "REALITY"
            security.equals("tls", true) -> "TLS"
            else -> security.lowercase()
        }

    val transportLabel: String
        get() = when {
            protocol == ProxyProtocol.HYSTERIA2 -> "QUIC"
            network.isNullOrBlank() -> "TCP"
            else -> network.uppercase()
        }

    /** Returns a copy with regenerated identity, used by the editor. */
    fun withId(newId: String): ProxyProfile = copy(id = newId)
}
