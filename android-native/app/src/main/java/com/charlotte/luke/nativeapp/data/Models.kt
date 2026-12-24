package com.charlotte.luke.nativeapp.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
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

/** Answer to POST /api/calendar-sync (functions/api/calendar-sync.js). */
@Serializable
data class CalendarFeedLinkResponse(
    val ok: Boolean = false,
    val url: String? = null,
    val webcalUrl: String? = null,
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
    // The scopes Google granted for this token, space-separated. The
    // server returns it; the app needs it to tell whether the token
    // can upload videos (youtube.upload) or only touch Photos.
    val scope: String = "",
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

/**
 * A YouTube channel for an access token (channels?part=snippet&mine=true).
 * The upload flow confirms this is our shared channel before sending
 * anything, so a video never lands on a personal channel by mistake.
 */
data class YoutubeChannel(
    val title: String = "",
    val handle: String = "",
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
    // bare emoji string (old format). A JSON null is not a mood.
    fun parseDayValue(el: JsonElement): List<MoodEntry> = when (el) {
        is JsonArray -> el.mapNotNull { parseMoodEntry(it) }
        is JsonObject -> listOfNotNull(parseMoodEntry(el))
        is kotlinx.serialization.json.JsonPrimitive -> listOfNotNull(parseMoodEntry(el))
        else -> emptyList()
    }

    // "entries" (POST reply) or "moods" (GET reply) hold the per-user
    // map; anything else is treated as the map itself. A non-object
    // value is ignored instead of throwing (the old ?.jsonObject
    // threw when entries was ever an array).
    val root = (raw["entries"] as? JsonObject) ?: (raw["moods"] as? JsonObject) ?: raw
    val dateKeyPattern = Regex("""^\d{4}-\d{2}-\d{2}$""")
    for ((key, value) in root) {
        if (dateKeyPattern.matches(key)) {
            // Single-user shape: {date: dayValue} — person unknown.
            // Check the date first: the value may be an array, and
            // the old JsonObject check dropped the whole day.
            add("", key, parseDayValue(value))
        } else if (value is JsonObject) {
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
        // A JSON null is not a mood — and JsonNull is a JsonPrimitive
        // whose .content is the string "null", so it must be excluded
        // before the string branch below.
        is JsonNull -> null
        // Old format: the entry is just the emoji string.
        is kotlinx.serialization.json.JsonPrimitive -> {
            val emoji = item.content
            if (emoji.isBlank()) null else MoodEntry(mood = emoji)
        }
        is JsonObject -> runCatching {
            // contentOrNull, not content: a null field (e.g. "note":
            // null) must read as missing, not as the string "null" —
            // a null id broke delete and dedupe, a null note showed
            // the word "null" on screen.
            val mood = item["mood"]?.jsonPrimitive?.contentOrNull?.ifBlank { null }
                ?: item["emoji"]?.jsonPrimitive?.contentOrNull
                ?: ""
            MoodEntry(
                mood = mood,
                intensity = item["intensity"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toInt() ?: 3,
                note = item["note"]?.jsonPrimitive?.contentOrNull ?: "",
                time = item["time"]?.jsonPrimitive?.contentOrNull ?: "",
                id = item["id"]?.jsonPrimitive?.contentOrNull ?: "",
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

// --- Batch C: advent + would-you-rather (question-room playful state) ---
// Advent doors are local data (logic/Advent.kt, generated from
// assets/js/advent.js); only the token balance lives on the server:
// GET /api/question-room?view=playful-state returns {tokens: {...}} and
// POST {action: "playful-award", user, amount} (1–50) adds tokens.

@Serializable
data class PlayfulFind(
    val user: String = "",
    val emoji: String = "",
    val rare: Boolean = false,
    val at: String = "",
)

@Serializable
data class PlayfulStateResponse(
    // The worker stores finds as objects {user, emoji, rare, at}
    // (question-room-worker 'playful-find'); an earlier model declared
    // List<String>, which fails to decode as soon as anyone has found
    // anything, so the whole playful-state call — including the token
    // balance — broke. Finds are objects, like discoveries.html reads.
    val tokens: Map<String, Int> = emptyMap(),
    val finds: List<PlayfulFind> = emptyList(),
    val error: String? = null,
)

@Serializable
data class PlayfulAwardResponse(
    val ok: Boolean = false,
    val state: PlayfulStateResponse? = null,
    val error: String? = null,
)

// Discoveries (secrets + journey): GET /api/question-room?view=discoveries
// returns {found: [ids]} for one user; POST {action: "discover", user, id}
// mirrors a find best-effort.
@Serializable
data class DiscoveriesResponse(
    val found: List<String> = emptyList(),
    val error: String? = null,
)

// --- Batch E: love store (love-store.html + question-room-worker) ---
// GET /api/question-room?view=love-tasks returns {tasks: [...]}.
// A task: {id, item, buyer, assignee, dueDate, dueTime, note, status,
// createdAt, completedAt}. Buy posts {action: "love-buy", user, item,
// cost, dueDate, dueTime, note} and returns {ok, task, state}; complete
// posts {action: "love-complete", user, id} and returns {ok, task}.

@Serializable
data class LoveTask(
    val id: String = "",
    val item: String = "",
    val buyer: String = "",
    val assignee: String = "",
    val dueDate: String = "",
    val dueTime: String = "",
    val note: String = "",
    val status: String = "pending",
    val createdAt: String = "",
    val completedAt: String? = null,
) {
    val isDone: Boolean get() = status == "done"
}

@Serializable
data class LoveTasksResponse(
    val tasks: List<LoveTask> = emptyList(),
    val error: String? = null,
)

// Kiss welcome setting (functions/api/kiss-permission.js): GET
// /api/kiss-permission?user=... returns {state: {welcome, updatedAt,
// updatedBy}}; POST {user: "Charlotte", welcome} (Charlotte only)
// returns {ok, state}.

@Serializable
data class KissState(
    val welcome: Boolean = false,
    val updatedAt: String? = null,
    val updatedBy: String = "Charlotte",
)

@Serializable
data class KissPermissionResponse(
    val state: KissState? = null,
    val ok: Boolean = false,
    val error: String? = null,
)

// --- Batch E: TikTok plans (tiktok.html + functions/api/tiktok.js) ---
// GET /api/tiktok returns {plans: [...]}. A plan: {id, url, title,
// date, time, note, author, createdAt, updatedAt}. POST {action:
// "save", plan} adds/updates (picking a date syncs it to the calendar
// server-side); POST {action: "delete", id} removes it and its
// calendar entry. Both answer {ok, plans, plan?, calendarSynced,
// calendarWarning}.

@Serializable
data class TikTokPlan(
    val id: String = "",
    val url: String = "",
    val title: String = "",
    val date: String = "",
    val time: String = "",
    val note: String = "",
    val author: String = "",
    val createdAt: String = "",
    val updatedAt: String = "",
)

@Serializable
data class TikTokPlansResponse(
    val ok: Boolean = false,
    val plans: List<TikTokPlan> = emptyList(),
    val plan: TikTokPlan? = null,
    val calendarSynced: Boolean = true,
    val calendarWarning: String = "",
    val error: String? = null,
)

// --- Batch E: stickers (stickers.html + question-room-worker) ---
// GET /api/question-room?view=stickers&user=... returns {owned: [ids],
// stickers: [{id, name, dataUrl, addedBy, addedAt}], placements:
// [{id, user, stickerId, kind, page, size, x, y, at}]}. Actions:
// sticker-place {placement}, sticker-move {placementId, x, y, size?},
// sticker-remove {placementId}, sticker-delete {stickerId},
// sticker-unlock {stickerId}, sticker-import {name, dataUrl} (data
// URL ≤ 350,000 chars, library holds 80). Placements are stored in
// the site canvas's pixel space; the app scales them to its canvas.

@Serializable
data class ImportedSticker(
    val id: String = "",
    val name: String = "",
    val dataUrl: String = "",
    val addedBy: String = "",
    val addedAt: String = "",
)

@Serializable
data class StickerPlacement(
    val id: String = "",
    val user: String = "",
    val stickerId: String = "",
    val kind: String = "emoji",
    val page: String = "stickers",
    val size: Double = 1.0,
    val x: Double = 0.0,
    val y: Double = 0.0,
    val at: String = "",
)

@Serializable
data class StickerStateResponse(
    val owned: List<String> = emptyList(),
    val stickers: List<ImportedSticker> = emptyList(),
    val placements: List<StickerPlacement> = emptyList(),
    val error: String? = null,
)

// --- Batch E: rules & boundaries (rules.html + functions/api/rules.js) ---
// GET /api/rules returns {rules, boundaries, sha}. POST {action:
// "add", section, item: {text}, currentUser, sha} or {action:
// "delete", section, id, currentUser, sha} returns {ok, sha, rules,
// boundaries}. Only the writer (or an item with no saved author) can
// be deleted — the server enforces it.

@Serializable
data class RuleItem(
    val id: String = "",
    val text: String = "",
    val author: String = "",
    val date: String = "",
) {
    fun canDelete(currentUser: String): Boolean {
        if (author.isBlank() || author == "Unknown") return true
        return author == currentUser
    }
}

@Serializable
data class RulesResponse(
    val rules: List<RuleItem> = emptyList(),
    val boundaries: List<RuleItem> = emptyList(),
    val sha: String? = null,
    val ok: Boolean = false,
    val error: String? = null,
)

// --- Batch C: would-you-rather (functions/api/would-you-rather.js) ---
// GET returns {days: {dateKey: {Luke: "a"|"b", Charlotte: ...}}, sha}.
// POST {action: "pick", user, choice} returns the same state.

@Serializable
data class WouldYouRatherResponse(
    val days: Map<String, Map<String, String>> = emptyMap(),
    val sha: String? = null,
    val ok: Boolean = false,
    val error: String? = null,
)

// --- Batch C: open-when letters (functions/api/open-when.js) ---
// GET returns {letters: [...], sha}; POST {action: "edit", user: "Luke",
// id, body} rewrites one letter (Luke only). The page falls back to the
// built-in letters (logic/OpenWhenData.kt) when the API is unavailable.

@Serializable
data class OpenWhenLetterApi(
    val id: String = "",
    val emoji: String = "",
    val title: String = "",
    val body: List<String> = emptyList(),
    val written: String = "",
)

@Serializable
data class OpenWhenResponse(
    val letters: List<OpenWhenLetterApi> = emptyList(),
    val sha: String? = null,
    val ok: Boolean = false,
    val error: String? = null,
)

// --- Batch C: messages / notes (functions/api/notes.js, messages.html) ---
// Notes: {id, title, body, date, author, editedAt?, locked?, lockedBy?,
// lockedAt?}. Add posts {note, sha}; delete {action: "delete", id, note,
// currentUser, sha}; edit {action: "edit", id, note: {title, body},
// currentUser, sha}; lock/unlock {action: "lock"|"unlock", id,
// currentUser, sha}. Only the writer can delete a note — unless the
// other person protects it.

@Serializable
data class Note(
    val id: String = "",
    val title: String = "",
    val body: String = "",
    val date: String = "",
    val author: String = "",
    val editedAt: String? = null,
    val locked: Boolean = false,
    val lockedBy: String? = null,
    val lockedAt: String? = null,
) {
    fun canDelete(currentUser: String): Boolean {
        if (locked) return false
        return author.isBlank() || author == "Unknown" || author == currentUser
    }

    fun canEdit(currentUser: String): Boolean =
        id.isNotBlank() && (author.isBlank() || author == "Unknown" || author == currentUser)

    fun canLock(currentUser: String): Boolean =
        id.isNotBlank() && !locked &&
            (author.isBlank() || author == "Unknown" || author != currentUser)

    fun canUnlock(currentUser: String): Boolean =
        id.isNotBlank() && locked && lockedBy == currentUser
}

@Serializable
data class NotesResponse(
    val notes: List<Note> = emptyList(),
    val sha: String? = null,
    val error: String? = null,
)

@Serializable
data class NoteActionResponse(
    val ok: Boolean = false,
    val sha: String? = null,
    val note: Note? = null,
    val error: String? = null,
)

// --- Batch C: quiet days / apart (functions/api/apart.js, apart.html) ---
// Entries: {id, from, until, note, author, createdAt}. Add posts
// {entry: {from, until, note, author}, sha}; delete posts
// {action: "delete", id, currentUser, sha} and only the author may delete.

@Serializable
data class ApartEntry(
    val id: String = "",
    val from: String = "",
    val until: String = "",
    val note: String = "",
    val author: String = "",
    val createdAt: String = "",
)

@Serializable
data class ApartResponse(
    val ok: Boolean = false,
    val entries: List<ApartEntry> = emptyList(),
    val sha: String? = null,
    val entry: ApartEntry? = null,
    val error: String? = null,
)

// --- Batch C: bathroom tracker (question-room-worker getBathroomData) ---
// GET /api/question-room?view=bathroom returns {status, events, stats}.
// POST {action: "bathroom", user, active} flips one person's check-in;
// POST {action: "bathroom-history-session", user, startAt, returnAt}
// adds a past break. The worker answers the flip with the updated
// bathroom state and/or the new event; the app refetches after a write,
// like it does for the calendar.

@Serializable
data class BathroomStatus(
    val active: Boolean = false,
    val startedAt: String? = null,
    val returnedAt: String? = null,
)

@Serializable
data class BathroomEventModel(
    val id: String = "",
    val user: String = "",
    val action: String = "",
    val at: String = "",
    val addedLater: Boolean = false,
)

@Serializable
data class BathroomStats(
    val allTime: Map<String, Int> = emptyMap(),
    val daily: Map<String, Map<String, Int>> = emptyMap(),
    val baselineLimited: Boolean = false,
)

@Serializable
data class BathroomResponse(
    val status: Map<String, BathroomStatus> = emptyMap(),
    val events: List<BathroomEventModel> = emptyList(),
    val stats: BathroomStats = BathroomStats(),
    val error: String? = null,
)

// --- Batch C: vault (functions/api/vault.js, assets/js/vault.js) ---
// GET returns {ok, vault: <opaque AES-GCM blob>|null}. The blob is
// encrypted on-device (logic/VaultCrypto.kt); the server only ever sees
// {version, kdf, iterations, salt, iv, ciphertext} as base64url.

@Serializable
data class VaultResponse(
    val ok: Boolean = false,
    val vault: JsonObject? = null,
    val error: String? = null,
)

// --- Batch C: question night (question-night.html, question-room-worker) ---
// Bank: GET /api/question-room?view=meta&user=… returns counts, my saved
// questions and session ids. History: ?view=history returns every past
// night's questions + answers. A night's questions: ?view=questions&
// sessionDate=… (423 unless both are online and ready — that state comes
// over the room WebSocket). Actions: add, delete, draw, answer.

@Serializable
data class QuestionBankItem(
    val id: String = "",
    val body: String = "",
    val createdAt: String = "",
)

@Serializable
data class QuestionSessionMeta(
    val questionIds: List<String> = emptyList(),
)

@Serializable
data class QuestionNightMeta(
    val questionCounts: Map<String, Int> = emptyMap(),
    val questionItems: List<QuestionBankItem> = emptyList(),
    val questionSessions: Map<String, QuestionSessionMeta> = emptyMap(),
    val error: String? = null,
)

@Serializable
data class QuestionNightQuestion(
    val id: String = "",
    val body: String = "",
    val author: String = "",
)

@Serializable
data class QuestionAnswer(
    val text: String = "",
    val answeredAt: String? = null,
)

@Serializable
data class QuestionNightQuestionsResponse(
    val questions: List<QuestionNightQuestion> = emptyList(),
    val questionSessions: Map<String, JsonObject> = emptyMap(),
    val questionResponses: Map<String, Map<String, Map<String, QuestionAnswer>>> = emptyMap(),
    val error: String? = null,
)

@Serializable
data class QuestionHistorySession(
    val questionIds: List<String> = emptyList(),
    val questions: Map<String, QuestionNightQuestion> = emptyMap(),
)

@Serializable
data class QuestionNightHistoryResponse(
    val questionSessions: Map<String, QuestionHistorySession> = emptyMap(),
    val questionResponses: Map<String, Map<String, Map<String, QuestionAnswer>>> = emptyMap(),
    val error: String? = null,
)

// --- Batch A (parity): site-wide notifications (functions/api/notifications.js) ---
// GET /api/notifications?user=… → {items, unread, sha}, newest first.
// POST create → {ok, sha, item}; read → {ok, sha}; read-all →
// {ok, sha, read}; remove → {ok, sha}. One model covers all four.

@Serializable
data class NotificationItem(
    val id: String = "",
    val kind: String = "general",
    val from: String = "",
    val to: String = "",
    val title: String = "",
    val body: String = "",
    val link: String = "",
    val createdAt: String = "",
    val read: Boolean = false,
    val readAt: String? = null,
)

@Serializable
data class NotificationsResponse(
    val items: List<NotificationItem> = emptyList(),
    val unread: Int = 0,
    val sha: String? = null,
    val error: String? = null,
)

@Serializable
data class NotificationActionResponse(
    val ok: Boolean = false,
    val sha: String? = null,
    val item: NotificationItem? = null,
    val read: Int? = null,
    val error: String? = null,
)

// --- Batch A (parity): send a hug (functions/api/hugs.js) ---
// GET /api/hugs and POST {action: "hug", user} both answer
// {totalHugs, log: [{by, at}], sha}. Hugs are unlimited, no tokens.

@Serializable
data class HugLogEntry(
    val by: String = "",
    val at: String = "",
)

@Serializable
data class HugsResponse(
    val totalHugs: Int = 0,
    val log: List<HugLogEntry> = emptyList(),
    val sha: String? = null,
    val ok: Boolean = false,
    val error: String? = null,
)

// --- Batch C (parity): wish upon a star (functions/api/wishes.js) ---
// GET /api/wishes → {items, sha}. POST add → {ok, sha, items, id, item};
// grant → {ok, sha, items, id, granted, grantedAt, grantedBy}; ungrant →
// {ok, sha, items, id, granted:false}; remove → {ok, sha, items, id}.
// x/y are the stored star position; null means "fall back to the hash".

@Serializable
data class WishItem(
    val id: String = "",
    val text: String = "",
    val addedBy: String = "Unknown",
    val addedAt: String = "",
    val x: Double? = null,
    val y: Double? = null,
    val granted: Boolean = false,
    val grantedAt: String? = null,
    val grantedBy: String = "Unknown",
)

@Serializable
data class WishesResponse(
    val items: List<WishItem> = emptyList(),
    val sha: String? = null,
    val error: String? = null,
)

@Serializable
data class WishActionResponse(
    val ok: Boolean = false,
    val sha: String? = null,
    val items: List<WishItem> = emptyList(),
    val id: String? = null,
    val item: WishItem? = null,
    val granted: Boolean? = null,
    val grantedAt: String? = null,
    val grantedBy: String? = null,
    val error: String? = null,
)

// --- Sweet dreams (sweet-dreams.html + functions/api/sweet-dreams.js) ---
// GET /api/sweet-dreams → {dreams, sha}. POST add {text, feeling, by}
// → {ok, sha, dreams, id, dream}; remove {id, by} → {ok, sha, dreams,
// id}. Feelings are sweet/funny/weird/scary; text is 500 chars at
// most; only the dreamer can remove their own dream.

@Serializable
data class DreamItem(
    val id: String = "",
    val text: String = "",
    val feeling: String = "",
    val from: String = "Unknown",
    val at: String = "",
)

@Serializable
data class SweetDreamsResponse(
    val dreams: List<DreamItem> = emptyList(),
    val sha: String? = null,
    val error: String? = null,
)

@Serializable
data class SweetDreamActionResponse(
    val ok: Boolean = false,
    val sha: String? = null,
    val dreams: List<DreamItem> = emptyList(),
    val id: String? = null,
    val dream: DreamItem? = null,
    val error: String? = null,
)

// --- Date bingo (date-bingo.html + functions/api/date-bingo.js) ---
// GET /api/date-bingo → {card, claimed, cardsPlayed, sha}. POST tick
// / untick {index, by, cardsPlayed} and new-card {by, cardsPlayed}
// → {ok, cardsPlayed, sha, card, claimed, newLines}. A finished
// line is claimed here and pays 5 tokens, awarded by the client via
// playful-award for the lines the tick completed. cardsPlayed is
// the card the client is showing — a write against a stale card is
// refused with 409. doneBy "" means unticked; "Free" is the free
// middle square, already ticked.

@Serializable
data class BingoSquare(
    val text: String = "",
    val emoji: String = "",
    val free: Boolean = false,
    val doneBy: String = "",
    val doneAt: String = "",
)

@Serializable
data class DateBingoResponse(
    val card: List<BingoSquare> = emptyList(),
    val claimed: List<String> = emptyList(),
    val cardsPlayed: Int = 0,
    val sha: String? = null,
    val error: String? = null,
)

@Serializable
data class DateBingoActionResponse(
    val ok: Boolean = false,
    val sha: String? = null,
    val card: List<BingoSquare> = emptyList(),
    val claimed: List<String> = emptyList(),
    val cardsPlayed: Int = 0,
    val newLines: List<String> = emptyList(),
    val error: String? = null,
)

// --- Photo hunt (photo-hunt.html + functions/api/photo-hunt.js) ---
// GET /api/photo-hunt → {missions, doneCount, allDone, sha}. POST
// tick / untick {id, by} → {ok, sha, missions, allDone}. The 12
// missions are fixed in the endpoint's MISSION_LIST. doneBy "" means
// not done yet.

@Serializable
data class HuntMission(
    val id: String = "",
    val text: String = "",
    val emoji: String = "",
    val doneBy: String = "",
    val doneAt: String = "",
)

@Serializable
data class PhotoHuntResponse(
    val missions: List<HuntMission> = emptyList(),
    val doneCount: Int = 0,
    val allDone: Boolean = false,
    val sha: String? = null,
    val error: String? = null,
)

@Serializable
data class PhotoHuntActionResponse(
    val ok: Boolean = false,
    val sha: String? = null,
    val missions: List<HuntMission> = emptyList(),
    val allDone: Boolean = false,
    val error: String? = null,
)

// --- Love coupons (love-coupons.html + functions/api/love-coupons.js) ---
// GET /api/love-coupons → {coupons, activeCount, redeemedCount, sha}.
// POST add {from, title, note, emoji} / redeem {by, id} / remove
// {by, id} → {ok, sha, coupons}. Only the other person can redeem
// a coupon; only the giver can take it back while it is unused;
// cashed-in ones stay as a memory. The server seeds 6 coupons when
// the file is missing. Title max 80 chars, note max 200, emoji max
// 4 code points; a new coupon goes first (newest first).

@Serializable
data class CouponItem(
    val id: String = "",
    val title: String = "",
    val note: String = "",
    val emoji: String = "",
    val from: String = "",
    val createdAt: String = "",
    val redeemedBy: String = "",
    val redeemedAt: String = "",
)

@Serializable
data class LoveCouponsResponse(
    val coupons: List<CouponItem> = emptyList(),
    val activeCount: Int = 0,
    val redeemedCount: Int = 0,
    val sha: String? = null,
    val error: String? = null,
)

@Serializable
data class LoveCouponActionResponse(
    val ok: Boolean = false,
    val sha: String? = null,
    val coupons: List<CouponItem> = emptyList(),
    val error: String? = null,
)

// --- Batch E (parity): two truths & a lie (two-truths.html +
// question-room-worker two-truths-*). GET /api/question-room?
// view=two-truths&user=... returns the public state: the other
// person's unguessed lie is blanked to null, so the answer cannot
// leak through the API. POST {action: "two-truths-set", user,
// statements, lie} returns {ok, ...publicState}; POST {action:
// "two-truths-guess", user, pick} returns {ok, correct,
// lieStatement, ...publicState}. A correct live guess earns 3
// tokens, awarded by the page via playful-award — live mode only,
// never in demo mode.

// One guess: `about` is only set on the guesses list (whose turn it
// was about); the guessed field on a set has no about.
@Serializable
data class TwoTruthsGuessed(
    val by: String = "",
    val about: String = "",
    val pick: Int = 0,
    val correct: Boolean = false,
    val at: String = "",
)

@Serializable
data class TwoTruthsSet(
    val statements: List<String> = emptyList(),
    val lie: Int? = null,
    val order: List<Int> = listOf(0, 1, 2),
    val at: String = "",
    val guessed: TwoTruthsGuessed? = null,
)

@Serializable
data class TwoTruthsState(
    val sets: Map<String, TwoTruthsSet?> = emptyMap(),
    val guesses: List<TwoTruthsGuessed> = emptyList(),
    val score: Map<String, Int> = emptyMap(),
    val online: List<String> = emptyList(),
    val error: String? = null,
)

@Serializable
data class TwoTruthsGuessResponse(
    val ok: Boolean = false,
    val correct: Boolean = false,
    val lieStatement: String? = null,
    val sets: Map<String, TwoTruthsSet?> = emptyMap(),
    val guesses: List<TwoTruthsGuessed> = emptyList(),
    val score: Map<String, Int> = emptyMap(),
    val error: String? = null,
)
