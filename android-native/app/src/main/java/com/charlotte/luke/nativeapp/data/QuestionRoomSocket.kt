package com.charlotte.luke.nativeapp.data

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * The question-night live room (question-night.html connectRoom).
 * The website holds a WebSocket to /api/question-room for the day's
 * session: the server sends {type: "state", online, ready, open} and
 * {type: "refresh"}; the client sends {type: "ready", ready} and pings.
 * The questions only open when both are online and ready — that state
 * cannot be polled, so the native app keeps the same socket open.
 * No WebView anywhere: this is OkHttp's WebSocket.
 */
class QuestionRoomSocket(
    private val sessionStore: SessionStore,
    private val onState: (online: List<String>, ready: Map<String, Boolean>, open: Boolean) -> Unit,
    private val onRefresh: () -> Unit,
    private val onStatus: (String) -> Unit,
) {
    private val client = OkHttpClient()
    private var socket: WebSocket? = null
    private var user: String = ""
    private var sessionDate: String = ""
    private var closed = false

    fun connect(user: String, sessionDate: String) {
        this.user = user
        this.sessionDate = sessionDate
        closed = false
        val url = "wss://charlotte-3ts.pages.dev/api/question-room?user=$user&sessionDate=$sessionDate"
        val request = Request.Builder()
            .url(url)
            .header("Origin", ORIGIN_HEADER)
            .apply {
                val token = sessionStore.gallerySession
                if (!token.isNullOrBlank()) header("Cookie", "gallery_session=$token")
            }
            .build()
        onStatus("Connecting to our shared room…")
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                onStatus("Live room connected.")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val json = runCatching { siteJson.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
                when (json["type"]?.jsonPrimitive?.content) {
                    "state" -> {
                        val online = json["online"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
                        val ready = json["ready"]?.jsonObject?.mapValues { it.value.jsonPrimitive.contentOrNull == "true" || it.value.jsonPrimitive.booleanOrNull == true } ?: emptyMap()
                        val open = json["open"]?.jsonPrimitive?.booleanOrNull ?: false
                        onState(online, ready, open)
                    }
                    "refresh" -> onRefresh()
                    else -> Unit
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (!closed) onStatus("Room disconnected. Reconnecting…")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!closed) onStatus("Room disconnected. Reconnecting…")
            }
        })
    }

    fun sendReady(ready: Boolean) {
        socket?.send("""{"type":"ready","ready":$ready}""")
    }

    fun sendPing() {
        socket?.send("""{"type":"ping"}""")
    }

    fun sendRefresh() {
        socket?.send("""{"type":"refresh"}""")
    }

    fun close() {
        closed = true
        socket?.close(1000, "leaving")
        socket = null
    }
}

// Parse the room "state" message shape without a socket, for tests.
fun parseRoomState(json: JsonObject): Triple<List<String>, Map<String, Boolean>, Boolean> {
    val online = json["online"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
    val ready = json["ready"]?.jsonObject?.mapValues { it.value.jsonPrimitive.booleanOrNull ?: false } ?: emptyMap()
    val open = json["open"]?.jsonPrimitive?.booleanOrNull ?: false
    return Triple(online, ready, open)
}
