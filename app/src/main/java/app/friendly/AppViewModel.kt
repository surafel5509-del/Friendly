package app.friendly

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import app.friendly.data.AuthRepository
import app.friendly.data.PresenceWorker
import app.friendly.data.preferences.AppPreferences
import app.friendly.data.preferences.PreferencesSnapshot
import app.friendly.data.preferences.ThemeMode
import app.friendly.domain.ConnectionStateData
import app.friendly.vpn.WireGuardConnectionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltViewModel
class AppViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    preferences: AppPreferences,
    auth: AuthRepository,
    connection: WireGuardConnectionManager,
    private val appPreferences: AppPreferences
) : ViewModel() {
    val preferences: StateFlow<PreferencesSnapshot> = preferences.snapshot.stateIn(
        viewModelScope, SharingStarted.Eagerly, PreferencesSnapshot()
    )
    val authState = auth.state
    val connectionState: StateFlow<ConnectionStateData> = connection.state

    init {
        auth.restoreCachedUser()
        viewModelScope.launch {
            auth.restoreSession()
            appPreferences.snapshot.collect { connection.autoReconnect = it.autoReconnect }
        }
        viewModelScope.launch {
            auth.state.collect { state ->
                if (state.user == null) {
                    WorkManager.getInstance(context).cancelUniqueWork(PRESENCE_WORK)
                } else {
                    val request = PeriodicWorkRequestBuilder<PresenceWorker>(15, TimeUnit.MINUTES).build()
                    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                        PRESENCE_WORK, ExistingPeriodicWorkPolicy.KEEP, request
                    )
                }
            }
        }
    }

    fun completeOnboarding() = viewModelScope.launch { appPreferences.setOnboardingComplete() }
    fun setTheme(mode: ThemeMode) = viewModelScope.launch { appPreferences.setTheme(mode) }

    private companion object {
        const val PRESENCE_WORK = "friendly_presence"
    }
}
