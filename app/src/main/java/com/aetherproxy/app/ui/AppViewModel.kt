package com.aetherproxy.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.aetherproxy.app.service.LastConnect
import com.aetherproxy.app.data.model.PerAppMode
import com.aetherproxy.app.data.model.ProxyProfile
import com.aetherproxy.app.data.model.VpnSettings
import com.aetherproxy.app.di.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CancellationException
import com.aetherproxy.app.data.model.ConnectionState
import com.aetherproxy.app.data.model.ProfileFilter
import com.aetherproxy.app.data.model.ImportRequest
import com.aetherproxy.app.data.model.ImportRequests
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import com.aetherproxy.app.ui.vm.SmartConnectHelper
import com.aetherproxy.app.ui.vm.CountryHelper
import com.aetherproxy.app.ui.vm.PostUpdateHelper
import com.aetherproxy.app.ui.diagnose.DiagnoseReport
import com.aetherproxy.app.ui.diagnose.DiagnoseRunner

class AppViewModel(private val container: AppContainer) : ViewModel() {
    private val store = container.store
    private val smartHelper = SmartConnectHelper(store, container.profileRepository)
    private val countryHelper = CountryHelper(store, container.appContext)
    private val diagnoseRunner = DiagnoseRunner(
        container.appContext,
        container.vpnController,
        httpProbe = { profile ->
            val ms = runCatching {
                container.profileRepository.testHttp(listOf(profile))[profile.id]
            }.getOrNull()
            ms to com.aetherproxy.app.data.net.ProxyTester.lastErrors[profile.id]
        }
    )


    val uiState: StateFlow<UiState> = combine(
        store.profiles,
        store.subscriptions,
        store.selectedProfileId,
        container.vpnController.status,
        store.settings
    ) { profiles, subscriptions, selectedId, vpnStatus, settings ->
        UiState(
            profiles = profiles,
            subscriptions = subscriptions,
            selectedProfile = profiles.firstOrNull { it.id == selectedId },
            vpnStatus = vpnStatus,
            settings = settings
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = UiState(
            profiles = store.profiles.value,
            subscriptions = store.subscriptions.value,
            selectedProfile = store.selectedProfile(),
            vpnStatus = container.vpnController.status.value,
            settings = store.settings.value
        )
    )

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _refreshingIds = MutableStateFlow<Set<String>>(emptySet())
    val refreshingIds: StateFlow<Set<String>> = _refreshingIds.asStateFlow()

    private val _subscriptionPreview = MutableStateFlow<com.aetherproxy.app.data.repo.SubscriptionRepository.RefreshPreview?>(null)
    val subscriptionPreview: StateFlow<com.aetherproxy.app.data.repo.SubscriptionRepository.RefreshPreview?> = _subscriptionPreview.asStateFlow()

    private val _testingIds = MutableStateFlow<Set<String>>(emptySet())
    val testingIds: StateFlow<Set<String>> = _testingIds.asStateFlow()

    private var bulkTestJob: Job? = null
    private var testGeneration = 0
    private val individualTestJobs = mutableSetOf<Job>()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)
    val events = _events.asSharedFlow()

    fun selectProfile(profileId: String) {
        if (uiState.value.vpnStatus.isActive) {
            emit("Disconnect before switching profiles", isError = true)
            return
        }
        store.selectProfile(profileId)
    }

    /**
     * Tapping a node in Profiles: select it, and if the VPN is already up on a
     * different node, switch the tunnel over to this one (disconnect, then reconnect).
     */
    fun chooseProfile(profileId: String) {
        val profile = store.profiles.value.firstOrNull { it.id == profileId } ?: return
        val status = container.vpnController.status.value
        // A node picked here is what Home connects to until a country is chosen again.
        store.updateSettings(store.settings.value.copy(pinnedProfileId = profileId))
        smartJob?.cancel()
        _smartProgress.value = null
        findJob?.cancel()
        _findingProgress.value = null
        if (status.isActive) {
            if (status.profileId == profileId) return
            store.selectProfile(profileId)
            LastConnect.saveCandidates(container.appContext, listOf(profile))
            container.vpnController.connect(profile, store.settings.value)
            emit("Switching to ${profile.name}…")
        } else {
            store.selectProfile(profileId)
        }
    }

