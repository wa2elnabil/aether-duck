package com.aetherproxy.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CountriesTest {
    @Test
    fun detectsIsoCodeInName() {
        assertEquals("US", Countries.codeOf("US-East-1"))
        assertEquals("GB", Countries.codeOf("UK London"))
    }

    @Test
    fun detectsCountryName() {
        assertEquals("SG", Countries.codeOf("Singapore Edge"))
        assertEquals("DE", Countries.codeOf("Germany-Frankfurt"))
    }

    @Test
    fun displayNameIsEnglish() {
        assertEquals("Singapore", Countries.displayName("SG"))
        assertEquals("United States", Countries.displayName("US"))
    }

    @Test
    fun flagIsRegionalIndicator() {
        val flag = Countries.flag("SG")
        assertTrue(flag.length >= 2)
    }

    @Test
    fun unknownWhenNoHint() {
        assertNull(Countries.codeOf("Node-42"))
        assertEquals(Countries.UNKNOWN, Countries.countryOf("Node-42"))
    }
}
