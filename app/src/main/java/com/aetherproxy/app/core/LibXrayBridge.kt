package com.aetherproxy.app.core

import android.util.Log
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import libXray.DialerController
import libXray.LibXray

/**
 * Thin, typed facade over libXray's JSON `Invoke` API.
 *
 * Only one Go runtime may live in a process. This bridge is therefore used
 * exclusively from the dedicated `:vpn` process; the Compose UI never touches
 * libXray.
 */
object LibXrayBridge {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Volatile
    private var activeProtector: ((Int) -> Boolean)? = null

    private val protectLogCount = AtomicInteger()

    private val controller = object : DialerController {
        override fun protectFd(fd: Long): Boolean {
            val result = activeProtector?.invoke(fd.toInt()) ?: false
            if (protectLogCount.incrementAndGet() <= 20) {
                Log.i("AetherPipeline", "protect fd=$fd -> $result")
            }
            return result
        }
    }

    fun registerProtector(protector: (Int) -> Boolean) {
        activeProtector = protector
        LibXray.registerDialerController(controller)
        LibXray.registerListenerController(controller)
    }

    fun setDns(protector: (Int) -> Boolean, dnsServer: String) {
        activeProtector = protector
        try {
            LibXray.setDNS(controller, normalizeDnsEndpoint(dnsServer))
        } catch (error: Exception) {
            Log.e("AetherPipeline", "Failed to initialize native DNS", error)
            throw CoreException("Could not initialize proxy DNS: ${error.message ?: "unknown error"}", error)
        }
    }

    fun resetDns() {
        runCatching { LibXray.resetDNS() }
        activeProtector = null
    }

    /**
     * Converts a single share link into one or more Xray outbounds using the
     * protocol-aware converter shipped with libXray. This keeps REALITY,
     * XHTTP, Hysteria2 and other evolving fields in sync with the bundled core.
     */
    fun convertShareLink(rawLink: String): List<JsonObject> {
        val request = buildJsonObject {
            put("apiVersion", LibXray.LibXrayAPIVersion)
            put("method", "convertShareLinksToXrayJson")
            putJsonObject("payload") {
                put("text", rawLink)
            }
        }
        val response = invoke(request)
        val data = response["data"] as? JsonObject
            ?: throw CoreException("Xray converter returned no data")
        val array = data["outbounds"] as? JsonArray
            ?: throw CoreException("Xray converter returned no outbounds")
        val outbounds = array.mapNotNull { it as? JsonObject }
        if (outbounds.isEmpty()) throw CoreException("Xray core does not support this link")
        return outbounds
    }

    /** Runs Xray's own parser/core constructor against the generated config. */
    fun test(xrayJson: String) {
        val request = buildJsonObject {
            put("apiVersion", LibXray.LibXrayAPIVersion)
            put("method", "testXray")
            putJsonObject("payload") {
                put("xrayJson", xrayJson)
            }
        }
        invoke(request)
    }

    /**
     * Sends HTTP HEAD probes through each outbound using Xray's native ping
     * batch. Runs in this process only; the caller must not have a managed
     * Xray instance running in the same process.
     */
    fun pingBatch(
        xrayConfigs: List<String>,
        timeoutSeconds: Int,
        url: String
    ): List<PingResult> {
        require(xrayConfigs.isNotEmpty()) { "No configs to ping" }
        val request = buildJsonObject {
            put("apiVersion", LibXray.LibXrayAPIVersion)
            put("method", "pingBatch")
            putJsonObject("payload") {
                putJsonArray("configs") {
                    xrayConfigs.forEach { config ->
                        add(buildJsonObject { put("xrayJson", config) })
                    }
                }
                put("timeout", timeoutSeconds.coerceIn(1, 30))
                put("url", url)
            }
        }
        val response = invoke(request)
        val data = response["data"] as? JsonObject
            ?: throw CoreException("Xray ping returned no data")
        val results = data["results"] as? JsonArray
            ?: throw CoreException("Xray ping returned no results")
        return results.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            PingResult(
                success = item["success"]?.jsonPrimitive?.booleanOrNull == true,
                delayMs = item["delay"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L,
                error = item["error"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
            )
        }
    }

    data class PingResult(
        val success: Boolean,
        val delayMs: Long,
        val error: String?
    )

    fun run(xrayJson: String) {
        val request = buildJsonObject {
            put("apiVersion", LibXray.LibXrayAPIVersion)
            put("method", "runXray")
            putJsonObject("payload") {
                put("xrayJson", xrayJson)
            }
        }
        invoke(request)
    }

    fun stop() {
        val request = buildJsonObject {
            put("apiVersion", LibXray.LibXrayAPIVersion)
            put("method", "stopXray")
        }
        invoke(request)
    }

    fun version(): String {
        val request = buildJsonObject {
            put("apiVersion", LibXray.LibXrayAPIVersion)
            put("method", "xrayVersion")
        }
        val response = invoke(request)
        val data = response["data"] as? JsonObject ?: return "unknown"
        return data["version"]?.jsonPrimitive?.content ?: "unknown"
    }

    private fun invoke(request: JsonObject): JsonObject {
        val raw = try {
            LibXray.invoke(request.toString())
        } catch (error: Throwable) {
            throw CoreException("Xray native library failed to load: ${error.message}", error)
        }
        val envelope = runCatching { json.parseToJsonElement(raw).jsonObject }
            .getOrElse { throw CoreException("Xray returned an invalid response") }
        val success = envelope["success"]?.jsonPrimitive?.booleanOrNull == true
        if (!success) {
            val message = envelope["error"]?.jsonPrimitive?.content
                ?.takeIf { it.isNotBlank() }
                ?: "Xray request failed"
            throw CoreException(message)
        }
        return envelope
    }

    private fun normalizeDnsEndpoint(value: String): String {
        val trimmed = value.trim()
        return when {
            trimmed.startsWith("[") && trimmed.contains("]:") -> trimmed
            trimmed.count { it == ':' } > 1 -> "[$trimmed]:53"
            ':' in trimmed -> trimmed
            else -> "$trimmed:53"
        }
    }
}

class CoreException(message: String, cause: Throwable? = null) : Exception(message, cause)

private fun JsonElement.asObjectOrNull(): JsonObject? = this as? JsonObject
