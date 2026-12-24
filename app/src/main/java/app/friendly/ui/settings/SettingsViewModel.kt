package app.friendly.ui.settings

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.friendly.BuildConfig
import app.friendly.data.AuthRepository
import app.friendly.data.DeviceRepository
import app.friendly.data.preferences.AppPreferences
import app.friendly.data.preferences.ThemeMode
import app.friendly.vpn.ProviderGatewayCapability
import app.friendly.vpn.WireGuardConnectionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appPreferences: AppPreferences,
    private val auth: AuthRepository,
    private val devices: DeviceRepository,
    private val connection: WireGuardConnectionManager,
    providerCapability: ProviderGatewayCapability
) : ViewModel() {
    val preferences = appPreferences.snapshot.stateIn(viewModelScope, SharingStarted.Eagerly, app.friendly.data.preferences.PreferencesSnapshot())
    val authState = auth.state
    val connectionState = connection.state
    val isConfigured get() = auth.isConfigured
    val providerCapability = providerCapability.evaluate()
    val version = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
    private val _message = MutableStateFlow<String?>(null)
    val message = _message

    val networkDescription: String
        get() {
            val manager = context.getSystemService(ConnectivityManager::class.java) ?: return "Unavailable"
            val network = manager.activeNetwork ?: return "No active network"
            val capabilities = manager.getNetworkCapabilities(network) ?: return "Network capabilities unavailable"
            return when {
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                else -> "Other transport"
            }
        }

    fun setTheme(mode: ThemeMode) = viewModelScope.launch { appPreferences.setTheme(mode) }
    fun setNotifications(enabled: Boolean) = viewModelScope.launch { appPreferences.setNotifications(enabled) }
    fun setAutoReconnect(enabled: Boolean) {
        connection.autoReconnect = enabled
        viewModelScope.launch { appPreferences.setAutoReconnect(enabled) }
    }
    fun setDataLimit(value: String) = viewModelScope.launch {
        val bytes = value.trim().toLongOrNull()
        if (bytes == null || bytes < 0) _message.value = "Enter a non-negative number of bytes, or 0 for no limit"
        else {
            appPreferences.setDataLimit(bytes)
            _message.value = "Data limit saved"
        }
    }
    fun setDeviceName(value: String) = viewModelScope.launch {
        if (value.isBlank()) _message.value = "Device name cannot be empty"
        else {
            appPreferences.setDeviceName(value)
            if (auth.state.value.user != null) {
                try {
                    devices.registerCurrentDevice()
                    _message.value = "Device name saved and registered"
                } catch (_: Exception) {
                    _message.value = "Device name saved locally; registration will retry"
                }
            } else _message.value = "Device name saved"
        }
    }
    fun signIn(email: String, password: String) = viewModelScope.launch { runCatching { auth.signIn(email, password) } }
    fun signUp(email: String, password: String, name: String) = viewModelScope.launch { runCatching { auth.signUp(email, password, name) } }
    fun signOut() = viewModelScope.launch { auth.signOut() }
    fun clearMessage() { _message.value = null }
}
