package app.friendly.network

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.security.MessageDigest

class TurnCryptoTest {
    @Test fun `long term credential uses username realm and password`() {
        assertArrayEquals(
            hex("58d7a062fbe35cf54a5bbf92db0b6b05"),
            TurnCrypto.longTermCredentialKey("mark", "example.org", "somepassword")
        )
    }

    @Test fun `credential key is not the raw password`() {
        val key = TurnCrypto.longTermCredentialKey("user", "turn.example.com", "secret")
        assertFalse(key.contentEquals("secret".toByteArray()))
        assertArrayEquals(
            MessageDigest.getInstance("MD5").digest("user:turn.example.com:secret".toByteArray()),
            key
        )
    }

    private fun hex(value: String): ByteArray = value.chunked(2)
        .map { it.toInt(16).toByte() }
        .toByteArray()
}