    fun connect() {
        val state = uiState.value
        com.aetherproxy.app.util.DiagLog.log(container.appContext, "vm.connect profile=${state.selectedProfile?.name}")
        val profile = state.selectedProfile
        if (profile == null) {
            emit("Import a subscription or share link first", isError = true)
            return
        }
        if (state.settings.perAppMode == PerAppMode.ALLOW && state.settings.perAppPackages.isEmpty()) {
            emit("Select at least one app for allow-list routing", isError = true)
            return
        }
        LastConnect.saveCandidates(container.appContext, listOf(profile))
        container.vpnController.connect(profile, state.settings)
    }

    fun disconnect() {
        smartJob?.cancel()
        _smartProgress.value = null
        findJob?.cancel()
        _findingProgress.value = null
        smartHelper.clearProgress()
        container.vpnController.disconnect()
    }

    private var smartJob: Job? = null
    private var findJob: Job? = null
    private val _findingProgress = MutableStateFlow<String?>(null)
    val findingProgress: StateFlow<String?> = _findingProgress.asStateFlow()

    fun setHomeCountry(country: String) {
        // Picking a country hands node choice back to the app.
        store.updateSettings(store.settings.value.copy(homeCountry = country, pinnedProfileId = ""))
        if (container.vpnController.status.value.isActive) {
            emit("Country saved. Disconnect and reconnect to use it.")
        } else {
            autoSelectBest(force = true)
        }
    }

    /**
     * Replaces "first in the list" with a measured choice: TCP-test the stale
     * servers of the chosen country, proxy-test the five quickest, select the winner.
     */
    fun setIntentMode(mode: com.aetherproxy.app.data.model.IntentMode) {
        val current = store.settings.value
        val tuned = when (mode) {
            com.aetherproxy.app.data.model.IntentMode.PARANOID -> current.copy(
                intentMode = mode,
                tlsFragment = true,
                dnsMode = if (current.dnsMode == com.aetherproxy.app.data.model.DnsMode.PLAIN)
                    com.aetherproxy.app.data.model.DnsMode.DOH else current.dnsMode,
                dns = if (current.dnsMode == com.aetherproxy.app.data.model.DnsMode.PLAIN)
                    com.aetherproxy.app.data.model.VpnSettings.defaultDnsFor(com.aetherproxy.app.data.model.DnsMode.DOH)
                    else current.dns
            )
            com.aetherproxy.app.data.model.IntentMode.BANK -> current.copy(
                intentMode = mode,
                autoFailover = false // sticky
            )
            else -> current.copy(intentMode = mode)
        }
        store.updateSettings(tuned)
        emit("Mode: ${mode.name.lowercase()}")
    }


    fun autoSelectBest(force: Boolean) {
        if (container.vpnController.status.value.isActive || smartJob?.isActive == true || pipelineBusy) return
        // Never replace a node the user chose on the Profiles tab with a background pick.
        val pinned = store.settings.value.pinnedProfileId
        if (!force && pinned.isNotEmpty() && store.profiles.value.any { it.id == pinned }) return
        findJob?.cancel()
        findJob = viewModelScope.launch {
            val progressJob = launch {
                smartHelper.progress.collect { p -> _findingProgress.value = p }
            }
            try {
                val country = store.settings.value.homeCountry
                val best = smartHelper.findBest(country, force)
                if (best != null && !container.vpnController.status.value.isActive) {
                    store.selectProfile(best.id)
                } else if (best == null && store.profiles.value.any {
                    ProfileFilter.matches(it, country, "")
                }) {
                    emit("No reachable servers in this selection", isError = true)
                }
            } finally {
                progressJob.cancel()
                smartHelper.clearProgress()
                _findingProgress.value = null
            }
        }
    }
    private val _smartProgress = MutableStateFlow<String?>(null)
    val smartProgress: StateFlow<String?> = _smartProgress.asStateFlow()

