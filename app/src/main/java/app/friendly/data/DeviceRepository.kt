package app.friendly.data

import android.os.Build
import app.friendly.data.local.DeviceDao
import app.friendly.data.local.DeviceEntity
import app.friendly.data.local.toDomain
import app.friendly.data.local.toEntity
import app.friendly.data.preferences.AppPreferences
import app.friendly.domain.Device
import app.friendly.network.DeviceRecord
import app.friendly.network.SupabaseApi
import app.friendly.security.DeviceIdentityStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DeviceRepository @Inject constructor(
    private val dao: DeviceDao,
    private val api: SupabaseApi,
    private val auth: AuthRepository,
    private val identities: DeviceIdentityStore,
    private val json: Json,
    private val preferences: AppPreferences
) {
    val devices: Flow<List<Device>> = dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    suspend fun registerCurrentDevice(name: String? = null) {
        val identity = identities.getOrCreate()
        val savedName = preferences.snapshot.first().deviceName.trim()
        val deviceName = name?.trim()?.takeIf { it.isNotBlank() } ?: savedName.ifBlank {
            Build.MODEL.orEmpty().ifBlank { "Android device" }
        }
        val response = api.rpc("friendly_register_device", mapOf(
            "p_device_id" to identity.id,
            "p_public_key" to identity.publicKeyBase64,
            "p_name" to deviceName.take(80)
        ), auth.ensureValidAccessToken())
        (response["device"] as? JsonObject)?.let { upsertRemote(it) }
        refreshDevices()
    }

    suspend fun refreshDevices() {
        val token = auth.ensureValidAccessToken()
        val rows = api.getArray("friendly_devices", mapOf(
            "select" to "id,owner_id,name,public_key,last_seen_at,revoked_at,total_rx_bytes,total_tx_bytes",
            "order" to "name.asc"
        ), token)
        rows.forEach { upsertRemote(it) }
    }

    suspend fun renameDevice(device: Device, newName: String) {
        require(newName.isNotBlank()) { "Device name cannot be empty" }
        api.patch("friendly_devices", mapOf("id" to "eq.${device.id}"), mapOf("name" to newName.trim().take(80)), auth.ensureValidAccessToken())
        dao.rename(device.id, newName.trim().take(80))
    }

    suspend fun revokeDevice(deviceId: String) {
        api.rpc("friendly_revoke_device", mapOf("p_device_id" to deviceId), auth.ensureValidAccessToken())
        dao.revoke(deviceId)
    }

    suspend fun removeDevice(deviceId: String) {
        api.rpc("friendly_remove_device", mapOf("p_device_id" to deviceId), auth.ensureValidAccessToken())
        dao.delete(deviceId)
    }

    suspend fun heartbeat() {
        val identity = identities.getOrCreate()
        api.patch("friendly_devices", mapOf("id" to "eq.${identity.id}"), mapOf(
            "last_seen_at" to Instant.now().toEpochMilli(),
            "online" to true
        ), auth.ensureValidAccessToken())
    }

    private suspend fun upsertRemote(obj: JsonObject) {
        val record = runCatching { json.decodeFromString(DeviceRecord.serializer(), obj.toString()) }.getOrNull() ?: return
        dao.upsert(DeviceEntity(
            id = record.id,
            ownerId = record.owner_id,
            name = record.name,
            publicKey = record.public_key,
            online = record.last_seen_at != null && System.currentTimeMillis() - record.last_seen_at < 5 * 60_000L && record.revoked_at == null,
            lastSeenAt = record.last_seen_at,
            totalRxBytes = record.total_rx_bytes,
            totalTxBytes = record.total_tx_bytes,
            revoked = record.revoked_at != null
        ))
    }
}
