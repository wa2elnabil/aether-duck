package com.aetherproxy.app.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Fast structural validation of the generated Xray configuration.
 *
 * This catches builder/refactor mistakes before a native instance is created.
 * The real Xray parser is also run via libXray's `testXray` method in
 * [CoreManager] so protocol-specific errors are reported by the core itself.
 */
object XrayConfigValidator {
    private val PROXY_PROTOCOLS = setOf("vless", "trojan", "shadowsocks", "hysteria")
    private val json = Json { ignoreUnknownKeys = false; isLenient = false }

    fun validate(configJson: String, expectedSocksPort: Int): JsonObject {
        val root = runCatching { json.parseToJsonElement(configJson).jsonObject }
            .getOrElse { throw CoreException("Core config validation failed: invalid JSON") }

        val inbounds = root["inbounds"]?.jsonArray
            ?: throw CoreException("Core config validation failed: missing inbounds")
        val socks = inbounds.mapNotNull { it as? JsonObject }
            .firstOrNull { it.string("protocol") == "socks" }
            ?: throw CoreException("Core config validation failed: no SOCKS inbound")
        val port = socks["port"]?.jsonPrimitive?.intOrNull
            ?: throw CoreException("Core config validation failed: SOCKS TCP port missing")
        if (port != expectedSocksPort) {
            throw CoreException(
                "Core config validation failed: SOCKS port $port != requested $expectedSocksPort"
            )
        }
        if (socks.string("listen") != "127.0.0.1") {
            throw CoreException("Core config validation failed: SOCKS inbound is not loopback-only")
        }

        val outbounds = root["outbounds"]?.jsonArray as? JsonArray
            ?: throw CoreException("Core config validation failed: missing outbounds")
        val protocols = outbounds.mapNotNull { it as? JsonObject }.mapNotNull { it.string("protocol") }
        if (protocols.none { it in PROXY_PROTOCOLS }) {
            throw CoreException("Core config validation failed: no supported proxy outbound")
        }
        if ("freedom" !in protocols || "blackhole" !in protocols) {
            throw CoreException("Core config validation failed: freedom/blackhole outbounds missing")
        }
        val tags = outbounds.mapNotNull { it as? JsonObject }.mapNotNull { it.string("tag") }
        if (tags.size != tags.distinct().size) {
            throw CoreException("Core config validation failed: duplicate outbound tags")
        }

        val dns = root["dns"]?.jsonObject
            ?: throw CoreException("Core config validation failed: missing dns section")
        if (dns["servers"]?.jsonArray?.isEmpty() != false) {
            throw CoreException("Core config validation failed: empty DNS server list")
        }
        return root
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
}
