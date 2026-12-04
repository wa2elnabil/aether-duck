package com.aetherproxy.app.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class ConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    DISCONNECTING,
    ERROR
}

@Serializable
data class VpnStatus(
    val state: ConnectionState = ConnectionState.DISCONNECTED,
    val profileId: String? = null,
    val profileName: String? = null,
    val protocol: String? = null,
    val server: String? = null,
    val uploadBytes: Long = 0L,
    val downloadBytes: Long = 0L,
    val uploadSpeed: Long = 0L,
    val downloadSpeed: Long = 0L,
    val connectedSince: Long = 0L,
    val error: String? = null,
    val exitIp: String? = null,
    val exitCountry: String? = null
) {
    val isActive: Boolean
        get() = state == ConnectionState.CONNECTED || state == ConnectionState.CONNECTING

    val isTransitioning: Boolean
        get() = state == ConnectionState.CONNECTING || state == ConnectionState.DISCONNECTING
}
