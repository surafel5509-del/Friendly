package app.friendly.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PacketInspectorTest {
    @Test fun `inspects IPv4 DNS and TCP headers`() {
        val dns = ByteArray(20 + 8)
        dns[0] = 0x45
        dns[9] = 17
        dns[20] = 0x30
        dns[21] = 0x39 // 12345
        dns[22] = 0
        dns[23] = 53
        val info = PacketInspector.inspect(dns)!!
        assertEquals(PacketInspector.Protocol.UDP, info.protocol)
        assertEquals(53, info.destinationPort)
        assertTrue(info.isDns)

        val tcp = ByteArray(40)
        tcp[0] = 0x45
        tcp[9] = 6
        tcp[20] = 0x30
        tcp[21] = 0x39 // source port 12345
        tcp[22] = 0x01
        tcp[23] = 0xbb.toByte() // destination port 443
        assertEquals(PacketInspector.Protocol.TCP, PacketInspector.inspect(tcp)!!.protocol)
        assertEquals(443, PacketInspector.inspect(tcp)!!.destinationPort)
    }

    @Test fun `rejects truncated packets`() {
        assertNull(PacketInspector.inspect(ByteArray(10)))
    }
}
