package app.friendly.vpn

import android.net.Network
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

/** A real DNS-over-UDP probe bound to the selected VPN network. It is not a QUIC test. */
@Singleton
class UdpDnsProbe @Inject constructor() {
    suspend fun probe(network: Network): Boolean = runCatching {
        val dnsServer = network.dnsServers.firstOrNull()?.hostAddress ?: "8.8.8.8"
        val id = ByteArray(2).also { SecureRandom().nextBytes(it) }
        val name = "connectivitycheck.gstatic.com"
        val query = mutableListOf<Byte>()
        query += id.map { it }
        query += byteArrayOf(0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0).map { it } // RD, QDCOUNT=1
        name.split('.').forEach { label ->
            query += label.length.toByte()
            query += label.toByteArray().map { it }
        }
        query += byteArrayOf(0, 0, 1, 0, 1).map { it } // TYPE=A, CLASS=IN
        val request = query.toByteArray()
        DatagramSocket().use { socket ->
            network.bindSocket(socket)
            socket.soTimeout = 5_000
            socket.connect(InetSocketAddress(dnsServer, 53))
            socket.send(DatagramPacket(request, request.size))
            val response = ByteArray(2048)
            val packet = DatagramPacket(response, response.size)
            socket.receive(packet)
            val data = packet.data.copyOf(packet.length)
            data.size >= 12 && data[0] == id[0] && data[1] == id[1] &&
                (data[2].toInt() and 0x80) != 0 && (data[3].toInt() and 0x0f) == 0
        }
    }.getOrDefault(false)
}
