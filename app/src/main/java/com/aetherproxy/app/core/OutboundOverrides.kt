package com.aetherproxy.app.core

import com.aetherproxy.app.data.model.ProxyProfile
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Applies the user's per-profile connection tweaks (custom SNI, Host header,
 * path, HTTP header camouflage) on top of the outbound built from the share link.
 */
object OutboundOverrides {

    fun applyAll(outbounds: List<JsonObject>, profile: ProxyProfile): List<JsonObject> =
        if (!profile.hasOverrides) outbounds else outbounds.map { apply(it, profile) }

    private fun JsonObject.with(key: String, value: JsonElement) = JsonObject(this + (key to value))

    fun apply(outbound: JsonObject, profile: ProxyProfile): JsonObject {
        var stream = outbound["streamSettings"] as? JsonObject ?: return outbound
        val sni = profile.customSni?.trim().orEmpty()
        val host = profile.customHost?.trim().orEmpty()
        val path = profile.customPath?.trim().orEmpty()

        val pins = profile.customPinnedCert.orEmpty()
            .split(',', ';', '\n', ' ')
            .map { it.replace(":", "").trim().lowercase() }
            .filter { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }

        if (sni.isNotEmpty()) {
            for (key in listOf("tlsSettings", "realitySettings")) {
                val settings = stream[key] as? JsonObject ?: continue
                stream = stream.with(key, settings.with("serverName", JsonPrimitive(sni)))
            }
        }
        if (pins.isNotEmpty()) {
            // Pinning replaces the removed allowInsecure: trust exactly this certificate.
            val tls = stream["tlsSettings"] as? JsonObject
            if (tls != null) {
                stream = stream.with(
                    "tlsSettings",
                    tls.with("pinnedPeerCertSha256", JsonArray(pins.map { JsonPrimitive(it) }))
                )
            }
        }

        if (host.isNotEmpty() || path.isNotEmpty()) {
            val network = (stream["network"] as? JsonPrimitive)?.contentOrNull ?: "tcp"
            when (network) {
                "ws", "httpupgrade", "xhttp", "splithttp" -> {
                    val key = "${network}Settings"
                    var settings = stream[key] as? JsonObject ?: JsonObject(emptyMap())
                    if (host.isNotEmpty()) settings = settings.with("host", JsonPrimitive(host))
                    if (path.isNotEmpty()) settings = settings.with("path", JsonPrimitive(path))
                    stream = stream.with(key, settings)
                }
                "tcp", "raw" -> if (host.isNotEmpty()) {
                    val key = if (stream["rawSettings"] is JsonObject) "rawSettings" else "tcpSettings"
                    val settings = stream[key] as? JsonObject ?: JsonObject(emptyMap())
                    stream = stream.with(key, settings.with("header", httpHeader(host, path.ifEmpty { "/" })))
                }
            }
        }
        return outbound.with("streamSettings", stream)
    }

    /** Classic "HTTP injection": the stream starts with a plain HTTP request carrying the chosen Host. */
    private fun httpHeader(host: String, path: String): JsonObject = buildJsonObject {
        put("type", "http")
        putJsonObject("request") {
            put("version", "1.1")
            put("method", "GET")
            putJsonArray("path") { add(JsonPrimitive(path)) }
            putJsonObject("headers") {
                putJsonArray("Host") { add(JsonPrimitive(host)) }
                putJsonArray("User-Agent") {
                    add(JsonPrimitive("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36"))
                }
                putJsonArray("Accept-Encoding") { add(JsonPrimitive("gzip, deflate")) }
                putJsonArray("Connection") { add(JsonPrimitive("keep-alive")) }
            }
        }
    }
}
