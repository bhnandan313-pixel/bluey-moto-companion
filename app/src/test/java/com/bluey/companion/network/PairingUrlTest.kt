package com.bluey.companion.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingUrlTest {
    @Test
    fun parsesSecureUrlWithPathAndEncodedTokenWithoutExposingToken() {
        val parsed = PairingUrl.parse("wss://loq.example:9443/control?token=per-run%2Bsecret&client=phone")

        assertEquals("wss", parsed.scheme)
        assertEquals("loq.example", parsed.host)
        assertEquals(9443, parsed.port)
        assertEquals("/control", parsed.path)
        assertEquals("loq.example:9443", parsed.displayAddress)
        assertEquals(
            "wss://loq.example:9443/control?token=per-run%2Bsecret&client=phone",
            parsed.requestUrl
        )
        assertFalse(parsed.toString().contains("per-run"))
    }

    @Test
    fun usesSchemeDefaultPort() {
        assertEquals(80, PairingUrl.parse("ws://127.0.0.1?token=local").port)
        assertEquals(443, PairingUrl.parse("wss://host.example?token=secure").port)
    }

    @Test
    fun rejectsMissingDuplicateOrMalformedTokenWithoutEchoingInput() {
        val invalidUrls = listOf(
            "ws://localhost:8765",
            "ws://localhost:8765?token=",
            "ws://localhost:8765?token=a&token=b",
            "http://localhost:8765?token=secret",
            "ws://localhost:8765?token=%ZZ"
        )

        invalidUrls.forEach { url ->
            val error = runCatching { PairingUrl.parse(url) }.exceptionOrNull()
            assertTrue("$url should be rejected", error is PairingUrlException)
            assertFalse(error?.message.orEmpty().contains("secret"))
        }
    }
}
