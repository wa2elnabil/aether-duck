package com.aetherproxy.app.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class PerAppMode {
    OFF,
    ALLOW,
    DISALLOW
}

@Serializable
enum class ThemeMode {
    AMOLED,
    DARK,
    LIGHT,
    SYSTEM
}

/** How the core resolves DNS for tunnel traffic. */
@Serializable
enum class DnsMode {
    /** Classic UDP/TCP DNS to an IP (e.g. 1.1.1.1). */
    PLAIN,
    /** DNS-over-HTTPS (e.g. https://1.1.1.1/dns-query). */
    DOH,
    /** DNS-over-TLS (e.g. tls://1.1.1.1). */
    DOT
}

/**
 * Purpose-driven presets that bias node ranking and stack defaults.
 * User can still override individual toggles afterward.
 */
@Serializable
enum class IntentMode {
    /** Default: balance latency and reliability. */
    BALANCED,
    /** Prefer lowest latency; light fragment. */
    CHAT,
    /** Prefer throughput / stable long-lived links. */
    STREAM,
    /** Sticky node, strict DNS, avoid churn. */
    BANK,
    /** Cheapest-stable; tolerate higher latency. */
    BACKGROUND,
    /** Fragment on, encrypted DNS preferred, rotate less. */
    PARANOID
}

@Serializable
data class VpnSettings(
    val dns: String = "1.1.1.1",
    /** Resolution mode for [dns]. Defaults to plain IP DNS. */
    val dnsMode: DnsMode = DnsMode.PLAIN,
    val mtu: Int = 1500,
    val ipv4Address: String = "10.255.0.2",
    val ipv6Enabled: Boolean = true,
    val perAppMode: PerAppMode = PerAppMode.OFF,
    val perAppPackages: List<String> = emptyList(),
    val themeMode: ThemeMode = ThemeMode.AMOLED,
    val autoConnect: Boolean = false,
    val notificationUpdates: Boolean = true,
    /** Send private/LAN ranges directly instead of through the proxy. */
    val bypassLan: Boolean = true,
    /** After starting, push a real request through the proxy and fail loudly if it breaks. */
    val verifyOnConnect: Boolean = true,
    /** Profiles list sort: MANUAL, COUNTRY, PROTOCOL, TCP or LATENCY. */
    val profileSortMode: String = "MANUAL",
    /** Rebuild the tunnel when the phone switches networks (Wi-Fi <-> mobile data). */
    val reconnectOnNetworkChange: Boolean = true,
    /**
     * On network change, re-rank candidates (TCP + light HTTP) and connect to the
     * current fastest instead of only reconnecting the same node.
     */
    val qualityRecheckOnNetworkChange: Boolean = true,
    /** Split the TLS hello into small pieces to get past DPI filters. */
    val tlsFragment: Boolean = false,
    /** Hours between automatic subscription refreshes; 0 = off. */
    val autoUpdateHours: Int = 0,
    /** Country filter (ISO code, "??" = unknown, "" = all) shared by Home and Profiles. */
    val profileFilterCountry: String = "",
    /** Protocol filter (ProxyProtocol name, "" = all) shared by Home and Profiles. */
    val profileFilterProtocol: String = "",
    /** Country Home connects to (ISO code, "" = fastest overall). Independent of the Profiles filter. */
    val homeCountry: String = "",
    val postUpdateTest: Boolean = false,
    val postUpdateRemoveDead: Boolean = false,
    val postUpdateSort: Boolean = false,
    val xrayLogLevel: String = "warning",
    val clipboardDetection: Boolean = true,
    /** Block all traffic if the tunnel drops (VpnService blocking mode). */
    val killSwitch: Boolean = false,
    /** While connected, probe exit path and fail over to the next-best candidate. */
    val autoFailover: Boolean = true,
    /** Expose a LAN SOCKS port so other devices can use this phone as a proxy. */
    val lanShare: Boolean = false,
    /** Port for [lanShare] SOCKS (bound on 0.0.0.0). */
    val lanSharePort: Int = 10808,
    /** Collapse identical nodes across subscriptions on import/update. */
    val dedupeAcrossSubscriptions: Boolean = true,
    /** Purpose preset that biases smart-connect and optional stack defaults. */
    val intentMode: IntentMode = IntentMode.BALANCED,
    /** Password for the LAN SOCKS share (user is always "aether"); generated when sharing is turned on. */
    val lanSharePassword: String = "",
    /** Node the user picked on the Profiles tab; Home connects to it instead of ranking a country. */
    val pinnedProfileId: String = ""
) {
    fun normalized(): VpnSettings {
        val safeMtu = mtu.coerceIn(1280, 9000)
        // Xray has no DNS-over-TLS; older saved DOT settings are upgraded to DoH.
        val effectiveMode = if (dnsMode == DnsMode.DOT) DnsMode.DOH else dnsMode
        val safeDns = dns.trim().let { if (dnsMode == DnsMode.DOT) it.removePrefix("tls://") else it }
            .ifBlank { defaultDnsFor(effectiveMode) }
        val safeIp = ipv4Address.trim().ifBlank { "10.255.0.2" }
        val safeLanPort = lanSharePort.coerceIn(1024, 65535)
        return copy(
            mtu = safeMtu,
            dnsMode = effectiveMode,
            dns = safeDns,
            ipv4Address = safeIp,
            lanSharePort = safeLanPort,
            perAppPackages = perAppPackages.distinct()
        )
    }

    companion object {
        fun defaultDnsFor(mode: DnsMode): String = when (mode) {
            DnsMode.PLAIN -> "1.1.1.1"
            DnsMode.DOH -> "https://1.1.1.1/dns-query"
            DnsMode.DOT -> "https://1.1.1.1/dns-query"
        }
    }
}
