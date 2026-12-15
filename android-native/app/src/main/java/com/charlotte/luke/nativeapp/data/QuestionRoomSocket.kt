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
 *
 * The same socket is the live channel for the mood tracker and the
 * bathroom tracker, exactly like the site (mood.html and
 * bathroom.js each open their own socket):
 * - Mood joins room [MOOD_ROOM_SESSION_DATE] ("2000-01-07") and
 *   reloads on {type: "refresh"}. The worker sends that refresh to
 *   every connected socket whenever a mood is saved or deleted
 *   (question-room-worker/index.js broadcastRefresh), so the other
 *   person's new mood arrives without a manual refresh.
 * - Bathroom joins room [BATHROOM_ROOM_SESSION_DATE] ("2000-01-01")
 *   and reloads on {type: "bathroom", status, stats, event}. The
 *   worker sends that to every connected socket whenever a check-in
 *   or history entry is saved (broadcastBathroom). Adding or removing
 *   a custom mood does not broadcast, on the site or here — customs
 *   are reloaded with the next refresh instead.
 * - Two truths & a lie joins room [TWO_TRUTHS_SESSION_DATE]
 *   ("2000-01-05") and refreshes on {type: "two-truths", state}.
 *   Each socket gets its own public view in that message — the lie
 *   is hidden from the guesser but visible to the author — so the
 *   callback receives the whole message and the screen decodes the
 *   state for its own user (broadcastTwoTruths in the worker).
 * The "state" messages these dummy rooms get are ignored by the mood
 * and bathroom screens (pass a no-op onState); only question night
 * uses presence.
 */
class QuestionRoomSocket(
    private val sessionStore: SessionStore,
    private val onState: (online: List<String>, ready: Map<String, Boolean>, open: Boolean) -> Unit,
    private val onRefresh: () -> Unit,
    private val onStatus: (String) -> Unit,
    private val onBathroom: (JsonObject) -> Unit = {},
    private val onTwoTruths: (JsonObject) -> Unit = {},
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
                when (liveMessageType(json)) {
                    "state" -> {
                        val online = json["online"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
                        val ready = json["ready"]?.jsonObject?.mapValues { it.value.jsonPrimitive.contentOrNull == "true" || it.value.jsonPrimitive.booleanOrNull == true } ?: emptyMap()
                        val open = json["open"]?.jsonPrimitive?.booleanOrNull ?: false
                        onState(online, ready, open)
                    }
                    "refresh" -> onRefresh()
                    "bathroom" -> onBathroom(json)
                    "two-truths" -> onTwoTruths(json)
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

// The dummy room dates the site uses for its always-on sockets
// (mood.html and bathroom.js). The worker broadcasts refresh /
// bathroom messages to every socket regardless of room, so these
// dates only label the connection, like on the site.
const val MOOD_ROOM_SESSION_DATE = "2000-01-07"
const val BATHROOM_ROOM_SESSION_DATE = "2000-01-01"
const val TWO_TRUTHS_SESSION_DATE = "2000-01-05"

/** The "type" of a live-room message, or null when it has none. */
fun liveMessageType(json: JsonObject): String? =
    json["type"]?.jsonPrimitive?.contentOrNull

/**
 * The event ids carried by a {type: "bathroom"} message: the worker
 * sends one event object for a single check-in, or an array of them
 * for a history session added with both times (broadcastBathroom).
 * Empty when the message carries no event.
 */
fun parseBathroomMessage(json: JsonObject): List<String> {
    val event = json["event"] ?: return emptyList()
    val elements = when (event) {
        is kotlinx.serialization.json.JsonArray -> event
        is JsonObject -> listOf(event)
        else -> return emptyList()
    }
    return elements.mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.contentOrNull?.takeIf { id -> id.isNotBlank() } }
}

// Parse the room "state" message shape without a socket, for tests.
fun parseRoomState(json: JsonObject): Triple<List<String>, Map<String, Boolean>, Boolean> {
    val online = json["online"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
    val ready = json["ready"]?.jsonObject?.mapValues { it.value.jsonPrimitive.booleanOrNull ?: false } ?: emptyMap()
    val open = json["open"]?.jsonPrimitive?.booleanOrNull ?: false
    return Triple(online, ready, open)
}
