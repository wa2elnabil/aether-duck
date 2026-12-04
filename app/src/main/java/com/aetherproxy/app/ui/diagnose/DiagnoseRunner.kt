package com.aetherproxy.app.ui.diagnose

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.aetherproxy.app.data.model.ConnectionState
import com.aetherproxy.app.core.CertFingerprint
import com.aetherproxy.app.data.model.DnsMode
import com.aetherproxy.app.data.model.PerAppMode
import com.aetherproxy.app.data.model.ProxyProfile
import com.aetherproxy.app.data.model.VpnSettings
import com.aetherproxy.app.data.net.LatencyTester
import com.aetherproxy.app.service.VpnController
import com.aetherproxy.app.util.GeoIp
import com.aetherproxy.app.util.TunAddresses
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URL

/**
 * One-tap diagnostics: network, DNS, server reachability, TLS, proxy, exit IP, DNS path.
 *
 * Aether itself is excluded from its own VPN, so direct requests made here never travel
 * through the tunnel. Anything about the tunnel (exit IP, health) therefore comes from the
 * VPN service, which probes through the tunnel's own SOCKS port.
 */
class DiagnoseRunner(
    private val context: Context,
    private val vpnController: VpnController,
    /** Real protocol-level test of a profile (latency in ms, or an error message). */
    private val httpProbe: suspend (ProxyProfile) -> Pair<Long?, String?>
) {
    private val latencyTester = LatencyTester()

    suspend fun run(
        profile: ProxyProfile?,
        settings: VpnSettings,
        onUpdate: (DiagnoseReport) -> Unit
    ): DiagnoseReport {
        val vpn = vpnController.status.value
        var report = DiagnoseReport(
            checks = listOf(
                DiagnoseCheck("network", "Network connectivity"),
                DiagnoseCheck("dns", "DNS resolution (${settings.dnsMode.name})"),
                DiagnoseCheck("server", "Server reachability"),
                DiagnoseCheck("tls", "TLS handshake"),
                DiagnoseCheck("proxy", "Proxy / tunnel"),
                DiagnoseCheck("exit", "Exit IP"),
                DiagnoseCheck("leak", "DNS path")
            ),
            dnsMode = settings.dnsMode.name,
            intentMode = settings.intentMode.name,
            profileName = profile?.name ?: vpn.profileName,
            profileEndpoint = profile?.endpoint ?: vpn.server,
            connected = vpn.state == ConnectionState.CONNECTED,
            appVersion = runCatching { com.aetherproxy.app.BuildConfig.VERSION_NAME }.getOrNull(),
            xrayVersion = runCatching { com.aetherproxy.app.BuildConfig.XRAY_VERSION }.getOrNull(),
            recentErrors = listOfNotNull(vpn.error).filter { it.isNotBlank() }
        )
        onUpdate(report)

        report = step(report, "network", onUpdate) { checkNetwork() }
        report = step(report, "dns", onUpdate) { checkDns(settings) }
        report = step(report, "server", onUpdate) {
            if (profile == null) CheckResult(CheckStatus.SKIPPED, "No profile selected")
            else checkServer(profile)
        }
        report = step(report, "tls", onUpdate) {
            if (profile == null) CheckResult(CheckStatus.SKIPPED, "No profile selected")
            else checkTls(profile)
        }
        report = step(report, "proxy", onUpdate) {
            if (profile == null) CheckResult(CheckStatus.SKIPPED, "No profile selected")
            else checkProxy(profile)
        }
        var exit: ExitInfo? = null
        report = step(report, "exit", onUpdate) {
            val info = checkExit()
            exit = info
            info.result
        }
        // Set after step(): assigning inside the step lambda would be overwritten by its return value.
        report = report.copy(exitIp = exit?.ip, exitCountry = exit?.country)
        onUpdate(report)
        report = step(report, "leak", onUpdate) { checkDnsPath(settings) }

        return report.copy(finishedAt = System.currentTimeMillis()).also { onUpdate(it) }
    }

    private data class CheckResult(val status: CheckStatus, val detail: String)

    private suspend fun step(
        report: DiagnoseReport,
        id: String,
        onUpdate: (DiagnoseReport) -> Unit,
        block: suspend () -> CheckResult
    ): DiagnoseReport {
        var next = report.withCheck(id) { it.copy(status = CheckStatus.RUNNING, detail = "Running…") }
        onUpdate(next)
        val result = runCatching { block() }.getOrElse {
            CheckResult(CheckStatus.FAIL, it.message ?: "Unexpected error")
        }
        next = next.withCheck(id) { it.copy(status = result.status, detail = result.detail) }
        onUpdate(next)
        return next
    }

    private fun DiagnoseReport.withCheck(id: String, transform: (DiagnoseCheck) -> DiagnoseCheck): DiagnoseReport =
        copy(checks = checks.map { if (it.id == id) transform(it) else it })

    private fun checkNetwork(): CheckResult {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork
            ?: return CheckResult(CheckStatus.FAIL, "No active network")
        val caps = cm.getNetworkCapabilities(network)
            ?: return CheckResult(CheckStatus.FAIL, "No network capabilities")
        val transports = buildList {
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("Wi‑Fi")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("Cellular")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("Ethernet")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("VPN")
        }
        val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        return CheckResult(
            if (validated) CheckStatus.PASS else CheckStatus.WARN,
            "Transports: ${transports.ifEmpty { listOf("unknown") }.joinToString(", ")}" +
                if (!validated) " • not validated" else ""
        )
    }

    /** The app resolves server names with the phone's normal DNS (outside the tunnel). */
    private suspend fun checkDns(settings: VpnSettings): CheckResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val addrs = runCatching { InetAddress.getAllByName("one.one.one.one") }.getOrNull()
        val ms = System.currentTimeMillis() - start
        val tunnelDns = if (settings.dnsMode == DnsMode.PLAIN) {
            "plain → ${TunAddresses.normalizeDns(settings.dns)}"
        } else {
            "DoH → ${settings.dns}"
        }
        if (addrs.isNullOrEmpty()) {
            CheckResult(CheckStatus.FAIL, "Phone DNS could not resolve one.one.one.one. Tunnel DNS: $tunnelDns")
        } else {
            CheckResult(
                CheckStatus.PASS,
                "Phone DNS resolved one.one.one.one in $ms ms. Tunnel DNS: $tunnelDns"
            )
        }
    }

    private suspend fun checkServer(profile: ProxyProfile): CheckResult = withContext(Dispatchers.IO) {
        val ms = latencyTester.measure(profile.server, profile.port, timeoutMs = 3_000)
        if (ms == null) {
            CheckResult(CheckStatus.FAIL, "TCP connect to ${profile.server}:${profile.port} timed out")
        } else {
            CheckResult(CheckStatus.PASS, "TCP ${profile.server}:${profile.port} in $ms ms")
        }
    }

    private suspend fun checkTls(profile: ProxyProfile): CheckResult = withContext(Dispatchers.IO) {
        val security = profile.security?.lowercase()
        when {
            security == "reality" -> CheckResult(
                CheckStatus.SKIPPED,
                "REALITY borrows another site's TLS identity; there is no certificate to check"
            )
            security != "tls" -> CheckResult(
                CheckStatus.SKIPPED,
                "This node doesn't use TLS (security=${security ?: "none"})"
            )
            else -> {
                val sni = profile.customSni ?: profile.sni
                runCatching { CertFingerprint.probe(profile.server, profile.port, sni) }.fold(
                    onSuccess = { info ->
                        val expired = info.notAfterMillis < System.currentTimeMillis()
                        CheckResult(
                            if (expired) CheckStatus.WARN else CheckStatus.PASS,
                            "${info.protocol} in ${info.millis} ms • ${info.subject}" +
                                (if (expired) " • certificate expired" else "") +
                                " • sha256 ${info.sha256.take(16)}…"
                        )
                    },
                    onFailure = {
                        CheckResult(
                            CheckStatus.FAIL,
                            "TLS handshake to ${profile.server}:${profile.port} failed: ${it.message ?: it.javaClass.simpleName}"
                        )
                    }
                )
            }
        }
    }

    private suspend fun checkProxy(profile: ProxyProfile): CheckResult {
        val vpn = vpnController.status.value
        return when (vpn.state) {
            ConnectionState.CONNECTED -> if (vpn.profileId == profile.id || vpn.profileId == null) {
                CheckResult(
                    CheckStatus.PASS,
                    "Tunnel is up via ${vpn.profileName ?: profile.name}" +
                        if (vpn.exitIp == null) " (exit probe still pending)" else ""
                )
            } else {
                CheckResult(
                    CheckStatus.WARN,
                    "Connected through ${vpn.profileName ?: "another node"}, not the selected one"
                )
            }
            ConnectionState.CONNECTING, ConnectionState.DISCONNECTING -> CheckResult(
                CheckStatus.WARN,
                "Tunnel is ${vpn.state.name.lowercase()}"
            )
            ConnectionState.ERROR -> CheckResult(CheckStatus.FAIL, vpn.error ?: "Tunnel error")
            else -> {
                // Not connected: still exercise the real protocol path with a temporary core.
                val (ms, error) = httpProbe(profile)
                if (ms != null) {
                    CheckResult(CheckStatus.PASS, "Not connected; the core reached the internet through this server in $ms ms")
                } else {
                    CheckResult(
                        CheckStatus.FAIL,
                        "The core could not reach the internet through this server: ${error ?: "timeout"}"
                    )
                }
            }
        }
    }

    private data class ExitInfo(val result: CheckResult, val ip: String?, val country: String?)

    private fun countryName(code: String?): String? =
        code?.let { com.aetherproxy.app.util.Countries.displayName(it) }

    private suspend fun checkExit(): ExitInfo = withContext(Dispatchers.IO) {
        val vpn = vpnController.status.value
        if (vpn.state == ConnectionState.CONNECTED) {
            // Measured by the VPN service through the tunnel itself.
            val ip = vpn.exitIp
            return@withContext if (ip != null) {
                ExitInfo(
                    CheckResult(CheckStatus.PASS, "Traffic exits at $ip" + (countryName(vpn.exitCountry)?.let { " ($it)" } ?: "")),
                    ip,
                    countryName(vpn.exitCountry)
                )
            } else {
                ExitInfo(CheckResult(CheckStatus.WARN, "Tunnel is up but the exit probe has not answered yet"), null, null)
            }
        }
        val ipv4 = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
        val ipv6 = Regex("""^[0-9a-fA-F:]{2,45}$""")
        for (url in listOf("https://api.ipify.org", "https://checkip.amazonaws.com")) {
            val ip = runCatching {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5_000
                    readTimeout = 5_000
                }
                try {
                    conn.inputStream.bufferedReader().readText().trim()
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()?.takeIf { ipv4.matches(it) || (it.count { c -> c == ':' } >= 2 && ipv6.matches(it)) }
            if (ip != null) {
                val country = if (ipv4.matches(ip)) countryName(GeoIp.lookup(context, ip)) else null
                return@withContext ExitInfo(
                    CheckResult(CheckStatus.PASS, "VPN is off; your direct IP is $ip" + (country?.let { " ($it)" } ?: "")),
                    ip,
                    country
                )
            }
        }
        ExitInfo(CheckResult(CheckStatus.FAIL, "Could not determine the public IP"), null, null)
    }

    /**
     * Describes where app DNS queries go. Aether is outside the tunnel, so it cannot
     * measure a leak itself; it reports the configuration that decides the DNS path.
     */
    private fun checkDnsPath(settings: VpnSettings): CheckResult {
        if (vpnController.status.value.state != ConnectionState.CONNECTED) {
            return CheckResult(CheckStatus.SKIPPED, "Connect first to describe the tunnel's DNS path")
        }
        val path = if (settings.dnsMode == DnsMode.PLAIN) {
            "App DNS goes through the tunnel to ${TunAddresses.normalizeDns(settings.dns)} as plain DNS, so the server operator can read the queries."
        } else {
            "App DNS is intercepted by the core and resolved over DoH (${settings.dns}) through the server."
        }
        val notes = buildList {
            if (settings.perAppMode != PerAppMode.OFF) add("Apps outside the VPN (per-app routing) use your normal DNS.")
            if (!settings.killSwitch) add("Kill switch is off: DNS can use the plain network if the tunnel drops.")
        }
        return CheckResult(
            if (notes.isEmpty()) CheckStatus.PASS else CheckStatus.WARN,
            (listOf(path) + notes + "Confirm with a browser leak test such as dnsleaktest.com.").joinToString(" ")
        )
    }
}
