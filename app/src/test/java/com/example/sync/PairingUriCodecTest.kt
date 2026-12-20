package com.example.sync

import com.example.core.PairingDriver
import com.example.core.PairingPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingUriCodecTest {

    @Test
    fun `round-trip succeeds for all four supported drivers`() {
        val payloads = listOf(
            PairingPayload(
                v = 2,
                driver = PairingDriver.LAN,
                config = mapOf("baseUrl" to "http://192.168.1.50:8080"),
            ),
            PairingPayload(
                v = 2,
                driver = PairingDriver.SUPABASE,
                config = mapOf(
                    "url" to "https://demo.supabase.co",
                    "anonKey" to "sb_publishable_demo_key_123",
                ),
            ),
            PairingPayload(
                v = 2,
                driver = PairingDriver.FIREBASE,
                config = mapOf(
                    "projectId" to "atoll-demo-project",
                    "apiKey" to "demo-web-api-key",
                ),
            ),
            PairingPayload(
                v = 2,
                driver = PairingDriver.GIST,
                config = mapOf(
                    "gistId" to "abcdef1234567890",
                    "filename" to "atoll-vault.v2.json",
                ),
            ),
        )

        for (original in payloads) {
            val encoded = PairingUriCodec.encodePairingUri(original)
            assertTrue(encoded.startsWith("atoll://pair?v=2&d=${original.driver.wireValue}&cfg="))
            val cfgPart = encoded.substringAfter("cfg=")
            assertFalse("Base64URL must not include padding '='", cfgPart.contains('='))
            assertFalse("Base64URL must not include '+'", cfgPart.contains('+'))
            assertFalse("Base64URL must not include '/'", cfgPart.contains('/'))

            val decoded = PairingUriCodec.decodePairingUri(encoded)
            assertEquals(original, decoded)
        }
    }

    @Test
    fun `lan driver supports optional Tailscale fallbackUrl while still rejecting pin`() {
        val payload = PairingPayload(
            v = 2,
            driver = PairingDriver.LAN,
            config = mapOf(
                "baseUrl" to "http://192.168.1.42:8080",
                "fallbackUrl" to "http://100.88.12.5:8080",
            ),
        )

        val encoded = PairingUriCodec.encodePairingUri(payload)
        assertTrue(encoded.startsWith("atoll://pair?v=2&d=lan&cfg="))

        val decoded = PairingUriCodec.decodePairingUri(encoded)
        assertEquals(payload, decoded)
        assertEquals("http://192.168.1.42:8080", decoded.config["baseUrl"])
        assertEquals("http://100.88.12.5:8080", decoded.config["fallbackUrl"])

        val payloadWithPin = PairingPayload(
            v = 2,
            driver = PairingDriver.LAN,
            config = mapOf(
                "baseUrl" to "http://192.168.1.42:8080",
                "fallbackUrl" to "http://100.88.12.5:8080",
                "pin" to "123456",
            ),
        )
        assertThrows(IllegalArgumentException::class.java) {
            PairingUriCodec.encodePairingUri(payloadWithPin)
        }
    }

    @Test
    fun `rejects forbidden secret keys during encode and decode`() {
        val forbiddenKeys = listOf(
            "passphrase",
            "password",
            "token",
            "pin",
            "authPin",
            "accessToken",
            "refreshToken",
            "idToken",
            "secretKey",
            "e2eeKey",
            "masterKey",
            "encryptionKey",
        )

        for (badKey in forbiddenKeys) {
            val payload = PairingPayload(
                v = 2,
                driver = PairingDriver.LAN,
                config = mapOf(
                    "baseUrl" to "http://100.64.0.10:8080",
                    badKey to "super-secret",
                ),
            )
            assertThrows(
                "Expected encodePairingUri to reject key '$badKey'",
                IllegalArgumentException::class.java,
            ) {
                PairingUriCodec.encodePairingUri(payload)
            }
        }

        // Crafted URI containing forbidden 'pin' inside cfg base64url
        // {"baseUrl":"http://192.168.1.5:8080","pin":"1234"}
        val maliciousCfg = "eyJiYXNlVXJsIjoiaHR0cDovLzE5Mi4xNjguMS41OjgwODAiLCJwaW4iOiIxMjM0In0"
        assertThrows(IllegalArgumentException::class.java) {
            PairingUriCodec.decodePairingUri("atoll://pair?v=2&d=lan&cfg=$maliciousCfg")
        }
    }

    @Test
    fun `rejects malformed URIs wrong versions and unknown drivers`() {
        val invalidUris = listOf(
            "https://example.com/pair?v=2&d=lan&cfg=e30",
            "atoll://pair?v=1&d=lan&cfg=eyJiYXNlVXJsIjoiaHR0cDovLzEyNy4wLjAuMTo4MDgwIn0",
            "atoll://pair?v=2&d=dropbox&cfg=eyJiYXNlVXJsIjoiaHR0cDovLzEyNy4wLjAuMTo4MDgwIn0",
            "atoll://pair?v=2&d=lan&cfg=not+valid+base64==",
            "atoll://pair?v=2&d=lan&cfg=e30", // missing required baseUrl
        )

        for (badUri in invalidUris) {
            assertThrows(
                "Expected decodePairingUri to reject '$badUri'",
                IllegalArgumentException::class.java,
            ) {
                PairingUriCodec.decodePairingUri(badUri)
            }
        }
    }
}
