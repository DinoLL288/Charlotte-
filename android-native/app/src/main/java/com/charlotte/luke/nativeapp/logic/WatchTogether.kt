package com.charlotte.luke.nativeapp.logic

import java.time.Instant

// Port of assets/js/watch-together.js (pure helpers).
// The shared queue and now-playing state live in data/watch-queue.json
// on GitHub, behind /api/watch-together. Sync is approximate: each side
// polls the shared state and nudges its own player towards it.

/** Pull a YouTube video id out of a watch, short, shorts, embed or live URL, or a bare id. */
fun parseYouTubeId(input: String): String? {
    val raw = input.trim()
    if (raw.isEmpty()) return null
    val idPattern = Regex("""^[A-Za-z0-9_-]{11}$""")
    if (idPattern.matches(raw)) return raw
    val url = runCatching { java.net.URI(raw) }.getOrNull() ?: return null
    val host = (url.host ?: "").lowercase().removePrefix("www.")
    val pathParts = (url.path ?: "").split("/").filter { it.isNotEmpty() }
    if (host == "youtu.be") {
        val first = pathParts.firstOrNull() ?: ""
        return if (idPattern.matches(first)) first else null
    }
    if (host == "youtube.com" || host == "m.youtube.com" || host.endsWith(".youtube.com")) {
        val query = (url.query ?: "").split("&")
            .mapNotNull { part ->
                val kv = part.split("=", limit = 2)
                if (kv.size == 2 && kv[0] == "v") kv[1] else null
            }.firstOrNull() ?: ""
        if (idPattern.matches(query)) return query
        val first = pathParts.getOrNull(0) ?: ""
        val second = pathParts.getOrNull(1) ?: ""
        if ((first == "shorts" || first == "embed" || first == "live") && idPattern.matches(second)) {
            return second
        }
    }
    return null
}

fun watchThumbnailUrl(videoId: String): String = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

fun watchUrl(videoId: String): String = "https://www.youtube.com/watch?v=$videoId"

/**
 * A watch URL that starts at [positionSeconds] (`t=Ns`), so opening
 * a video we are already part-way through lands near the shared
 * spot instead of at 0:00. The YouTube app honours the `t` parameter
 * on a watch URL. No `t` is added at 0 or below — that is just
 * [watchUrl].
 */
fun watchUrlAt(videoId: String, positionSeconds: Double): String {
    val seconds = positionSeconds.toLong().coerceAtLeast(0L)
    return if (seconds <= 0L) watchUrl(videoId)
    else "https://www.youtube.com/watch?v=$videoId&t=${seconds}s"
}

const val WATCH_POLL_ACTIVE_MS = 5000L
const val WATCH_POLL_PAUSED_MS = 15000L
const val WATCH_POLL_IDLE_MS = 30000L

/**
 * How long to wait before the next queue/sync poll, in ms. Playing on
 * either side stays fast; a loaded but paused video polls slower;
 * nothing playing polls slowest.
 */
fun watchPollDelayMs(isPlaying: Boolean, hasVideo: Boolean): Long = when {
    isPlaying -> WATCH_POLL_ACTIVE_MS
    hasVideo -> WATCH_POLL_PAUSED_MS
    else -> WATCH_POLL_IDLE_MS
}

data class NowPlayingState(
    val videoId: String,
    val state: String,
    val position: Double,
    val updatedAt: String,
)

/**
 * Where a follower's player should be, given the shared now-playing
 * state and the current time. Playing: the stored position plus the
 * time since the state was written. Paused: the stored position.
 * Returns null when there is nothing playing.
 */
fun syncPosition(nowPlaying: NowPlayingState?, nowMs: Long): Double? {
    if (nowPlaying == null || nowPlaying.videoId.isBlank()) return null
    val position = nowPlaying.position.coerceAtLeast(0.0)
    if (nowPlaying.state != "playing") return position
    val updatedAt = runCatching { Instant.parse(nowPlaying.updatedAt).toEpochMilli() }.getOrNull()
        ?: return position
    return (position + (nowMs - updatedAt) / 1000.0).coerceAtLeast(0.0)
}
