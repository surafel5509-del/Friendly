package app.friendly.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Minimal Supabase REST client. It never accepts or stores a service-role key. */
class SupabaseApi(
    private val config: SupabaseConfig,
    private val client: OkHttpClient,
    private val json: Json
) {
    suspend fun <T> request(
        method: String,
        path: String,
        query: Map<String, String> = emptyMap(),
        body: String? = null,
        accessToken: String? = null,
        parser: (JsonObject) -> T
    ): T {
        val element = execute(method, path, query, body, accessToken)
        val obj = element as? JsonObject
            ?: throw SupabaseException(200, "Expected a JSON object from Supabase")
        return parser(obj)
    }

    suspend fun signIn(email: String, password: String): AuthResponse = request(
        "POST", "auth/v1/token", query = mapOf("grant_type" to "password"),
        body = jsonObject("email" to email.trim(), "password" to password).toString()
    ) { parseAuth(it) }

    suspend fun signUp(email: String, password: String, displayName: String): AuthResponse = request(
        "POST", "auth/v1/signup",
        body = jsonObject(
            "email" to email.trim(),
            "password" to password,
            "data" to mapOf("display_name" to displayName.trim())
        ).toString()
    ) { parseAuth(it) }

    suspend fun refresh(refreshToken: String): AuthResponse = request(
        "POST", "auth/v1/token", query = mapOf("grant_type" to "refresh_token"),
        body = jsonObject("refresh_token" to refreshToken).toString()
    ) { parseAuth(it) }

    suspend fun getUser(accessToken: String): AuthUser = request("GET", "auth/v1/user", accessToken = accessToken) {
        json.decodeFromString(AuthUser.serializer(), it.toString())
    }

    suspend fun logout(accessToken: String) {
        request("POST", "auth/v1/logout", accessToken = accessToken) { Unit }
    }

    suspend fun rpc(
        name: String,
        params: Map<String, Any?>,
        accessToken: String
    ): JsonObject = request(
        "POST", "rest/v1/rpc/$name", body = jsonObject(params).toString(), accessToken = accessToken
    ) { it }

    suspend fun getArray(
        table: String,
        query: Map<String, String>,
        accessToken: String
    ): List<JsonObject> {
        val element = execute("GET", "rest/v1/$table", query, null, accessToken)
        val array = element as? JsonArray
            ?: throw SupabaseException(200, "Expected a JSON array from $table")
        return array.map { (it as? JsonObject)
            ?: throw SupabaseException(200, "Invalid row returned by $table") }
    }

    suspend fun patch(
        table: String,
        query: Map<String, String>,
        body: Map<String, Any?>,
        accessToken: String
    ) {
        request("PATCH", "rest/v1/$table", query, jsonObject(body).toString(), accessToken) { Unit }
    }

    suspend fun delete(
        table: String,
        query: Map<String, String>,
        accessToken: String
    ) {
        request("DELETE", "rest/v1/$table", query = query, accessToken = accessToken) { Unit }
    }

    private suspend fun execute(
        method: String,
        path: String,
        query: Map<String, String>,
        body: String?,
        accessToken: String?
    ): JsonElement = withContext(Dispatchers.IO) {
        config.requireConfigured()
        val urlBuilder = config.url.toHttpUrl().newBuilder().addPathSegments(path.trim('/'))
        query.forEach { (key, value) -> urlBuilder.addQueryParameter(key, value) }
        val requestBuilder = Request.Builder()
            .url(urlBuilder.build())
            .header("apikey", config.publishableKey)
            .header("Accept", "application/json")
            .header("X-Client-Info", "friendly-android/0.1")
        if (accessToken != null) requestBuilder.header("Authorization", "Bearer $accessToken")
        if (body != null) {
            requestBuilder.header("Content-Type", "application/json")
            requestBuilder.method(method, body.toRequestBody("application/json".toMediaType()))
        } else {
            requestBuilder.method(method, null)
        }
        client.newCall(requestBuilder.build()).execute().use { response ->
            val responseBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val objectBody = runCatching { json.parseToJsonElement(responseBody).jsonObject }.getOrNull()
                val message = objectBody.stringField("msg")
                    ?: objectBody.stringField("message")
                    ?: objectBody.stringField("error_description")
                    ?: "Supabase request failed (${response.code})"
                throw SupabaseException(
                    response.code,
                    message,
                    objectBody.stringField("code")
                )
            }
            if (responseBody.isBlank()) JsonObject(emptyMap()) else json.parseToJsonElement(responseBody)
        }
    }

    private fun parseAuth(obj: JsonObject): AuthResponse =
        json.decodeFromString(AuthResponse.serializer(), obj.toString())

    private fun jsonObject(vararg fields: Pair<String, Any?>): JsonObject = jsonObject(fields.toMap())

    private fun jsonObject(values: Map<String, Any?>): JsonObject = JsonObject(
        values.mapValues { (_, value) -> value.toJsonElement() }
    )

    private fun Any?.toJsonElement(): JsonElement = when (this) {
        null -> JsonNull
        is String -> JsonPrimitive(this)
        is Number -> JsonPrimitive(this)
        is Boolean -> JsonPrimitive(this)
        is Map<*, *> -> JsonObject(entries.associate { (key, value) -> key.toString() to value.toJsonElement() })
        is List<*> -> JsonArray(map { it.toJsonElement() })
        else -> JsonPrimitive(toString())
    }

    private fun JsonObject?.stringField(name: String): String? = this?.get(name)
        ?.let { runCatching { it.jsonPrimitive.content }.getOrNull() }
}
