package com.aetherproxy.app.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class VpnSettingsTest {
    @Test
    fun savedDotModeIsUpgradedToDoh() {
        val settings = VpnSettings(dnsMode = DnsMode.DOT, dns = "tls://1.1.1.1").normalized()
        assertEquals(DnsMode.DOH, settings.dnsMode)
        assertEquals("1.1.1.1", settings.dns)
    }

    @Test
    fun blankDnsGetsTheModeDefault() {
        assertEquals("https://1.1.1.1/dns-query", VpnSettings(dnsMode = DnsMode.DOH, dns = " ").normalized().dns)
        assertEquals("1.1.1.1", VpnSettings(dns = "").normalized().dns)
    }
}
