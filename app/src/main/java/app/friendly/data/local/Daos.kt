package app.friendly.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DeviceDao {
    @Query("SELECT * FROM devices ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM devices WHERE id = :id")
    suspend fun find(id: String): DeviceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(device: DeviceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(devices: List<DeviceEntity>)

    @Query("UPDATE devices SET name = :name WHERE id = :id")
    suspend fun rename(id: String, name: String): Int

    @Query("UPDATE devices SET revoked = 1, online = 0 WHERE id = :id")
    suspend fun revoke(id: String): Int

    @Query("DELETE FROM devices WHERE id = :id")
    suspend fun delete(id: String): Int

    @Query("UPDATE devices SET online = 0 WHERE lastSeenAt IS NULL OR lastSeenAt < :cutoff")
    suspend fun markStale(cutoff: Long): Int
}

@Dao
interface ConnectionSessionDao {
    @Query("SELECT * FROM connection_sessions ORDER BY startedAt DESC LIMIT 100")
    fun observeRecent(): Flow<List<ConnectionSessionEntity>>

    @Query("SELECT * FROM connection_sessions WHERE id = :id")
    suspend fun find(id: String): ConnectionSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: ConnectionSessionEntity)

    @Update
    suspend fun update(session: ConnectionSessionEntity)
}

@Dao
interface UsageSampleDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(sample: UsageSampleEntity)

    @Query("SELECT * FROM usage_samples WHERE sessionId = :sessionId ORDER BY sampledAt DESC LIMIT 200")
    fun observeForSession(sessionId: String): Flow<List<UsageSampleEntity>>

    @Query("DELETE FROM usage_samples WHERE sessionId = :sessionId")
    suspend fun deleteForSession(sessionId: String)
}
