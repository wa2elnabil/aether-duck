package com.aetherproxy.app.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ProfileFingerprintTest {
    private fun node(path: String? = null, sni: String? = null) = ProxyProfile(
        id = "p",
        subscriptionId = "s",
        name = "n",
        protocol = ProxyProtocol.VLESS,
        server = "Example.com",
        port = 443,
        rawLink = "vless://x",
        uuid = "u-1",
        network = "ws",
        security = "tls",
        path = path,
        sni = sni
    )

    @Test
    fun sameConfigIsTheSameNode() {
        assertEquals(ProfileFingerprint.of(node("/a")), ProfileFingerprint.of(node("/a")))
    }

    @Test
    fun differentPathOrSniAreDifferentNodes() {
        assertNotEquals(ProfileFingerprint.of(node("/a")), ProfileFingerprint.of(node("/b")))
        assertNotEquals(ProfileFingerprint.of(node(sni = "a.com")), ProfileFingerprint.of(node(sni = "b.com")))
    }
    @Test
    fun hysteria2ObfuscationAndBandwidthArePartOfIdentity() {
        val base = ProxyProfile(
            id = "a", subscriptionId = "s", name = "hy2", protocol = ProxyProtocol.HYSTERIA2,
            server = "hy.example", port = 443, rawLink = "hysteria2://secret@hy.example:443",
            password = "secret", obfs = "salamander", obfsPassword = "one",
            upMbps = 100, downMbps = 500
        )
        assertNotEquals(
            ProfileFingerprint.of(base),
            ProfileFingerprint.of(base.copy(obfsPassword = "two"))
        )
        assertNotEquals(
            ProfileFingerprint.of(base),
            ProfileFingerprint.of(base.copy(upMbps = 200))
        )
    }

    @Test
    fun fingerprintDoesNotCollideWhenValuesContainSeparators() {
        val a = node(path = "a|b", sni = "c")
        val b = node(path = "a", sni = "b|c")
        assertNotEquals(ProfileFingerprint.of(a), ProfileFingerprint.of(b))
    }

}
