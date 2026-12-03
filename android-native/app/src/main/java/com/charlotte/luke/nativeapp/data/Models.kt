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
    val repeatId: String? = null,
    val specialDate: Boolean = false,
)

@Serializable
data class CalendarResponse(
    val events: Map<String, List<CalendarEvent>> = emptyMap(),
    val sha: String? = null,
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
    val uploadedAt: String = "",
    val caption: String = "",
    val width: Int? = null,
    val height: Int? = null,
    val size: Long? = null,
    val provider: String = "b2",
    val mediaItemId: String = "",
    val url: String = "",
    val fullUrl: String = "",
)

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

@Serializable
data class GoogleStatus(
    val code: Int = 0,
    val message: String = "",
)

/** The mood endpoints answer in two shapes; normalise both to person -> date -> entries. */
fun normalizeMoodData(raw: JsonObject): Map<String, Map<String, List<MoodEntry>>> {
    val out = mutableMapOf<String, MutableMap<String, MutableList<MoodEntry>>>()
    val root = raw["entries"]?.jsonObject ?: raw["moods"]?.jsonObject ?: raw
    for ((key, value) in root) {
        if (value !is JsonObject) continue
        // Either {user: {date: [entries]}} or {date: [entries]} for one user.
        val first = value.entries.firstOrNull()?.value
        if (first is JsonObject) {
            for ((date, listEl) in value) {
                val entries = parseMoodList(listEl)
                if (entries.isNotEmpty()) {
                    out.getOrPut(key) { mutableMapOf() }
                        .getOrPut(date) { mutableListOf() }.addAll(entries)
                }
            }
        } else if (first is kotlinx.serialization.json.JsonArray) {
            // {date: [entries]} — single-user shape; person unknown, keyed under "".
            val entries = parseMoodList(value)
            if (entries.isNotEmpty()) {
                out.getOrPut("") { mutableMapOf() }
                    .getOrPut(key) { mutableListOf() }.addAll(entries)
            }
        }
    }
    return out
}

private fun parseMoodList(el: JsonElement): List<MoodEntry> {
    if (el !is kotlinx.serialization.json.JsonArray) return emptyList()
    return el.mapNotNull { item ->
        runCatching {
            val obj = item.jsonObject
            MoodEntry(
                mood = obj["mood"]?.jsonPrimitive?.content ?: "",
                intensity = obj["intensity"]?.jsonPrimitive?.content?.toIntOrNull() ?: 3,
                note = obj["note"]?.jsonPrimitive?.content ?: "",
                time = obj["time"]?.jsonPrimitive?.content ?: "",
                id = obj["id"]?.jsonPrimitive?.content ?: "",
            )
        }.getOrNull()
    }.filter { it.mood.isNotEmpty() }
}
