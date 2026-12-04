package com.aetherproxy.app.tile

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.aetherproxy.app.AetherApp
import com.aetherproxy.app.MainActivity
import com.aetherproxy.app.R
import com.aetherproxy.app.data.model.ConnectionState

class ToggleWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, views(context)) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE) {
            if (!QuickConnect.toggle(context)) {
                context.startActivity(
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    companion object {
        const val ACTION_TOGGLE = "com.aetherproxy.app.WIDGET_TOGGLE"

        fun views(context: Context): RemoteViews {
            val status = runCatching {
                (context.applicationContext as AetherApp).container.vpnController.status.value
            }.getOrNull()
            val views = RemoteViews(context.packageName, R.layout.widget_toggle)
            val name = status?.profileName?.take(28)
            views.setTextViewText(
                R.id.widget_state,
                when (status?.state) {
                    ConnectionState.CONNECTED -> (name?.let { "On • $it" } ?: "Connected") + " • tap off"
                    ConnectionState.CONNECTING -> "Connecting…"
                    ConnectionState.DISCONNECTING -> "Stopping…"
                    ConnectionState.ERROR -> "Failed • tap to retry"
                    else -> "Tap to connect"
                }
            )
            val toggle = PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, ToggleWidgetProvider::class.java).setAction(ACTION_TOGGLE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, toggle)
            return views
        }

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, ToggleWidgetProvider::class.java))
            ids.forEach { manager.updateAppWidget(it, views(context)) }
        }
    }
}
