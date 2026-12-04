package com.aetherproxy.app.util

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Tiny file log shared by the UI and :vpn processes so failures (including
 * crashes of the :vpn process) can be read from inside the app and shared.
 */
object DiagLog {
    private const val MAX_BYTES = 200_000L
    private val lock = Any()

    private fun file(context: Context) = File(context.applicationContext.filesDir, "diag.log")

    fun log(context: Context, message: String) {
        runCatching {
            synchronized(lock) {
                val f = file(context)
                if (f.length() > MAX_BYTES) f.writeText("")
                val proc = if (ProcessUtils.isVpnProcess(context)) "vpn" else "ui"
                val ts = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
                f.appendText("$ts [$proc] $message\n")
            }
        }
    }

    fun read(context: Context): String =
        runCatching { file(context).takeIf { it.exists() }?.readText().orEmpty() }.getOrDefault("")

    fun clear(context: Context) {
        runCatching { file(context).writeText("") }
    }

    fun installCrashHandler(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }
            log(context, "CRASH in thread ${thread.name}:\n$trace")
            previous?.uncaughtException(thread, error)
        }
    }
}
