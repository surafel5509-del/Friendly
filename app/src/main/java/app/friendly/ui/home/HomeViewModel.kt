package app.friendly.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.friendly.data.AuthRepository
import app.friendly.data.ConnectionSessionRepository
import app.friendly.data.DeviceRepository
import app.friendly.data.preferences.AppPreferences
import app.friendly.domain.ConnectionSession
import app.friendly.domain.Device
import app.friendly.vpn.WireGuardConnectionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    connection: WireGuardConnectionManager,
    sessions: ConnectionSessionRepository,
    private val deviceRepository: DeviceRepository,
    auth: AuthRepository,
    appPreferences: AppPreferences
) : ViewModel() {
    val connectionState = connection.state
    val recentSessions = sessions.recent.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val devices = deviceRepository.devices.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val authState = auth.state
    val preferences = appPreferences.snapshot.stateIn(viewModelScope, SharingStarted.Eagerly, app.friendly.data.preferences.PreferencesSnapshot())

    init {
        viewModelScope.launch {
            auth.restoreSession()
            if (auth.state.value.user != null) runCatching { deviceRepository.refreshDevices() }
        }
    }

    fun refreshDevices() = viewModelScope.launch {
        runCatching { deviceRepository.refreshDevices() }
    }
}
