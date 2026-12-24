package app.friendly.network

import java.security.MessageDigest

/** RFC 5766 long-term credential derivation. The raw password is not the HMAC key. */
internal object TurnCrypto {
    fun longTermCredentialKey(username: String, realm: String, password: String): ByteArray {
        require(username.isNotBlank()) { "TURN username is required" }
        require(realm.isNotBlank()) { "TURN realm is required" }
        require(password.isNotBlank()) { "TURN password is required" }
        return MessageDigest.getInstance("MD5")
            .digest("$username:$realm:$password".toByteArray(Charsets.UTF_8))
    }
}
