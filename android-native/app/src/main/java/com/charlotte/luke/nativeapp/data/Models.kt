package com.charlotte.luke.nativeapp.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// Response models for https://charlotte-3ts.pages.dev/api/*
// Everything is defensive: the site has years of odd/old records, so every
// field has a default and unknown keys are ignored (see Api.json).

@Serializable
data class LoginResponse(
    val ok: Boolean = false,
    val user: String = "",
    val error: String? = null,
)

@Serializable
data class SessionResponse(
    val user: String? = null,
    val error: String? = null,
)

@Serializable
data class CalendarEvent(
    val id: String? = null,
    val title: String = "",
    val startTime: String = "",
    val endTime: String = "",
    val time: String = "",
    val author: String = "",
    @SerialName("for") val forPerson: String? = null,
    val quietDay: Boolean = false,
    val kind: String? = null,
    val callType: String? = null,
    val durationMinutes: Int? = null,
    val initiatedBy: String? = null,
    val repeatId: String? = null,
    val specialDate: Boolean = false,
)

@Serializable
data class CalendarResponse(
    val events: Map<String, List<CalendarEvent>> = emptyMap(),
    val sha: String? = null,
)

/** Answer to a calendar add/update/delete POST (functions/api/calendar.js). */
@Serializable
data class CalendarActionResponse(
    val ok: Boolean = false,
    val sha: String? = null,
    val id: String? = null,
    val count: Int? = null,
    val error: String? = null,
)

@Serializable
data class PlantLogEntry(
    val by: String = "",
    val at: String = "",
)

@Serializable
data class PlantResponse(
    val name: String = "",
    val plantedAt: String = "",
    val totalWaters: Int = 0,
    val lastWatered: Map<String, String> = emptyMap(),
    val log: List<PlantLogEntry> = emptyList(),
    val error: String? = null,
)

@Serializable
data class MoodEntry(
    val mood: String = "",
    val intensity: Int = 3,
    val note: String = "",
    val time: String = "",
    val id: String = "",
)

@Serializable
data class CustomMood(
    val id: String = "",
    val emoji: String = "",
    val name: String = "",
    val author: String = "",
    val createdAt: String = "",
)

@Serializable
data class CustomMoodsResponse(
    val moods: List<CustomMood> = emptyList(),
    val error: String? = null,
)

@Serializable
data class TrackersResponse(
    val updatedAt: String? = null,
    val mood: Map<String, TrackersMood?> = emptyMap(),
    val bathroom: Map<String, JsonElement> = emptyMap(),
    val error: String? = null,
)

@Serializable
data class TrackersMood(
    val emoji: String = "",
    val label: String = "",
    val intensity: Int? = null,
    val date: String = "",
    val time: String? = null,
)

@Serializable
data class GalleryPhoto(
    val id: String = "",
    val path: String = "",
    val name: String = "",
    val album: String = "",
    val uploadedBy: String = "",
    val uploader: String = "",
    val uploadedAt: String = "",
    val caption: String = "",
    val width: Int? = null,
    val height: Int? = null,
    val size: Long? = null,
    val provider: String = "b2",
    val mediaItemId: String = "",
    val url: String = "",
    val fullUrl: String = "",
) {
    // The website shows who added a photo as
    // `photo.uploadedBy || photo.uploader || 'One of us'` (gallery.js).
    val uploadedByName: String
        get() = uploadedBy.ifBlank { uploader }.ifBlank { "One of us" }
}

@Serializable
data class GalleryResponse(
    val photos: List<GalleryPhoto> = emptyList(),
    val folders: List<String> = emptyList(),
    val googlePhotosCount: Int = 0,
    val error: String? = null,
)

@Serializable
data class GoogleTokenResponse(
    val ok: Boolean = false,
    @SerialName("access_token") val accessToken: String = "",
    @SerialName("expires_in") val expiresIn: Int = 3600,
    val error: String? = null,
)

@Serializable
data class GoogleMediaItem(
    val id: String = "",
    val baseUrl: String = "",
)

@Serializable
data class GoogleBatchGetResponse(
    val mediaItemResults: List<GoogleMediaItemResult> = emptyList(),
)

@Serializable
data class GoogleMediaItemResult(
    val mediaItem: GoogleMediaItem? = null,
    val status: GoogleStatus? = null,
)

// --- Watch together (functions/api/watch-together.js) ---

@Serializable
data class WatchVideo(
    val id: String = "",
    val videoId: String = "",
    val title: String = "",
    val addedBy: String = "",
    val addedAt: String = "",
    val watched: Boolean = false,
)

