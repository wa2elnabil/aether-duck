package com.aetherproxy.app.service

import android.content.Context
import com.aetherproxy.app.data.model.ProxyProfile
import com.aetherproxy.app.data.model.VpnSettings
import java.io.File

/** Remembers the last connection so Always-on VPN can bring the tunnel back by itself. */
object LastConnect {
    private fun file(context: Context) = File(context.filesDir, "last_connect.json")
    private fun candidatesFile(context: Context) = File(context.filesDir, "last_candidates.jsonl")

    fun save(context: Context, profile: ProxyProfile, settings: VpnSettings) {
        runCatching {
            file(context).writeText(ServiceJson.encode(profile) + "\n" + ServiceJson.encode(settings))
        }
    }

    fun saveCandidates(context: Context, profiles: List<ProxyProfile>) {
        runCatching {
            candidatesFile(context).writeText(
                profiles.joinToString("\n") { ServiceJson.encode(it) }
            )
        }
    }

    fun loadCandidates(context: Context): List<ProxyProfile> = runCatching {
        candidatesFile(context).readLines()
            .mapNotNull { line -> ServiceJson.decode<ProxyProfile>(line.trim()) }
    }.getOrDefault(emptyList())

    fun load(context: Context): Pair<ProxyProfile, VpnSettings>? = runCatching {
        val lines = file(context).readLines()
        val profile = ServiceJson.decode<ProxyProfile>(lines[0])
        val settings = ServiceJson.decode<VpnSettings>(lines[1])?.normalized()
        if (profile != null && settings != null) profile to settings else null
    }.getOrNull()
}
