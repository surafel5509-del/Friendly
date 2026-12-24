package app.friendly.data

import android.content.Context
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface PresenceEntryPoint {
    fun devices(): DeviceRepository
    fun auth(): AuthRepository
}

class PresenceWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val entryPoint = EntryPointAccessors.fromApplication(applicationContext, PresenceEntryPoint::class.java)
        val auth = entryPoint.auth()
        if (auth.state.value.user == null) return Result.success()
        return try {
            auth.ensureValidAccessToken()
            entryPoint.devices().registerCurrentDevice(Build.MODEL)
            entryPoint.devices().heartbeat()
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
