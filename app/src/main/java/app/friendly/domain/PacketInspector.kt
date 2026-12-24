package app.friendly.domain

/** Read-only IP header inspection used for diagnostics and safe protocol capabilities reporting. */
object PacketInspector {
    enum class Protocol { TCP, UDP, ICMP, OTHER }
    data class Info(
        val version: Int,
        val protocol: Protocol,
        val sourcePort: Int?,
        val destinationPort: Int?,
        val isDns: Boolean,
        val isQuic: Boolean
    )

    fun inspect(packet: ByteArray): Info? {
        if (packet.size < 20) return null
        return when (packet[0].toInt() shr 4) {
            4 -> inspectIpv4(packet)
            6 -> inspectIpv6(packet)
            else -> null
        }
    }

    private fun inspectIpv4(packet: ByteArray): Info? {
        val headerLength = (packet[0].toInt() and 0x0f) * 4
        if (headerLength < 20 || packet.size < headerLength) return null
        val protocol = when (packet[9].toInt() and 0xff) {
            6 -> Protocol.TCP
            17 -> Protocol.UDP
            1 -> Protocol.ICMP
            else -> Protocol.OTHER
        }
        val ports = transportPorts(packet, headerLength, protocol)
        return info(4, protocol, ports)
    }

    private fun inspectIpv6(packet: ByteArray): Info? {
        if (packet.size < 40) return null
        val protocol = when (packet[6].toInt() and 0xff) {
            6 -> Protocol.TCP
            17 -> Protocol.UDP
            58 -> Protocol.ICMP
            else -> Protocol.OTHER
        }
        // Extension headers are intentionally not guessed. The base header is still inspectable.
        val ports = if (protocol == Protocol.OTHER) null else transportPorts(packet, 40, protocol)
        return info(6, protocol, ports)
    }

    private fun transportPorts(packet: ByteArray, offset: Int, protocol: Protocol): Pair<Int?, Int?>? {
        if (protocol == Protocol.OTHER || protocol == Protocol.ICMP) return null
        if (packet.size < offset + 4) return null
        val source = u16(packet, offset)
        val destination = u16(packet, offset + 2)
        return source to destination
    }

    private fun info(version: Int, protocol: Protocol, ports: Pair<Int?, Int?>?): Info {
        val source = ports?.first
        val destination = ports?.second
        val isDns = protocol == Protocol.UDP && (source == 53 || destination == 53)
        // QUIC uses UDP/443 or another UDP destination; protocol identification is not claimed
        // from a port alone, so this flag is only set for the conventional HTTP/3 port.
        val isQuic = protocol == Protocol.UDP && destination == 443
        return Info(version, protocol, source, destination, isDns, isQuic)
    }

    private fun u16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xff) shl 8) or (bytes[offset + 1].toInt() and 0xff)
}
