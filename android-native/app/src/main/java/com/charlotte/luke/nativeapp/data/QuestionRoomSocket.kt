package com.charlotte.luke.nativeapp.data

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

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
    private var socket: WebSocket? = null
    private var user: String = ""
    private var sessionDate: String = ""
    @Volatile
    private var closed = false
    private val reconnectPolicy = SocketReconnectPolicy()

    /**
     * Open (or replace) the socket for a room. Never throws: a bad
     * URL or a closed client must never crash the screen that asked
     * to connect — the room just reports itself unreachable and the
     * screen's reconnect loop (or the user) retries.
     *
     * [fresh] is true for a genuinely new open (the screen just
     * appeared) and false for a reconnect retry: only a fresh open
     * resets the give-up count, so five failed retries in a row
     * still reach "Couldn't reach the live room" instead of
     * looping forever offline.
     */
    fun connect(user: String, sessionDate: String, fresh: Boolean = true) {
        try {
            // A second connect replaces the first: close the old socket
            // so it can't keep delivering refresh callbacks alongside
            // the new one. The screens already close first; this is the
            // safety net for any caller that doesn't.
            close()
            this.user = user
            this.sessionDate = sessionDate
            closed = false
            if (fresh) reconnectPolicy.reset()
            // OkHttp's HttpUrl only accepts "http" or "https" — a
            // "wss" scheme throws IllegalArgumentException here, which
            // used to crash the screen that called connect(). OkHttp
            // upgrades an https URL to a WebSocket itself.
            val url = HttpUrl.Builder()
                .scheme("https")
                .host("charlotte-3ts.pages.dev")
                .addPathSegment("api")
                .addPathSegment("question-room")
                .addQueryParameter("user", user)
                .addQueryParameter("sessionDate", sessionDate)
                .build()
            val request = Request.Builder()
                .url(url)
                .header("Origin", ORIGIN_HEADER)
                .apply {
                    val token = sessionStore.gallerySession
                    if (!token.isNullOrBlank()) header("Cookie", "gallery_session=$token")
                }
                .build()
            onStatus("Connecting to our shared room…")
            socket = sharedClient.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    reconnectPolicy.onOpened()
                    onStatus("Live room connected.")
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    // One odd message must never kill the socket: OkHttp
                    // fails the whole connection when a listener throws,
                    // so only the parsing is guarded — a bad shape is
                    // ignored and the socket stays up.
                    val json = runCatching { siteJson.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
                    when (liveMessageType(json)) {
                        "state" -> {
                            val (online, ready, open) = parseRoomState(json)
                            onState(online, ready, open)
                        }
                        "refresh" -> onRefresh()
                        "bathroom" -> onBathroom(json)
                        "two-truths" -> onTwoTruths(json)
                        else -> Unit
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    onDropped()
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    onDropped()
                }
            })
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The socket never opened (bad URL, closed client, ...):
            // count it like a dropped connection so the retry policy
            // still gives up after repeated failures instead of
            // looping, and say so plainly.
            if (reconnectPolicy.onFailed()) {
                onStatus("Room disconnected. Reconnecting…")
            } else {
                onStatus("Couldn't reach the live room.")
            }
        }
    }

    /**
     * A dropped connection. The screens watch for "Reconnecting…" in
     * the status and re-connect themselves, so this only has to say
     * the right thing: keep retrying while the room is worth it, and
     * give up plainly when it never opened — a room that fails to
     * open again and again (the Worker isn't deployed yet) would
     * otherwise retry forever and never show the demo.
     */
    private fun onDropped() {
        if (closed) return
        if (reconnectPolicy.onFailed()) {
            onStatus("Room disconnected. Reconnecting…")
        } else {
            onStatus("Couldn't reach the live room.")
        }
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

    companion object {
        // One client for every room socket: OkHttp reuses its
        // connections instead of opening a pool per screen, and the
        // ping notices a silently dead connection — without it a
        // half-open socket is never detected and the live updates
        // just stop.
        private val sharedClient: OkHttpClient = OkHttpClient.Builder()
            .pingInterval(30, TimeUnit.SECONDS)
            .build()
    }
}

/**
 * How many failed connects a room tolerates before giving up. The
 * screens re-connect whenever the status says "Reconnecting…", so a
 * room that never opens (the Worker isn't deployed yet) would
 * otherwise retry forever; a room that opened once and dropped is a
 * live session worth keeping on retrying, so it never gives up.
 */
class SocketReconnectPolicy(private val maxInitialFailures: Int = 5) {
    private var failures = 0
    private var opened = false

    fun onOpened() {
        opened = true
        failures = 0
    }

    fun reset() {
        failures = 0
        opened = false
    }

    /** True while the socket should keep showing "Reconnecting…". */
    fun onFailed(): Boolean {
        failures++
        return opened || failures <= maxInitialFailures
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
 * Empty when the message carries no event. Never throws: an odd
 * shape is ignored instead of killing the socket that delivered it.
 */
fun parseBathroomMessage(json: JsonObject): List<String> {
    val event = json["event"] ?: return emptyList()
    val elements = when (event) {
        is JsonArray -> event
        is JsonObject -> listOf(event)
        else -> return emptyList()
    }
    return elements.mapNotNull { element ->
        (element as? JsonObject)?.get("id")
            ?.let { it as? JsonPrimitive }?.contentOrNull?.takeIf { it.isNotBlank() }
    }
}

// Parse the room "state" message shape without a socket, for tests.
// Never throws: a wrongly-shaped field reads as its empty default
// instead of failing the socket that delivered the message.
fun parseRoomState(json: JsonObject): Triple<List<String>, Map<String, Boolean>, Boolean> {
    val online = (json["online"] as? JsonArray)
        ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()
    val ready = (json["ready"] as? JsonObject)?.mapValues { (_, value) ->
        val primitive = value as? JsonPrimitive
        primitive?.contentOrNull == "true" || primitive?.booleanOrNull == true
    } ?: emptyMap()
    val open = (json["open"] as? JsonPrimitive)?.booleanOrNull ?: false
    return Triple(online, ready, open)
}
