package com.aetherproxy.app.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** One-line, secret-free description of the final outbound, written to the diagnostic log. */
object OutboundSummary {

    fun describe(outbounds: List<JsonObject>): String =
        outbounds.joinToString(" | ") { describeOne(it) }

    private fun describeOne(outbound: JsonObject): String {
        val parts = mutableListOf<String>()
        parts += "protocol=${text(outbound["protocol"]) ?: "?"}"
        val address = find(outbound["settings"], "address")
        val port = find(outbound["settings"], "port")
        if (address != null) parts += "server=$address${port?.let { ":$it" } ?: ""}"
        val stream = outbound["streamSettings"] as? JsonObject
        if (stream != null) {
            parts += "network=${text(stream["network"]) ?: "tcp"}"
            val security = text(stream["security"]) ?: "none"
            parts += "security=$security"
            for (key in listOf("tlsSettings", "realitySettings")) {
                val tls = stream[key] as? JsonObject ?: continue
                parts += "sni=${text(tls["serverName"]) ?: "(none)"}"
                text(tls["fingerprint"])?.let { parts += "fp=$it" }
                if (tls["pinnedPeerCertSha256"] != null) parts += "certPinned=yes"
            }
            for (key in listOf("wsSettings", "httpupgradeSettings", "xhttpSettings", "splithttpSettings")) {
                val net = stream[key] as? JsonObject ?: continue
                parts += "host=${text(net["host"]) ?: "(none)"}"
                parts += "path=${text(net["path"]) ?: "(none)"}"
            }
            val header = ((stream["tcpSettings"] ?: stream["rawSettings"]) as? JsonObject)?.get("header")
            if (text((header as? JsonObject)?.get("type")) == "http") parts += "tcpHttpHeader=on"
            val dialer = text((stream["sockopt"] as? JsonObject)?.get("dialerProxy"))
            if (dialer != null) parts += "dialerProxy=$dialer"
        }
        return parts.joinToString(" ")
    }

    private fun text(element: JsonElement?): String? = (element as? JsonPrimitive)?.contentOrNull

    private fun find(element: JsonElement?, key: String): String? = when (element) {
        is JsonObject -> text(element[key]) ?: element.values.firstNotNullOfOrNull { find(it, key) }
        is JsonArray -> element.firstNotNullOfOrNull { find(it, key) }
        else -> null
    }
}
