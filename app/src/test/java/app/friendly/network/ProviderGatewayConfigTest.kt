package app.friendly.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderGatewayConfigTest {
    private val publicKey = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="

    @Test fun `accepts public gateway configuration and normalizes IPv6 brackets`() {
        val config = ProviderGatewayConfig(publicKey, "[2001:db8::1]", 51820)
        assertEquals("2001:db8::1", config.normalizedEndpointHost)
    }

    @Test fun `rejects invalid public key and port with actionable messages`() {
        val keyError = assertThrows(IllegalArgumentException::class.java) {
            ProviderGatewayConfig("not-a-key", "gateway.example.com", 51820)
        }
        assertTrue(keyError.message.orEmpty().contains("44-character Base64"))
        val portError = assertThrows(IllegalArgumentException::class.java) {
            ProviderGatewayConfig(publicKey, "gateway.example.com", 0)
        }
        assertTrue(portError.message.orEmpty().contains("port"))
    }

    @Test fun `rejects URL schemes and unbalanced IPv6 brackets`() {
        assertThrows(IllegalArgumentException::class.java) {
            ProviderGatewayConfig(publicKey, "https://gateway.example.com", 51820)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ProviderGatewayConfig(publicKey, "[2001:db8::1", 51820)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ProviderGatewayConfig(publicKey, "gateway.example.com/vpn", 51820)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ProviderGatewayConfig(publicKey, "gateway.example.com:51820", 51820)
        }
    }
}
