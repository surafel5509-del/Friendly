package app.friendly.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class StunCodecTest {
    @Test fun `message round trip preserves transaction and attributes`() {
        val transaction = StunCodec.transactionId()
        val packet = StunCodec.message(0x0001, transaction, listOf(StunCodec.Attribute(0x0006, "test".toByteArray())))
        val parsed = StunCodec.parse(packet)
        assertEquals(0x0001, parsed.type)
        assertTrue(transaction.contentEquals(parsed.transactionId))
        assertEquals("test", StunCodec.first(parsed, 0x0006)!!.decodeToString())
    }

    @Test fun `integrity input stops before integrity and later attributes`() {
        val transaction = ByteArray(12) { it.toByte() }
        val username = StunCodec.attribute(0x0006, "mark".toByteArray())
        val integrity = StunCodec.attribute(0x0008, ByteArray(20) { 0 })
        val message = StunCodec.message(
            0x0103, transaction, listOf(StunCodec.Attribute(0x0006, "mark".toByteArray()), StunCodec.Attribute(0x0008, ByteArray(20)))
        ) + StunCodec.attribute(0x8028, StunCodec.intBytes(0))
        val packet = StunCodec.withHeaderLength(message, message.size - 20)
        val input = StunCodec.messageIntegrityInput(packet)!!
        assertEquals(20 + username.size, input.size)
        assertEquals(username.size + 24, StunCodec.u16(input, 2))
    }

    @Test fun `decodes XOR mapped IPv4 address`() {
        val transaction = StunCodec.transactionId()
        val address = InetAddress.getByName("192.0.2.10").address
        val cookie = StunCodec.MAGIC_COOKIE
        val xAddress = IntArray(4) { 0 }
        val raw = ((address[0].toInt() and 255) shl 24) or ((address[1].toInt() and 255) shl 16) or
            ((address[2].toInt() and 255) shl 8) or (address[3].toInt() and 255)
        val encoded = StunCodec.intBytes(raw xor cookie)
        val value = byteArrayOf(0, 1, 0x12, 0x34) + encoded
        val (host, port) = StunCodec.xorAddress(value, transaction)
        assertEquals("192.0.2.10", host)
        assertEquals(0x1234 xor (cookie ushr 16), port)
    }
}
