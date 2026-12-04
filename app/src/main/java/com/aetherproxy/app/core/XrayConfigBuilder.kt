package com.aetherproxy.app.core

import com.aetherproxy.app.data.model.DnsMode
import com.aetherproxy.app.data.model.ProxyProfile
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Builds a complete Xray configuration around the protocol outbound emitted by
 * libXray's share-link converter.
 *
 * The SOCKS inbound is intentionally bound to loopback and accepts UDP so that
 * hev-socks5-tunnel can relay both TCP and QUIC-based Hysteria2 traffic.
 */
class XrayConfigBuilder {

    private companion object {
        const val FRAGMENT_TAG = "aether-fragment"
        const val DNS_TAG = "aether-dns"
        const val LAN_TAG = "lan-socks-in"
        val LAN_CIDRS = listOf(
            "10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "127.0.0.0/8",
            "169.254.0.0/16", "100.64.0.0/10", "fc00::/7", "fe80::/10"
        )
    }

    fun build(
        profile: ProxyProfile,
        socksPort: Int,
        dns: String,
        convertedOutbounds: List<JsonObject>,
        bypassLan: Boolean = false,
        fragment: Boolean = false,
        logLevel: String = "warning",
        logPath: String? = null,
        dnsMode: DnsMode = DnsMode.PLAIN,
        lanShare: Boolean = false,
        lanSharePort: Int = 10808,
        lanSharePassword: String = ""
    ): String {
        require(socksPort in 1..65535) { "Invalid SOCKS port" }
        require(convertedOutbounds.isNotEmpty()) { "No Xray outbound was generated" }

        val outbounds = normalizedOutbounds(convertedOutbounds).let { list ->
            if (fragment) list.map { withFragmentDialer(it) } else list
        }
        val usedOutboundTags = outbounds.mapNotNull { it.tagOrNull() }.toSet()
        val directTag = uniqueTag("direct", usedOutboundTags)
        val blockTag = uniqueTag("block", usedOutboundTags + directTag)

        val fragmentOutbounds = if (fragment) {
            listOf(buildJsonObject {
                put("tag", FRAGMENT_TAG)
                put("protocol", "freedom")
                putJsonObject("settings") {
                    putJsonObject("fragment") {
                        put("packets", "tlshello")
                        put("length", "100-200")
                        put("interval", "10-20")
                    }
                }
            })
        } else {
            emptyList()
        }

        // Encrypted DNS only matters if apps' port-53 queries actually reach Xray's DNS module.
        val interceptDns = dnsMode != DnsMode.PLAIN
        val dnsOutbounds = if (interceptDns) {
            listOf(buildJsonObject {
                put("tag", DNS_TAG)
                put("protocol", "dns")
                put("settings", buildJsonObject { })
            })
        } else {
            emptyList()
        }

        val allOutbounds = outbounds + fragmentOutbounds + dnsOutbounds + listOf(
            buildJsonObject {
                put("tag", directTag)
                put("protocol", "freedom")
                put("settings", buildJsonObject { })
            },
            buildJsonObject {
                put("tag", blockTag)
                put("protocol", "blackhole")
                put("settings", buildJsonObject { })
            }
        )

        val root = buildJsonObject {
            putJsonObject("log") {
                put("loglevel", logLevel)
                if (logPath != null) {
                    put("access", "none")
                    put("error", logPath)
                }
            }
            putJsonObject("dns") {
                putJsonArray("servers") {
                    add(dnsServerEntry(dns, dnsMode))
                }
            }
            putJsonArray("inbounds") {
                add(buildJsonObject {
                    put("tag", "socks-in")
                    put("listen", "127.0.0.1")
                    put("port", socksPort)
                    put("protocol", "socks")
                    putJsonObject("settings") {
                        put("auth", "noauth")
                        put("udp", true)
                    }
                    putJsonObject("sniffing") {
                        put("enabled", true)
                        put("destOverride", buildJsonArray {
                            add(kotlinx.serialization.json.JsonPrimitive("http"))
                            add(kotlinx.serialization.json.JsonPrimitive("tls"))
                            add(kotlinx.serialization.json.JsonPrimitive("quic"))
                        })
                    }
                })
                if (lanShare && lanSharePassword.isNotBlank()) {
                    add(buildJsonObject {
                        put("tag", LAN_TAG)
                        put("listen", "0.0.0.0")
                        put("port", lanSharePort)
                        put("protocol", "socks")
                        putJsonObject("settings") {
                            put("auth", "password")
                            putJsonArray("accounts") {
                                add(buildJsonObject {
                                    put("user", "aether")
                                    put("pass", lanSharePassword)
                                })
                            }
                            put("udp", false)
                        }
                        putJsonObject("sniffing") {
                            put("enabled", true)
                            put("destOverride", buildJsonArray {
                                add(kotlinx.serialization.json.JsonPrimitive("http"))
                                add(kotlinx.serialization.json.JsonPrimitive("tls"))
                            })
                        }
                    })
                }
            }
            put("outbounds", JsonArray(allOutbounds))
            putJsonObject("routing") {
                put("domainStrategy", "AsIs")
                put("rules", JsonArray(buildList {
                    // LAN-share clients must never reach this phone's own network.
                    if (lanShare && lanSharePassword.isNotBlank()) add(lanClientBlockRule(blockTag))
                    if (interceptDns) add(dnsRule())
                    if (bypassLan) add(lanRule(directTag))
                }))
            }
        }
        return root.toString()
    }


