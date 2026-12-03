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

// --- Batch B: journal, wishlist, bucket list, timeline, story, profile ---
// Shapes from functions/api/journal.js, wishlist.js, bucket-list.js,
// timeline.js, profile.js, shared-accounts.js, youtube-config.js and
// question-room-worker/index.js (preferences).

@Serializable
data class JournalEntry(
    val id: String = "",
    val title: String = "",
    val body: String = "",
    val author: String = "",
    val createdAt: String = "",
)

@Serializable
data class JournalResponse(
    val ok: Boolean = false,
    val entries: List<JournalEntry> = emptyList(),
    val sha: String? = null,
    val entry: JournalEntry? = null,
    val error: String? = null,
)

@Serializable
data class WishlistItem(
    val id: String = "",
    val name: String = "",
    val link: String = "",
    val price: Double? = null,
    val addedBy: String = "",
    val addedAt: String = "",
    val bought: Boolean = false,
    val boughtBy: String = "",
    val boughtAt: String = "",
)

@Serializable
data class WishlistResponse(
    val ok: Boolean = false,
    val items: List<WishlistItem> = emptyList(),
    val sha: String? = null,
    val item: WishlistItem? = null,
    val error: String? = null,
)

@Serializable
data class BucketItem(
    val id: String = "",
    val text: String = "",
    val addedBy: String = "",
    val addedAt: String = "",
    val done: Boolean = false,
    val doneAt: String? = null,
    val doneBy: String = "",
)

@Serializable
data class BucketListResponse(
    val ok: Boolean = false,
    val items: List<BucketItem> = emptyList(),
    val sha: String? = null,
    val item: BucketItem? = null,
    val error: String? = null,
)

@Serializable
data class TimelinePhotoRef(
    val id: String = "",
    val provider: String = "",
    val mediaItemId: String = "",
)

@Serializable
data class TimelineMoment(
    val id: String = "",
    val date: String = "",
    val title: String = "",
    val body: String = "",
    val photo: String = "",
    val photoRef: TimelinePhotoRef? = null,
    val author: String = "",
    val createdAt: String = "",
)

@Serializable
data class TimelineResponse(
    val moments: List<TimelineMoment> = emptyList(),
    val sha: String? = null,
    val error: String? = null,
)

@Serializable
data class TimelineActionResponse(
    val ok: Boolean = false,
    val sha: String? = null,
    val moment: TimelineMoment? = null,
    val error: String? = null,
)

/** Profile picture lookup: GET /api/profile?user=… (functions/api/profile.js). */
@Serializable
data class ProfileResponse(
    val ok: Boolean = false,
    val url: String? = null,
    val error: String? = null,
)

/**
 * Couple preferences (question-room-worker/index.js getPreferences):
 * GET /api/question-room?view=preferences&user=… returns this object
 * directly, with the site defaults filled in. POST
 * {action: "preferences", user, preferences} returns {ok, preferences}.
 */
@Serializable
data class Preferences(
    val theme: String = "blue",
    val accent: String = "#347fa3",
    val reminderLeadDays: Int = 1,
    val reminderTime: String = "09:00",
    val textSize: String = "normal",
    val reducedMotion: Boolean = false,
    val compactLayout: Boolean = false,
    val showReactions: Boolean = true,
    val showPresence: Boolean = true,
    val homeLayout: String = "calm",
    val playfulExtras: Boolean = true,
    val birthdayReminders: Boolean = true,
)

@Serializable
data class PreferencesResponse(
    val ok: Boolean = false,
    val preferences: Preferences? = null,
    val error: String? = null,
)

@Serializable
data class SharedAccount(
    val id: String = "",
    val name: String = "",
    val platform: String = "",
    val handle: String = "",
    val profileUrl: String = "",
    val visibility: String = "",
    val note: String = "",
    val updatedBy: String = "",
    val updatedAt: String = "",
)

@Serializable
data class SharedAccountsResponse(
    val accounts: List<SharedAccount> = emptyList(),
    val error: String? = null,
)

@Serializable
data class YoutubeConfigResponse(
    val clientId: String = "",
    val error: String? = null,
)
