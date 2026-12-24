package app.friendly.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [DeviceEntity::class, ConnectionSessionEntity::class, UsageSampleEntity::class],
    version = 1,
    exportSchema = true
)
abstract class FriendlyDatabase : RoomDatabase() {
    abstract fun deviceDao(): DeviceDao
    abstract fun connectionSessionDao(): ConnectionSessionDao
    abstract fun usageSampleDao(): UsageSampleDao

    companion object {
        @Volatile private var instance: FriendlyDatabase? = null

        fun getInstance(context: Context): FriendlyDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                FriendlyDatabase::class.java,
                "friendly-local.db"
            ).build().also { instance = it }
        }
    }
}
