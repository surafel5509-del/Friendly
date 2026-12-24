package app.friendly.ui.devices

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.friendly.data.AuthRepository
import app.friendly.data.DeviceRepository
import app.friendly.data.preferences.AppPreferences
import app.friendly.domain.Device
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DevicesViewModel @Inject constructor(
    private val repository: DeviceRepository,
    private val auth: AuthRepository,
    preferences: AppPreferences
) : ViewModel() {
    val devices = repository.devices.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val authState = auth.state
    private val preferences = preferences.snapshot
    private val _error = MutableStateFlow<String?>(null)
    val error = _error
    val loading = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            auth.restoreSession()
            refresh()
        }
    }

    fun refresh() = viewModelScope.launch {
        if (auth.state.value.user == null) return@launch
        loading.value = true
        _error.value = null
        try {
            val name = preferences.first().deviceName.ifBlank { Build.MODEL }
            repository.registerCurrentDevice(name)
            repository.refreshDevices()
        } catch (error: Exception) {
            _error.value = error.message ?: "Could not refresh devices"
        } finally {
            loading.value = false
        }
    }

    fun rename(device: Device, name: String) = viewModelScope.launch {
        runCatching { repository.renameDevice(device, name) }.onFailure { _error.value = it.message }
    }

    fun revoke(device: Device) = viewModelScope.launch {
        runCatching { repository.revokeDevice(device.id) }.onFailure { _error.value = it.message }
    }

    fun remove(device: Device) = viewModelScope.launch {
        runCatching { repository.removeDevice(device.id) }.onFailure { _error.value = it.message }
    }
}
