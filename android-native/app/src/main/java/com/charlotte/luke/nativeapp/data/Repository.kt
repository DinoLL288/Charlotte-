package com.charlotte.luke.nativeapp.data

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * One place for every call the app makes to the live site.
 * Nothing here is cached as site content: calendar, moods, plant and gallery
 * are fetched fresh on open, so what the app shows is always what the
 * website shows. (B2 photo URLs are pre-signed for 15 minutes, so they are
 * never stored — see [resolveGalleryPhotos].)
 */
class CharlotteRepository(
    private val api: CharlotteApi,
    private val sessionStore: SessionStore,
) {
    val user: String? get() = sessionStore.user

    /** Sign in exactly like the website does; saves the session cookie. */
    suspend fun login(user: String, password: String): Result<String> {
        return try {
            val response = api.login(mapOf("user" to user, "password" to password))
            val body = response.body()
            if (!response.isSuccessful || body?.ok != true) {
                return Result.failure(IllegalStateException(body?.error ?: "Wrong username or password."))
            }
            val setCookie = response.headers().values("Set-Cookie")
                .firstOrNull { it.startsWith("gallery_session=") }
                ?.substringAfter("gallery_session=")
                ?.substringBefore(";")
            if (setCookie.isNullOrBlank()) {
                return Result.failure(IllegalStateException("Signed in, but no session came back. Try again."))
            }
            sessionStore.user = body.user.ifBlank { user }
            sessionStore.gallerySession = setCookie
            Result.success(sessionStore.user ?: user)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun refreshSession(): Boolean {
        return try {
            val session = api.session()
            !session.user.isNullOrBlank()
        } catch (e: Exception) {
            false
        }
    }

    fun signOut() = sessionStore.clear()

    suspend fun calendar(): Result<CalendarResponse> = runCatching { api.calendar() }

    /**
     * Add / edit / delete a calendar event, exactly like calendar.html does.
     * The server answers {ok, sha, id} without the events, so a successful
     * write refetches the calendar. Add body is {date, event}; update is
     * {action: "update", date, index, id, newDate, event}; delete is
     * {action: "delete", date, index, id}. A repeat is expanded server-side
     * into one instance per occurrence sharing a repeatId.
     */
    suspend fun addCalendarEvent(date: String, event: JsonObject): Result<CalendarResponse> {
        return calendarWrite(buildJsonObject { put("date", date); put("event", event) })
    }

    suspend fun updateCalendarEvent(
        date: String,
        index: Int,
        id: String?,
        newDate: String,
        event: JsonObject,
    ): Result<CalendarResponse> {
        return calendarWrite(buildJsonObject {
            put("action", "update")
            put("date", date)
            put("index", index)
            if (id != null) put("id", id)
            put("newDate", newDate)
            put("event", event)
        })
    }

    suspend fun deleteCalendarEvent(date: String, index: Int, id: String?): Result<CalendarResponse> {
        return calendarWrite(buildJsonObject {
            put("action", "delete")
            put("date", date)
            put("index", index)
            if (id != null) put("id", id)
        })
    }

    private suspend fun calendarWrite(body: JsonObject): Result<CalendarResponse> = runCatching {
        val res = api.calendarAction(body)
        if (!res.ok) throw IllegalStateException(res.error ?: "Could not save that event.")
        api.calendar()
    }

    suspend fun plant(): Result<PlantResponse> = runCatching { api.plant() }

    suspend fun waterPlant(): Result<PlantResponse> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching { api.plantAction(mapOf("action" to "water", "user" to user)) }
    }

    suspend fun renamePlant(name: String): Result<PlantResponse> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching { api.plantAction(mapOf("action" to "rename", "user" to user, "name" to name)) }
    }

    suspend fun moodEntries(user: String): Result<Map<String, Map<String, List<MoodEntry>>>> {
        return runCatching {
            val json = api.moodEntries(user = user)
            normalizeMoodData(json)
        }
    }

    suspend fun saveMood(
        user: String,
        date: String,
        mood: String,
        intensity: Int,
        note: String,
    ): Result<Map<String, Map<String, List<MoodEntry>>>> {
        return runCatching {
            val body = buildJsonObject {
                put("action", "mood")
                put("user", user)
                put("date", date)
                put("mood", mood)
                put("intensity", intensity)
                put("note", note)
            }
            normalizeMoodData(api.moodAction(body))
        }
    }

    suspend fun deleteMood(user: String, date: String, id: String): Result<Map<String, Map<String, List<MoodEntry>>>> {
        return runCatching {
            val body = buildJsonObject {
                put("action", "mood-delete")
                put("user", user)
                put("date", date)
                put("id", id)
            }
            normalizeMoodData(api.moodAction(body))
        }
    }

    suspend fun customMoods(): Result<List<CustomMood>> =
        runCatching { api.customMoods().moods }

    suspend fun addCustomMood(emoji: String, name: String): Result<List<CustomMood>> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching {
            val body = buildJsonObject {
                put("action", "add")
                put("user", user)
                put("mood", buildJsonObject {
                    put("emoji", emoji)
                    put("name", name)
                })
            }
            api.customMoodAction(body).moods
        }
    }

    suspend fun deleteCustomMood(id: String): Result<List<CustomMood>> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching {
            val body = buildJsonObject {
                put("action", "delete")
                put("user", user)
                put("id", id)
            }
            api.customMoodAction(body).moods
        }
    }

    suspend fun trackers(): Result<TrackersResponse> = runCatching { api.trackers() }

    // --- Watch together (functions/api/watch-together.js) ---

    suspend fun watchQueue(): Result<WatchQueueResponse> = runCatching { api.watchQueue() }

    suspend fun addWatchVideo(videoId: String): Result<WatchQueueResponse> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching {
            api.watchAction(buildJsonObject {
                put("action", "add")
                put("videoId", videoId)
                put("addedBy", user)
            })
        }
    }

    suspend fun setWatchWatched(id: String, watched: Boolean): Result<WatchQueueResponse> {
        return runCatching {
            api.watchAction(buildJsonObject {
                put("action", "watch")
                put("id", id)
                put("watched", watched)
            })
        }
    }

    suspend fun removeWatchVideo(id: String): Result<WatchQueueResponse> {
        return runCatching {
            api.watchAction(buildJsonObject {
                put("action", "remove")
                put("id", id)
            })
        }
    }

    /**
     * Broadcast "I pressed play/pause" to the shared now-playing state,
     * exactly like watch.html does. The native app has no embedded
     * player (no WebView), so playback itself opens in the YouTube app.
     */
    suspend fun playWatchVideo(videoId: String, state: String, position: Double = 0.0): Result<WatchQueueResponse> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching {
            api.watchAction(buildJsonObject {
                put("action", "play")
                put("videoId", videoId)
                put("state", state)
                put("position", position)
                put("updatedBy", user)
            })
        }
    }

    suspend fun stopWatch(): Result<WatchQueueResponse> {
        return runCatching {
            api.watchAction(buildJsonObject { put("action", "stop") })
        }
    }

    // --- YouTube video shelf (functions/api/youtube-videos.js) ---

    suspend fun youtubeVideos(): Result<List<YoutubeVideo>> =
        runCatching { api.youtubeVideos().videos }

    /** Raw gallery list (photos + folders) without resolving Google URLs. */
    suspend fun galleryMeta(): Result<GalleryResponse> = runCatching { api.gallery() }

    /**
     * Upload a photo the way the website does (gallery.js upload form):
     * raw upload to Google Photos with the server-minted token, create
     * the media item, then register it in our gallery index. The token
     * comes from /api/google-auth and carries photoslibrary.appendonly,
     * so no Google sign-in popup is needed on the phone.
     */
    suspend fun uploadPhotoToGooglePhotos(
        bytes: ByteArray,
        contentType: String,
        fileName: String,
        albums: List<String>,
    ): Result<Unit> = runCatching {
        val token = api.googleToken(mapOf("action" to "token"))
        if (token.accessToken.isBlank()) {
            throw IllegalStateException("Connect our shared Google Photos account first.")
        }
        val http = okhttp3.OkHttpClient()
        val uploadToken = run {
            val request = okhttp3.Request.Builder()
                .url("https://photoslibrary.googleapis.com/v1/uploads")
                .header("Authorization", "Bearer ${token.accessToken}")
                .header("Content-Type", "application/octet-stream")
                .header("X-Goog-Upload-Content-Type", contentType)
                .header("X-Goog-Upload-Protocol", "raw")
                .header("X-Goog-Upload-File-Name", fileName)
                .post(bytes.toRequestBody("application/octet-stream".toMediaType()))
                .build()
            val response = http.newCall(request).execute()
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException(
                    if (response.code == 401) "Our Google Photos connection expired. Connect our shared Google Photos again, then save the photo."
                    else "Google Photos rejected our upload (HTTP ${response.code}).",
                )
            }
            body.trim().ifBlank { throw IllegalStateException("Google Photos did not return an upload token.") }
        }
        val mediaItemId = run {
            val payload = buildJsonObject {
                put("newMediaItems", buildJsonArray {
                    add(buildJsonObject {
                        put("simpleMediaItem", buildJsonObject {
                            put("uploadToken", uploadToken)
                            put("fileName", fileName)
                        })
                    })
                })
            }
            val request = okhttp3.Request.Builder()
                .url("https://photoslibrary.googleapis.com/v1/mediaItems:batchCreate")
                .header("Authorization", "Bearer ${token.accessToken}")
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            val response = http.newCall(request).execute()
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("Google Photos received the upload but could not add it to our library.")
            }
            val json = siteJson.parseToJsonElement(body).jsonObject
            val item = json["newMediaItemResults"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("mediaItem")?.jsonObject
            val id = item?.get("id")?.jsonPrimitive?.content
            if (id.isNullOrBlank()) {
                val message = json["newMediaItemResults"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("status")?.jsonObject?.get("message")?.jsonPrimitive?.content
                throw IllegalStateException(message ?: "Google Photos received the upload but could not add it to our library.")
            }
            id
        }
        val registered = api.galleryAction(buildJsonObject {
            put("action", "register-google-photo")
            put("mediaItemId", mediaItemId)
            put("name", fileName)
            put("contentType", contentType)
            put("size", bytes.size)
            put("albums", buildJsonArray { albums.forEach { add(it) } })
        })
        val ok = registered["ok"]?.jsonPrimitive?.booleanOrNull ?: false
        if (!ok) {
            throw IllegalStateException(
                registered["error"]?.jsonPrimitive?.content
                    ?: "Google Photos saved the image, but our gallery could not index it.",
            )
        }
    }

    /**
     * Gallery photos with usable image URLs.
     * B2 photos already carry short-lived signed URLs. Google Photos photos
     * arrive with empty URLs: mint a token, resolve up to 50 at a time with
     * batchGet, and drop any tile Google can no longer find.
     */
    suspend fun resolveGalleryPhotos(): Result<List<ResolvedPhoto>> {
        return runCatching {
            val gallery = api.gallery()
            val googleIds = gallery.photos
                .filter { it.provider == "google-photos" && it.mediaItemId.isNotBlank() }
                .map { it.mediaItemId }
                .distinct()
            val baseUrls = if (googleIds.isEmpty()) {
                emptyMap()
            } else {
                val token = api.googleToken(mapOf("action" to "token"))
                if (token.accessToken.isBlank()) throw IllegalStateException("Google Photos is not connected.")
                val photosApi = createGooglePhotosApi(token.accessToken)
                val resolved = mutableMapOf<String, String>()
                for (chunk in googleIds.chunked(50)) {
                    val result = photosApi.batchGet(chunk)
                    for (item in result.mediaItemResults) {
                        val media = item.mediaItem ?: continue
                        if (media.baseUrl.isNotBlank()) resolved[media.id] = media.baseUrl
                    }
                }
                resolved
            }
            gallery.photos.mapNotNull { photo ->
                when (photo.provider) {
                    "google-photos" -> {
                        val base = baseUrls[photo.mediaItemId] ?: return@mapNotNull null
                        ResolvedPhoto(photo, thumbUrl = "$base=w400-h400", fullUrl = "$base=d")
                    }
                    else -> {
                        if (photo.url.isBlank() && photo.fullUrl.isBlank()) null
                        else ResolvedPhoto(photo, thumbUrl = photo.url.ifBlank { photo.fullUrl }, fullUrl = photo.fullUrl.ifBlank { photo.url })
                    }
                }
            }
        }
    }

    private fun requireUser(): String? = sessionStore.user?.takeIf { it.isNotBlank() }
}

