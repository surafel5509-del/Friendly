package app.friendly.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import javax.inject.Inject
import javax.inject.Singleton

data class StunEndpoint(val address: String, val port: Int, val latencyMillis: Long)

@Singleton
class StunClient @Inject constructor() {
    /** Performs an RFC 5389 Binding Request and returns the server-observed reflexive endpoint. */
    suspend fun discover(serverHost: String, serverPort: Int = 3478, timeoutMillis: Int = 3_000): StunEndpoint =
        withContext(Dispatchers.IO) {
            val transaction = StunCodec.transactionId()
            val request = StunCodec.message(0x0001, transaction, emptyList(), fingerprint = true)
            DatagramSocket().use { socket ->
                socket.soTimeout = timeoutMillis
                val started = System.nanoTime()
                socket.send(DatagramPacket(request, request.size, InetSocketAddress(serverHost, serverPort)))
                val response = ByteArray(2048)
                val packet = DatagramPacket(response, response.size)
                socket.receive(packet)
                val message = StunCodec.parse(packet.data.copyOf(packet.length))
                check(message.type == 0x0101) { "STUN binding failed" }
                check(message.transactionId.contentEquals(transaction)) { "STUN transaction mismatch" }
                val mapped = StunCodec.first(message, 0x0020) ?: throw IllegalStateException("STUN response has no XOR-MAPPED-ADDRESS")
                val (address, port) = StunCodec.xorAddress(mapped, transaction)
                StunEndpoint(address, port, (System.nanoTime() - started) / 1_000_000L)
            }
        }
}
