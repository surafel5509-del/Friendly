package app.friendly.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "devices")
data class DeviceEntity(
    @PrimaryKey val id: String,
    val ownerId: String,
    val name: String,
    val publicKey: String,
    val online: Boolean,
    val lastSeenAt: Long?,
    val totalRxBytes: Long = 0L,
    val totalTxBytes: Long = 0L,
    val revoked: Boolean = false
)

@Entity(tableName = "connection_sessions")
data class ConnectionSessionEntity(
    @PrimaryKey val id: String,
    val providerId: String,
    val receiverId: String,
    val startedAt: Long,
    val endedAt: Long? = null,
    val durationSeconds: Long = 0L,
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val method: String = "UNKNOWN",
    val failureCount: Int = 0,
    val reconnectionCount: Int = 0,
    val failureMessage: String? = null
)

@Entity(tableName = "usage_samples")
data class UsageSampleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: String,
    val sampledAt: Long,
    val rxBytes: Long,
    val txBytes: Long
)
