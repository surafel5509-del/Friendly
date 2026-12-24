package app.friendly.ui.connect

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.friendly.data.AuthRepository
import app.friendly.data.DeviceRepository
import app.friendly.data.PairingRepository
import app.friendly.domain.GatewayCapability
import app.friendly.domain.PairingCodeGenerator
import app.friendly.domain.PairingInvite
import app.friendly.domain.TunnelProfile
import app.friendly.network.PairingSession
import app.friendly.network.ProviderGatewayConfig
import app.friendly.vpn.ProviderGatewayCapability
import app.friendly.vpn.WireGuardConnectionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject

data class ConnectUiState(
    val loading: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    val invite: PairingInvite? = null,
    val session: PairingSession? = null,
    val vpnPermissionIntent: Intent? = null
)

@HiltViewModel
class ConnectViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val pairing: PairingRepository,
    private val auth: AuthRepository,
    private val devices: DeviceRepository,
    private val connection: WireGuardConnectionManager,
    providerCapability: ProviderGatewayCapability
) : ViewModel() {
    private val _state = MutableStateFlow(ConnectUiState())
    val state: StateFlow<ConnectUiState> = _state.asStateFlow()
    val authState = auth.state
    val connectionState = connection.state
    val isConfigured: Boolean get() = auth.isConfigured
    val providerCapability: GatewayCapability = providerCapability.evaluate()
    private var pendingProfile: TunnelProfile? = null
    private var watchJob: Job? = null

    fun checkProviderCapability() {
        _state.update { it.copy(error = providerCapability.reason, notice = null) }
    }

    fun join(sessionId: String, code: String) {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null, notice = null) }
            try {
                val normalizedId = UUID.fromString(sessionId.trim()).toString()
                val normalizedCode = code.trim().uppercase()
                PairingCodeGenerator.parseInvite("friendly://pair/$normalizedId?code=$normalizedCode")
                    ?: throw IllegalArgumentException("Enter a valid session ID and pairing code")
                devices.registerCurrentDevice()
                val session = pairing.joinInvite(PairingInvite(normalizedId, normalizedCode))
                _state.update { it.copy(loading = false, session = session, notice = "Pairing request sent") }
                watch(session.id)
            } catch (error: Exception) {
                _state.update { it.copy(loading = false, error = error.friendlyMessage()) }
            }
        }
    }

    fun scanInvite(uri: String?) {
        val invite = uri?.let(PairingCodeGenerator::parseInvite) ?: run {
            _state.update {
                it.copy(
                    loading = false,
                    error = "This is not a Friendly pairing invite. Scan a Friendly QR code or paste its full invite link."
                )
            }
            return
        }
        join(invite.sessionId, invite.code)
    }

    /** Pastes the complete URI copied from another device; no separate credentials are needed. */
    fun pasteInvite(text: String?) {
        if (text.isNullOrBlank()) {
            _state.update { it.copy(error = "Copy a Friendly invite link on the other device, then paste it here") }
            return
        }
        scanInvite(text)
    }

    /** Decodes an image selected from the gallery or file picker off the UI thread. */
    fun decodeQrImage(uri: Uri) {
        _state.update { it.copy(loading = true, error = null, notice = null) }
        viewModelScope.launch {
            try {
                val decoded = withContext(Dispatchers.IO) { QrImageDecoder(context).decode(uri) }
                if (decoded == null) {
                    _state.update {
                        it.copy(
                            loading = false,
                            error = "No readable Friendly QR code was found. Try a sharper image or crop the QR code."
                        )
                    }
                } else {
                    scanInvite(decoded)
                }
            } catch (error: Exception) {
                _state.update { it.copy(loading = false, error = error.friendlyMessage()) }
            }
        }
    }

    /** Shares both a PNG QR image and the invite URI through Android's system share sheet. */
    fun shareInvite() {
        val invite = _state.value.invite ?: return
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null, notice = null) }
            try {
                withContext(Dispatchers.IO) { QrInviteShare(context).share(invite) }
                _state.update { it.copy(loading = false, notice = "Invite QR is ready to share") }
            } catch (error: Exception) {
                _state.update { it.copy(loading = false, error = error.friendlyMessage()) }
            }
        }
    }

    fun createProviderInvite(publicKey: String, endpointHost: String, endpointPort: String) {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null, notice = null) }
            try {
                val port = endpointPort.trim().toIntOrNull()
                    ?: throw IllegalArgumentException("Enter a gateway UDP port as a whole number from 1 to 65535")
                if (port !in 1..65535) {
                    throw IllegalArgumentException("Gateway UDP port must be from 1 to 65535")
                }
                val gateway = ProviderGatewayConfig(
                    publicKey = publicKey.trim(),
                    endpointHost = endpointHost.trim(),
                    endpointPort = port
                )
                if (auth.state.value.user == null) throw IllegalStateException("Sign in before creating an invite")
                devices.registerCurrentDevice()
                val invite = pairing.createInvite(gateway)
                _state.update {
                    it.copy(
                        loading = false,
                        invite = invite,
                        session = null,
                        notice = "External gateway invite created; waiting for a receiver"
                    )
                }
                watch(invite.sessionId)
            } catch (error: Exception) {
                _state.update { it.copy(loading = false, error = error.friendlyMessage()) }
            }
        }
    }

    fun approve() {
        val sessionId = _state.value.session?.id ?: return
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val session = pairing.approve(sessionId)
                _state.update { it.copy(loading = false, session = session, notice = "Connection approved") }
            } catch (error: Exception) {
                _state.update { it.copy(loading = false, error = error.friendlyMessage()) }
            }
        }
    }

    fun revoke() {
        val sessionId = _state.value.session?.id ?: return
        viewModelScope.launch {
            runCatching { pairing.revoke(sessionId) }
            watchJob?.cancel()
            _state.update { it.copy(session = null, invite = null, notice = "Pairing session revoked", loading = false) }
        }
    }

    fun requestConnection() {
        val sessionId = _state.value.session?.id ?: return
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val session = _state.value.session
                if (session == null || auth.state.value.user?.id != session.receiverId) {
                    throw IllegalStateException("Only the paired receiver can request VPN access")
                }
                val profile = pairing.approvedTunnelProfile(sessionId)
                pendingProfile = profile
                val permission = VpnService.prepare(context)
                if (permission == null) {
                    _state.update { it.copy(loading = false) }
                    connection.connect(profile)
                } else {
                    _state.update { it.copy(loading = false, vpnPermissionIntent = permission) }
                }
            } catch (error: Exception) {
                _state.update { it.copy(loading = false, error = error.friendlyMessage()) }
            }
        }
    }

    fun onVpnPermissionResult(granted: Boolean) {
        _state.update { it.copy(vpnPermissionIntent = null) }
        val profile = pendingProfile
        pendingProfile = null
        if (granted && profile != null) connection.connect(profile)
        else _state.update { it.copy(error = "VPN permission is required to route receiver traffic") }
    }

    fun signIn(email: String, password: String) = viewModelScope.launch { runCatching { auth.signIn(email, password) } }
    fun signUp(email: String, password: String, displayName: String) = viewModelScope.launch { runCatching { auth.signUp(email, password, displayName) } }
    fun signOut() = viewModelScope.launch { auth.signOut() }
    fun disconnect() = connection.disconnect()
    fun clearError() = _state.update { it.copy(error = null) }
    fun clearNotice() = _state.update { it.copy(notice = null) }

    private fun watch(sessionId: String) {
        watchJob?.cancel()
        watchJob = viewModelScope.launch {
            try {
                pairing.watchSession(sessionId).collect { session ->
                    _state.update {
                        it.copy(
                            session = session,
                            loading = false,
                            notice = when (session.status) {
                                "APPROVED" -> "Provider approved the connection"
                                "PENDING_APPROVAL" -> "Waiting for provider approval"
                                "REJECTED" -> "Provider rejected the request"
                                "REVOKED", "EXPIRED" -> "Pairing session ended"
                                else -> "Waiting for provider"
                            }
                        )
                    }
                }
            } catch (error: Exception) {
                _state.update { it.copy(error = error.friendlyMessage()) }
            }
        }
    }

    private fun Throwable.friendlyMessage(): String = when (this) {
        is app.friendly.network.ProviderGatewayUnavailableException -> message ?: "Provider gateway unavailable"
        is app.friendly.network.BackendNotConfiguredException -> message ?: "Supabase is not configured"
        is IllegalArgumentException -> message ?: "Invalid pairing information"
        is IllegalStateException -> message ?: "The pairing request could not be completed"
        else -> message ?: "The pairing request could not be completed"
    }
}
