package com.aetherproxy.app.data.net

import android.util.Log
import com.aetherproxy.app.core.LibXrayBridge
import com.aetherproxy.app.core.OutboundHostPinner
import com.aetherproxy.app.core.OutboundOverrides
import com.aetherproxy.app.core.XrayConfigBuilder
import com.aetherproxy.app.data.model.ProxyProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Real protocol-level latency test through libXray's `pingBatch` (temporary
 * Xray instance, HTTP request through each outbound, no TUN involved).
 *
 * The first request to a node is often slow (cold TLS/REALITY handshake and
 * remote DNS), so profiles that fail the first pass get exactly one retry.
 */
class ProxyTester(
    private val configBuilder: XrayConfigBuilder = XrayConfigBuilder(),
    private val bridge: LibXrayBridge = LibXrayBridge
) {
    private val mutex = Mutex()

    suspend fun testHttp(profiles: List<ProxyProfile>): Map<String, Long?> =
        withContext(Dispatchers.IO) {
            if (profiles.isEmpty()) return@withContext emptyMap()
            mutex.withLock {
                val first = runPass(profiles)
                val retry = profiles.filter {
                    first[it.id] == null && lastErrors[it.id]?.startsWith("config:") != true
                }
                if (retry.isEmpty()) {
                    first
                } else {
                    val second = runPass(retry)
                    LinkedHashMap(first).also { merged ->
                        second.forEach { (id, ms) -> if (ms != null) merged[id] = ms }
                    }
                }
            }
        }

    private fun runPass(profiles: List<ProxyProfile>): Map<String, Long?> {
        val results = LinkedHashMap<String, Long?>()
        // libXray limits a ping batch to five configurations.
        profiles.chunked(MAX_BATCH).forEach { batch ->
            val items = ArrayList<Pair<ProxyProfile, String>>(batch.size)
            batch.forEach { profile ->
                val config = runCatching {
                    val outbounds = OutboundOverrides.applyAll(
                        OutboundHostPinner.pin(bridge.convertShareLink(profile.rawLink)),
                        profile
                    )
                    configBuilder.buildOutboundsOnly(outbounds)
                }.onFailure {
                    Log.w(TAG, "HTTP test config failed for ${profile.name}", it)
                    lastErrors[profile.id] = "config: ${it.message}"
                }.getOrNull()
                if (config == null) {
                    results[profile.id] = null
                } else {
                    items += profile to config
                }
            }
            if (items.isEmpty()) return@forEach

            val pings = runCatching {
                bridge.pingBatch(
                    xrayConfigs = items.map { it.second },
                    timeoutSeconds = TIMEOUT_SECONDS,
                    url = TARGET_URL
                )
            }.onFailure {
                Log.w(TAG, "HTTP ping batch failed", it)
            }.getOrDefault(emptyList())

            items.forEachIndexed { index, (profile, _) ->
                val ping = pings.getOrNull(index)
                if (ping == null || !ping.success) {
                    lastErrors[profile.id] = ping?.error ?: "no result from core"
                } else {
                    lastErrors.remove(profile.id)
                }
                results[profile.id] = if (
                    ping != null && ping.success && ping.delayMs in 1..9_999L
                ) {
                    ping.delayMs
                } else {
                    null
                }
            }
        }
        return results
    }

    companion object {
        const val TARGET_URL = "https://www.gstatic.com/generate_204"
        private const val TIMEOUT_SECONDS = 8

        /** Last HTTP-test failure reason per profile id, for display. */
        val lastErrors = java.util.concurrent.ConcurrentHashMap<String, String>()
        private const val MAX_BATCH = 5
        private const val TAG = "AetherProxyTest"
    }
}
