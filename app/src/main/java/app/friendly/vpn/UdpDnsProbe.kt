package app.friendly.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

/** A real DNS-over-UDP probe bound to the selected VPN network. It is not a QUIC test. */
@Singleton
class UdpDnsProbe @Inject constructor(
    @ApplicationContext private val context: Context
) {
    suspend fun probe(network: Network): Boolean = runCatching {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val dnsServers = connectivity?.getLinkProperties(network)?.dnsServers.orEmpty()
        val dnsServer = dnsServers.firstOrNull()?.hostAddress ?: "8.8.8.8"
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
            if (data.size < 12 || data[0] != id[0] || data[1] != id[1]) return@use false
            val flags = ((data[2].toInt() and 0xff) shl 8) or (data[3].toInt() and 0xff)
            val answers = ((data[6].toInt() and 0xff) shl 8) or (data[7].toInt() and 0xff)
            (flags and 0x8000) != 0 && (flags and 0x000f) == 0 && answers > 0
        }
    }.getOrDefault(false)
}
