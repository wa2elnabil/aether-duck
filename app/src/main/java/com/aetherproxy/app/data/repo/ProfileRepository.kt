package com.aetherproxy.app.data.repo

import com.aetherproxy.app.data.model.ProxyProfile
import com.aetherproxy.app.data.net.LatencyTester
import com.aetherproxy.app.data.net.ProxyTester
import com.aetherproxy.app.data.net.TcpMeasurement
import com.aetherproxy.app.data.store.AppStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ProfileRepository(
    private val store: AppStore,
    private val latencyTester: LatencyTester = LatencyTester(),
    private val proxyTester: ProxyTester = ProxyTester()
) {
    data class LatencyResult(
        val dnsMs: Long?,
        val tcpMs: Long?,
        val httpMs: Long?
    )

    fun select(profileId: String) = store.selectProfile(profileId)

    fun delete(profileId: String) = store.deleteProfile(profileId)

    fun deleteMany(ids: Set<String>) = store.deleteProfiles(ids)

    fun move(profileId: String, up: Boolean) = store.moveProfile(profileId, up)

    fun sortByLatency(subscriptionId: String) = store.sortByLatency(subscriptionId)

    suspend fun testTcpDetailed(profile: ProxyProfile): TcpMeasurement =
        withContext(Dispatchers.IO) {
            // Hysteria2 is QUIC over UDP; a TCP connect to its UDP port is not
            // a meaningful reachability or latency measurement.
            if (profile.protocol == com.aetherproxy.app.data.model.ProxyProtocol.HYSTERIA2) {
                TcpMeasurement(dnsMs = null, connectMs = null)
            } else {
                latencyTester.measureDetailed(profile.server, profile.port, timeoutMs = 3_000)
            }
        }

    suspend fun testTcp(profile: ProxyProfile): Long? = testTcpDetailed(profile).connectMs

    suspend fun testProfile(profile: ProxyProfile): LatencyResult {
        val tcp = testTcpDetailed(profile)
        val http = try {
            proxyTester.testHttp(listOf(profile))[profile.id]
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        store.updateTcpLatency(profile.id, tcp.connectMs, tcp.dnsMs)
        store.updateProxyLatency(profile.id, http)
        return LatencyResult(tcp.dnsMs, tcp.connectMs, http)
    }

    suspend fun testHttp(profiles: List<ProxyProfile>): Map<String, Long?> =
        proxyTester.testHttp(profiles)

    fun updateLatency(profileId: String, tcpMs: Long?, httpMs: Long?) =
        store.updateLatency(profileId, tcpMs, httpMs)

    fun updateTcpLatency(profileId: String, tcpMs: Long?, dnsMs: Long? = null) =
        store.updateTcpLatency(profileId, tcpMs, dnsMs)

    fun updateProxyLatency(profileId: String, proxyMs: Long?) =
        store.updateProxyLatency(profileId, proxyMs)
}