data class ResolvedPhoto(
    val photo: GalleryPhoto,
    val thumbUrl: String,
    val fullUrl: String,
)

/**
 * The event object the website sends in a calendar add/update
 * (calendar.html save handler): title, start/end times as "HH:MM",
 * details in `time`, who it is for, author, and an optional repeat spec
 * ({frequency, until, interval}) that the server expands. Kept as a pure
 * function so tests can check the exact shape.
 */
fun calendarEventBody(
    title: String,
    startTime: String,
    endTime: String,
    details: String,
    forPerson: String,
    author: String,
    repeat: JsonObject? = null,
): JsonObject = buildJsonObject {
    put("title", title.trim())
    put("startTime", startTime.trim())
    put("endTime", endTime.trim())
    put("time", details.trim())
    put("for", forPerson)
    put("author", author)
    if (repeat != null) put("repeat", repeat)
}

/** Repeat spec for a calendar add: frequency + until date, interval for every-n-days. */
fun calendarRepeatBody(frequency: String, until: String, interval: Int? = null): JsonObject =
    buildJsonObject {
        put("frequency", frequency)
        put("until", until)
        if (interval != null) put("interval", interval)
    }

/**
 * A logged WhatsApp call (calendar.html "Log a WhatsApp call"): a normal
 * calendar add whose event carries kind "whatsapp-call". The site cannot
 * read WhatsApp call history automatically — calls are logged by hand
 * after they happen.
 */
fun calendarCallBody(
    type: String,
    startTime: String,
    durationMinutes: Int?,
    author: String,
): JsonObject = buildJsonObject {
    put("title", "WhatsApp $type call")
    put("kind", "whatsapp-call")
    put("callType", type)
    if (durationMinutes != null) put("durationMinutes", durationMinutes)
    put("initiatedBy", author)
    put("startTime", startTime.trim())
    put("time", "")
    put("author", author)
}
