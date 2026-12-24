package app.friendly.data

import app.friendly.data.local.ConnectionSessionDao
import app.friendly.data.local.ConnectionSessionEntity
import app.friendly.data.local.UsageSampleDao
import app.friendly.data.local.UsageSampleEntity
import app.friendly.data.local.toDomain
import app.friendly.data.local.toEntity
import app.friendly.domain.ConnectionMethod
import app.friendly.domain.ConnectionSession
import app.friendly.domain.UsageSnapshot
import app.friendly.network.SupabaseApi
import app.friendly.network.SupabaseException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ConnectionSessionRepository @Inject constructor(
    private val sessions: ConnectionSessionDao,
    private val usage: UsageSampleDao,
    private val api: SupabaseApi,
    private val auth: AuthRepository,
    private val pairing: PairingRepository
) {
    val recent: Flow<List<ConnectionSession>> = sessions.observeRecent().map { rows -> rows.map { it.toDomain() } }

    suspend fun start(pairingSessionId: String): ConnectionSession {
        val pair = pairing.fetchSession(pairingSessionId)
        val receiverId = pair.receiverId ?: throw IllegalStateException("Pairing has no receiver")
        val remote = runCatching {
            api.rpc("friendly_start_connection_session", mapOf("p_pairing_session_id" to pairingSessionId), auth.ensureValidAccessToken())
        }.getOrNull()
        // A local-only session must never be submitted as a remote connection UUID.
        val id = remote?.get("id")?.let { runCatching { it.jsonPrimitive.content }.getOrNull() }
            ?: "$LOCAL_SESSION_PREFIX${UUID.randomUUID()}"
        val startedAt = Instant.now()
        val session = ConnectionSession(
            id = id,
            providerId = pair.providerId,
            receiverId = receiverId,
            startedAt = startedAt
        )
        sessions.upsert(session.toEntity())
        return session
    }

    suspend fun finish(
        session: ConnectionSession,
        usageSnapshot: UsageSnapshot,
        method: ConnectionMethod,
        failureCount: Int,
        reconnectionCount: Int,
        failureMessage: String?
    ) {
        val endedAt = Instant.now()
        val finished = session.copy(
            endedAt = endedAt,
            durationSeconds = ((endedAt.toEpochMilli() - session.startedAt.toEpochMilli()) / 1000L).coerceAtLeast(0L),
            rxBytes = usageSnapshot.rxBytes,
            txBytes = usageSnapshot.txBytes,
            method = method,
            failureCount = failureCount,
            reconnectionCount = reconnectionCount,
            failureMessage = failureMessage
        )
        sessions.upsert(finished.toEntity())
        // Local history remains available if the network or Supabase is unavailable.
        if (!session.id.startsWith(LOCAL_SESSION_PREFIX)) {
            runCatching {
                api.rpc("friendly_finish_connection_session", mapOf(
                    "p_connection_session_id" to session.id,
                    "p_rx_bytes" to usageSnapshot.rxBytes,
                    "p_tx_bytes" to usageSnapshot.txBytes,
                    "p_duration_seconds" to finished.durationSeconds,
                    "p_method" to method.name,
                    "p_failure_count" to failureCount,
                    "p_reconnection_count" to reconnectionCount,
                    "p_failure_message" to failureMessage
                ), auth.ensureValidAccessToken())
            }
        }
    }

    suspend fun recordUsage(sessionId: String, snapshot: UsageSnapshot) {
        usage.insert(UsageSampleEntity(
            sessionId = sessionId,
            sampledAt = snapshot.sampledAt,
            rxBytes = snapshot.rxBytes,
            txBytes = snapshot.txBytes
        ))
    }

    private companion object {
        const val LOCAL_SESSION_PREFIX = "local:"
    }
}
