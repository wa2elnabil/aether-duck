package com.aetherproxy.app.util

import org.junit.Assert.assertEquals
import org.junit.Test

class TunAddressesTest {
    @Test
    fun extractsTheIpFromUrlsAndPorts() {
        assertEquals("1.1.1.1", TunAddresses.normalizeDns("https://1.1.1.1/dns-query"))
        assertEquals("8.8.8.8", TunAddresses.normalizeDns("tls://8.8.8.8"))
        assertEquals("8.8.4.4", TunAddresses.normalizeDns("8.8.4.4:53"))
        assertEquals("9.9.9.9", TunAddresses.normalizeDns("9.9.9.9"))
    }

    @Test
    fun hostnamesFallBackToCloudflare() {
        assertEquals("1.1.1.1", TunAddresses.normalizeDns("dns.google"))
        assertEquals("1.1.1.1", TunAddresses.normalizeDns(""))
    }
}
