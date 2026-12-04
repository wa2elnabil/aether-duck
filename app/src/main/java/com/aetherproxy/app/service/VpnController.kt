package com.aetherproxy.app.service

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.RemoteException
import androidx.core.content.ContextCompat
import com.aetherproxy.app.data.model.ProxyProfile
import com.aetherproxy.app.data.model.VpnSettings
import com.aetherproxy.app.data.model.VpnStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * UI-process proxy for the `:vpn` process. Connection commands go through
 * startService intents (so they survive the UI being unbound) while state is
 * observed through a lightweight AIDL callback.
 */
class VpnController(private val appContext: Context) {

    private val _status = MutableStateFlow(VpnStatus())
    val status: StateFlow<VpnStatus> = _status.asStateFlow()

    private var service: IVpnService? = null
    private var bound = false
    private var listenerRegistered = false

    private val listener = object : IVpnStateListener.Stub() {
        override fun onStateChanged(statusJson: String?) {
            ServiceJson.decode<VpnStatus>(statusJson)?.let { _status.value = it }
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val remote = service?.let { IVpnService.Stub.asInterface(it) } ?: return
            this@VpnController.service = remote
            bound = true
            try {
                remote.registerListener(listener)
                listenerRegistered = true
                ServiceJson.decode<VpnStatus>(remote.status)?.let { _status.value = it }
            } catch (_: RemoteException) {
                this@VpnController.service = null
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            listenerRegistered = false
            bound = false
            runCatching { appContext.unbindService(this) }
            com.aetherproxy.app.util.DiagLog.log(appContext, "onServiceDisconnected (:vpn process died?)")
            _status.value = VpnStatus(
                state = com.aetherproxy.app.data.model.ConnectionState.ERROR,
                error = "The VPN process stopped unexpectedly. Open Settings > Share diagnostic log."
            )
        }

        override fun onBindingDied(name: ComponentName?) {
            service = null
            listenerRegistered = false
            bound = false
            runCatching { appContext.unbindService(this) }
            _status.value = VpnStatus(
                state = com.aetherproxy.app.data.model.ConnectionState.DISCONNECTED,
                error = "VPN service restarted"
            )
            bind()
        }

        override fun onNullBinding(name: ComponentName?) {
            service = null
            bound = false
            _status.value = VpnStatus(
                state = com.aetherproxy.app.data.model.ConnectionState.ERROR,
                error = "VPN service rejected the status binding"
            )
        }
    }

    init {
        bind()
    }

    fun connect(profile: ProxyProfile, settings: VpnSettings) {
        com.aetherproxy.app.util.DiagLog.log(appContext, "UI requested connect to ${profile.name}")
        val intent = Intent(appContext, ProxyVpnService::class.java).apply {
            action = VpnContract.ACTION_CONNECT
            putExtra(VpnContract.EXTRA_PROFILE, ServiceJson.encode(profile))
            putExtra(VpnContract.EXTRA_SETTINGS, ServiceJson.encode(settings.normalized()))
        }
        ContextCompat.startForegroundService(appContext, intent)
        bind()
    }

    fun disconnect() {
        val intent = Intent(appContext, ProxyVpnService::class.java)
            .setAction(VpnContract.ACTION_DISCONNECT)
        runCatching { ContextCompat.startForegroundService(appContext, intent) }
            .onFailure { runCatching { appContext.startService(intent) } }
        bind()
    }

    fun refresh() {
        val remote = service ?: return
        runCatching {
            ServiceJson.decode<VpnStatus>(remote.status)?.let { _status.value = it }
        }
    }

    fun close() {
        val remote = service
        if (remote != null && listenerRegistered) {
            runCatching { remote.unregisterListener(listener) }
        }
        listenerRegistered = false
        service = null
        if (bound) {
            runCatching { appContext.unbindService(connection) }
            bound = false
        }
    }

    private fun bind() {
        if (bound || service != null) return
        val intent = Intent(appContext, ProxyVpnService::class.java)
            .setAction(VpnContract.ACTION_BIND_STATUS)
        bound = runCatching {
            appContext.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        }.getOrDefault(false)
    }
}
