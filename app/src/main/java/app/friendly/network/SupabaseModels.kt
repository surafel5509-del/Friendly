package app.friendly.network

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class AuthUser(
    val id: String,
    val email: String? = null,
    val user_metadata: JsonObject? = null
) {
    val displayName: String
        get() = user_metadata?.get("display_name")?.toString()?.trim('"')?.takeIf { it.isNotBlank() }
            ?: email?.substringBefore('@') ?: "Friendly user"
}

@Serializable
data class AuthResponse(
    val access_token: String? = null,
    val refresh_token: String? = null,
    val expires_in: Long? = null,
    val token_type: String? = null,
    val user: AuthUser? = null
)

data class PairingSession(
    val id: String,
    val providerId: String,
    val receiverId: String?,
    val status: String,
    val expiresAt: Long,
    val gatewayConfig: GatewayConfig?
)

data class GatewayConfig(
    val publicKey: String,
    val endpointHost: String,
    val endpointPort: Int,
    val receiverAddress: String,
    val gatewayAddress: String = "10.77.0.1/32",
    val dnsServers: List<String> = listOf("1.1.1.1", "2606:4700:4700::1111"),
    val allowedIps: List<String> = listOf("0.0.0.0/0", "::/0"),
    val mtu: Int = 1420
)

/** Public configuration supplied by an independently operated, authorized WireGuard gateway. */
data class ProviderGatewayConfig(
    val publicKey: String,
    val endpointHost: String,
    val endpointPort: Int,
    val gatewayAddress: String = "10.77.0.1/32",
    val dnsServers: List<String> = listOf("1.1.1.1", "2606:4700:4700::1111"),
    val allowedIps: List<String> = listOf("0.0.0.0/0", "::/0"),
    val mtu: Int = 1420
) {
    init {
        require(publicKey.matches(Regex("^[A-Za-z0-9+/]{43}=$"))) {
            "Gateway public key must be the 44-character Base64 WireGuard public key, ending in ="
        }
        require(endpointHost.isNotBlank()) { "Enter the gateway DNS name or IP address" }
        require(endpointHost.none { it.isWhitespace() } && !endpointHost.contains("://")) {
            "Enter only a gateway host or IP, without spaces or an https:// URL scheme"
        }
        require(!endpointHost.contains('/') && !endpointHost.contains('?') && !endpointHost.contains('#')) {
            "Enter only a gateway host or IP, without a path, query, or fragment"
        }
        require(!(endpointHost.startsWith("[") || endpointHost.endsWith("]")) ||
            (endpointHost.startsWith("[") && endpointHost.endsWith("]"))) {
            "IPv6 endpoint brackets must be balanced"
        }
        require(endpointHost.startsWith("[") || endpointHost.count { it == ':' } != 1) {
            "Do not include the gateway port in the host; use the UDP port field"
        }
        require(endpointPort in 1..65535) { "Invalid gateway port" }
        require(gatewayAddress.isNotBlank()) { "Gateway tunnel address is required" }
        require(dnsServers.isNotEmpty() && dnsServers.all { it.isNotBlank() }) { "DNS servers are required" }
        require(allowedIps.isNotEmpty() && allowedIps.all { it.isNotBlank() }) { "Allowed IPs are required" }
        require(mtu in 576..65535) { "Invalid MTU" }
    }

    val normalizedEndpointHost: String
        get() = endpointHost.removePrefix("[").removeSuffix("]")
}

@Serializable
data class DeviceRecord(
    val id: String,
    val owner_id: String,
    val name: String,
    val public_key: String,
    val last_seen_at: Long? = null,
    val revoked_at: String? = null,
    val total_rx_bytes: Long = 0L,
    val total_tx_bytes: Long = 0L
)

class SupabaseException(
    val statusCode: Int,
    message: String,
    val supabaseCode: String? = null
) : Exception(message)

class BackendNotConfiguredException : Exception("Connect a Supabase project before using account features")
class ProviderGatewayUnavailableException : Exception(
    "This Android build has no privileged provider gateway. Full IP forwarding/NAT requires a rooted or server-side gateway."
)
