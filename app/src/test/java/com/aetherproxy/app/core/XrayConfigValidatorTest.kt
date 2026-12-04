package com.aetherproxy.app.core

import com.aetherproxy.app.data.model.ProxyProfile
import com.aetherproxy.app.data.model.ProxyProtocol
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class XrayConfigValidatorTest {
    private val builder = XrayConfigBuilder()
    private val profile = ProxyProfile(
        id = "p1",
        subscriptionId = "s1",
        name = "Node",
        protocol = ProxyProtocol.VLESS,
        server = "example.com",
        port = 443,
        rawLink = "vless://uuid@example.com:443"
    )

    private fun validConfig(port: Int = 2081): String {
        val outbound = buildJsonObject {
            put("tag", "proxy")
            put("protocol", "vless")
        }
        return builder.build(profile, port, "1.1.1.1", listOf(outbound))
    }

    @Test
    fun acceptsKnownGoodConfigShape() {
        val root = XrayConfigValidator.validate(validConfig(), 2081)
        assertEquals(1, root["inbounds"]!!.jsonArray.size)
        assertEquals(3, root["outbounds"]!!.jsonArray.size)
    }

    @Test
    fun rejectsWrongSocksPort() {
        assertThrows(CoreException::class.java) {
            XrayConfigValidator.validate(validConfig(2081), 2082)
        }
    }

    @Test
    fun rejectsMissingProxyOutbound() {
        val outbound = buildJsonObject { put("protocol", "freedom") }
        val config = builder.build(profile, 2081, "1.1.1.1", listOf(outbound))
        assertThrows(CoreException::class.java) {
            XrayConfigValidator.validate(config, 2081)
        }
    }
}
