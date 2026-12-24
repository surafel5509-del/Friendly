package app.friendly.security

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SecureTokenStore @Inject constructor(private val crypto: KeystoreCrypto) {
    var accessToken: String?
        get() = crypto.getString(ACCESS_KEY)
        set(value) = if (value == null) crypto.remove(ACCESS_KEY) else crypto.putString(ACCESS_KEY, value)

    var refreshToken: String?
        get() = crypto.getString(REFRESH_KEY)
        set(value) = if (value == null) crypto.remove(REFRESH_KEY) else crypto.putString(REFRESH_KEY, value)

    var userJson: String?
        get() = crypto.getString(USER_KEY)
        set(value) = if (value == null) crypto.remove(USER_KEY) else crypto.putString(USER_KEY, value)

    var expiresAtEpochMillis: Long?
        get() = crypto.getString(EXPIRES_KEY)?.toLongOrNull()
        set(value) = if (value == null) crypto.remove(EXPIRES_KEY) else crypto.putString(EXPIRES_KEY, value.toString())

    fun clear() {
        accessToken = null
        refreshToken = null
        userJson = null
        expiresAtEpochMillis = null
    }

    private companion object {
        const val ACCESS_KEY = "auth.access_token"
        const val REFRESH_KEY = "auth.refresh_token"
        const val USER_KEY = "auth.user_json"
        const val EXPIRES_KEY = "auth.expires_at"
    }
}
