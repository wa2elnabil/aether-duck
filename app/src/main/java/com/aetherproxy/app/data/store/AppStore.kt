package com.aetherproxy.app.data.store

import com.aetherproxy.app.data.model.BackupData
import com.aetherproxy.app.data.model.ProfileFingerprint
import com.aetherproxy.app.data.model.ProxyProfile
import com.aetherproxy.app.data.model.Subscription
import com.aetherproxy.app.data.model.VpnSettings
import com.tencent.mmkv.MMKV
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Single source of truth for subscriptions, profiles and preferences.
 *
 * MMKV is opened in multi-process mode because [com.aetherproxy.app.service.ProxyVpnService]
 * lives in the `:vpn` process while the UI writes the selection and settings.
 */
class AppStore(
    private val mmkv: MMKV = MMKV.mmkvWithID(STORE_ID, MMKV.MULTI_PROCESS_MODE),
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }
) {
    private val _subscriptions = MutableStateFlow(loadSubscriptions())
    val subscriptions: StateFlow<List<Subscription>> = _subscriptions.asStateFlow()

    private val _profiles = MutableStateFlow(loadProfiles())
    val profiles: StateFlow<List<ProxyProfile>> = _profiles.asStateFlow()

    private val _selectedProfileId = MutableStateFlow(mmkv.decodeString(KEY_SELECTED, null))
    val selectedProfileId: StateFlow<String?> = _selectedProfileId.asStateFlow()

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<VpnSettings> = _settings.asStateFlow()

    init {
        ensureSelectionIsValid()
    }

    @Synchronized
    fun upsertSubscription(subscription: Subscription, profiles: List<ProxyProfile>) {
        val subscriptions = _subscriptions.value.toMutableList()
        val existingIndex = subscriptions.indexOfFirst { it.id == subscription.id }
        if (existingIndex >= 0) subscriptions[existingIndex] = subscription else subscriptions += subscription
        subscriptions.sortBy { it.createdAt }
        mmkv.encode(KEY_SUBSCRIPTIONS, json.encodeToString(subscriptions))
        _subscriptions.value = subscriptions

        val retained = _profiles.value.filterNot { it.subscriptionId == subscription.id }
        val previous = _profiles.value.associateBy { it.id }
        val incoming = profiles.mapIndexed { index, profile ->
            val old = previous[profile.id]
            profile.copy(
                subscriptionId = subscription.id,
                sortOrder = index,
                customSni = old?.customSni,
                customHost = old?.customHost,
                customPath = old?.customPath,
                customAllowInsecure = old?.customAllowInsecure ?: false,
                customPinnedCert = old?.customPinnedCert,
                countryCode = old?.countryCode,
                lastLatencyMs = old?.lastLatencyMs,
                lastTcpLatencyMs = old?.lastTcpLatencyMs,
                lastDnsLatencyMs = old?.lastDnsLatencyMs,
                lastHttpLatencyMs = old?.lastHttpLatencyMs,
                lastTcpTestedAt = old?.lastTcpTestedAt,
                lastProxyTestedAt = old?.lastProxyTestedAt,
                consecutiveProxyFailures = old?.consecutiveProxyFailures ?: 0,
                lastProxyFailureAt = old?.lastProxyFailureAt,
                lastTestedAt = old?.lastTestedAt
            )
        }
        val combined = retained + incoming
        val deduped = if (_settings.value.dedupeAcrossSubscriptions) {
            // Keep first occurrence (prefer existing retained nodes over new duplicates).
            val seen = linkedSetOf<String>()
            combined.filter { profile ->
                val key = ProfileFingerprint.of(profile)
                if (key in seen) false else {
                    seen += key
                    true
                }
            }
        } else {
            combined
        }
        val merged = deduped.sortedWith(
            compareBy<ProxyProfile> { it.subscriptionId }.thenBy { it.sortOrder }
        )
        persistProfiles(merged)
        ensureSelectionIsValid(merged)
    }

    @Synchronized
    fun updateSubscription(subscription: Subscription) {
        val subscriptions = _subscriptions.value.map {
            if (it.id == subscription.id) subscription else it
        }
        mmkv.encode(KEY_SUBSCRIPTIONS, json.encodeToString(subscriptions))
        _subscriptions.value = subscriptions
    }

    @Synchronized
    fun deleteSubscription(subscriptionId: String) {
        val subscriptions = _subscriptions.value.filterNot { it.id == subscriptionId }
        mmkv.encode(KEY_SUBSCRIPTIONS, json.encodeToString(subscriptions))
        _subscriptions.value = subscriptions
        val remaining = _profiles.value.filterNot { it.subscriptionId == subscriptionId }
        persistProfiles(remaining)
        ensureSelectionIsValid(remaining)
    }

    @Synchronized
    fun addProfile(profile: ProxyProfile) {
        val existing = _profiles.value.indexOfFirst { it.rawLink == profile.rawLink }
        val updated = _profiles.value.toMutableList()
        if (existing >= 0) {
            updated[existing] = profile.copy(
                id = updated[existing].id,
                sortOrder = updated[existing].sortOrder,
                addedAt = updated[existing].addedAt
            )
        } else {
            updated += profile.copy(sortOrder = updated.count { it.subscriptionId == profile.subscriptionId })
        }
        persistProfiles(updated)
        ensureSelectionIsValid(updated)
    }

    @Synchronized
    fun deleteProfile(profileId: String) {
        val updated = _profiles.value.filterNot { it.id == profileId }
        persistProfiles(updated)
        ensureSelectionIsValid(updated)
    }

    @Synchronized
    fun updateProfile(profile: ProxyProfile) {
        val updated = _profiles.value.map { if (it.id == profile.id) profile else it }
        persistProfiles(updated)
    }

    @Synchronized
    fun setCountries(codes: Map<String, String>) {
        if (codes.isEmpty()) return
        persistProfiles(_profiles.value.map { p -> codes[p.id]?.let { p.copy(countryCode = it) } ?: p })
    }

    @Synchronized
    fun clearCountries() {
        persistProfiles(_profiles.value.map { it.copy(countryCode = null) })
    }

    @Synchronized
    fun deleteProfiles(ids: Set<String>) {
        if (ids.isEmpty()) return
        val updated = _profiles.value.filterNot { it.id in ids }
        persistProfiles(updated)
        ensureSelectionIsValid(updated)
    }

    @Synchronized
    fun selectProfile(profileId: String) {
        if (_profiles.value.none { it.id == profileId }) return
        mmkv.encode(KEY_SELECTED, profileId)
        _selectedProfileId.value = profileId
    }

    @Synchronized
    fun moveProfile(profileId: String, moveUp: Boolean) {
        val all = _profiles.value.toMutableList()
        val index = all.indexOfFirst { it.id == profileId }
        if (index < 0) return
        val subscriptionId = all[index].subscriptionId
        val sameGroupIndices = all.indices.filter { all[it].subscriptionId == subscriptionId }
        val position = sameGroupIndices.indexOf(index)
        val targetPosition = if (moveUp) position - 1 else position + 1
        if (targetPosition !in sameGroupIndices.indices) return
        val targetIndex = sameGroupIndices[targetPosition]
        val temp = all[index]
        all[index] = all[targetIndex]
        all[targetIndex] = temp
        // Re-number only the affected group.
        var order = 0
        val renumbered = all.map {
            if (it.subscriptionId == subscriptionId) it.copy(sortOrder = order++) else it
        }
        persistProfiles(renumbered)
    }

    @Synchronized
    fun updateTcpLatency(profileId: String, tcpLatencyMs: Long?, dnsLatencyMs: Long? = null) {
        val now = System.currentTimeMillis()
        persistProfiles(_profiles.value.map { profile ->
            if (profile.id != profileId) profile else profile.copy(
                lastTcpLatencyMs = tcpLatencyMs,
                lastDnsLatencyMs = dnsLatencyMs,
                lastTcpTestedAt = now,
                lastLatencyMs = tcpLatencyMs,
                lastTestedAt = maxOf(profile.lastTestedAt ?: 0L, now)
            )
        })
    }

    @Synchronized
    fun updateProxyLatency(profileId: String, proxyLatencyMs: Long?) {
        val now = System.currentTimeMillis()
        persistProfiles(_profiles.value.map { profile ->
            if (profile.id != profileId) profile else {
                val previousFailureAt = profile.lastProxyFailureAt
                val countFailure = proxyLatencyMs == null &&
                    (previousFailureAt == null || now - previousFailureAt >= MIN_FAILURE_ROUND_GAP_MS)
                profile.copy(
                    lastHttpLatencyMs = proxyLatencyMs,
                    lastProxyTestedAt = now,
                    consecutiveProxyFailures = when {
                        proxyLatencyMs != null -> 0
                        countFailure -> profile.consecutiveProxyFailures + 1
                        else -> profile.consecutiveProxyFailures
                    },
                    lastProxyFailureAt = if (proxyLatencyMs != null) null
                        else if (countFailure) now else previousFailureAt,
                    lastTestedAt = maxOf(profile.lastTestedAt ?: 0L, now)
                )
            }
        })
    }

    /** Compatibility helper for callers that intentionally test both metrics together. */
    @Synchronized
    fun updateLatency(profileId: String, tcpLatencyMs: Long?, httpLatencyMs: Long? = null) {
        updateTcpLatency(profileId, tcpLatencyMs)
        updateProxyLatency(profileId, httpLatencyMs)
    }

    companion object {
        private const val MIN_FAILURE_ROUND_GAP_MS = 30 * 60 * 1000L
        private const val STORE_ID = "aether_store"
        private const val KEY_SUBSCRIPTIONS = "subscriptions_v1"
        private const val KEY_PROFILES = "profiles_v1"
        private const val KEY_SELECTED = "selected_profile_v1"
        private const val KEY_SETTINGS = "settings_v1"
        const val MANUAL_SUBSCRIPTION_ID = "manual"
    }

    /** Sorts one subscription by real HTTP latency first, then TCP latency. */
    @Synchronized
    fun sortByLatency(subscriptionId: String) {
        val all = _profiles.value.toMutableList()
        val indices = all.indices.filter { all[it].subscriptionId == subscriptionId }
        if (indices.size < 2) return
        val ordered = indices.map { all[it] }
            .sortedWith(
                compareBy<ProxyProfile> { it.lastHttpLatencyMs ?: Long.MAX_VALUE }
                    .thenBy { it.lastTcpLatencyMs ?: Long.MAX_VALUE }
                    .thenBy { it.sortOrder }
            )
        indices.forEachIndexed { position, index ->
            all[index] = ordered[position].copy(sortOrder = position)
        }
        persistProfiles(all)
    }

    @Synchronized
    fun updateSettings(settings: VpnSettings) {
        val normalized = settings.normalized()
        mmkv.encode(KEY_SETTINGS, json.encodeToString(normalized))
        _settings.value = normalized
    }

    @Synchronized
    fun exportBackup(): String = json.encodeToString(
        BackupData(
            subscriptions = _subscriptions.value,
            profiles = _profiles.value,
            selectedProfileId = _selectedProfileId.value,
            settings = _settings.value
        )
    )

    @Synchronized
    fun restoreBackup(text: String) {
        val backup = json.decodeFromString<BackupData>(text)
        require(backup.version == 1) { "Unsupported backup version ${backup.version}" }
        mmkv.encode(KEY_SUBSCRIPTIONS, json.encodeToString(backup.subscriptions))
        _subscriptions.value = backup.subscriptions
        persistProfiles(backup.profiles)
        val settings = backup.settings.normalized()
        mmkv.encode(KEY_SETTINGS, json.encodeToString(settings))
        _settings.value = settings
        backup.selectedProfileId?.takeIf { id -> backup.profiles.any { it.id == id } }?.let {
            mmkv.encode(KEY_SELECTED, it)
            _selectedProfileId.value = it
        }
        ensureSelectionIsValid()
    }

    fun selectedProfile(): ProxyProfile? =
        _profiles.value.firstOrNull { it.id == _selectedProfileId.value }

    private fun ensureSelectionIsValid(candidates: List<ProxyProfile> = _profiles.value) {
        val selected = _selectedProfileId.value
        if (selected != null && candidates.any { it.id == selected }) return
        val replacement = candidates.firstOrNull()?.id
        if (replacement == null) {
            mmkv.removeValueForKey(KEY_SELECTED)
        } else {
            mmkv.encode(KEY_SELECTED, replacement)
        }
        _selectedProfileId.value = replacement
    }

    private fun persistProfiles(profiles: List<ProxyProfile>) {
        val ordered = profiles.sortedWith(
            compareBy<ProxyProfile> { it.subscriptionId }.thenBy { it.sortOrder }.thenBy { it.addedAt }
        )
        mmkv.encode(KEY_PROFILES, json.encodeToString(ordered))
        _profiles.value = ordered
    }

    private fun loadSubscriptions(): List<Subscription> = runCatching {
        mmkv.decodeString(KEY_SUBSCRIPTIONS)?.let {
            json.decodeFromString<List<Subscription>>(it)
        } ?: emptyList()
    }.getOrElse { emptyList() }

    private fun loadProfiles(): List<ProxyProfile> = runCatching {
        mmkv.decodeString(KEY_PROFILES)?.let {
            json.decodeFromString<List<ProxyProfile>>(it)
        } ?: emptyList()
    }.getOrElse { emptyList() }

    private fun loadSettings(): VpnSettings = runCatching {
        mmkv.decodeString(KEY_SETTINGS)?.let {
            json.decodeFromString<VpnSettings>(it)
        } ?: VpnSettings()
    }.getOrElse { VpnSettings() }

}
