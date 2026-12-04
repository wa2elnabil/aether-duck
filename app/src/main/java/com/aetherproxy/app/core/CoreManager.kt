package com.aetherproxy.app.core

import android.util.Log
import com.aetherproxy.app.data.model.ProxyProfile
import com.aetherproxy.app.data.model.VpnSettings
import com.aetherproxy.app.util.Ports
import com.aetherproxy.app.util.TunAddresses
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Owns the data-plane lifecycle inside the `:vpn` process.
 *
 * Connection order (required):
 *   TUN created by the service -> tun2socks starts with the raw fd and SOCKS
 *   port -> Xray starts -> SOCKS port becomes reachable -> UI reports connected.
 *
 * Shutdown order is the reverse: Xray -> tun2socks -> close TUN.
 */
class CoreManager(
    private val filesDir: File,
    private val configBuilder: XrayConfigBuilder = XrayConfigBuilder(),
    private val log: (String) -> Unit = {}
) {
    private val tun2Socks = Tun2Socks(filesDir)

    @Volatile
    private var started = false

    /**
     * Builds and structurally validates the config before the TUN is created,
     * so an obviously bad config never installs a VPN. The real Xray parser
     * test (`testXray`) runs in [start] after the bridge is up, immediately
     * before the managed core is started.
     */
    suspend fun prepare(
        profile: ProxyProfile,
        settings: VpnSettings,
        protector: (Int) -> Boolean
    ): PreparedCore {
        val port = Ports.freeLoopbackPort()
        try {
            val outbounds = withContext(Dispatchers.IO) {
                OutboundOverrides.applyAll(
                    OutboundHostPinner.pin(LibXrayBridge.convertShareLink(profile.rawLink)),
                    profile
                )
            }
            log("outbound: " + OutboundSummary.describe(outbounds) + " fragment=${settings.tlsFragment}")
            val config = configBuilder.build(
                profile = profile,
                socksPort = port,
                dns = settings.dns,
                convertedOutbounds = outbounds,
                bypassLan = settings.bypassLan,
                fragment = settings.tlsFragment,
                logLevel = settings.xrayLogLevel,
                logPath = coreLogFile().absolutePath,
                dnsMode = settings.dnsMode,
                lanShare = settings.lanShare,
                lanSharePort = settings.lanSharePort,
                lanSharePassword = settings.lanSharePassword
            )
            XrayConfigValidator.validate(config, port)
            LibXrayBridge.registerProtector(protector)
            LibXrayBridge.setDns(protector, com.aetherproxy.app.util.TunAddresses.normalizeDns(settings.dns))
            Log.i(
                TAG,
                "prepared core=Xray protocol=${profile.protocol.displayName} " +
                    "socks=127.0.0.1:$port mtu=${settings.mtu} " +
                    "ipv4=${TunAddresses.normalizeIpv4(settings.ipv4Address)} " +
                    "ipv6=${settings.ipv6Enabled}"
            )
            return PreparedCore(
                profile = profile,
                settings = settings,
                socksPort = port,
                xrayConfig = config
            )
        } catch (cancelled: CancellationException) {
            runCatching { LibXrayBridge.stop() }
            LibXrayBridge.resetDns()
            throw cancelled
        } catch (error: Throwable) {
            Log.e(TAG, "core prepare failed", error)
            runCatching { LibXrayBridge.stop() }
            LibXrayBridge.resetDns()
            throw asCoreException(error, "Core config failed: ")
        }
    }

    /**
     * Starts tun2socks first, then the Xray managed instance. The caller must
     * have already created the TUN and passed its raw fd (no detachFd).
     */
    suspend fun start(prepared: PreparedCore, tunFd: Int): StartResult {
        check(!started) { "Core is already running" }
        val settings = prepared.settings
        Log.i(
            TAG,
            "tun2socks start protocol=${prepared.profile.protocol.displayName} " +
                "tunFd=$tunFd socks=127.0.0.1:${prepared.socksPort} " +
                "mtu=${settings.mtu} ipv4=${TunAddresses.normalizeIpv4(settings.ipv4Address)} " +
                "ipv6=${settings.ipv6Enabled}"
        )
        try {
            withContext(Dispatchers.IO) {
                tun2Socks.start(tunFd, prepared.socksPort, settings)
            }
            Log.i(TAG, "core config test type=Xray socks=127.0.0.1:${prepared.socksPort}")
            withContext(Dispatchers.IO) { LibXrayBridge.test(prepared.xrayConfig) }
            Log.i(TAG, "core start type=Xray socks=127.0.0.1:${prepared.socksPort}")
            withContext(Dispatchers.IO) { LibXrayBridge.run(prepared.xrayConfig) }
            awaitSocksPort(prepared.socksPort, timeoutMs = 3_000L, intervalMs = 200L)
            if (settings.verifyOnConnect) verifyEndToEnd(prepared.socksPort)
            started = true
            Log.i(
                TAG,
                "pipeline connected protocol=${prepared.profile.protocol.displayName} " +
                    "socks=127.0.0.1:${prepared.socksPort}"
            )
            return StartResult(socksPort = prepared.socksPort, xrayConfig = prepared.xrayConfig)
        } catch (cancelled: CancellationException) {
            cleanupAfterFailure()
            throw cancelled
        } catch (error: Throwable) {
            Log.e(TAG, "pipeline start failed", error)
            cleanupAfterFailure()
            throw asCoreException(error, "Core failed to start: ")
        }
    }

    fun stats(): Tun2Socks.TrafficSnapshot = tun2Socks.stats()

    suspend fun stop() {
        if (!started && !tun2Socks.isRunning()) {
            LibXrayBridge.resetDns()
            return
        }
        withContext(Dispatchers.IO) {
            Log.i(TAG, "stop core=Xray")
            runCatching { LibXrayBridge.stop() }
            Log.i(TAG, "stop tun2socks")
            tun2Socks.stop()
            LibXrayBridge.resetDns()
        }
        started = false
        Log.i(TAG, "pipeline stopped")
    }

    private fun cleanupAfterFailure() {
        // Reverse order on failure too: core first, then the bridge.
        runCatching { LibXrayBridge.stop() }
        runCatching { tun2Socks.stop() }
        LibXrayBridge.resetDns()
        started = false
    }

    private suspend fun awaitSocksPort(
        port: Int,
        timeoutMs: Long,
        intervalMs: Long
    ) {
        withContext(Dispatchers.IO) {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                val reachable = runCatching {
                    Socket().use { socket ->
                        socket.connect(InetSocketAddress("127.0.0.1", port), 200)
                    }
                    true
                }.getOrDefault(false)
                if (reachable) {
                    Log.i(TAG, "SOCKS listener ready 127.0.0.1:$port")
                    return@withContext
                }
                delay(intervalMs)
            }
            throw CoreException(
                "SOCKS 127.0.0.1:$port did not open within ${timeoutMs} ms"
            )
        }
    }

    /**
     * A listening SOCKS port only proves Xray started, not that the remote
     * server works. Send a real request through the proxy so a wrong
     * address/credentials/REALITY key is reported instead of a fake "Connected".
     */
    private fun coreLogFile(): File = File(filesDir, "xray.log").also {
        runCatching { if (it.length() > 512_000L) it.writeText("") }
    }

    private suspend fun verifyEndToEnd(port: Int) {
        withContext(Dispatchers.IO) {
            val proxy = java.net.Proxy(
                java.net.Proxy.Type.SOCKS,
                InetSocketAddress("127.0.0.1", port)
            )
            var reason = "no response"
            for (url in PROBE_URLS) {
                try {
                    val conn = java.net.URL(url).openConnection(proxy) as java.net.HttpURLConnection
                    conn.connectTimeout = 6_000
                    conn.readTimeout = 6_000
                    conn.instanceFollowRedirects = false
                    val code = try { conn.responseCode } finally { conn.disconnect() }
                    if (code in 200..399) {
                        Log.i(TAG, "end-to-end probe ok url=$url code=$code")
                        return@withContext
                    }
                    reason = "unexpected reply ($code)"
                } catch (e: Exception) {
                    Log.w(TAG, "end-to-end probe failed url=$url", e)
                    log("probe failed url=$url ${e.javaClass.simpleName}: ${e.message}")
                    reason = when (e) {
                        is java.net.SocketTimeoutException -> "timed out"
                        is java.net.UnknownHostException -> "DNS lookup failed"
                        is java.net.ConnectException -> "connection refused"
                        else -> "the server closed the connection"
                    }
                }
            }
            throw CoreException(
                "Couldn't reach the internet through this server ($reason). " +
                    "Make sure your connection works and the server details are correct."
            )
        }
    }

    private fun asCoreException(error: Throwable, prefix: String): CoreException {
        if (error is CancellationException) throw error
        if (error is CoreException) {
            return if (error.message?.startsWith(prefix.trim()) == true) {
                error
            } else {
                CoreException(prefix + (error.message ?: "unknown error"), error)
            }
        }
        return CoreException(prefix + (error.message ?: "unknown error"), error)
    }

    data class PreparedCore(
        val profile: ProxyProfile,
        val settings: VpnSettings,
        val socksPort: Int,
        val xrayConfig: String
    )

    data class StartResult(
        val socksPort: Int,
        val xrayConfig: String
    )

    companion object {
        private const val TAG = "AetherPipeline"
        private val PROBE_URLS = listOf(
            "http://cp.cloudflare.com/generate_204",
            "http://connectivitycheck.gstatic.com/generate_204"
        )
    }
}
