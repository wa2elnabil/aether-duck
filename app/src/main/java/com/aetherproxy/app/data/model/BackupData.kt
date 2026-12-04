package com.aetherproxy.app.data.model

import kotlinx.serialization.Serializable

@Serializable
data class BackupData(
    val version: Int = 1,
    val subscriptions: List<Subscription> = emptyList(),
    val profiles: List<ProxyProfile> = emptyList(),
    val selectedProfileId: String? = null,
    val settings: VpnSettings = VpnSettings()
)