@Serializable
data class WatchNowPlaying(
    val videoId: String = "",
    val state: String = "",
    val position: Double = 0.0,
    val updatedAt: String = "",
    val updatedBy: String = "",
)

@Serializable
data class WatchQueueResponse(
    val ok: Boolean = false,
    val queue: List<WatchVideo> = emptyList(),
    val nowPlaying: WatchNowPlaying? = null,
    val duplicate: Boolean = false,
    val error: String? = null,
)

// --- YouTube video shelf (functions/api/youtube-videos.js) ---

@Serializable
data class YoutubeVideo(
    val videoId: String = "",
    val title: String = "",
    val description: String = "",
    val uploader: String = "",
    val uploadedAt: String = "",
    val privacy: String = "",
    val albums: List<String> = emptyList(),
    val album: String = "",
) {
    /** The worker stores `albums`; older entries carry a single `album`. */
    val albumList: List<String>
        get() = albums.ifEmpty { if (album.isNotBlank()) listOf(album) else listOf("General") }
}

@Serializable
data class YoutubeVideosResponse(
    val ok: Boolean = false,
    val videos: List<YoutubeVideo> = emptyList(),
    val error: String? = null,
)

@Serializable
data class GoogleStatus(
    val code: Int = 0,
    val message: String = "",
)

/** The mood endpoints answer in several shapes; normalise them all to person -> date -> entries.
 * Real shapes (question-room-worker/index.js + mood.html):
 * - GET ?view=mood returns {moods: {Luke: {date: [entry]}, Charlotte: {...}}}
 * - POST returns {ok, entries: {Luke: {...}, Charlotte: {...}}, moods: {date: [...]}}
 * - Old data may hold a single object (not an array) for a date, or a bare
 *   emoji string as an entry (mood.html's normalizeEntry handles both).
 * The old version of this function dropped every entry: for a
 * {user: {date: [...]}} map it treated the day map as a single day's list,
 * so the app showed "No moods logged" and no emoji ever appeared. */
fun normalizeMoodData(raw: JsonObject): Map<String, Map<String, List<MoodEntry>>> {
    val out = mutableMapOf<String, MutableMap<String, MutableList<MoodEntry>>>()

    fun add(person: String, date: String, entries: List<MoodEntry>) {
        if (entries.isNotEmpty()) {
            out.getOrPut(person) { mutableMapOf() }
                .getOrPut(date) { mutableListOf() }.addAll(entries)
        }
    }

    // One day's value: an array of entries, a single entry object, or a
    // bare emoji string (old format).
    fun parseDayValue(el: JsonElement): List<MoodEntry> = when (el) {
        is JsonArray -> el.mapNotNull { parseMoodEntry(it) }
        is JsonObject -> listOfNotNull(parseMoodEntry(el))
        is kotlinx.serialization.json.JsonPrimitive -> listOfNotNull(parseMoodEntry(el))
        else -> emptyList()
    }

    val root = raw["entries"]?.jsonObject ?: raw["moods"]?.jsonObject ?: raw
    val dateKeyPattern = Regex("""^\d{4}-\d{2}-\d{2}$""")
    for ((key, value) in root) {
        if (value !is JsonObject) continue
        if (dateKeyPattern.matches(key)) {
            // Single-user shape: {date: dayValue} — person unknown.
            add("", key, parseDayValue(value))
        } else {
            // Per-user shape: {person: {date: dayValue}}.
            for ((date, dayEl) in value) {
                add(key, date, parseDayValue(dayEl))
            }
        }
    }
    return out
}

private fun parseMoodEntry(item: JsonElement): MoodEntry? {
    return when (item) {
        // Old format: the entry is just the emoji string.
        is kotlinx.serialization.json.JsonPrimitive -> {
            val emoji = item.content
            if (emoji.isBlank()) null else MoodEntry(mood = emoji)
        }
        is JsonObject -> runCatching {
            val mood = item["mood"]?.jsonPrimitive?.content?.ifBlank { null }
                ?: item["emoji"]?.jsonPrimitive?.content
                ?: ""
            MoodEntry(
                mood = mood,
                intensity = item["intensity"]?.jsonPrimitive?.content?.toIntOrNull() ?: 3,
                note = item["note"]?.jsonPrimitive?.content ?: "",
                time = item["time"]?.jsonPrimitive?.content ?: "",
                id = item["id"]?.jsonPrimitive?.content ?: "",
            )
        }.getOrNull()?.takeIf { it.mood.isNotEmpty() }
        else -> null
    }
}