    /**
     * Builds the Xray DNS server entry for plain / DoH / DoT.
     * Accepts either a raw address or a full URL; normalizes common short forms.
     */
    fun dnsServerEntry(dns: String, mode: DnsMode): JsonElement {
        val trimmed = dns.trim().ifBlank {
            when (mode) {
                DnsMode.PLAIN -> "1.1.1.1"
                DnsMode.DOH -> "https://1.1.1.1/dns-query"
                DnsMode.DOT -> "tls://1.1.1.1"
            }
        }
        return when (mode) {
            DnsMode.PLAIN -> JsonPrimitive(trimmed.removePrefix("udp://").removePrefix("tcp://"))
            DnsMode.DOH -> {
                val address = when {
                    trimmed.startsWith("https://", ignoreCase = true) -> trimmed
                    trimmed.startsWith("http://", ignoreCase = true) ->
                        "https://" + trimmed.removePrefix("http://")
                    else -> "https://$trimmed/dns-query"
                }
                buildJsonObject { put("address", address) }
            }
            // Xray-core has no DNS-over-TLS; fall back to DoH on the same host.
            DnsMode.DOT -> dnsServerEntry(trimmed.removePrefix("tls://"), DnsMode.DOH)
        }
    }

    /**
     * Minimal config used by the real-latency tester. libXray's `pingBatch`
     * only reads `outbounds`; no inbound or TUN is created.
     */
    fun buildOutboundsOnly(convertedOutbounds: List<JsonObject>): String {
        require(convertedOutbounds.isNotEmpty()) { "No Xray outbound was generated" }
        return buildJsonObject {
            put("outbounds", JsonArray(normalizedOutbounds(convertedOutbounds)))
        }.toString()
    }

    private fun normalizedOutbounds(convertedOutbounds: List<JsonObject>): List<JsonObject> {
        val usedTags = convertedOutbounds.mapNotNull { it.tagOrNull() }
            .filter { it.isNotBlank() }
            .toMutableSet()
        var proxyIndex = 0
        return convertedOutbounds.map { outbound ->
            val tag = outbound.tagOrNull()
                ?: run {
                    var candidate = if (proxyIndex == 0) "proxy" else "proxy-${proxyIndex + 1}"
                    while (candidate in usedTags) candidate += "-x"
                    usedTags += candidate
                    candidate
                }
            proxyIndex++
            JsonObject(outbound + ("tag" to JsonPrimitive(tag)))
        }
    }

    private fun dnsRule(): JsonObject = buildJsonObject {
        put("type", "field")
        put("port", "53")
        put("outboundTag", DNS_TAG)
    }

    private fun lanClientBlockRule(blockTag: String): JsonObject = buildJsonObject {
        put("type", "field")
        put("inboundTag", buildJsonArray { add(JsonPrimitive(LAN_TAG)) })
        put("ip", buildJsonArray { LAN_CIDRS.forEach { add(JsonPrimitive(it)) } })
        put("outboundTag", blockTag)
    }

    /** Routes the proxy's TLS handshake through a fragmenting freedom outbound. */
    private fun withFragmentDialer(outbound: JsonObject): JsonObject {
        val stream = outbound["streamSettings"] as? JsonObject ?: return outbound
        val security = (stream["security"] as? JsonPrimitive)?.contentOrNull
        if (security != "tls" && security != "reality") return outbound
        val sockopt = stream["sockopt"] as? JsonObject ?: JsonObject(emptyMap())
        val newSockopt = JsonObject(sockopt + ("dialerProxy" to JsonPrimitive(FRAGMENT_TAG)))
        val newStream = JsonObject(stream + ("sockopt" to newSockopt))
        return JsonObject(outbound + ("streamSettings" to newStream))
    }

    /** Private ranges as explicit CIDRs, so no geoip.dat is needed. */
    private fun lanRule(directTag: String): JsonObject = buildJsonObject {
        put("type", "field")
        put("ip", buildJsonArray {
            LAN_CIDRS.forEach { add(JsonPrimitive(it)) }
        })
        put("outboundTag", directTag)
    }

    private fun JsonObject.tagOrNull(): String? =
        (this["tag"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun uniqueTag(base: String, existing: Set<String>): String {
        if (base !in existing) return base
        var index = 2
        while ("$base-$index" in existing) index++
        return "$base-$index"
    }
}
