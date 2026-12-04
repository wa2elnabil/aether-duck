package com.aetherproxy.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Base64CodecTest {
    @Test
    fun roundTripsStandardBase64() {
        val encoded = Base64Codec.encode("hello world".toByteArray())
        assertEquals("aGVsbG8gd29ybGQ=", encoded)
        assertEquals("hello world", Base64Codec.decodeUtf8(encoded))
    }

    @Test
    fun acceptsUrlSafeAlphabetAndMissingPadding() {
        assertEquals("sub?", Base64Codec.decodeUtf8("c3ViPw"))
        assertEquals("sub?", Base64Codec.decodeUtf8("c3ViPw=="))
    }

    @Test
    fun ignoresWhitespace() {
        assertEquals("hello", Base64Codec.decodeUtf8("aGVs\nbG8="))
    }

    @Test
    fun rejectsMalformedInput() {
        assertNull(Base64Codec.decode("!!!!"))
        assertNull(Base64Codec.decode("a"))
    }

    @Test
    fun identifiesBase64LookingStrings() {
        assertTrue(Base64Codec.looksLikeBase64("aGVsbG8="))
        assertTrue(!Base64Codec.looksLikeBase64("https://example.com"))
    }
}
