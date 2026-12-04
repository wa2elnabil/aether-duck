package com.aetherproxy.app.util

import java.net.InetSocketAddress
import java.net.ServerSocket

object Ports {
    /** Picks a currently-free loopback TCP port. Best-effort, not a reservation. */
    fun freeLoopbackPort(): Int {
        ServerSocket().use { socket ->
            socket.reuseAddress = true
            socket.bind(InetSocketAddress("127.0.0.1", 0))
            return socket.localPort
        }
    }
}
