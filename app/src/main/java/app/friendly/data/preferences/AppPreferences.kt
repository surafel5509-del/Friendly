package app.friendly.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class PreferencesSnapshot(
    val onboardingComplete: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val notificationsEnabled: Boolean = true,
    val autoReconnect: Boolean = true,
    val dataLimitBytes: Long = 0L,
    val deviceName: String = ""
)

private val Context.friendlyDataStore by preferencesDataStore(name = "friendly_preferences")

@Singleton
class AppPreferences @Inject constructor(@ApplicationContext private val context: Context) {
    private object Keys {
        val onboarding = booleanPreferencesKey("onboarding_complete")
        val theme = stringPreferencesKey("theme_mode")
        val notifications = booleanPreferencesKey("notifications_enabled")
        val autoReconnect = booleanPreferencesKey("auto_reconnect")
        val dataLimit = longPreferencesKey("data_limit_bytes")
        val deviceName = stringPreferencesKey("device_name")
    }

    val snapshot: Flow<PreferencesSnapshot> = context.friendlyDataStore.data.map { preferences ->
        PreferencesSnapshot(
            onboardingComplete = preferences[Keys.onboarding] ?: false,
            themeMode = preferences[Keys.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrDefault(ThemeMode.SYSTEM) } ?: ThemeMode.SYSTEM,
            notificationsEnabled = preferences[Keys.notifications] ?: true,
            autoReconnect = preferences[Keys.autoReconnect] ?: true,
            dataLimitBytes = preferences[Keys.dataLimit] ?: 0L,
            deviceName = preferences[Keys.deviceName] ?: ""
        )
    }

    suspend fun setOnboardingComplete() = context.friendlyDataStore.edit { it[Keys.onboarding] = true }
    suspend fun setTheme(mode: ThemeMode) = context.friendlyDataStore.edit { it[Keys.theme] = mode.name }
    suspend fun setNotifications(enabled: Boolean) = context.friendlyDataStore.edit { it[Keys.notifications] = enabled }
    suspend fun setAutoReconnect(enabled: Boolean) = context.friendlyDataStore.edit { it[Keys.autoReconnect] = enabled }
    suspend fun setDataLimit(bytes: Long) = context.friendlyDataStore.edit { it[Keys.dataLimit] = bytes.coerceAtLeast(0L) }
    suspend fun setDeviceName(name: String) = context.friendlyDataStore.edit { it[Keys.deviceName] = name.trim().take(80) }
}
