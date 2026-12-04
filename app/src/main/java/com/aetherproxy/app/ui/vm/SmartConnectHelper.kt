package com.aetherproxy.app.ui.vm

import com.aetherproxy.app.data.model.IntentMode
import com.aetherproxy.app.data.model.ProfileFilter
import com.aetherproxy.app.data.model.ProxyProfile
import com.aetherproxy.app.data.repo.ProfileRepository
import com.aetherproxy.app.data.store.AppStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

/**
 * Country-based "pick the fastest node" logic used by Home.
 * Home only selects a country; this helper measures candidates and selects the winner.
 */
class SmartConnectHelper(
    private val store: AppStore,
    private val profileRepository: ProfileRepository
) {
    companion object {
        const val STALE_MS = 30 * 60 * 1000L
        const val DEAD_RETEST_MS = 10 * 60 * 1000L
    }

    private val _progress = MutableStateFlow<String?>(null)
    val progress: StateFlow<String?> = _progress.asStateFlow()

    fun clearProgress() {
        _progress.value = null
    }

    /**
     * Rank candidates by measured latency (proxy latency first, then TCP).
     * Null/unknown latency sorts last.
     */
    fun rankByLatency(
        profiles: List<ProxyProfile>,
        intent: IntentMode = store.settings.value.intentMode
    ): List<ProxyProfile> {
        fun score(p: ProxyProfile): Long {
            val http = p.lastHttpLatencyMs
            val tcp = p.lastTcpLatencyMs
            val base = when {
                http != null -> http
                tcp != null -> tcp + 50_000L // TCP-only ranks after HTTP
                else -> Long.MAX_VALUE / 4
            }
            return when (intent) {
                IntentMode.CHAT -> base
                IntentMode.STREAM -> {
                    // Prefer nodes that completed HTTP (proxy path works end-to-end)
                    if (http != null) http else base + 20_000L
                }
                IntentMode.BANK, IntentMode.PARANOID -> {
                    // Prefer previously tested stable nodes (any measurement)
                    if (http != null || tcp != null) base else Long.MAX_VALUE / 2
                }
                IntentMode.BACKGROUND -> {
                    // Prefer mid latency over flaky unknowns; unknowns last
                    if (http == null && tcp == null) Long.MAX_VALUE / 3 else base + 5_000L
                }
                IntentMode.BALANCED -> base
            }
        }
        return profiles.sortedWith(
            compareBy<ProxyProfile>(
                { score(it) },
                { it.name.lowercase() }
            )
        )
    }

    /**
     * Proxy-tests stale servers of [country] (empty = all), then ranks the quickest,
     * returns the best profile (or null).
     *
     * Always re-ranks from current measurements. [force] only controls whether
     * already-fresh TCP results are re-probed; it never keeps a slow selected node.
     */
    suspend fun findBest(country: String, force: Boolean): ProxyProfile? {
        val candidates = store.profiles.value.filter { ProfileFilter.matches(it, country, "") }
        if (candidates.isEmpty()) return null

        val now = System.currentTimeMillis()
        val stale = candidates.filter {
            force || it.lastProxyTestedAt == null || now - it.lastProxyTestedAt > STALE_MS ||
                (it.lastHttpLatencyMs == null && now - (it.lastProxyTestedAt ?: 0L) > DEAD_RETEST_MS)
        }
        if (stale.isNotEmpty()) {
            val done = AtomicInteger(0)
            _progress.value = "Testing servers… 0/${stale.size}"
            // Measure proxy latency through the actual outbound for every stale candidate.
            // TCP-only probing incorrectly rejects Hysteria2 (QUIC/UDP).
            // Test in batches of 5 (libXray pingBatch limit) so progress advances
            // after each batch instead of staying at 0 for the entire run.
            val batchSize = 5
            for (batch in stale.chunked(batchSize)) {
                val http = try {
                    withContext(Dispatchers.IO) { profileRepository.testHttp(batch) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emptyMap()
                }
                batch.forEach { profile ->
                    profileRepository.updateProxyLatency(profile.id, http[profile.id])
                    _progress.value = "Testing servers… ${done.incrementAndGet()}/${stale.size}"
                }
            }
        }

        val fresh = store.profiles.value.associateBy { it.id }
        val working = candidates.mapNotNull { fresh[it.id] }
            .filter { it.lastHttpLatencyMs != null }
        if (working.isEmpty()) return null
        return rankByLatency(working).firstOrNull()
    }

    /**
     * Ordered candidates for Smart Connect (try-until-connected).
     * Measured nodes first (HTTP, then TCP); never fall back to import order.
     */
    fun orderedCandidates(): List<ProxyProfile> {
        val settings = store.settings.value
        val candidates = store.profiles.value
            .filter { ProfileFilter.matches(it, settings.homeCountry, "") }
        return rankByLatency(candidates)
    }
}
