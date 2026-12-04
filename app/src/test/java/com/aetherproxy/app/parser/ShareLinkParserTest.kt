package com.aetherproxy.app.parser

import com.aetherproxy.app.data.model.ProxyProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareLinkParserTest {
    private val parser = ShareLinkParser()
    private val subscriptionId = "test-sub"

    private fun parse(link: String) = parser.parse(link, subscriptionId)

    @Test
    fun parsesShadowsocksSip002() {
        val profile = parse("ss://YWVzLTI1Ni1nY206c2VjcmV0@example.com:8388#Tokyo%20Edge")
        assertNotNull(profile)
        profile!!
        assertEquals(ProxyProtocol.SHADOWSOCKS, profile.protocol)
        assertEquals("aes-256-gcm", profile.method)
        assertEquals("secret", profile.password)
        assertEquals("example.com", profile.server)
        assertEquals(8388, profile.port)
        assertEquals("Tokyo Edge", profile.name)
        assertEquals("example.com:8388", profile.endpoint)
    }

    @Test
    fun parsesLegacyShadowsocksLink() {
        val profile = parse("ss://YWVzLTI1Ni1nY206c2VjcmV0QDEyNy4wLjAuMTo4Mzg4#Legacy")
        assertNotNull(profile)
        assertEquals("aes-256-gcm", profile!!.method)
        assertEquals("secret", profile.password)
        assertEquals("127.0.0.1", profile.server)
        assertEquals(8388, profile.port)
    }

    @Test
    fun parsesShadowsocksPluginAndQuery() {
        val link = "ss://YWVzLTI1Ni1nY206c2VjcmV0@example.com:443" +
            "?plugin=obfs-local%3Bobfs%3Dhttp%3Bobfs-host%3Dcdn.example.com#Plugin"
        val profile = parse(link)
        assertNotNull(profile)
        assertEquals("http", profile!!.obfs)
        assertEquals("cdn.example.com", profile.host)
        assertTrue(profile.plugin!!.contains("obfs-local"))
    }

    @Test
    fun parsesTrojanWithTransport() {
        val link = "trojan://p%40ss@example.com:443?security=tls&sni=cdn.example.com" +
            "&type=ws&path=%2Fws&host=cdn.example.com&allowInsecure=1#Trojan%20WS"
        val profile = parse(link)
        assertNotNull(profile)
        profile!!
        assertEquals(ProxyProtocol.TROJAN, profile.protocol)
        assertEquals("p@ss", profile.password)
        assertEquals("cdn.example.com", profile.sni)
        assertEquals("ws", profile.network)
        assertEquals("/ws", profile.path)
        assertTrue(profile.allowInsecure)
        assertEquals("TLS", profile.securityLabel)
    }

    @Test
    fun parsesVlessReality() {
        val link = "vless://11111111-1111-1111-1111-111111111111@example.com:443" +
            "?encryption=none&security=reality&sni=www.example.com&fp=chrome" +
            "&pbk=public-key&sid=1234&type=tcp&flow=xtls-rprx-vision#Reality"
        val profile = parse(link)
        assertNotNull(profile)
        profile!!
        assertEquals(ProxyProtocol.VLESS, profile.protocol)
        assertEquals("11111111-1111-1111-1111-111111111111", profile.uuid)
        assertEquals("REALITY", profile.securityLabel)
        assertEquals("www.example.com", profile.sni)
        assertEquals("public-key", profile.publicKey)
        assertEquals("1234", profile.shortId)
        assertEquals("xtls-rprx-vision", profile.flow)
        assertEquals("chrome", profile.fingerprint)
    }

    @Test
    fun parsesHysteria2WithObfuscationAndBandwidth() {
        val link = "hysteria2://auth%3Apass@example.com:8443/?sni=example.com&insecure=1" +
            "&obfs=salamander&obfs-password=secret&up=100&down=200#HY2"
        val profile = parse(link)
        assertNotNull(profile)
        profile!!
        assertEquals(ProxyProtocol.HYSTERIA2, profile.protocol)
        assertEquals("auth:pass", profile.password)
        assertEquals(8443, profile.port)
        assertTrue(profile.allowInsecure)
        assertEquals("salamander", profile.obfs)
        assertEquals("secret", profile.obfsPassword)
        assertEquals(100, profile.upMbps)
        assertEquals(200, profile.downMbps)
        assertEquals("QUIC", profile.transportLabel)
    }

    @Test
    fun parsesHysteria2WithoutAuthentication() {
        val profile = parse("hy2://@example.com:443#NoAuth")
        assertNotNull(profile)
        profile!!
        assertEquals(ProxyProtocol.HYSTERIA2, profile.protocol)
        assertEquals("example.com", profile.server)
        assertEquals(443, profile.port)
        assertNull(profile.password)
    }

    @Test
    fun parsesIpv6Authority() {
        val profile = parse("vless://uuid@[2001:db8::1]:443?security=tls#IPv6")
        assertNotNull(profile)
        assertEquals("2001:db8::1", profile!!.server)
        assertEquals(443, profile.port)
        assertEquals("[2001:db8::1]:443", profile.endpoint)
    }

    @Test
    fun generatesStableIdentifiers() {
        val link = "trojan://pass@example.com:443#Stable"
        val first = parser.parse(link, subscriptionId)
        val second = parser.parse(link, subscriptionId)
        assertEquals(first!!.id, second!!.id)
        val otherSubscription = parser.parse(link, "another-sub")
        assertFalse(first.id == otherSubscription!!.id)
    }

    @Test
    fun rejectsMalformedLinks() {
        assertNull(parse("ss://"))
        assertNull(parse("vless://uuid@example.com:70000?security=tls"))
        assertNull(parse("trojan://password@:443"))
        assertNull(parse("vmess://not-supported"))
        assertNull(parse("not a link"))
    }
}
