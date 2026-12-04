package com.aetherproxy.app.core

import java.net.Inet6Address
import java.net.InetAddress
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Replaces a domain server address in an Xray outbound with an IP resolved by
 * Android's own resolver, keeping the original name as TLS SNI / Host header.
 *
 * Go's resolver inside libXray can't use the system DNS on Android, which
 * makes domain-based servers time out even though a plain TCP test works.
 */
object OutboundHostPinner {
    private val IPV4 = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
    private val HOST_KEYS = listOf(
        "wsSettings", "httpupgradeSettings", "xhttpSettings", "splithttpSettings"
    )

    fun pin(
        outbounds: List<JsonObject>,
        resolve: (String) -> String? = ::systemResolve
    ): List<JsonObject> = outbounds.map { pinOne(it, resolve) }

    private fun needsResolve(host: String) =
        host.isNotBlank() && !IPV4.matches(host) && ':' !in host

    private fun pinOne(outbound: JsonObject, resolve: (String) -> String?): JsonObject {
        var original: String? = null

        fun rewrite(element: JsonElement): JsonElement = when (element) {
            is JsonObject -> JsonObject(element.mapValues { (key, value) ->
                if (key == "address" && value is JsonPrimitive && value.isString &&
                    needsResolve(value.content)
                ) {
                    val ip = resolve(value.content)
                    if (ip != null) {
                        if (original == null) original = value.content
                        JsonPrimitive(ip)
                    } else {
                        value
                    }
                } else {
                    rewrite(value)
                }
            })
            is JsonArray -> JsonArray(element.map { rewrite(it) })
            else -> element
        }

        val newSettings = outbound["settings"]?.let { rewrite(it) }
        val host = original ?: return outbound

        var stream = outbound["streamSettings"] as? JsonObject
        if (stream != null) {
            for (key in listOf("tlsSettings", "realitySettings")) {
                (stream!![key] as? JsonObject)?.let {
                    stream = JsonObject(stream!! + (key to withDefault(it, "serverName", host)))
                }
            }
            for (key in HOST_KEYS) {
                (stream!![key] as? JsonObject)?.let {
                    stream = JsonObject(stream!! + (key to withDefault(it, "host", host)))
                }
            }
        }

        var result: Map<String, JsonElement> = outbound
        if (newSettings != null) result = result + ("settings" to newSettings)
        if (stream != null) result = result + ("streamSettings" to stream!!)
        return JsonObject(result)
    }

    private fun withDefault(obj: JsonObject, key: String, value: String): JsonObject =
        if ((obj[key] as? JsonPrimitive)?.contentOrNull.isNullOrBlank()) {
            JsonObject(obj + (key to JsonPrimitive(value)))
        } else {
            obj
        }

    private fun systemResolve(host: String): String? = runCatching {
        InetAddress.getAllByName(host)
            .sortedBy { it is Inet6Address }
            .first()
            .hostAddress
            ?.substringBefore('%')
    }.getOrNull()
}
