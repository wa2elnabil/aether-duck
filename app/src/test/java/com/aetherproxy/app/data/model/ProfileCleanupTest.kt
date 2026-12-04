package com.aetherproxy.app.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileCleanupTest {
    private fun hy2(id: String, obfsPassword: String) = ProxyProfile(
        id = id, subscriptionId = "s", name = id, protocol = ProxyProtocol.HYSTERIA2,
        server = "hy.example", port = 443, rawLink = "hysteria2://secret@hy.example:443",
        password = "secret", obfs = "salamander", obfsPassword = obfsPassword
    )

    @Test
    fun duplicateCleanupKeepsDifferentHysteriaObfuscationCredentials() {
        val first = hy2("one", "alpha")
        val second = hy2("two", "beta")
        assertTrue(ProfileCleanup.duplicateIds(listOf(first, second)).isEmpty())
    }

    @Test
    fun duplicateCleanupStillRemovesExactDuplicates() {
        val first = hy2("one", "alpha")
        val second = hy2("two", "alpha")
        assertFalse(ProfileCleanup.duplicateIds(listOf(first, second)).isEmpty())
    }
    @Test
    fun unavailableCleanupRequiresTwoProxyFailureRounds() {
        val oneFailure = hy2("one", "alpha").copy(
            lastProxyTestedAt = 1_000L,
            consecutiveProxyFailures = 1
        )
        val twoFailures = hy2("two", "alpha").copy(
            lastProxyTestedAt = 2_000L,
            consecutiveProxyFailures = 2
        )
        assertTrue(ProfileCleanup.unavailableIds(listOf(oneFailure)).isEmpty())
        assertEquals(setOf("two"), ProfileCleanup.unavailableIds(listOf(oneFailure, twoFailures)))
    }

}
