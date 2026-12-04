package com.aetherproxy.app.ui

import com.aetherproxy.app.data.model.ProxyProfile
import com.aetherproxy.app.data.model.Subscription
import com.aetherproxy.app.data.model.VpnSettings
import com.aetherproxy.app.data.model.VpnStatus

data class UiState(
    val profiles: List<ProxyProfile> = emptyList(),
    val subscriptions: List<Subscription> = emptyList(),
    val selectedProfile: ProxyProfile? = null,
    val vpnStatus: VpnStatus = VpnStatus(),
    val settings: VpnSettings = VpnSettings()
)

data class UiEvent(
    val message: String,
    val isError: Boolean = false
)
