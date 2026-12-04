package com.aetherproxy.app.tile

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.aetherproxy.app.AetherApp
import com.aetherproxy.app.MainActivity
import com.aetherproxy.app.data.model.ConnectionState

class QuickTileService : TileService() {

    override fun onStartListening() {
        updateTile()
    }

    override fun onClick() {
        if (!QuickConnect.toggle(this)) openApp()
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val state = runCatching {
            (applicationContext as AetherApp).container.vpnController.status.value.state
        }.getOrNull()
        tile.label = "Aether"
        tile.state = if (state == ConnectionState.CONNECTED) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = when (state) {
                ConnectionState.CONNECTED -> "Connected"
                ConnectionState.CONNECTING -> "Connecting…"
                ConnectionState.ERROR -> "Failed"
                else -> "Tap to connect"
            }
        }
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