    fun clearPinned() {
        store.updateSettings(store.settings.value.copy(pinnedProfileId = ""))
        autoSelectBest(force = true)
    }

    fun setProfileFilter(country: String, protocol: String) {
        store.updateSettings(
            store.settings.value.copy(profileFilterCountry = country, profileFilterProtocol = protocol)
        )
    }

    /**
     * Picks the fastest server matching the Home filter (proxy latency first, then
     * TCP) and connects; if a server fails to bring the tunnel up it moves on to the next.
     */
    fun smartConnect() {
        smartJob?.cancel()
        smartJob = viewModelScope.launch {
            try {
                val pinnedProfile = store.profiles.value
                    .firstOrNull { it.id == store.settings.value.pinnedProfileId }
                if (pinnedProfile != null) {
                    store.selectProfile(pinnedProfile.id)
                    connect()
                    return@launch
                }
                findJob?.cancel()
                _findingProgress.value = null
                val country = store.settings.value.homeCountry
                // Always rank by latency (TCP + HTTP top 5) before connecting — never
                // use import / list order.
                val progressJob = launch {
                    smartHelper.progress.collect { p ->
                        _smartProgress.value = p
                        _findingProgress.value = p
                    }
                }
                val best = try {
                    smartHelper.findBest(country, force = false)
                } finally {
                    progressJob.cancel()
                    smartHelper.clearProgress()
                    _findingProgress.value = null
                }
                val ordered = buildList {
                    if (best != null) add(best)
                    smartHelper.orderedCandidates()
                        .filter { it.id != best?.id }
                        .forEach { add(it) }
                }
                val attempts = ordered
                    .filterNot { it.lastProxyTestedAt != null && it.lastHttpLatencyMs == null }
                    .take(MAX_SMART_ATTEMPTS)
                if (attempts.isEmpty()) {
                    emit("No reachable servers in this country", isError = true)
                    return@launch
                }
                LastConnect.saveCandidates(container.appContext, attempts)
                for ((index, profile) in attempts.withIndex()) {
                    if (!isActive) return@launch
                    _smartProgress.value = "Connecting to ${profile.name} (${index + 1}/${attempts.size})…"
                    store.selectProfile(profile.id)
                    // The status flow still holds the previous result until the service reacts;
                    // only accept a result published for THIS node after this connect call.
                    val before = container.vpnController.status.value
                    container.vpnController.connect(profile, store.settings.value)
                    val result = withTimeoutOrNull(25_000L) {
                        container.vpnController.status.first {
                            it !== before && it.profileId == profile.id &&
                                (it.state == ConnectionState.CONNECTED || it.state == ConnectionState.ERROR)
                        }
                    }
                    if (result?.state == ConnectionState.CONNECTED) {
                        emit("Connected to ${profile.name}")
                        return@launch
                    }
                    val failure = result?.error
                    if (failure != null && failure.startsWith("No internet")) {
                        emit(failure, isError = true)
                        return@launch
                    }
                }
                emit("None of the matching servers could connect", isError = true)
            } finally {
                _smartProgress.value = null
            }
        }
    }

    fun refreshVpnState() {
        container.vpnController.refresh()
    }

