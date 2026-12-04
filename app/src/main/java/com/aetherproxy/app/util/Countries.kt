package com.aetherproxy.app.util

import com.aetherproxy.app.data.model.ProxyProfile
import java.util.Locale

/** Best-effort country detection from a node's display name (flag emoji, "US", "Germany"...). */
object Countries {
    const val UNKNOWN = "Unknown"

    private val isoCodes: Set<String> by lazy { Locale.getISOCountries().toSet() }

    private val nameToCode: List<Pair<String, String>> by lazy {
        Locale.getISOCountries()
            .map { Locale("", it).getDisplayCountry(Locale.ENGLISH).lowercase() to it }
            .filter { it.first.length >= 4 }
            .sortedByDescending { it.first.length }
    }

    fun codeOf(name: String): String? {
        flagCode(name)?.let { return it }
        name.split(Regex("[^A-Za-z]+"))
            .firstOrNull { it.length == 2 && it == it.uppercase() && (it in isoCodes || it == "UK") }
            ?.let { return if (it == "UK") "GB" else it }
        val lower = name.lowercase()
        return nameToCode.firstOrNull { lower.contains(it.first) }?.second
    }

    fun countryOf(name: String): String {
        val code = codeOf(name) ?: return UNKNOWN
        return Locale("", code).getDisplayCountry(Locale.ENGLISH).ifBlank { UNKNOWN }
    }

    fun displayName(code: String): String =
        Locale("", code).getDisplayCountry(Locale.ENGLISH).ifBlank { UNKNOWN }

    fun flag(code: String): String = code.uppercase().map {
        String(Character.toChars(0x1F1E6 + (it - 'A')))
    }.joinToString("")

    /** Detected server country first, then whatever the node's name says. */
    fun codeFor(profile: ProxyProfile): String? =
        profile.countryCode?.takeIf { it.length == 2 } ?: codeOf(profile.name)

    fun countryOf(profile: ProxyProfile): String =
        codeFor(profile)?.let(::displayName) ?: UNKNOWN

    private fun flagCode(text: String): String? {
        val points = ArrayList<Int>()
        var at = 0
        while (at < text.length) {
            val cp = text.codePointAt(at)
            points.add(cp)
            at += Character.charCount(cp)
        }
        for (i in 0 until points.size - 1) {
            val a = points[i] - 0x1F1E6
            val b = points[i + 1] - 0x1F1E6
            if (a in 0..25 && b in 0..25) {
                val code = "${('A' + a)}${('A' + b)}"
                if (code in isoCodes) return code
            }
        }
        return null
    }
}
