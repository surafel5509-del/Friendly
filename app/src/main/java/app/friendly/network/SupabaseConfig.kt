package app.friendly.network

import app.friendly.BuildConfig
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SupabaseConfig @Inject constructor() {
    val url: String = BuildConfig.SUPABASE_URL.trim().trimEnd('/')
    val publishableKey: String = BuildConfig.SUPABASE_PUBLISHABLE_KEY.trim()
    val isConfigured: Boolean
        get() = url.startsWith("https://") && publishableKey.isNotBlank()

    fun requireConfigured() {
        require(isConfigured) { "Supabase URL and publishable key are not configured" }
    }
}
