package com.aetherproxy.app.util

import android.app.Application
import android.content.Context
import android.os.Build
import java.io.File

object ProcessUtils {
    fun currentProcessName(context: Context): String {
        val fromApi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { Application.getProcessName() }.getOrNull()
        } else {
            null
        }
        // /proc/self/cmdline is readable on all supported Android versions and
        // is the fallback for API 21-27.
        val fromProc = runCatching {
            File("/proc/self/cmdline").readText().trimEnd('\u0000').trim()
        }.getOrNull()
        return fromApi?.takeIf { it.isNotBlank() }
            ?: fromProc?.takeIf { it.isNotBlank() }
            ?: context.packageName
    }

    fun isVpnProcess(context: Context): Boolean =
        currentProcessName(context).endsWith(":vpn")
}
