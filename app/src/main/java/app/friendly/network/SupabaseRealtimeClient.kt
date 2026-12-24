package app.friendly.network

import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/** Supabase Realtime is used only for small control-plane change events, never VPN packets. */
@Singleton
class SupabaseRealtimeClient @Inject constructor(
    private val config: SupabaseConfig,
    private val client: OkHttpClient,
    private val json: Json
) {
    fun subscribe(table: String, filter: String, accessToken: String): Flow<JsonObject> = callbackFlow {
        config.requireConfigured()
        val host = config.url.substringAfter("://")
        val encodedKey = URLEncoder.encode(config.publishableKey, "UTF-8")
        val url = "wss://$host/realtime/v1/websocket?apikey=$encodedKey&vsn=1.0.0"
        var ref = 0
        lateinit var socket: WebSocket
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                socket = webSocket
                ref += 1
                val change = JsonObject(mapOf(
                    "event" to JsonPrimitive("*"),
                    "schema" to JsonPrimitive("public"),
                    "table" to JsonPrimitive(table),
                    "filter" to JsonPrimitive(filter)
                ))
                val payload = JsonObject(mapOf(
                    "config" to JsonObject(mapOf("postgres_changes" to kotlinx.serialization.json.JsonArray(listOf(change)))),
                    "access_token" to JsonPrimitive(accessToken)
                ))
                webSocket.send(JsonObject(mapOf(
                    "topic" to JsonPrimitive("realtime:public:$table"),
                    "event" to JsonPrimitive("phx_join"),
                    "payload" to payload,
                    "ref" to JsonPrimitive(ref.toString())
                )).toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val message = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
                if (message["event"]?.jsonPrimitive?.content == "postgres_changes") {
                    val payload = message["payload"]?.jsonObject
                    val record = payload?.get("record")?.jsonObject
                        ?: payload?.get("new")?.jsonObject
                    if (record != null) trySend(record)
                }
                if (message["event"]?.jsonPrimitive?.content == "phx_reply") {
                    val status = message["payload"]?.jsonObject?.get("status")?.jsonPrimitive?.content
                    if (status == "error") close(Exception("Supabase Realtime rejected the channel"))
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                close(t)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                close()
            }
        }
        socket = client.newWebSocket(Request.Builder().url(url).build(), listener)
        val heartbeat = launch {
            while (isActive) {
                kotlinx.coroutines.delay(25_000L)
                if (::socket.isInitialized) {
                    ref += 1
                    socket.send(JsonObject(mapOf(
                        "topic" to JsonPrimitive("phoenix"),
                        "event" to JsonPrimitive("heartbeat"),
                        "payload" to JsonObject(emptyMap()),
                        "ref" to JsonPrimitive(ref.toString())
                    )).toString())
                }
            }
        }
        awaitClose {
            heartbeat.cancel()
            if (::socket.isInitialized) socket.close(1000, "Done")
        }
    }
}
