package app.friendly.network

import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.zip.CRC32

internal object StunCodec {
    const val MAGIC_COOKIE = 0x2112A442
    private val random = SecureRandom()

    data class Attribute(val type: Int, val value: ByteArray)
    data class Message(val type: Int, val transactionId: ByteArray, val attributes: List<Attribute>)

    fun transactionId(): ByteArray = ByteArray(12).also { random.nextBytes(it) }

    fun message(type: Int, transactionId: ByteArray, attributes: List<Attribute>, fingerprint: Boolean = false): ByteArray {
        require(transactionId.size == 12)
        val body = ByteArrayOutputStream()
        attributes.forEach { body.write(attribute(it.type, it.value)) }
        val bodyBytes = body.toByteArray()
        val length = bodyBytes.size + if (fingerprint) 8 else 0
        val header = ByteBuffer.allocate(20)
        header.putShort(type.toShort())
        header.putShort(length.toShort())
        header.putInt(MAGIC_COOKIE)
        header.put(transactionId)
        val message = header.array() + bodyBytes
        if (!fingerprint) return message
        val crc = CRC32()
        // RFC 5389: the CRC covers the message up to FINGERPRINT, with the header
        // length set to include the FINGERPRINT attribute itself.
        crc.update(message)
        val fingerprintValue = crc.value.toInt() xor 0x5354554e
        return message + attribute(0x8028, intBytes(fingerprintValue))
    }

    fun withHeaderLength(message: ByteArray, newLength: Int): ByteArray {
        require(message.size >= 20 && newLength >= 0 && newLength <= 0xffff)
        return message.copyOf().also {
            it[2] = (newLength ushr 8).toByte()
            it[3] = newLength.toByte()
        }
    }

    fun attribute(type: Int, value: ByteArray): ByteArray {
        val padded = value.size + ((4 - value.size % 4) % 4)
        val result = ByteBuffer.allocate(4 + padded)
        result.putShort(type.toShort())
        result.putShort(value.size.toShort())
        result.put(value)
        return result.array()
    }

    fun parse(packet: ByteArray): Message {
        require(packet.size >= 20) { "Truncated STUN message" }
        val buffer = ByteBuffer.wrap(packet)
        val type = buffer.short.toInt() and 0xffff
        val length = buffer.short.toInt() and 0xffff
        val cookie = buffer.int
        require(cookie == MAGIC_COOKIE) { "Invalid STUN magic cookie" }
        require(length + 20 <= packet.size) { "Invalid STUN message length" }
        val transaction = ByteArray(12).also { buffer.get(it) }
        val attributes = mutableListOf<Attribute>()
        var offset = 20
        val end = 20 + length
        while (offset + 4 <= end) {
            val attributeType = u16(packet, offset)
            val attributeLength = u16(packet, offset + 2)
            val valueStart = offset + 4
            require(valueStart + attributeLength <= end) { "Truncated STUN attribute" }
            attributes += Attribute(attributeType, packet.copyOfRange(valueStart, valueStart + attributeLength))
            offset = valueStart + attributeLength + ((4 - attributeLength % 4) % 4)
        }
        return Message(type, transaction, attributes)
    }

    fun first(message: Message, type: Int): ByteArray? = message.attributes.firstOrNull { it.type == type }?.value

    /** Returns the exact HMAC input for a MESSAGE-INTEGRITY attribute, excluding later attributes. */
    fun messageIntegrityInput(packet: ByteArray): ByteArray? {
        if (packet.size < 20) return null
        val end = 20 + u16(packet, 2)
        if (end > packet.size) return null
        var offset = 20
        while (offset + 4 <= end) {
            val type = u16(packet, offset)
            val length = u16(packet, offset + 2)
            val valueStart = offset + 4
            val valueEnd = valueStart + length
            if (valueEnd > end) return null
            if (type == 0x0008) {
                val input = packet.copyOf(offset)
                return withHeaderLength(input, valueEnd - 20)
            }
            offset = valueStart + length + ((4 - length % 4) % 4)
        }
        return null
    }

    fun xorAddress(value: ByteArray, transactionId: ByteArray): Pair<String, Int> {
        require(value.size >= 4) { "Truncated XOR address" }
        val port = u16(value, 2) xor (MAGIC_COOKIE ushr 16)
        val rawAddress = when (value[1].toInt()) {
            1 -> {
                require(value.size >= 8) { "Truncated IPv4 XOR address" }
                intBytes(u32(value, 4) xor MAGIC_COOKIE)
            }
            2 -> {
                require(value.size >= 20 && transactionId.size == 12) { "Truncated IPv6 XOR address" }
                val mask = intBytes(MAGIC_COOKIE) + transactionId
                ByteArray(16) { index -> (value[4 + index].toInt() xor mask[index].toInt()).toByte() }
            }
            else -> throw IllegalArgumentException("Unsupported XOR address family")
        }
        return InetAddress.getByAddress(rawAddress).hostAddress to port
    }

    fun intBytes(value: Int): ByteArray = byteArrayOf(
        (value ushr 24).toByte(), (value ushr 16).toByte(), (value ushr 8).toByte(), value.toByte()
    )

    fun u16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xff) shl 8) or (bytes[offset + 1].toInt() and 0xff)

    fun u32(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xff) shl 24) or
            ((bytes[offset + 1].toInt() and 0xff) shl 16) or
            ((bytes[offset + 2].toInt() and 0xff) shl 8) or
            (bytes[offset + 3].toInt() and 0xff)
}
