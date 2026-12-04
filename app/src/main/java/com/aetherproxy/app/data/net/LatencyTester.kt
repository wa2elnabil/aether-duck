package com.aetherproxy.app.data.net

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** DNS lookup and TCP socket establishment are measured independently. */
data class TcpMeasurement(
    val dnsMs: Long?,
    val connectMs: Long?
)

class LatencyTester {
    suspend fun measure(host: String, port: Int, timeoutMs: Int = 3_000): Long? =
        measureDetailed(host, port, timeoutMs).connectMs

    suspend fun measureDetailed(host: String, port: Int, timeoutMs: Int = 3_000): TcpMeasurement =
        withContext(Dispatchers.IO) {
            val dnsStarted = System.nanoTime()
            val addresses = try {
                InetAddress.getAllByName(host)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return@withContext TcpMeasurement(
                    dnsMs = (System.nanoTime() - dnsStarted) / 1_000_000L,
                    connectMs = null
                )
            }
            val dnsMs = (System.nanoTime() - dnsStarted) / 1_000_000L
            for (address in addresses) {
                val connectStarted = System.nanoTime()
                try {
                    Socket().use { socket ->
                        socket.tcpNoDelay = true
                        // Use the resolved address so DNS time is not included in TCP connect.
                        socket.connect(InetSocketAddress(address, port), timeoutMs)
                    }
                    return@withContext TcpMeasurement(
                        dnsMs = dnsMs,
                        connectMs = (System.nanoTime() - connectStarted) / 1_000_000L
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Try the next resolved address before reporting a timeout/failure.
                }
            }
            TcpMeasurement(dnsMs = dnsMs, connectMs = null)
        }
}
