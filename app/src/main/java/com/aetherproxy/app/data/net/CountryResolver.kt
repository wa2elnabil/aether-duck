package com.aetherproxy.app.data.net

import android.content.Context
import com.aetherproxy.app.data.model.ProxyProfile
import com.aetherproxy.app.util.GeoIp
import java.net.Inet4Address
import java.net.InetAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Finds each server's country locally: resolve the hostname once (shared by
 * every profile on that host), then look the IP up in the bundled table.
 * Nothing is sent to any geolocation service.
 */
class CountryResolver(private val context: Context) {
    private val ipv4 = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

    /** profile id -> ISO code, or "" when the country could not be determined. */
    suspend fun resolve(profiles: List<ProxyProfile>): Map<String, String> =
        withContext(Dispatchers.IO) {
            val hosts = profiles.map { it.server.trim() }.filter { it.isNotEmpty() }.toSet()
            val gate = Semaphore(32)
            val byHost: Map<String, String?> = coroutineScope {
                hosts.map { host -> async { gate.withPermit { host to codeFor(host) } } }
                    .awaitAll()
                    .toMap()
            }
            profiles.associate { it.id to (byHost[it.server.trim()] ?: "") }
        }

    private fun codeFor(host: String): String? {
        val ip = if (ipv4.matches(host)) {
            host
        } else {
            runCatching {
                InetAddress.getAllByName(host).firstOrNull { it is Inet4Address }?.hostAddress
            }.getOrNull()
        } ?: return null
        return GeoIp.lookup(context, ip)
    }
}
