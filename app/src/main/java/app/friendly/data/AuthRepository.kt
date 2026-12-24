package app.friendly.data

import app.friendly.network.AuthResponse
import app.friendly.network.AuthUser
import app.friendly.network.BackendNotConfiguredException
import app.friendly.network.SupabaseApi
import app.friendly.network.SupabaseConfig
import app.friendly.security.SecureTokenStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

data class AuthUiState(
    val user: AuthUser? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val needsEmailConfirmation: Boolean = false
)

@Singleton
class AuthRepository @Inject constructor(
    private val api: SupabaseApi,
    private val config: SupabaseConfig,
    private val tokens: SecureTokenStore,
    private val json: Json
) {
    private val _state = MutableStateFlow(AuthUiState())
    private val sessionMutex = Mutex()
    val state: StateFlow<AuthUiState> = _state.asStateFlow()
    val isConfigured: Boolean get() = config.isConfigured

    fun restoreCachedUser() {
        val cached = tokens.userJson?.let { runCatching { json.decodeFromString(AuthUser.serializer(), it) }.getOrNull() }
        _state.update { it.copy(user = cached, error = if (config.isConfigured) null else "Supabase is not configured") }
    }

    suspend fun restoreSession() = sessionMutex.withLock {
        if (!config.isConfigured) {
            _state.update { it.copy(loading = false, error = "Supabase is not configured") }
            return@withLock
        }
        val accessToken = tokens.accessToken
        if (accessToken == null) {
            _state.update { AuthUiState(loading = false) }
            return@withLock
        }
        _state.update { it.copy(loading = true, error = null) }
        try {
            val user = api.getUser(accessToken)
            tokens.userJson = json.encodeToString(AuthUser.serializer(), user)
            _state.update { AuthUiState(user = user) }
        } catch (first: Exception) {
            val refreshed = runCatching { refreshTokens() }.getOrNull()
            if (refreshed != null) {
                try {
                    val user = api.getUser(refreshed.access_token!!)
                    tokens.userJson = json.encodeToString(AuthUser.serializer(), user)
                    _state.update { AuthUiState(user = user) }
                    return@withLock
                } catch (_: Exception) { }
            }
            tokens.clear()
            _state.update { AuthUiState(error = friendlyMessage(first)) }
        }
    }

    suspend fun signIn(email: String, password: String) = sessionMutex.withLock {
        requireConfigured()
        validateCredentials(email, password)
        _state.update { it.copy(loading = true, error = null, needsEmailConfirmation = false) }
        try {
            val response = api.signIn(email, password)
            acceptResponse(response)
        } catch (error: Exception) {
            _state.update { it.copy(loading = false, error = friendlyMessage(error)) }
            throw error
        }
    }

    suspend fun signUp(email: String, password: String, displayName: String) = sessionMutex.withLock {
        requireConfigured()
        validateCredentials(email, password)
        require(displayName.isNotBlank()) { "Enter a display name" }
        _state.update { it.copy(loading = true, error = null, needsEmailConfirmation = false) }
        try {
            val response = api.signUp(email, password, displayName)
            if (response.access_token == null || response.user == null) {
                _state.update { it.copy(loading = false, needsEmailConfirmation = true) }
            } else acceptResponse(response)
        } catch (error: Exception) {
            _state.update { it.copy(loading = false, error = friendlyMessage(error)) }
            throw error
        }
    }

    suspend fun signOut() = sessionMutex.withLock {
        val accessToken = tokens.accessToken
        try { if (accessToken != null && config.isConfigured) api.logout(accessToken) } catch (_: Exception) { }
        tokens.clear()
        _state.update { AuthUiState() }
    }

    suspend fun ensureValidAccessToken(): String = sessionMutex.withLock {
        requireConfigured()
        val current = tokens.accessToken ?: throw IllegalStateException("Sign in to continue")
        val expiresAt = tokens.expiresAtEpochMillis ?: Long.MAX_VALUE
        if (System.currentTimeMillis() < expiresAt - 60_000L) current
        else refreshTokens().access_token!!
    }

    private suspend fun refreshTokens(): AuthResponse {
        val refreshToken = tokens.refreshToken ?: throw IllegalStateException("Your session has expired. Sign in again.")
        val response = api.refresh(refreshToken)
        if (response.access_token == null) throw IllegalStateException("Could not refresh your session")
        acceptResponse(response, updateLoading = false)
        return response
    }

    private fun acceptResponse(response: AuthResponse, updateLoading: Boolean = true) {
        val accessToken = response.access_token ?: throw IllegalStateException("Supabase did not return an access token")
        val user = response.user ?: throw IllegalStateException("Supabase did not return a user")
        tokens.accessToken = accessToken
        tokens.refreshToken = response.refresh_token
        tokens.expiresAtEpochMillis = response.expires_in?.let { System.currentTimeMillis() + it * 1000L }
        tokens.userJson = json.encodeToString(AuthUser.serializer(), user)
        _state.update { AuthUiState(user = user, loading = if (updateLoading) false else it.loading) }
    }

    private fun requireConfigured() {
        if (!config.isConfigured) throw BackendNotConfiguredException()
    }

    private fun validateCredentials(email: String, password: String) {
        require(email.contains('@') && email.length >= 5) { "Enter a valid email address" }
        require(password.length >= 8) { "Password must contain at least 8 characters" }
    }

    private fun friendlyMessage(error: Exception): String = when (error) {
        is BackendNotConfiguredException -> error.message ?: "Supabase is not configured"
        is app.friendly.network.SupabaseException -> when (error.statusCode) {
            400, 401, 403 -> "The email or password is incorrect, or the account is not confirmed."
            else -> error.message ?: "Account request failed. Check your connection and try again."
        }
        else -> error.message ?: "Account request failed. Check your connection and try again."
    }
}
