package com.aetherproxy.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.RemoteCallbackList
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.aetherproxy.app.MainActivity
import com.aetherproxy.app.R
import com.aetherproxy.app.core.CoreException
import com.aetherproxy.app.core.CoreManager
import com.aetherproxy.app.data.model.ConnectionState
import com.aetherproxy.app.data.model.ProxyProfile
import com.aetherproxy.app.data.model.VpnSettings
import com.aetherproxy.app.data.model.VpnStatus
import com.aetherproxy.app.util.Format
import com.aetherproxy.app.util.TunAddresses
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class ProxyVpnService : VpnService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val listeners = RemoteCallbackList<IVpnStateListener>()
    private val transitionMutex = Mutex()

    private lateinit var coreManager: CoreManager
    private var tunInterface: ParcelFileDescriptor? = null
    private var connectJob: Job? = null
    private var statsJob: Job? = null
    private var healthJob: Job? = null
    private var failoverIndex = 0
    private var lastSettings: VpnSettings = VpnSettings()
    private var lastProfile: ProxyProfile? = null

    @Volatile
    private var wantConnected = false

    @Volatile
    private var pendingReconnect = false

    @Volatile
    private var exitIp: String? = null

    @Volatile
    private var exitCountry: String? = null

    @Volatile
    private var currentNetwork: Network? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    @Volatile
    private var status = VpnStatus()

    private val binder = object : IVpnService.Stub() {
        override fun getStatus(): String = ServiceJson.encode(this@ProxyVpnService.status)

        override fun registerListener(listener: IVpnStateListener?) {
            if (listener == null) return
            listeners.register(listener)
            runCatching { listener.onStateChanged(ServiceJson.encode(this@ProxyVpnService.status)) }
        }

        override fun unregisterListener(listener: IVpnStateListener?) {
            if (listener == null) return
            listeners.unregister(listener)
        }
    }

    override fun onCreate() {
        super.onCreate()
        com.aetherproxy.app.util.DiagLog.log(this, "service onCreate")
        coreManager = CoreManager(filesDir, log = { com.aetherproxy.app.util.DiagLog.log(this, it) })
        createNotificationChannel()
        registerNetworkWatcher()
    }

    override fun onBind(intent: Intent?): IBinder? {
        // The system binds with VpnService.SERVICE_INTERFACE and expects the
        // framework's internal Callback binder. The UI uses a private action
        // for its typed status interface.
        return when (intent?.action) {
            VpnService.SERVICE_INTERFACE -> super.onBind(intent)
            VpnContract.ACTION_BIND_STATUS -> binder
            else -> null
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        com.aetherproxy.app.util.DiagLog.log(this, "onStartCommand action=${intent?.action}")
        when (intent?.action) {
            VpnContract.ACTION_CONNECT -> handleConnectIntent(intent)
            VpnContract.ACTION_DISCONNECT -> {
                wantConnected = false
                pendingReconnect = false
                startForegroundCompat(
                    buildNotification(
                        title = "Disconnecting…",
                        text = status.profileName ?: getString(R.string.app_name),
                        ongoing = true
                    )
                )
                connectJob?.cancel()
                scope.launch {
                    transitionMutex.withLock { disconnectLocked(stopService = true) }
                }
            }
            VpnContract.ACTION_RECHECK -> handleRecheck()
            else -> {
                if (intent?.action == VpnService.SERVICE_INTERFACE && !status.isActive) {
                    // Started by Android's Always-on VPN: bring back the last connection.
                    val last = LastConnect.load(this)
                    if (last != null) {
                        com.aetherproxy.app.util.DiagLog.log(this, "always-on start -> reconnecting last profile")
                        startConnect(last.first, last.second)
                    } else {
                        stopSelf()
                    }
                } else if (!status.isActive) {
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    /** Notification action: re-rank saved candidates (when connected) or reconnect the last node. */
    private fun handleRecheck() {
        val last = if (lastProfile == null) LastConnect.load(this) else null
        val profile = lastProfile ?: last?.first
        if (profile == null) {
            if (!status.isActive) stopSelf()
            return
        }
        val settings = if (lastProfile != null) lastSettings else last!!.second
        lastProfile = profile
        lastSettings = settings
        wantConnected = true
        startForegroundCompat(
            buildNotification(
                title = "Rechecking…",
                text = profile.name,
                ongoing = true
            )
        )
        connectJob?.cancel()
        connectJob = scope.launch {
            val target = if (status.state == ConnectionState.CONNECTED) {
                pickBestCandidate(settings) ?: profile
            } else {
                profile
            }
            transitionMutex.withLock { connect(target, settings) }
        }
    }

    private fun handleConnectIntent(intent: Intent) {
        val profile = ServiceJson.decode<ProxyProfile>(intent.getStringExtra(VpnContract.EXTRA_PROFILE))
        val settings = ServiceJson.decode<VpnSettings>(intent.getStringExtra(VpnContract.EXTRA_SETTINGS))
            ?.normalized()
        if (profile == null || settings == null) {
            startForegroundCompat(
                buildNotification(
                    title = "Connection failed",
                    text = "Missing profile configuration",
                    ongoing = true
                )
            )
            publishStatus(
                VpnStatus(
                    state = ConnectionState.ERROR,
                    error = "Missing profile configuration"
                )
            )
            stopSelf()
            return
        }

        startConnect(profile, settings)
    }

    private fun startConnect(profile: ProxyProfile, settings: VpnSettings) {
        lastSettings = settings
        lastProfile = profile
        wantConnected = true
        LastConnect.save(this, profile, settings)
        // This must happen before any blocking work on Android 8+.
        startForegroundCompat(
            buildNotification(
                title = getString(R.string.notification_title_connecting),
                text = "${profile.name} • ${profile.protocol.displayName}",
                ongoing = true
            )
        )

        connectJob?.cancel()
        connectJob = scope.launch {
            transitionMutex.withLock {
                connect(profile, settings)
            }
        }
    }

    private suspend fun connect(profile: ProxyProfile, settings: VpnSettings) {
        try {
            if (status.isActive || tunInterface != null) {
                disconnectLocked(stopService = false)
            }
            lastSettings = settings
            if (!hasInternet()) {
                pendingReconnect = true
                throw CoreException("No internet connection. Turn on Wi-Fi or mobile data and Aether will connect automatically.")
            }
            pendingReconnect = false
            exitIp = null
            exitCountry = null
            publishStatus(
                VpnStatus(
                    state = ConnectionState.CONNECTING,
                    profileId = profile.id,
                    profileName = profile.name,
                    protocol = profile.protocol.displayName,
                    server = profile.endpoint
                )
            )

            // Build, structurally validate and ask Xray to construct the
            // config before installing a VPN interface.
            val prepared = coreManager.prepare(profile, settings) { fd -> protect(fd) }

            val builder = buildVpnInterface(profile, settings)
            val previousTun = tunInterface
            val pfd = builder.establish()
                ?: throw CoreException("Android refused to establish the TUN interface")
            tunInterface = pfd
            // A new interface replaces the kept one; close our stale handle.
            if (previousTun != null && previousTun !== pfd) runCatching { previousTun.close() }
            updateUnderlyingNetwork()
            Log.i(
                TAG,
                "TUN created fd=${pfd.fd} mtu=${settings.mtu} " +
                    "ipv4=${TunAddresses.normalizeIpv4(settings.ipv4Address)} " +
                    "ipv6=${settings.ipv6Enabled} protocol=${profile.protocol.displayName} " +
                    "socks=127.0.0.1:${prepared.socksPort}"
            )

            // Required order: bridge first (with the raw fd + SOCKS port),
            // then the core, then wait for the listener before CONNECTED.
            coreManager.start(prepared, pfd.fd)

            // Keep the service's source of truth aligned with the profile that
            // actually reached CONNECTED (including automatic failover attempts).
            lastProfile = profile
            lastSettings = settings
            LastConnect.save(this, profile, settings)
            publishStatus(
                VpnStatus(
                    state = ConnectionState.CONNECTED,
                    profileId = profile.id,
                    profileName = profile.name,
                    protocol = profile.protocol.displayName,
                    server = profile.endpoint,
                    connectedSince = System.currentTimeMillis()
                )
            )
            com.aetherproxy.app.util.DiagLog.log(this, "connect OK")
            startStatsLoop()
            startExitProbe(profile.id, prepared.socksPort)
            startHealthMonitor(prepared.socksPort)
        } catch (cancelled: CancellationException) {
            cleanupTransport(keepTun = holdTunOnFailure())
            throw cancelled
        } catch (error: Throwable) {
            com.aetherproxy.app.util.DiagLog.log(this, "connect FAILED: ${android.util.Log.getStackTraceString(error)}")
            val keepTun = holdTunOnFailure()
            cleanupTransport(keepTun = keepTun)
            val message = (error.message ?: "Unable to start the VPN") +
                if (keepTun && tunInterface != null) " Traffic is blocked (kill switch) until you reconnect or disconnect." else ""
            publishStatus(
                VpnStatus(
                    state = ConnectionState.ERROR,
                    profileId = profile.id,
                    profileName = profile.name,
                    protocol = profile.protocol.displayName,
                    server = profile.endpoint,
                    error = message
                )
            )
            updateNotification(
                buildNotification(
                    title = "Connection failed",
                    text = message,
                    ongoing = false
                ),
                force = true
            )
            // Don't leave a stuck "connecting" foreground service behind.
            runCatching {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
            }
        }
    }

    /** One request through the tunnel's own SOCKS port tells us where traffic really exits. */
    private fun startExitProbe(profileId: String, port: Int) {
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val ip = fetchExitIp(port) ?: return@launch
            exitIp = ip
            exitCountry = com.aetherproxy.app.util.GeoIp.lookup(this@ProxyVpnService, ip)
            val current = status
            if (current.state == ConnectionState.CONNECTED && current.profileId == profileId) {
                publishStatus(current.copy(exitIp = exitIp, exitCountry = exitCountry))
            }
        }
    }

    private fun fetchExitIp(port: Int): String? {
        val proxy = java.net.Proxy(
            java.net.Proxy.Type.SOCKS,
            java.net.InetSocketAddress("127.0.0.1", port)
        )
        for (url in listOf("https://api.ipify.org", "https://checkip.amazonaws.com")) {
            try {
                val conn = java.net.URL(url).openConnection(proxy) as java.net.HttpURLConnection
                conn.connectTimeout = 8_000
                conn.readTimeout = 8_000
                val text = try {
                    conn.inputStream.bufferedReader().use { it.readText() }.trim()
                } finally {
                    conn.disconnect()
                }
                if (Regex("^[0-9a-fA-F:.]{3,45}$").matches(text)) return text
            } catch (_: Exception) {
                // try the next source
            }
        }
        return null
    }

    private fun hasInternet(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun updateUnderlyingNetwork() {
        if (tunInterface == null) return
        runCatching { setUnderlyingNetworks(currentNetwork?.let { arrayOf(it) }) }
    }

    /**
     * This process is excluded from its own VPN, so the default network seen
     * here is always the real Wi-Fi / mobile network.
     */
    private fun registerNetworkWatcher() {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = onNetworkAvailable(network)

            override fun onLost(network: Network) {
                // A callback for an old network can arrive after a replacement
                // network is already active. Only clear the currently selected
                // network, then tell Android to stop advertising the lost one
                // as the VPN's underlying transport.
                if (network == currentNetwork) {
                    currentNetwork = null
                    updateUnderlyingNetwork()
                    com.aetherproxy.app.util.DiagLog.log(
                        this@ProxyVpnService,
                        "underlying network lost; waiting for replacement"
                    )
                }
            }
        }
        runCatching {
            cm.registerDefaultNetworkCallback(callback)
            networkCallback = callback
        }
    }

    private fun onNetworkAvailable(network: Network) {
        val previous = currentNetwork
        currentNetwork = network
        if (previous == network) return
        val profile = lastProfile ?: return
        if (!wantConnected) return
        val settings = lastSettings
        val shouldReconnect = pendingReconnect ||
            (settings.reconnectOnNetworkChange && status.state == ConnectionState.CONNECTED)
        updateUnderlyingNetwork()
        if (!shouldReconnect) return
        com.aetherproxy.app.util.DiagLog.log(this, "network changed -> reconnecting")
        connectJob?.cancel()
        connectJob = scope.launch {
            delay(1_500L)
            val target = if (settings.qualityRecheckOnNetworkChange) {
                pickBestCandidate(settings) ?: profile
            } else profile
            transitionMutex.withLock { connect(target, settings) }
        }
    }

    /** Light TCP probe of saved smart-connect candidates; returns the fastest reachable. */
    private suspend fun pickBestCandidate(settings: VpnSettings): ProxyProfile? {
        val candidates = LastConnect.loadCandidates(this)
            .ifEmpty { listOfNotNull(lastProfile) }
        if (candidates.isEmpty()) return null
        return withContext(Dispatchers.IO) {
            data class Ranked(val profile: ProxyProfile, val ms: Long)
            val ranked = candidates.mapNotNull { p ->
                val start = System.nanoTime()
                val ok = runCatching {
                    java.net.Socket().use { s ->
                        s.connect(java.net.InetSocketAddress(p.server, p.port), 2_500)
                    }
                    true
                }.getOrDefault(false)
                if (!ok) null else Ranked(p, (System.nanoTime() - start) / 1_000_000L)
            }.sortedBy { it.ms }
            ranked.firstOrNull()?.profile
        }
    }

    private fun startHealthMonitor(socksPort: Int) {
        healthJob?.cancel()
        if (!lastSettings.autoFailover) return
        healthJob = scope.launch(Dispatchers.IO) {
            delay(25_000L)
            var misses = 0
            while (isActive && wantConnected && status.state == ConnectionState.CONNECTED) {
                if (fetchExitIp(socksPort) != null) {
                    misses = 0
                    delay(60_000L)
                } else {
                    misses++
                    if (misses >= 3) {
                        com.aetherproxy.app.util.DiagLog.log(
                            this@ProxyVpnService,
                            "health: 3 exit probes failed -> failover"
                        )
                        attemptFailover()
                        break
                    }
                    delay(8_000L)
                }
            }
        }
    }

    private suspend fun attemptFailover() {
        if (!lastSettings.autoFailover || !wantConnected) return
        val candidates = LastConnect.loadCandidates(this)
            .ifEmpty { listOfNotNull(lastProfile) }
        if (candidates.size <= 1) {
            if (lastSettings.killSwitch) {
                publishStatus(
                    status.copy(
                        state = ConnectionState.ERROR,
                        error = "Path lost — kill switch holding traffic until you disconnect"
                    )
                )
            }
            return
        }
        val currentId = lastProfile?.id
        val ordered = candidates.filter { it.id != currentId } + candidates.filter { it.id == currentId }
        for (profile in ordered) {
            if (!wantConnected) return
            if (profile.id == currentId) continue
            com.aetherproxy.app.util.DiagLog.log(this, "failover -> ${profile.name}")
            publishStatus(
                status.copy(
                    state = ConnectionState.CONNECTING,
                    profileId = profile.id,
                    profileName = profile.name,
                    error = "Failing over…"
                )
            )
            transitionMutex.withLock {
                connect(profile, lastSettings)
            }
            if (status.state == ConnectionState.CONNECTED) {
                return
            }
        }
        if (lastSettings.killSwitch) {
            publishStatus(
                VpnStatus(
                    state = ConnectionState.ERROR,
                    profileId = lastProfile?.id,
                    profileName = lastProfile?.name,
                    error = "All candidates failed — kill switch active"
                )
            )
        }
    }

    private fun buildVpnInterface(profile: ProxyProfile, settings: VpnSettings): Builder {
        val builder = Builder()
            .setSession(getString(R.string.vpn_session_name))
            .setMtu(settings.mtu.coerceIn(1280, 9000))
            .setBlocking(true)
            .addAddress(TunAddresses.normalizeIpv4(settings.ipv4Address), 32)
            .addRoute("0.0.0.0", 0)

        // Always capture IPv6 so it cannot leak. When the setting is disabled,
        // tun2socks is configured without an IPv6 address and drops the packets.
        builder.addAddress(TunAddresses.IPV6_ADDRESS, 128)
        builder.addRoute("::", 0)

        builder.addDnsServer(TunAddresses.normalizeDns(settings.dns))
        builder.setConfigureIntent(
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )

        when (settings.perAppMode) {
            com.aetherproxy.app.data.model.PerAppMode.ALLOW -> {
                val installed = settings.perAppPackages
                    .filter { it != packageName }
                    .count { addAllowedPackage(builder, it) }
                if (installed == 0) {
                    throw CoreException(
                        "Select at least one installed app for allow-list routing"
                    )
                }
            }
            com.aetherproxy.app.data.model.PerAppMode.DISALLOW -> {
                builder.addDisallowedApplication(packageName)
                settings.perAppPackages
                    .filter { it != packageName }
                    .forEach { addDisallowedPackage(builder, it) }
            }
            com.aetherproxy.app.data.model.PerAppMode.OFF -> {
                builder.addDisallowedApplication(packageName)
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }
        return builder
    }

    private fun addAllowedPackage(builder: Builder, packageName: String): Boolean {
        return try {
            builder.addAllowedApplication(packageName)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            // App was uninstalled since it was selected.
            false
        }
    }

    private fun addDisallowedPackage(builder: Builder, packageName: String) {
        try {
            builder.addDisallowedApplication(packageName)
        } catch (_: PackageManager.NameNotFoundException) {
            // App was uninstalled since it was selected.
        }
    }

    private fun startStatsLoop() {
        statsJob?.cancel()
        statsJob = scope.launch {
            var previousUpload = 0L
            var previousDownload = 0L
            var previousNanos = System.nanoTime()
            var tick = 0L
            while (isActive && status.state == ConnectionState.CONNECTED) {
                delay(1_000L)
                val snapshot = coreManager.stats()
                val now = System.nanoTime()
                val seconds = ((now - previousNanos) / 1_000_000_000.0).coerceAtLeast(0.1)
                val uploadSpeed = ((snapshot.uploadBytes - previousUpload).coerceAtLeast(0L) / seconds).toLong()
                val downloadSpeed = ((snapshot.downloadBytes - previousDownload).coerceAtLeast(0L) / seconds).toLong()
                previousUpload = snapshot.uploadBytes
                previousDownload = snapshot.downloadBytes
                previousNanos = now
                val current = status
                if (current.state != ConnectionState.CONNECTED) break
                publishStatus(
                    current.copy(
                        uploadBytes = snapshot.uploadBytes,
                        downloadBytes = snapshot.downloadBytes,
                        uploadSpeed = uploadSpeed,
                        downloadSpeed = downloadSpeed,
                        exitIp = exitIp,
                        exitCountry = exitCountry
                    ),
                    updateNotification = tick % 5L == 0L
                )
                tick++
            }
        }
    }

    private suspend fun disconnectInternal(stopService: Boolean = true) {
        transitionMutex.withLock { disconnectLocked(stopService) }
    }

    private suspend fun disconnectLocked(stopService: Boolean) {
        if (status.state == ConnectionState.DISCONNECTED && tunInterface == null) {
            if (stopService) stopSelf()
            return
        }
        publishStatus(status.copy(state = ConnectionState.DISCONNECTING))
        statsJob?.cancel()
        statsJob = null
        healthJob?.cancel()
        healthJob = null
        cleanupTransport(keepTun = !stopService && holdTunOnFailure())
        publishStatus(VpnStatus(state = ConnectionState.DISCONNECTED))
        if (stopService) {
            destroyForeground()
            stopSelf()
        }
    }

    /**
     * Stops the core and tun2socks. With [keepTun] (kill switch) the TUN stays open with
     * nobody reading it, so apps keep timing out instead of silently using the plain network.
     */
    private suspend fun cleanupTransport(keepTun: Boolean = false) {
        withTimeoutOrNull(8_000L) { runCatching { coreManager.stop() } }
        if (!keepTun) {
            runCatching { tunInterface?.close() }
            tunInterface = null
        }
    }

    private fun holdTunOnFailure(): Boolean = wantConnected && lastSettings.killSwitch

    override fun onRevoke() {
        wantConnected = false
        pendingReconnect = false
        connectJob?.cancel()
        scope.launch { disconnectInternal() }
    }

    override fun onDestroy() {
        runCatching {
            networkCallback?.let { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(it) }
        }
        connectJob?.cancel()
        statsJob?.cancel()
        runBlocking {
            withTimeoutOrNull(4_000L) {
                runCatching { coreManager.stop() }
            }
        }
        runCatching { tunInterface?.close() }
        tunInterface = null
        listeners.kill()
        runCatching { destroyForeground() }
        scope.cancel()
        super.onDestroy()
    }

    private fun publishStatus(newStatus: VpnStatus, updateNotification: Boolean = false) {
        val previousState = status.state
        status = newStatus
        val payload = ServiceJson.encode(newStatus)
        val count = listeners.beginBroadcast()
        try {
            for (index in 0 until count) {
                runCatching { listeners.getBroadcastItem(index).onStateChanged(payload) }
            }
        } finally {
            listeners.finishBroadcast()
        }
        val stateChanged = previousState != newStatus.state
        if (stateChanged) {
            runCatching { com.aetherproxy.app.tile.ToggleWidgetProvider.refresh(this) }
        }
        if (updateNotification || stateChanged) {
            val title = when (newStatus.state) {
                ConnectionState.CONNECTED -> getString(R.string.notification_title_connected)
                ConnectionState.CONNECTING -> getString(R.string.notification_title_connecting)
                ConnectionState.ERROR -> "Connection failed"
                else -> getString(R.string.app_name)
            }
            updateNotification(
                buildNotification(title, notificationText(newStatus), ongoing = newStatus.isActive),
                force = stateChanged
            )
        }
    }

    private fun notificationText(status: VpnStatus): String {
        val profile = status.profileName ?: getString(R.string.app_name)
        return when (status.state) {
            ConnectionState.CONNECTED -> buildString {
                append(profile)
                status.protocol?.let { append(" • ").append(it) }
                append('\n')
                append("↑ ").append(Format.speed(status.uploadSpeed))
                append("   ↓ ").append(Format.speed(status.downloadSpeed))
            }
            ConnectionState.ERROR -> status.error ?: "Unknown error"
            else -> "$profile • ${status.protocol ?: "VPN"}"
        }
    }

    private fun buildNotification(title: String, text: String, ongoing: Boolean): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val disconnectIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, ProxyVpnService::class.java).setAction(VpnContract.ACTION_DISCONNECT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, VpnContract.NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text.lineSequence().firstOrNull() ?: text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(contentIntent)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .addAction(R.drawable.ic_notification, getString(R.string.notification_action_disconnect), disconnectIntent)
            .addAction(
                R.drawable.ic_notification,
                if (status.state == ConnectionState.CONNECTED) "Recheck" else "Connect",
                PendingIntent.getService(
                    this,
                    2,
                    Intent(this, ProxyVpnService::class.java).setAction(VpnContract.ACTION_RECHECK),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()
    }

    private fun startForegroundCompat(notification: Notification) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, VpnContract.NOTIFICATION_ID, notification, type)
    }

    private fun updateNotification(notification: Notification, force: Boolean = false) {
        if (!force && !lastSettings.notificationUpdates) return
        val manager = ContextCompat.getSystemService(this, NotificationManager::class.java) ?: return
        manager.notify(VpnContract.NOTIFICATION_ID, notification)
    }

    private fun destroyForeground() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = ContextCompat.getSystemService(this, NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            VpnContract.NOTIFICATION_CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_description)
            setShowBadge(false)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val TAG = "AetherPipeline"
    }
}
