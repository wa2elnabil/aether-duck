package com.aetherproxy.app.data.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileFilterTest {
    private fun profile(
        name: String = "Node",
        countryCode: String? = null,
        protocol: ProxyProtocol = ProxyProtocol.VLESS
    ) = ProxyProfile(
        id = "id-$name",
        subscriptionId = "sub",
        name = name,
        protocol = protocol,
        server = "example.com",
        port = 443,
        rawLink = "vless://uuid@example.com:443",
        countryCode = countryCode
    )

    @Test
    fun emptyFiltersMatchEverything() {
        assertTrue(ProfileFilter.matches(profile(), "", ""))
        assertTrue(ProfileFilter.matches(profile(countryCode = "SG"), "", ""))
    }

    @Test
    fun countryFilterUsesDetectedCode() {
        val sg = profile(countryCode = "SG")
        assertTrue(ProfileFilter.matches(sg, "SG", ""))
        assertFalse(ProfileFilter.matches(sg, "US", ""))
    }

    @Test
    fun unknownCountryFilter() {
        val unknown = profile(countryCode = null, name = "Mystery")
        assertTrue(ProfileFilter.matches(unknown, ProfileFilter.UNKNOWN_COUNTRY, ""))
        assertFalse(ProfileFilter.matches(profile(countryCode = "JP"), ProfileFilter.UNKNOWN_COUNTRY, ""))
    }

    @Test
    fun protocolFilter() {
        val ss = profile(protocol = ProxyProtocol.SHADOWSOCKS)
        assertTrue(ProfileFilter.matches(ss, "", "SHADOWSOCKS"))
        assertFalse(ProfileFilter.matches(ss, "", "VLESS"))
    }
}
