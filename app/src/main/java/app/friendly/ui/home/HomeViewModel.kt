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
    devices: DeviceRepository,
    auth: AuthRepository,
    preferences: AppPreferences
) : ViewModel() {
    val connectionState = connection.state
    val recentSessions = sessions.recent.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val devices = devices.devices.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val authState = auth.state
    val preferences = preferences.snapshot.stateIn(viewModelScope, SharingStarted.Eagerly, app.friendly.data.preferences.PreferencesSnapshot())

    init {
        viewModelScope.launch {
            auth.restoreSession()
            if (auth.state.value.user != null) runCatching { devices.refreshDevices() }
        }
    }

    fun refreshDevices() = viewModelScope.launch {
        runCatching { devices.refreshDevices() }
    }
}
