package app.friendly.data.local

import app.friendly.domain.ConnectionMethod
import app.friendly.domain.ConnectionSession
import app.friendly.domain.Device
import java.time.Instant

fun DeviceEntity.toDomain(): Device = Device(
    id = id,
    ownerId = ownerId,
    name = name,
    publicKey = publicKey,
    online = online && !revoked,
    lastSeenAt = lastSeenAt?.let(Instant::ofEpochMilli),
    totalRxBytes = totalRxBytes,
    totalTxBytes = totalTxBytes,
    revoked = revoked
)

fun Device.toEntity(): DeviceEntity = DeviceEntity(
    id = id,
    ownerId = ownerId,
    name = name,
    publicKey = publicKey,
    online = online,
    lastSeenAt = lastSeenAt?.toEpochMilli(),
    totalRxBytes = totalRxBytes,
    totalTxBytes = totalTxBytes,
    revoked = revoked
)

fun ConnectionSessionEntity.toDomain(): ConnectionSession = ConnectionSession(
    id = id,
    providerId = providerId,
    receiverId = receiverId,
    startedAt = Instant.ofEpochMilli(startedAt),
    endedAt = endedAt?.let(Instant::ofEpochMilli),
    durationSeconds = durationSeconds,
    rxBytes = rxBytes,
    txBytes = txBytes,
    method = runCatching { ConnectionMethod.valueOf(method) }.getOrDefault(ConnectionMethod.UNKNOWN),
    failureCount = failureCount,
    reconnectionCount = reconnectionCount,
    failureMessage = failureMessage
)

fun ConnectionSession.toEntity(): ConnectionSessionEntity = ConnectionSessionEntity(
    id = id,
    providerId = providerId,
    receiverId = receiverId,
    startedAt = startedAt.toEpochMilli(),
    endedAt = endedAt?.toEpochMilli(),
    durationSeconds = durationSeconds,
    rxBytes = rxBytes,
    txBytes = txBytes,
    method = method.name,
    failureCount = failureCount,
    reconnectionCount = reconnectionCount,
    failureMessage = failureMessage
)
