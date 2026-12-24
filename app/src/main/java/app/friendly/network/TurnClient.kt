package app.friendly.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

data class TurnAllocation(
    val relayedAddress: String,
    val relayedPort: Int,
    val lifetimeSeconds: Int
)

/** RFC 5766 UDP Allocate client for a separately operated TURN server. */
@Singleton
class TurnClient @Inject constructor() {
    suspend fun allocate(
        serverHost: String,
        serverPort: Int,
        username: String,
        password: String,
        realm: String = "",
        nonce: String = "",
        lifetimeSeconds: Int = 600
    ): TurnAllocation = withContext(Dispatchers.IO) {
        require(username.isNotBlank() && password.isNotBlank())
        require(lifetimeSeconds in 60..86_400)
        DatagramSocket().use { socket ->
            socket.soTimeout = 5_000
            var transaction = StunCodec.transactionId()
            var actualRealm = realm
            var actualNonce = nonce
            if (actualRealm.isBlank() || actualNonce.isBlank()) {
                val challengeRequest = StunCodec.message(
                    0x0003, transaction,
                    listOf(
                        StunCodec.Attribute(0x0019, byteArrayOf(17, 0, 0, 0)),
                        StunCodec.Attribute(0x000d, StunCodec.intBytes(lifetimeSeconds))
                    ),
                    fingerprint = true
                )
                val challenge = exchange(socket, serverHost, serverPort, challengeRequest)
                val challengeMessage = StunCodec.parse(challenge.first)
                check(challengeMessage.transactionId.contentEquals(transaction)) { "TURN challenge transaction mismatch" }
                if (challengeMessage.type == 0x0113) {
                    val errorCode = StunCodec.first(challengeMessage, 0x0009)
                    val code = if (errorCode != null && errorCode.size >= 4) {
                        ((errorCode[2].toInt() and 0x07) * 100) + (errorCode[3].toInt() and 0x0f)
                    } else 0
                    check(code == 401) { "TURN allocation rejected with error $code" }
                    actualRealm = StunCodec.first(challengeMessage, 0x0014)?.decodeToString().orEmpty()
                    actualNonce = StunCodec.first(challengeMessage, 0x0015)?.decodeToString().orEmpty()
                    check(actualRealm.isNotBlank() && actualNonce.isNotBlank()) { "TURN challenge omitted realm or nonce" }
                } else {
                    // Anonymous allocation is not accepted: the response must be authenticated.
                    throw IllegalStateException("TURN server did not issue an authentication challenge")
                }
            }

            val credentialKey = TurnCrypto.longTermCredentialKey(username, actualRealm, password)
            transaction = StunCodec.transactionId()
            val attributes = mutableListOf(
                StunCodec.Attribute(0x0019, byteArrayOf(17, 0, 0, 0)),
                StunCodec.Attribute(0x000d, StunCodec.intBytes(lifetimeSeconds)),
                StunCodec.Attribute(0x0006, username.toByteArray()),
                StunCodec.Attribute(0x0014, actualRealm.toByteArray()),
                StunCodec.Attribute(0x0015, actualNonce.toByteArray())
            )
            val unsigned = StunCodec.message(0x0003, transaction, attributes)
            val integrityInput = StunCodec.withHeaderLength(unsigned, unsigned.size - 20 + 24)
            attributes += StunCodec.Attribute(0x0008, hmac(credentialKey, integrityInput))
            val request = StunCodec.message(0x0003, transaction, attributes, fingerprint = true)
            val response = exchange(socket, serverHost, serverPort, request)
            val message = StunCodec.parse(response.first)
            check(message.transactionId.contentEquals(transaction)) { "TURN transaction mismatch" }
            val expectedIntegrity = StunCodec.first(message, 0x0008)
                ?: throw IllegalStateException("TURN allocation response is not integrity protected")
            val responseIntegrityInput = StunCodec.messageIntegrityInput(response.first)
                ?: throw IllegalStateException("Invalid TURN integrity response")
            check(MessageDigest.isEqual(expectedIntegrity, hmac(credentialKey, responseIntegrityInput))) {
                "TURN response authentication failed"
            }
            check(message.type == 0x0103) { "TURN allocation failed (type ${message.type})" }
            val relayed = StunCodec.first(message, 0x0016)
                ?: throw IllegalStateException("TURN response has no XOR-RELAYED-ADDRESS")
            val (address, port) = StunCodec.xorAddress(relayed, transaction)
            val lifetime = StunCodec.first(message, 0x000d)?.let {
                ((it[0].toInt() and 0xff) shl 24) or ((it[1].toInt() and 0xff) shl 16) or
                    ((it[2].toInt() and 0xff) shl 8) or (it[3].toInt() and 0xff)
            } ?: lifetimeSeconds
            TurnAllocation(address, port, lifetime)
        }
    }

    private fun exchange(socket: DatagramSocket, host: String, port: Int, request: ByteArray): Pair<ByteArray, StunCodec.Message> {
        socket.send(DatagramPacket(request, request.size, InetSocketAddress(host, port)))
        val response = ByteArray(2048)
        val packet = DatagramPacket(response, response.size)
        socket.receive(packet)
        val bytes = packet.data.copyOf(packet.length)
        return bytes to StunCodec.parse(bytes)
    }

    private fun hmac(key: ByteArray, input: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(key, "HmacSHA1"))
        return mac.doFinal(input)
    }
}
