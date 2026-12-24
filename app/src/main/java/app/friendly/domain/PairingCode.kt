package app.friendly.domain

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

/** High-entropy, short-lived pairing credentials. The plaintext code is never persisted. */
class PairingCodeGenerator(
    private val random: SecureRandom = SecureRandom(),
    private val codeLength: Int = 26
) {
    init { require(codeLength >= 20) { "Pairing codes need at least 100 bits of entropy" } }

    fun generate(): String {
        // Crockford-like alphabet without 0/O/1/I/L to avoid transcription mistakes.
        val alphabet = "23456789ABCDEFGHJKMNPQRSTVWXYZ"
        return buildString(codeLength) {
            repeat(codeLength) { append(alphabet[random.nextInt(alphabet.length)]) }
        }
    }

    fun invite(sessionId: String): PairingInvite {
        UUID.fromString(sessionId)
        return PairingInvite(sessionId, generate())
    }

    companion object {
        private val codePattern = Regex("^[23456789ABCDEFGHJKMNPQRSTVWXYZ]{20,64}$")

        fun parseInvite(uri: String): PairingInvite? {
            return try {
                val normalized = uri.trim()
                if (!normalized.startsWith("friendly://pair/")) return null
                val withoutScheme = normalized.removePrefix("friendly://pair/")
                val path = withoutScheme.substringBefore('?')
                val query = withoutScheme.substringAfter('?', "")
                val sessionId = UUID.fromString(path).toString()
                val code = query.split('&')
                    .firstOrNull { it.startsWith("code=") }
                    ?.substringAfter('=')
                    ?.let { URLDecoder.decode(it, "UTF-8") }
                    ?: return null
                if (!codePattern.matches(code)) return null
                PairingInvite(sessionId, code)
            } catch (_: IllegalArgumentException) {
                null
            }
        }

        fun hash(sessionId: String, code: String): String {
            UUID.fromString(sessionId)
            require(codePattern.matches(code)) { "Invalid pairing code" }
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("$sessionId:$code".toByteArray(StandardCharsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun matches(sessionId: String, code: String, expectedHashHex: String): Boolean {
            val actual = hash(sessionId, code).toByteArray(StandardCharsets.US_ASCII)
            val expected = expectedHashHex.lowercase().toByteArray(StandardCharsets.US_ASCII)
            return MessageDigest.isEqual(actual, expected)
        }
    }
}