    fun importSubscription(remark: String, url: String, headers: String = "") {
        if (url.isBlank()) {
            emit("Subscription URL is required", isError = true)
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                container.subscriptionRepository.addSubscription(remark, url, headers)
            }.onSuccess { result ->
                val first = result.profiles.firstOrNull()
                if (first != null && store.selectedProfileId.value == null) {
                    store.selectProfile(first.id)
                }
                emit(
                    "Imported ${result.profiles.size} node${if (result.profiles.size == 1) "" else "s"}" +
                        if (result.skippedLines > 0) " • ${result.skippedLines} skipped" else ""
                )
                runPostUpdate(result.subscription.id)
            }.onFailure { error ->
                emit(error.message ?: "Could not import subscription", isError = true)
            }
            _isBusy.value = false
        }
    }

    fun prepareSubscriptionRefresh(subscriptionId: String) {
        if (subscriptionId in _refreshingIds.value) return
        viewModelScope.launch {
            _refreshingIds.update { it + subscriptionId }
            try {
                _subscriptionPreview.value = container.subscriptionRepository.prepareRefresh(subscriptionId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                emit(error.message ?: "Could not preview subscription update", isError = true)
            } finally {
                _refreshingIds.update { it - subscriptionId }
            }
        }
    }

    fun dismissSubscriptionPreview() {
        _subscriptionPreview.value = null
    }

    fun applySubscriptionPreview() {
        val preview = _subscriptionPreview.value ?: return
        _subscriptionPreview.value = null
        viewModelScope.launch {
            runCatching { container.subscriptionRepository.applyRefresh(preview) }
                .onSuccess { result ->
                    emit("Updated ${result.profiles.size} nodes • +${result.addedCount} added, ${result.removedCount} removed, ${result.retainedCount} retained")
                    runPostUpdate(result.subscription.id)
                }
                .onFailure { error -> emit(error.message ?: "Could not apply subscription update", isError = true) }
        }
    }

    fun refreshSubscription(subscriptionId: String) = prepareSubscriptionRefresh(subscriptionId)

    fun refreshAllSubscriptions() {
        val candidates = store.subscriptions.value.filter { !it.isManual && it.url.isNotBlank() }
        if (candidates.isEmpty()) {
            emit("No URL subscriptions to update")
            return
        }
        if (candidates.size > 1) {
            emit("Review updates one subscription at a time to avoid removing profiles unexpectedly")
            return
        }
        prepareSubscriptionRefresh(candidates.single().id)
    }

    fun editSubscription(subscriptionId: String, remark: String, url: String, headers: String) {
        container.subscriptionRepository.editSubscription(subscriptionId, remark, url, headers)
        emit("Subscription saved")
    }

    private var pipelineBusy = false

    private fun runPostUpdate(subscriptionId: String) {
        val settings = store.settings.value
        if (!settings.postUpdateTest) return
        pipelineBusy = true
        viewModelScope.launch {
            try {
                val helper = PostUpdateHelper(
                    store,
                    container.postUpdatePipeline,
                    container.vpnController,
                    _findingProgress
                )
                val message = helper.run(subscriptionId)
                if (message != null) emit(message)
            } finally {
                _findingProgress.value = null
                pipelineBusy = false
            }
            autoSelectBest(force = false)
        }
    }

    // ---- clipboard + deep links ----
    private val _clipboardLink = MutableStateFlow<String?>(null)
    val clipboardLink: StateFlow<String?> = _clipboardLink.asStateFlow()
    private var dismissedClipboard: String? = null

    fun checkClipboard(text: String?) {
        if (!store.settings.value.clipboardDetection) {
            _clipboardLink.value = null
            return
        }
        val link = ImportRequests.fromText(text)?.link
        _clipboardLink.value = link?.takeIf { it != dismissedClipboard }
    }

    fun dismissClipboard() {
        dismissedClipboard = _clipboardLink.value
        _clipboardLink.value = null
    }

    fun importClipboard() {
        val link = _clipboardLink.value ?: return
        dismissClipboard()
        importManualLink(link)
    }

    val pendingImport: StateFlow<ImportRequest?> = container.pendingImport

    fun dismissPendingImport() {
        container.pendingImport.value = null
    }

    fun confirmPendingImport() {
        val request = container.pendingImport.value ?: return
        container.pendingImport.value = null
        when (request) {
            is ImportRequest.ShareLink -> importManualLink(request.link)
            is ImportRequest.SubscriptionUrl -> importSubscription(request.name, request.url, "")
        }
    }

    fun deleteSubscription(subscriptionId: String) {
        container.subscriptionRepository.deleteSubscription(subscriptionId)
        emit("Subscription removed")
    }

    fun importManualLink(link: String) {
        if (link.isBlank()) {
            emit("Paste a share link first", isError = true)
            return
        }
        viewModelScope.launch {
            runCatching {
                container.subscriptionRepository.importManualLink(link)
            }.onSuccess { profile ->
                store.selectProfile(profile.id)
                emit("Imported ${profile.name}")
            }.onFailure { error ->
                emit(error.message ?: "Unsupported share link", isError = true)
            }
        }
    }

    fun deleteProfile(profileId: String) {
        container.profileRepository.delete(profileId)
        emit("Profile removed")
    }

    fun moveProfile(profileId: String, up: Boolean) {
        container.profileRepository.move(profileId, up)
    }

    private fun runSingleTest(profile: ProxyProfile, block: suspend () -> String) {
        if (profile.id in _testingIds.value) return
        val job = viewModelScope.launch {
            _testingIds.update { it + profile.id }
            try {
                emit(block())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                emit("Test failed: ${error.message}", isError = true)
            } finally {
                _testingIds.update { it - profile.id }
            }
        }
        individualTestJobs += job
        job.invokeOnCompletion { individualTestJobs.remove(job) }
    }

    fun testTcpOne(profile: ProxyProfile) = runSingleTest(profile) {
        val tcp = withContext(Dispatchers.IO) { container.profileRepository.testTcpDetailed(profile) }
        container.profileRepository.updateTcpLatency(profile.id, tcp.connectMs, tcp.dnsMs)
        if (profile.protocol == com.aetherproxy.app.data.model.ProxyProtocol.HYSTERIA2) {
            "${profile.name}: TCP screening not applicable (Hysteria2 uses QUIC/UDP)"
        } else {
            "${profile.name}: DNS ${tcp.dnsMs?.let { "$it ms" } ?: "failed"} • TCP ${tcp.connectMs?.let { "$it ms" } ?: "timeout"}"
        }
    }

    fun testHttpOne(profile: ProxyProfile) = runSingleTest(profile) {
        val ms = withContext(Dispatchers.IO) { container.profileRepository.testHttp(listOf(profile))[profile.id] }
        container.profileRepository.updateProxyLatency(profile.id, ms)
        if (ms != null) {
            "${profile.name}: proxy latency $ms ms"
        } else {
            "${profile.name}: proxy failed: ${com.aetherproxy.app.data.net.ProxyTester.lastErrors[profile.id] ?: "timeout"}"
        }
    }

    fun testLatency(profile: ProxyProfile) {
        if (profile.id in _testingIds.value) return
        val job = viewModelScope.launch {
            _testingIds.update { it + profile.id }
            try {
                val result = try {
                    withContext(Dispatchers.IO) {
                        container.profileRepository.testProfile(profile)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                emit(
                    if (result == null) {
                        "Latency test failed for ${profile.name}"
                    } else {
                        "${profile.name}: DNS ${result.dnsMs?.let { "$it ms" } ?: "N/A"}, " +
                            "TCP ${if (profile.protocol == com.aetherproxy.app.data.model.ProxyProtocol.HYSTERIA2) "N/A" else result.tcpMs?.let { "$it ms" } ?: "timeout"}, " +
                            "proxy ${result.httpMs?.let { "$it ms" }
                                ?: ("failed: " + (com.aetherproxy.app.data.net.ProxyTester
                                    .lastErrors[profile.id] ?: "timeout"))}"
                    },
                    isError = result == null || result.httpMs == null
                )
            } finally {
                _testingIds.update { it - profile.id }
            }
        }
        individualTestJobs += job
        job.invokeOnCompletion { individualTestJobs.remove(job) }
    }

    fun testAllProfiles() {
        val profiles = uiState.value.profiles
        if (profiles.isEmpty()) {
            emit("No profiles to test", isError = true)
            return
        }
        val groups = profiles.map { it.subscriptionId }.distinct()
        testProfiles(profiles, sortSubscriptionIds = groups)
    }

    fun saveConnectionTweaks(
        profile: ProxyProfile,
        name: String,
        sni: String,
        host: String,
        path: String,
        pinnedCert: String
    ) {
        if (uiState.value.vpnStatus.isActive && uiState.value.selectedProfile?.id == profile.id) {
            emit("Disconnect first; changes apply on the next connection", isError = true)
        }
        store.updateProfile(
            profile.copy(
                name = name.trim().ifEmpty { profile.name },
                customSni = sni.trim().ifEmpty { null },
                customHost = host.trim().ifEmpty { null },
                customPath = path.trim().ifEmpty { null },
                customPinnedCert = pinnedCert.trim().ifEmpty { null }
            )
        )
        emit("Saved changes to ${profile.name}")
    }

    init {
        viewModelScope.launch { countryHelper.watchAndDetect() }
    }

    init {
        // Once the profile set settles (and countries are detected), pick the fastest server.
        viewModelScope.launch {
            store.profiles
                .map { list -> list.map { it.id }.toSet() to list.count { it.countryCode == null } }
                .distinctUntilChanged()
                .filter { it.first.isNotEmpty() && it.second == 0 }
                .collectLatest {
                    delay(600)
                    autoSelectBest(force = false)
                }
        }
    }

    fun redetectCountries() {
        countryHelper.clearAndRequestRedetect()
        emit("Detecting countries…")
        viewModelScope.launch { countryHelper.detectPending() }
    }

    fun retestTcp(profiles: List<ProxyProfile>) {
        if (profiles.isEmpty()) return emit("No profiles to test", isError = true)
        testProfiles(profiles, emptyList(), doTcp = true, doHttp = false)
    }

    fun retestLatency(profiles: List<ProxyProfile>) {
        if (profiles.isEmpty()) return emit("No profiles to test", isError = true)
        testProfiles(profiles, emptyList(), doTcp = false, doHttp = true)
    }

    fun removeProfiles(ids: Set<String>) {
        val state = uiState.value
        // Never delete the node the live tunnel is using.
        val protectedId = state.selectedProfile?.id.takeIf { state.vpnStatus.isActive }
        val toRemove = ids - setOfNotNull(protectedId)
        if (toRemove.isEmpty()) return emit("Nothing to remove", isError = true)
        container.profileRepository.deleteMany(toRemove)
        emit("Removed ${toRemove.size} profile(s)")
    }

    fun testSubscription(subscriptionId: String) {
        val profiles = uiState.value.profiles.filter { it.subscriptionId == subscriptionId }
        if (profiles.isEmpty()) {
            emit("No profiles in this subscription", isError = true)
            return
        }
        testProfiles(profiles, sortSubscriptionIds = listOf(subscriptionId))
    }

    /**
     * TCP tests run eight-at-a-time directly from the UI process. The real
     * Proxy latency test uses a temporary Xray instance through libXray (batches of
     * five); Aether's own UID is excluded from the VPN, so these sockets do
     * not enter the tunnel.
     */
    private fun testProfiles(
        profiles: List<ProxyProfile>,
        sortSubscriptionIds: List<String>,
        doTcp: Boolean = true,
        doHttp: Boolean = true
    ) {
        val generation = ++testGeneration
        bulkTestJob?.cancel()
        individualTestJobs.toList().forEach { it.cancel() }
        individualTestJobs.clear()
        bulkTestJob = viewModelScope.launch {
            _testingIds.value = profiles.map { it.id }.toSet()
            try {
                val semaphore = Semaphore(8)
                if (doTcp) coroutineScope {
                    profiles.map { profile ->
                        async(Dispatchers.IO) {
                            semaphore.withPermit {
                                val tcp = try {
                                    container.profileRepository.testTcpDetailed(profile)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    null
                                }
                                container.profileRepository.updateTcpLatency(
                                    profile.id,
                                    tcp?.connectMs,
                                    tcp?.dnsMs
                                )
                                // Clear this profile's testing indicator as soon as TCP finishes
                                // when HTTP is not also requested.
                                if (!doHttp && testGeneration == generation) {
                                    _testingIds.update { it - profile.id }
                                }
                            }
                        }
                    }.awaitAll()
                }

                if (!isActive) return@launch
                if (doHttp) {
                    // Process in batches of 5 so UI can clear testing spinners and
                    // progress advances instead of staying frozen until the end.
                    for (batch in profiles.chunked(5)) {
                        if (!isActive) return@launch
                        val httpResults = try {
                            container.profileRepository.testHttp(batch)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            emptyMap()
                        }
                        batch.forEach { profile ->
                            container.profileRepository.updateProxyLatency(
                                profile.id,
                                httpResults[profile.id]
                            )
                        }
                        if (testGeneration == generation) {
                            _testingIds.update { current -> current - batch.map { it.id }.toSet() }
                        }
                    }
                }
                if (doTcp && doHttp) {
                    sortSubscriptionIds.forEach { container.profileRepository.sortByLatency(it) }
                }
                emit(
                    when {
                        doTcp && doHttp -> "Proxy latency test finished for ${profiles.size} profile(s)"
                        doTcp -> "TCP retest finished for ${profiles.size} profile(s)"
                        else -> "Proxy latency test finished for ${profiles.size} profile(s)"
                    }
                )
            } finally {
                if (testGeneration == generation) {
                    _testingIds.value = emptySet()
                }
            }
        }
    }

    fun cancelTests() {
        testGeneration++
        bulkTestJob?.cancel()
        bulkTestJob = null
        individualTestJobs.toList().forEach { it.cancel() }
        individualTestJobs.clear()
        _testingIds.value = emptySet()
    }

    fun exportBackup(uri: android.net.Uri) {
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val out = container.appContext.contentResolver.openOutputStream(uri, "wt")
                        ?: error("Cannot open the file")
                    out.use { it.write(store.exportBackup().toByteArray()) }
                }
            }
            emit(
                if (result.isSuccess) "Backup saved" else "Backup failed: ${result.exceptionOrNull()?.message}",
                isError = result.isFailure
            )
        }
    }

    fun importBackup(uri: android.net.Uri) {
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val text = container.appContext.contentResolver.openInputStream(uri)
                        ?.use { it.readBytes().toString(Charsets.UTF_8) }
                        ?: error("Cannot open the file")
                    store.restoreBackup(text)
                }
            }
            emit(
                if (result.isSuccess) "Backup restored" else "Restore failed: ${result.exceptionOrNull()?.message}",
                isError = result.isFailure
            )
        }
    }

    // ---- diagnose ----
    private val _diagnoseReport = MutableStateFlow<DiagnoseReport?>(null)
    val diagnoseReport: StateFlow<DiagnoseReport?> = _diagnoseReport.asStateFlow()
    private val _diagnoseRunning = MutableStateFlow(false)
    val diagnoseRunning: StateFlow<Boolean> = _diagnoseRunning.asStateFlow()
    private var diagnoseJob: Job? = null

    fun runDiagnose() {
        if (_diagnoseRunning.value) return
        diagnoseJob?.cancel()
        diagnoseJob = viewModelScope.launch {
            _diagnoseRunning.value = true
            try {
                diagnoseRunner.run(
                    profile = store.selectedProfile(),
                    settings = store.settings.value,
                    onUpdate = { _diagnoseReport.value = it }
                )
            } finally {
                _diagnoseRunning.value = false
            }
        }
    }

    fun updateSettings(settings: VpnSettings) {
        store.updateSettings(settings)
    }

    fun setPerAppPackages(packages: List<String>) {
        store.updateSettings(store.settings.value.copy(perAppPackages = packages))
    }

    fun togglePerAppPackage(packageName: String) {
        val current = store.settings.value.perAppPackages.toMutableList()
        if (!current.remove(packageName)) current += packageName
        setPerAppPackages(current)
    }

    fun setPerAppMode(mode: PerAppMode) {
        store.updateSettings(store.settings.value.copy(perAppMode = mode))
    }

    fun resetSettings() {
        store.updateSettings(VpnSettings())
        emit("Tunnel settings reset")
    }

    private fun emit(message: String, isError: Boolean = false) {
        _events.tryEmit(UiEvent(message, isError))
    }
}


class AppViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(AppViewModel::class.java)) {
            return AppViewModel(container) as T
        }
        throw IllegalArgumentException("Unknown ViewModel: ${modelClass.name}")
    }
}

private const val MAX_SMART_ATTEMPTS = 8
