package app.friendly.network

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** A real loopback UDP exchange; this is a protocol primitive test, not an internet-sharing test. */
class StunClientNetworkTest {
    @Test fun `UDP binding request discovers the actual client endpoint`() {
        val server = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        server.soTimeout = 5_000
        val executor = Executors.newSingleThreadExecutor()
        val observedClientPort = AtomicInteger()
        val exchange = executor.submit(Callable {
            val requestBuffer = ByteArray(2048)
            val requestPacket = DatagramPacket(requestBuffer, requestBuffer.size)
            server.receive(requestPacket)
            val requestBytes = requestPacket.data.copyOf(requestPacket.length)
            val request = StunCodec.parse(requestBytes)
            check(request.type == 0x0001) { "Expected a STUN Binding Request" }
            observedClientPort.set(requestPacket.port)
            val response = StunCodec.message(
                0x0101,
                request.transactionId,
                listOf(StunCodec.Attribute(0x0020, xorIPv4(requestPacket.address, requestPacket.port))),
                fingerprint = true
            )
            server.send(DatagramPacket(response, response.size, requestPacket.address, requestPacket.port))
        })

        try {
            val endpoint = runBlocking {
                StunClient().discover("127.0.0.1", server.localPort, timeoutMillis = 3_000)
            }
            exchange.get(5, TimeUnit.SECONDS)
            assertEquals("127.0.0.1", endpoint.address)
            assertEquals(observedClientPort.get(), endpoint.port)
            assertTrue(endpoint.latencyMillis >= 0)
        } finally {
            server.close()
            executor.shutdownNow()
        }
    }

    private fun xorIPv4(address: InetAddress, port: Int): ByteArray {
        require(address.address.size == 4) { "The loopback test requires an IPv4 endpoint" }
        val rawAddress = ByteBuffer.wrap(address.address).int
        return ByteBuffer.allocate(8)
            .put(0.toByte())
            .put(1.toByte())
            .putShort((port xor (StunCodec.MAGIC_COOKIE ushr 16)).toShort())
            .putInt(rawAddress xor StunCodec.MAGIC_COOKIE)
            .array()
    }
}
