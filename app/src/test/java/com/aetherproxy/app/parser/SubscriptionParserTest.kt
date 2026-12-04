package com.aetherproxy.app.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionParserTest {
    private val parser = SubscriptionParser()

    @Test
    fun parsesPlainTextSubscriptionAndSkipsComments() {
        val text = """
            # provider header
            vless://11111111-1111-1111-1111-111111111111@one.example:443?security=tls#One
            trojan://password@two.example:443?security=tls#Two

            vmess://unsupported
        """.trimIndent()
        val result = parser.parse(text, "sub")
        assertEquals(2, result.profiles.size)
        assertEquals(1, result.skippedLines)
        assertFalse(result.wasBase64)
        assertEquals("One", result.profiles[0].name)
        assertEquals("Two", result.profiles[1].name)
    }

    @Test
    fun decodesBase64Subscription() {
        val encoded = "dmxlc3M6Ly8xMTExMTExMS0xMTExLTExMTEtMTExMS0xMTExMTExMTExMTFAZXhhbXBsZS5jb206NDQzP3NlY3VyaXR5PXRscyNPbmUKdHJvamFuOi8vcGFzc0BleGFtcGxlLmNvbTo0NDM/c2VjdXJpdHk9dGxzI1R3bwo="
        val result = parser.parse(encoded, "sub")
        assertEquals(2, result.profiles.size)
        assertTrue(result.wasBase64)
        assertEquals("One", result.profiles[0].name)
        assertEquals("Two", result.profiles[1].name)
    }

    @Test
    fun deduplicatesIdenticalLinks() {
        val link = "trojan://password@example.com:443#Node"
        val result = parser.parse("$link\n$link\n$link", "sub")
        assertEquals(1, result.profiles.size)
        assertEquals(2, result.skippedLines)
    }

    @Test
    fun preservesIdentifiersAcrossRefreshes() {
        val text = "trojan://password@example.com:443#Node"
        val first = parser.parse(text, "sub").profiles.single()
        val second = parser.parse(text, "sub").profiles.single()
        assertEquals(first.id, second.id)
        assertEquals(first.rawLink, second.rawLink)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmptySubscription() {
        parser.parse("   ", "sub")
    }

    @Test
    fun parsesUserInfoHeader() {
        val info = SubscriptionUserInfo.parse(
            "upload=1024; download=2048; total=1048576; expire=1800000000"
        )
        assertNotNull(info)
        assertEquals(1024L, info!!.uploadBytes)
        assertEquals(2048L, info.downloadBytes)
        assertEquals(1048576L, info.totalBytes)
        assertEquals(1800000000L, info.expireAtEpochSeconds)
        assertEquals(3072L, info.usedBytes)
    }
}
