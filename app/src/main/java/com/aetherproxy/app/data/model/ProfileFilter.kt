package com.aetherproxy.app.data.model

import com.aetherproxy.app.util.Countries

object ProfileFilter {
    const val UNKNOWN_COUNTRY = "??"

    fun matches(profile: ProxyProfile, country: String, protocol: String): Boolean {
        if (country.isNotEmpty()) {
            val code = Countries.codeFor(profile)
            if (country == UNKNOWN_COUNTRY) {
                if (code != null) return false
            } else if (code != country) {
                return false
            }
        }
        if (protocol.isNotEmpty() && profile.protocol.name != protocol) return false
        return true
    }
}
