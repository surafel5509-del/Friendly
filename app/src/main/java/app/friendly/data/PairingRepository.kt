package app.friendly.data

import app.friendly.domain.PairingCodeGenerator
import app.friendly.domain.PairingInvite
import app.friendly.domain.TunnelProfile
import app.friendly.network.GatewayConfig
import app.friendly.network.PairingSession
import app.friendly.network.ProviderGatewayConfig
import app.friendly.network.ProviderGatewayUnavailableException
import app.friendly.network.SupabaseApi
import app.friendly.network.SupabaseRealtimeClient
import app.friendly.security.DeviceIdentityStore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PairingRepository @Inject constructor(
    private val api: SupabaseApi,
    private val realtime: SupabaseRealtimeClient,
    private val auth: AuthRepository,
    private val identities: DeviceIdentityStore
) {
    private val codeGenerator = PairingCodeGenerator()

    /** An independently operated gateway configuration is required; no mock provider is accepted. */
    suspend fun createInvite(gateway: ProviderGatewayConfig?): PairingInvite {
        if (gateway == null) throw ProviderGatewayUnavailableException()
        val token = auth.ensureValidAccessToken()
        val identity = identities.getOrCreate()
        val code = codeGenerator.generate()
        val response = api.rpc("friendly_create_pairing_session", mapOf(
            "p_code" to code,
            "p_provider_public_key" to identity.publicKeyBase64,
            "p_gateway_config" to gateway.toMap()
        ), token)
        val session = parseSession(response)
        return PairingInvite(session.id, code)
    }

    suspend fun joinInvite(invite: PairingInvite): PairingSession {
        val token = auth.ensureValidAccessToken()
        val identity = identities.getOrCreate()
        val response = api.rpc("friendly_join_pairing_session", mapOf(
            "p_session_id" to invite.sessionId,
            "p_code" to invite.code,
            "p_receiver_public_key" to identity.publicKeyBase64
        ), token)
        return parseSession(response)
    }

    suspend fun approve(sessionId: String): PairingSession {
        val response = api.rpc("friendly_approve_pairing_session", mapOf("p_session_id" to sessionId), auth.ensureValidAccessToken())
        return parseSession(response)
    }

    suspend fun reject(sessionId: String): PairingSession {
        val response = api.rpc("friendly_reject_pairing_session", mapOf("p_session_id" to sessionId), auth.ensureValidAccessToken())
        return parseSession(response)
    }

    suspend fun revoke(sessionId: String) {
        api.rpc("friendly_revoke_pairing_session", mapOf("p_session_id" to sessionId), auth.ensureValidAccessToken())
    }

    suspend fun fetchSession(sessionId: String): PairingSession = parseSession(
        api.rpc("friendly_get_pairing_session", mapOf("p_session_id" to sessionId), auth.ensureValidAccessToken())
    )

    /** Realtime plus a slow polling fallback; both carry control metadata only. */
    fun watchSession(sessionId: String): Flow<PairingSession> = callbackFlow {
        val token = auth.ensureValidAccessToken()
        val realtimeJob = launch {
            try {
                realtime.subscribe("friendly_pairing_events", "session_id=eq.$sessionId", token).collect {
                    // The event contains no gateway configuration; fetch the authorized RPC view.
                    runCatching { fetchSession(sessionId) }.getOrNull()?.let { trySend(it) }
                }
            } catch (_: Exception) {
                // Polling below remains active if Realtime is unavailable.
            }
        }
        val pollingJob = launch {
            while (isActive) {
                runCatching { fetchSession(sessionId) }.getOrNull()?.let { trySend(it) }
                delay(2_000L)
            }
        }
        awaitClose {
            realtimeJob.cancel()
            pollingJob.cancel()
        }
    }

    suspend fun approvedTunnelProfile(sessionId: String): TunnelProfile {
        val session = fetchSession(sessionId)
        require(session.status == "APPROVED") { "The provider has not approved this pairing session" }
        val gateway = session.gatewayConfig ?: throw IllegalStateException("No gateway configuration was approved")
        val identity = identities.getOrCreate()
        return TunnelProfile(
            sessionId = session.id,
            privateKeyBase64 = identity.privateKeyBase64,
            address = gateway.receiverAddress,
            gatewayPublicKeyBase64 = gateway.publicKey,
            endpointHost = gateway.endpointHost,
            endpointPort = gateway.endpointPort,
            allowedIps = gateway.allowedIps,
            dnsServers = gateway.dnsServers,
            mtu = gateway.mtu
        )
    }

    private fun parseSession(obj: JsonObject): PairingSession {
        fun requiredString(name: String): String = nullableString(obj, name)
            ?: throw IllegalArgumentException("Missing $name in pairing response")
        val gatewayObject = obj["gateway_config"] as? JsonObject
        val receiverAddress = nullableString(obj, "receiver_address")
        val gateway = gatewayObject?.let { config ->
            GatewayConfig(
                publicKey = nullableString(config, "public_key")
                    ?: throw IllegalArgumentException("Missing gateway public key"),
                endpointHost = nullableString(config, "endpoint_host")
                    ?: throw IllegalArgumentException("Missing gateway endpoint"),
                endpointPort = nullableString(config, "endpoint_port")?.toInt()
                    ?: throw IllegalArgumentException("Missing gateway port"),
                receiverAddress = receiverAddress ?: nullableString(config, "receiver_address")
                    ?: throw IllegalArgumentException("Missing receiver tunnel address"),
                gatewayAddress = nullableString(config, "gateway_address") ?: "10.77.0.1/32",
                dnsServers = stringList(config["dns_servers"]),
                allowedIps = stringList(config["allowed_ips"]).ifEmpty { listOf("0.0.0.0/0", "::/0") },
                mtu = nullableString(config, "mtu")?.toInt() ?: 1420
            )
        }
        return PairingSession(
            id = requiredString("id"),
            providerId = requiredString("provider_id"),
            receiverId = nullableString(obj, "receiver_id"),
            status = requiredString("status").uppercase(),
            expiresAt = nullableString(obj, "expires_at")?.toLong()
                ?: throw IllegalArgumentException("Missing pairing expiry"),
            gatewayConfig = gateway
        )
    }

    private fun nullableString(obj: JsonObject, name: String): String? = obj[name]
        ?.let { runCatching { it.jsonPrimitive.content }.getOrNull() }

    private fun stringList(element: JsonElement?): List<String> = when (element) {
        is JsonArray -> element.map { runCatching { it.jsonPrimitive.content }.getOrNull().orEmpty() }
        else -> emptyList()
    }

    private fun ProviderGatewayConfig.toMap(): Map<String, Any?> = mapOf(
        "public_key" to publicKey,
        "endpoint_host" to normalizedEndpointHost,
        "endpoint_port" to endpointPort,
        "gateway_address" to gatewayAddress,
        "dns_servers" to dnsServers,
        "allowed_ips" to allowedIps,
        "mtu" to mtu
    )
}
