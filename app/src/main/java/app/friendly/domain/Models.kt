package app.friendly.domain

import java.time.Instant

/** UI and transport states are deliberately separate from a TUN interface being created. */
enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    VERIFYING,
    CONNECTED,
    RECONNECTING,
    DISCONNECTING,
    ERROR
}

enum class ConnectionEvent {
    START,
    TUNNEL_UP,
    VERIFIED,
    CONNECTION_LOST,
    RETRY,
    FAIL,
    STOP,
    STOPPED,
    RESET
}

enum class ConnectionMethod { UNKNOWN, DIRECT, RELAY }

enum class PairingStatus {
    WAITING,
    PENDING_APPROVAL,
    APPROVED,
    REJECTED,
    EXPIRED,
    REVOKED
}

data class Device(
    val id: String,
    val ownerId: String,
    val name: String,
    val publicKey: String,
    val online: Boolean,
    val lastSeenAt: Instant?,
    val totalRxBytes: Long = 0L,
    val totalTxBytes: Long = 0L,
    val revoked: Boolean = false
)

data class ConnectionSession(
    val id: String,
    val providerId: String,
    val receiverId: String,
    val startedAt: Instant,
    val endedAt: Instant? = null,
    val durationSeconds: Long = 0L,
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val method: ConnectionMethod = ConnectionMethod.UNKNOWN,
    val failureCount: Int = 0,
    val reconnectionCount: Int = 0,
    val failureMessage: String? = null
)

data class UsageSnapshot(
    val rxBytes: Long,
    val txBytes: Long,
    val downloadBps: Double,
    val uploadBps: Double,
    val lastHandshakeEpochMillis: Long = 0L,
    val sampledAt: Long
)

data class TunnelProfile(
    val sessionId: String,
    val privateKeyBase64: String,
    val address: String,
    val gatewayPublicKeyBase64: String,
    val endpointHost: String,
    val endpointPort: Int,
    val allowedIps: List<String> = listOf("0.0.0.0/0", "::/0"),
    val dnsServers: List<String> = emptyList(),
    val mtu: Int = 1420,
    val persistentKeepaliveSeconds: Int = 25
) {
    init {
        require(sessionId.isNotBlank()) { "Session id is required" }
        require(privateKeyBase64.isNotBlank()) { "A receiver private key is required" }
        require(gatewayPublicKeyBase64.isNotBlank()) { "A gateway public key is required" }
        require(endpointHost.isNotBlank()) { "A gateway endpoint is required" }
        require(endpointPort in 1..65535) { "Invalid endpoint port" }
        require(mtu in 576..65535) { "Invalid MTU" }
        require(allowedIps.isNotEmpty()) { "At least one allowed route is required" }
    }
}

data class PairingInvite(val sessionId: String, val code: String) {
    fun toUri(): String = "friendly://pair/$sessionId?code=$code"
}

data class ProbeResult(
    val method: ConnectionMethod,
    val reachable: Boolean,
    val latencyMs: Long? = null,
    val packetLossPercent: Double = 100.0,
    val checkedAtEpochMillis: Long
)

data class GatewayCapability(
    val providerForwardingAvailable: Boolean,
    val reason: String
)

data class ConnectionStateData(
    val status: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val message: String? = null,
    val usage: UsageSnapshot? = null,
    val method: ConnectionMethod = ConnectionMethod.UNKNOWN,
    val pairingSessionId: String? = null,
    val failureCount: Int = 0,
    val reconnectionCount: Int = 0
)
