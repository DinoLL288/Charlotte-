package com.charlotte.luke.nativeapp.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Base64
import com.charlotte.luke.nativeapp.logic.CutoutEncode
import com.charlotte.luke.nativeapp.logic.LoveStoreItem
import com.charlotte.luke.nativeapp.logic.STICKER_SIZE_STEPS
import com.charlotte.luke.nativeapp.logic.cutoutEncodeFor
import com.charlotte.luke.nativeapp.logic.lovePromiseAssignee
import com.charlotte.luke.nativeapp.logic.lovePromiseCalendarTitle
import com.charlotte.luke.nativeapp.logic.stickerDataUrlFits
import com.charlotte.luke.nativeapp.logic.stickerDownscaleSize
import com.charlotte.luke.nativeapp.logic.stickerNameFor
import com.charlotte.luke.nativeapp.logic.stickerSizeStepForAttempt
import java.io.ByteArrayOutputStream
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import com.charlotte.luke.nativeapp.logic.YOUTUBE_UPLOAD_CHUNK_BYTES
import com.charlotte.luke.nativeapp.logic.YOUTUBE_UPLOAD_MAX_RECOVERIES
import com.charlotte.luke.nativeapp.logic.hasYoutubeUploadScope
import com.charlotte.luke.nativeapp.logic.parseResumeOffset
import com.charlotte.luke.nativeapp.logic.parseYoutubeUploadVideoId
import com.charlotte.luke.nativeapp.logic.youtubeApiErrorMessage
import com.charlotte.luke.nativeapp.logic.youtubeContentRange
import com.charlotte.luke.nativeapp.logic.youtubeResumeRange
import com.charlotte.luke.nativeapp.logic.youtubeUploadMetadataJson
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.charlotte.luke.nativeapp.logic.QUEUE_KIND_BATHROOM_STATE
import com.charlotte.luke.nativeapp.logic.QUEUE_KIND_MOOD_DELETE
import com.charlotte.luke.nativeapp.logic.QUEUE_KIND_MOOD_LOG
import com.charlotte.luke.nativeapp.logic.QueuedOp
import com.charlotte.luke.nativeapp.logic.WorkerErrorException
import com.charlotte.luke.nativeapp.logic.applyBathroomStateToCache
import com.charlotte.luke.nativeapp.logic.applyMoodDeleteToCache
import com.charlotte.luke.nativeapp.logic.applyMoodLogToCache
import com.charlotte.luke.nativeapp.logic.collapseOps
import com.charlotte.luke.nativeapp.logic.enqueueOp
import com.charlotte.luke.nativeapp.logic.isNetworkError
import com.charlotte.luke.nativeapp.logic.isPermanentQueueRejection
import java.time.Instant
import java.util.UUID
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink

/**
 * One place for every call the app makes to the live site.
 * Calendar, mood and bathroom keep a last-known copy in OfflineStore
 * so their screens still show something with no connection; plant
 * and gallery are fetched fresh on open, so what the app shows is
 * always what the website shows. (B2 photo URLs are pre-signed for
 * 15 minutes, so they are never stored — see [resolveGalleryPhotos].)
 */
/** A mood write: the entries to show, and whether it only queued. */
data class MoodWriteResult(
    val entries: Map<String, Map<String, List<MoodEntry>>>,
    val queued: Boolean,
    val tempId: String? = null,
)

/** A bathroom check-in write: the state to show, and whether it only queued. */
data class BathroomWriteResult(
    val data: BathroomResponse,
    val queued: Boolean,
)

/** What one queue flush did. */
data class OfflineSyncResult(
    val synced: Int,
    val dropped: Int,
    val remaining: Int,
)

class CharlotteRepository(
    private val api: CharlotteApi,
    private val sessionStore: SessionStore,
    private val offlineStore: OfflineStore,
) {
    val user: String? get() = sessionStore.user

    /**
     * The app-level session store, shared with the live-socket
     * screens. They used to build their own SessionStore each, and
     * every construction ran the encrypted-store open — each one a
     * chance to wipe the file. There is exactly one store per process
     * (CharlotteApplication's lazy holder); this is it.
     */
    val sharedSessionStore: SessionStore get() = sessionStore

    /** How many bathroom/mood writes are waiting to sync. Screens collect this for the pending chip. */
    private val _offlinePendingCount = MutableStateFlow(offlineStore.loadQueue().size)
    val offlinePendingCount: StateFlow<Int> get() = _offlinePendingCount

    // Connectivity callbacks can fire in bursts; one flush at a time
    // stops two syncs racing over the same saved queue.
    private val offlineSyncMutex = Mutex()

    /**
     * Removes queued ops matching [predicate] from a freshly loaded
     * queue. Call only while holding [offlineSyncMutex]: every queue
     * read-modify-write — the flush and every enqueue path — goes
     * through this lock, so a save made mid-flush can never be
     * erased by a flush that snapshotted the queue before it.
     */
    private fun removeQueuedOpsLocked(predicate: (QueuedOp) -> Boolean) {
        offlineStore.saveQueue(offlineStore.loadQueue().filterNot(predicate))
    }

    private fun refreshPendingCount() {
        _offlinePendingCount.value = offlineStore.loadQueue().size
    }

    /** Last-known mood entries / bathroom state, for the screens to show with no connection. */
    fun cachedMoodEntries(): Map<String, Map<String, List<MoodEntry>>>? = offlineStore.loadCachedMood()
    fun cachedBathroom(): BathroomResponse? = offlineStore.loadCachedBathroom()

    /** Last-known calendar events, for the screens to show with no connection. */
    fun cachedCalendar(): Map<String, List<CalendarEvent>>? = offlineStore.loadCachedCalendar()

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
            // One commit() on IO, not two apply() writes: login must
            // not report success while nothing was stored. saveSession
            // sets the in-memory copies first, so the sign-in works
            // for this process even if the encrypted store will not
            // open, and reports whether the disk save stuck.
            withContext(Dispatchers.IO) {
                sessionStore.saveSession(body.user.ifBlank { user }, setCookie)
            }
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

    /**
     * Fetch the calendar; on success the events are saved as the
     * last-known copy, so a later failed fetch can still show
     * something. The save is failure-proof and never breaks the fetch.
     */
    suspend fun calendar(): Result<CalendarResponse> = runCatching {
        val res = api.calendar()
        runCatching { offlineStore.saveCachedCalendar(res.events) }
        res
    }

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

    /**
     * Drag-to-move (calendar.html drop handler): the same event object,
     * posted as an update with newDate. The server merges over the
     * stored event, so kind/callType/duration survive the move, and
     * the times stay exactly as they were — only the date changes.
     * Callers must check dragMoveAllowed(ev) first: yearly specials
     * and quiet days are not draggable, and an event without an id
     * cannot be moved.
     */
    suspend fun moveCalendarEvent(
        date: String,
        index: Int,
        event: CalendarEvent,
        newDate: String,
        author: String,
    ): Result<CalendarResponse> {
        val id = event.id ?: return Result.failure(
            IllegalStateException("That event can't be moved."),
        )
        return updateCalendarEvent(date, index, id, newDate, moveCalendarEventBody(event, author))
    }

    /**
     * Batch F2: fetch (or rotate) the private .ics feed link
     * (functions/api/calendar-sync.js). Rotating kills the old link.
     */
    suspend fun calendarFeedLink(rotate: Boolean = false): Result<CalendarFeedLinkResponse> =
        runCatching {
            val res = api.calendarSyncAction(buildJsonObject {
                put("action", if (rotate) "rotate" else "get")
            })
            if (!res.ok || res.url.isNullOrBlank()) {
                throw IllegalStateException(res.error ?: "Could not get the calendar link.")
            }
            res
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
        // Refetch through calendar() so the last-known copy is refreshed too.
        // The write already landed: if only the refetch fails, report the
        // cached events as a success instead of failing and inviting a
        // retry that would save a duplicate.
        calendar().getOrElse { refetchError ->
            val cached = offlineStore.loadCachedCalendar() ?: throw refetchError
            CalendarResponse(events = cached)
        }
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
            normalizeMoodData(json).also { offlineStore.saveCachedMood(it) }
        }
    }

    /**
     * Log a mood, queuing it when offline (bathroom/mood outbox).
     * Online it posts and saves the fresh entries as the cache.
     * Offline (an IOException) it enqueues the write, applies it to
     * the cached entries so the screen shows it straight away, and
     * reports queued = true. Any other failure (bad date, bad mood)
     * still fails loudly — the write itself is wrong, not the
     * connection. A timeout after the server already saved the mood
     * used to duplicate it; the save now carries one client id per
     * attempt, made before the post, and the Worker answers ok
     * without logging a second mood when it sees that id again —
     * so a queued retry of the same attempt replays safely.
     */
    suspend fun saveMood(
        user: String,
        date: String,
        mood: String,
        intensity: Int,
        note: String,
    ): Result<MoodWriteResult> {
        // One id per save attempt, made before the post: the online
        // post and any queued retry of it carry the same id, so the
        // Worker recognises the retry instead of logging it twice.
        val clientId = UUID.randomUUID().toString()
        return try {
            val entries = postMoodLog(user, date, mood, intensity, note, clientId)
            offlineStore.saveCachedMood(entries)
            Result.success(MoodWriteResult(entries, queued = false))
        } catch (e: Exception) {
            if (!isNetworkError(e)) return Result.failure(e)
            val tempId = clientId
            val op = QueuedOp(
                id = tempId,
                kind = QUEUE_KIND_MOOD_LOG,
                user = user,
                date = date,
                mood = mood,
                intensity = intensity,
                note = note,
                entryId = tempId,
                createdAt = System.currentTimeMillis(),
            )
            // Under the queue mutex, like the flush: an enqueue that
            // lands mid-flush must not be erased by the flush's
            // snapshot of the queue from before it.
            offlineSyncMutex.withLock {
                offlineStore.saveQueue(enqueueOp(offlineStore.loadQueue(), op))
            }
            refreshPendingCount()
            val entries = applyMoodLogToCache(
                offlineStore.loadCachedMood().orEmpty(), op, Instant.now().toString(),
            )
            offlineStore.saveCachedMood(entries)
            Result.success(MoodWriteResult(entries, queued = true, tempId = tempId))
        }
    }

    /**
     * Delete a mood, queuing it when offline. Deleting an entry that
     * was itself only logged offline cancels that queued log instead
     * (see enqueueOp) — nothing is ever posted for an id the server
     * never saw. The worker answers ok even when the id is already
     * gone, so a queued delete never fails as stale.
     */
    suspend fun deleteMood(user: String, date: String, id: String): Result<MoodWriteResult> {
        // A mood that only exists as a queued offline log was never
        // seen by the server: cancel that log locally instead of
        // posting a delete for an id the server doesn't know — the
        // worker answers ok for unknown ids, so the delete would
        // "succeed" and the queued log would post later, bringing
        // the "deleted" mood back. Under the queue mutex, so a flush
        // can't post the log between the check and the cancel.
        val cancelledQueuedLog = offlineSyncMutex.withLock {
            val queue = offlineStore.loadQueue()
            if (queue.none { it.kind == QUEUE_KIND_MOOD_LOG && it.entryId == id }) return@withLock false
            val cancel = QueuedOp(
                id = UUID.randomUUID().toString(),
                kind = QUEUE_KIND_MOOD_DELETE,
                user = user,
                date = date,
                entryId = id,
                createdAt = System.currentTimeMillis(),
            )
            offlineStore.saveQueue(enqueueOp(queue, cancel))
            refreshPendingCount()
            true
        }
        if (cancelledQueuedLog) {
            val entries = applyMoodDeleteToCache(offlineStore.loadCachedMood().orEmpty(), user, date, id)
            offlineStore.saveCachedMood(entries)
            return Result.success(MoodWriteResult(entries, queued = false))
        }
        return try {
            val entries = postMoodDelete(user, date, id)
            offlineStore.saveCachedMood(entries)
            Result.success(MoodWriteResult(entries, queued = false))
        } catch (e: Exception) {
            if (!isNetworkError(e)) return Result.failure(e)
            val op = QueuedOp(
                id = UUID.randomUUID().toString(),
                kind = QUEUE_KIND_MOOD_DELETE,
                user = user,
                date = date,
                entryId = id,
                createdAt = System.currentTimeMillis(),
            )
            offlineSyncMutex.withLock {
                offlineStore.saveQueue(enqueueOp(offlineStore.loadQueue(), op))
            }
            refreshPendingCount()
            val entries = applyMoodDeleteToCache(offlineStore.loadCachedMood().orEmpty(), user, date, id)
            offlineStore.saveCachedMood(entries)
            Result.success(MoodWriteResult(entries, queued = true))
        }
    }

    /** The raw mood POSTs, shared by the screens and the flush. */
    private suspend fun postMoodLog(
        user: String,
        date: String,
        mood: String,
        intensity: Int,
        note: String,
        clientId: String,
    ): Map<String, Map<String, List<MoodEntry>>> {
        val body = buildJsonObject {
            put("action", "mood")
            put("user", user)
            put("date", date)
            put("mood", mood)
            put("intensity", intensity)
            put("note", note)
            put("clientId", clientId)
        }
        return normalizeMoodData(api.moodAction(body))
    }

    private suspend fun postMoodDelete(
        user: String,
        date: String,
        id: String,
    ): Map<String, Map<String, List<MoodEntry>>> {
        val body = buildJsonObject {
            put("action", "mood-delete")
            put("user", user)
            put("date", date)
            put("id", id)
        }
        return normalizeMoodData(api.moodAction(body))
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

    // --- YouTube video upload (assets/js/gallery-videos.js) ---

    /**
     * Whether the shared server connection can upload videos yet:
     * GET /api/google-auth reports youtubeUpload from the stored
     * scope. False until the youtube-upload-scope site change is
     * merged and the shared account is connected again.
     */
    suspend fun youtubeUploadConnected(): Result<Boolean> = runCatching {
        val status = api.googleAuthStatus()
        status["youtubeUpload"]?.jsonPrimitive?.booleanOrNull ?: false
    }

    /**
     * Mint a token for YouTube from the server's stored connection,
     * the same way photo uploads mint a Photos token. Refuses when
     * the minted token does not carry the YouTube upload scope, so a
     * Photos-only connection fails here with a plain message instead
     * of halfway through an upload.
     */
    suspend fun mintYoutubeToken(): Result<GoogleTokenResponse> = runCatching {
        val token = api.googleToken(mapOf("action" to "token"))
        if (token.accessToken.isBlank()) {
            throw IllegalStateException("Connect our shared Google Photos account first.")
        }
        if (!hasYoutubeUploadScope(token.scope)) {
            throw IllegalStateException(
                "Video upload isn't connected yet. On the website, connect our shared Google Photos account again so it picks up the YouTube permission."
            )
        }
        token
    }

    /** Our shared YouTube channel, from the channels list for this token. */
    suspend fun youtubeChannel(accessToken: String): Result<YoutubeChannel> = runCatching {
        withContext(Dispatchers.IO) {
            val http = okhttp3.OkHttpClient()
            val request = okhttp3.Request.Builder()
                .url("https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            val response = http.newCall(request).execute()
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException(youtubeApiErrorMessage(body, "YouTube could not confirm our channel (HTTP ${response.code})."))
            }
            val json = siteJson.parseToJsonElement(body).jsonObject
            val snippet = json["items"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("snippet")?.jsonObject
                ?: throw IllegalStateException("This Google account has no accessible YouTube channel.")
            YoutubeChannel(
                title = snippet["title"]?.jsonPrimitive?.content.orEmpty(),
                handle = snippet["customUrl"]?.jsonPrimitive?.content.orEmpty(),
            )
        }
    }

    /**
     * Upload a video file to YouTube as Unlisted, then register it on
     * our shelf — the browser flow in gallery-videos.js, done natively:
     * start a resumable session, send 16 MB chunks with progress, and
     * resume up to 3 times after a broken connection. The file is read
     * from disk chunk by chunk, never held in memory whole. Returns
     * the YouTube video ID.
     */
    suspend fun uploadVideoToYoutube(
        accessToken: String,
        file: File,
        contentType: String,
        title: String,
        description: String,
        album: String,
        onProgress: (uploadedBytes: Long, totalBytes: Long) -> Unit,
    ): Result<String> = runCatching {
        withContext(Dispatchers.IO) {
            val total = file.length()
            if (total <= 0) throw IllegalStateException("Choose a video file first.")
            val http = okhttp3.OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .writeTimeout(120, TimeUnit.SECONDS)
                .build()
            val uploadUrl = beginYoutubeUpload(http, accessToken, contentType, total, title, description)
            val videoId = uploadYoutubeChunks(http, accessToken, file, contentType, total, uploadUrl, onProgress)
            registerYoutubeVideo(videoId, accessToken, album)
            videoId
        }
    }

    private fun beginYoutubeUpload(
        http: okhttp3.OkHttpClient,
        accessToken: String,
        contentType: String,
        total: Long,
        title: String,
        description: String,
    ): String {
        val request = okhttp3.Request.Builder()
            .url("https://www.googleapis.com/upload/youtube/v3/videos?uploadType=resumable&part=snippet,status")
            .header("Authorization", "Bearer $accessToken")
            .header("Content-Type", "application/json; charset=UTF-8")
            .header("X-Upload-Content-Length", total.toString())
            .header("X-Upload-Content-Type", contentType)
            .post(youtubeUploadMetadataJson(title, description).toRequestBody("application/json; charset=UTF-8".toMediaType()))
            .build()
        val response = http.newCall(request).execute()
        val body = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
            throw IllegalStateException(youtubeApiErrorMessage(body, "YouTube could not start the upload."))
        }
        val uploadUrl = response.header("Location").orEmpty()
        if (!uploadUrl.startsWith("https://www.googleapis.com/upload/youtube/v3/videos")) {
            throw IllegalStateException("YouTube did not return a valid resumable upload link.")
        }
        return uploadUrl
    }

    private class YoutubeChunkResult(val code: Int, val body: String, val range: String?)

    private sealed interface YoutubeResume {
        data class Completed(val videoId: String) : YoutubeResume
        data class At(val offset: Long) : YoutubeResume
    }

    private fun putYoutubeChunk(
        http: okhttp3.OkHttpClient,
        accessToken: String,
        uploadUrl: String,
        file: File,
        contentType: String,
        offset: Long,
        end: Long,
        total: Long,
        onProgress: (Long, Long) -> Unit,
    ): YoutubeChunkResult {
        val body = object : RequestBody() {
            override fun contentType() = contentType.toMediaType()
            override fun contentLength() = end - offset
            override fun writeTo(sink: BufferedSink) {
                RandomAccessFile(file, "r").use { raf ->
                    raf.seek(offset)
                    val buffer = ByteArray(8192)
                    var remaining = end - offset
                    var written = 0L
                    while (remaining > 0) {
                        val read = raf.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                        if (read < 0) break
                        sink.write(buffer, 0, read)
                        remaining -= read
                        written += read
                        onProgress(offset + written, total)
                    }
                }
            }
        }
        val request = okhttp3.Request.Builder()
            .url(uploadUrl)
            .header("Authorization", "Bearer $accessToken")
            .header("Content-Type", contentType)
            .header("Content-Range", youtubeContentRange(offset, end, total))
            .put(body)
            .build()
        val response = http.newCall(request).execute()
        return YoutubeChunkResult(response.code, response.body?.string().orEmpty(), response.header("Range"))
    }

    private fun queryYoutubeResume(
        http: okhttp3.OkHttpClient,
        accessToken: String,
        uploadUrl: String,
        total: Long,
    ): YoutubeResume {
        val request = okhttp3.Request.Builder()
            .url(uploadUrl)
            .header("Authorization", "Bearer $accessToken")
            .header("Content-Range", youtubeResumeRange(total))
            .put(ByteArray(0).toRequestBody(null))
            .build()
        val response = http.newCall(request).execute()
        val body = response.body?.string().orEmpty()
        return when {
            response.isSuccessful -> {
                val id = parseYoutubeUploadVideoId(body)
                    ?: throw IllegalStateException("YouTube finished receiving the file but did not return its video ID.")
                YoutubeResume.Completed(id)
            }
            response.code == 308 -> YoutubeResume.At(parseResumeOffset(response.header("Range")) ?: 0L)
            else -> throw IllegalStateException(
                youtubeApiErrorMessage(body, "Google could not resume this video (HTTP ${response.code}).")
            )
        }
    }

    private suspend fun uploadYoutubeChunks(
        http: okhttp3.OkHttpClient,
        accessToken: String,
        file: File,
        contentType: String,
        total: Long,
        uploadUrl: String,
        onProgress: (Long, Long) -> Unit,
    ): String {
        var offset = 0L
        var recoveries = 0
        while (offset < total) {
            val end = minOf(offset + YOUTUBE_UPLOAD_CHUNK_BYTES, total)
            try {
                val result = putYoutubeChunk(http, accessToken, uploadUrl, file, contentType, offset, end, total, onProgress)
                when {
                    result.code == 308 -> {
                        // Only a real receipt resets the recovery
                        // count: an error answer must not.
                        recoveries = 0
                        // The Range header says how much actually
                        // landed — a partial chunk must resume from
                        // there, not from the end of the chunk.
                        offset = parseResumeOffset(result.range) ?: 0L
                    }
                    result.code in 200..299 -> {
                        recoveries = 0
                        return parseYoutubeUploadVideoId(result.body)
                            ?: throw IllegalStateException("YouTube finished receiving the file but did not return its video ID.")
                    }
                    else -> throw IllegalStateException(
                        youtubeApiErrorMessage(result.body, "YouTube stopped the upload (HTTP ${result.code}).")
                    )
                }
            } catch (e: Exception) {
                if (++recoveries > YOUTUBE_UPLOAD_MAX_RECOVERIES) {
                    throw IllegalStateException("${e.message} Google could not resume this upload after three attempts.")
                }
                delay(700L * recoveries)
                val resumed = try {
                    queryYoutubeResume(http, accessToken, uploadUrl, total)
                } catch (_: Exception) {
                    continue
                }
                when (resumed) {
                    is YoutubeResume.Completed -> return resumed.videoId
                    is YoutubeResume.At -> offset = resumed.offset
                }
            }
        }
        throw IllegalStateException("YouTube finished receiving the file but did not return its video ID.")
    }

    private suspend fun registerYoutubeVideo(videoId: String, accessToken: String, album: String) {
        val result = api.registerYoutubeVideo(buildJsonObject {
            put("videoId", videoId)
            put("accessToken", accessToken)
            put("album", album.ifBlank { "General" })
        })
        val error = result["error"]?.jsonPrimitive?.content
        if (error != null) throw IllegalStateException(error)
        if (result["ok"]?.jsonPrimitive?.booleanOrNull == false) {
            throw IllegalStateException("The upload is on YouTube, but we could not save it to our shared list.")
        }
    }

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

    // --- Batch B: journal (functions/api/journal.js) ---
    // Entries: {id, title, body, author, createdAt}, newest first.
    // Add is {action: "add", user, entry: {title, body}}; delete is
    // {action: "delete", user, id} and only the author may delete.

    suspend fun journal(): Result<List<JournalEntry>> = runCatching {
        val res = api.journal()
        if (res.error != null && res.entries.isEmpty()) throw IllegalStateException(res.error)
        res.entries
    }

    suspend fun addJournalEntry(title: String, body: String): Result<List<JournalEntry>> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching {
            val res = api.journalAction(buildJsonObject {
                put("action", "add")
                put("user", user)
                put("entry", buildJsonObject { put("title", title); put("body", body) })
            })
            if (res.error != null) throw IllegalStateException(res.error)
            res.entries
        }
    }

    suspend fun deleteJournalEntry(id: String): Result<List<JournalEntry>> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching {
            val res = api.journalAction(buildJsonObject {
                put("action", "delete"); put("user", user); put("id", id)
            })
            if (res.error != null) throw IllegalStateException(res.error)
            res.entries
        }
    }

    // --- Batch B: wishlist (functions/api/wishlist.js) ---
    // Items: {id, name, link, price, addedBy, addedAt, bought, boughtBy,
    // boughtAt}. Actions: add, bought, remove.

    suspend fun wishlist(): Result<List<WishlistItem>> = runCatching {
        val res = api.wishlist()
        if (res.error != null && res.items.isEmpty()) throw IllegalStateException(res.error)
        res.items
    }

    suspend fun addWishlistItem(name: String, link: String, price: String): Result<List<WishlistItem>> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching {
            val res = api.wishlistAction(buildJsonObject {
                put("action", "add")
                put("name", name)
                put("link", link)
                put("price", price)
                put("addedBy", user)
            })
            if (res.error != null) throw IllegalStateException(res.error)
            res.items
        }
    }

    suspend fun setWishlistBought(id: String, bought: Boolean): Result<List<WishlistItem>> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching {
            val res = api.wishlistAction(buildJsonObject {
                put("action", "bought"); put("id", id); put("bought", bought); put("boughtBy", user)
            })
            if (res.error != null) throw IllegalStateException(res.error)
            res.items
        }
    }

    suspend fun removeWishlistItem(id: String): Result<List<WishlistItem>> {
        return runCatching {
            val res = api.wishlistAction(buildJsonObject {
                put("action", "remove"); put("id", id)
            })
            if (res.error != null) throw IllegalStateException(res.error)
            res.items
        }
    }

    // --- Batch B: bucket list (functions/api/bucket-list.js) ---
    // Items: {id, text, addedBy, addedAt, done, doneAt, doneBy}.
    // Actions: add, toggle, remove.

    suspend fun bucketList(): Result<List<BucketItem>> = runCatching {
        val res = api.bucketList()
        if (res.error != null && res.items.isEmpty()) throw IllegalStateException(res.error)
        res.items
    }

    suspend fun addBucketItem(text: String): Result<List<BucketItem>> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching {
            val res = api.bucketListAction(buildJsonObject {
                put("action", "add"); put("text", text); put("addedBy", user)
            })
            if (res.error != null) throw IllegalStateException(res.error)
            res.items
        }
    }

    suspend fun toggleBucketItem(id: String, done: Boolean): Result<List<BucketItem>> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching {
            val res = api.bucketListAction(buildJsonObject {
                put("action", "toggle"); put("id", id); put("done", done); put("doneBy", user)
            })
            if (res.error != null) throw IllegalStateException(res.error)
            res.items
        }
    }

    suspend fun removeBucketItem(id: String): Result<List<BucketItem>> {
        return runCatching {
            val res = api.bucketListAction(buildJsonObject {
                put("action", "remove"); put("id", id)
            })
            if (res.error != null) throw IllegalStateException(res.error)
            res.items
        }
    }

    // --- Batch B: timeline (functions/api/timeline.js) ---
    // Moments: {id, date, title, body, photo, photoRef, author, createdAt},
    // sorted newest first by date then createdAt (timeline.html).
    // Add posts {moment: {date, title, body, photo, photoRef, author}};
    // delete posts {action: "delete", id, currentUser} and only the
    // author (or Unknown) may delete. A photo is a gallery reference
    // ({id, provider, mediaItemId?}), resolved to a fresh URL on load.

    suspend fun timeline(): Result<TimelineResponse> = runCatching { api.timeline() }

    suspend fun addTimelineMoment(
        date: String,
        title: String,
        body: String,
        photoRef: TimelinePhotoRef?,
    ): Result<TimelineMoment> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching {
            val res = withServerError {
                api.timelineAction(buildJsonObject {
                    put("moment", buildJsonObject {
                        put("date", date)
                        put("title", title)
                        put("body", body)
                        put("photo", "")
                        if (photoRef != null) {
                            put("photoRef", buildJsonObject {
                                put("id", photoRef.id)
                                put("provider", photoRef.provider)
                                if (photoRef.mediaItemId.isNotBlank()) put("mediaItemId", photoRef.mediaItemId)
                            })
                        }
                        put("author", user)
                    })
                })
            }
            if (!res.ok || res.moment == null) throw IllegalStateException(res.error ?: "Could not add that moment.")
            res.moment
        }
    }

    suspend fun deleteTimelineMoment(id: String, sha: String?): Result<Unit> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching {
            val res = withServerError {
                api.timelineAction(buildJsonObject {
                    put("action", "delete")
                    put("id", id)
                    put("currentUser", user)
                    if (sha != null) put("sha", sha)
                })
            }
            if (!res.ok) throw IllegalStateException(res.error ?: "Could not delete that moment.")
        }
    }

    // --- Batch B: profile (functions/api/profile.js, profile.html) ---

    /** Avatar URL for a person, or null when they have none set. */
    suspend fun profileAvatarUrl(user: String): Result<String?> = runCatching {
        withServerError { api.profile(user) }.url
    }

    /** Upload a new avatar the way profile.html does: multipart form. */
    suspend fun uploadAvatar(
        user: String,
        bytes: ByteArray,
        contentType: String,
        fileName: String,
    ): Result<String?> = runCatching {
        val part = MultipartBody.Part.createFormData(
            "avatar", fileName, bytes.toRequestBody(contentType.toMediaType())
        )
        val userBody = user.toRequestBody("text/plain".toMediaType())
        val res = withServerError { api.uploadAvatar(userBody, part) }
        if (res.error != null) throw IllegalStateException(res.error)
        res.url
    }

    /** Couple preferences (question-room-worker getPreferences). */
    suspend fun preferences(user: String): Result<Preferences> =
        runCatching { api.preferences(user = user) }

    suspend fun savePreferences(user: String, prefs: Preferences): Result<Preferences> {
        return runCatching {
            val res = api.preferencesAction(buildJsonObject {
                put("action", "preferences")
                put("user", user)
                put("preferences", siteJson.encodeToJsonElement(Preferences.serializer(), prefs))
            })
            if (!res.ok || res.preferences == null) {
                throw IllegalStateException(res.error ?: "Could not save settings.")
            }
            res.preferences
        }
    }

    suspend fun sharedAccounts(): Result<List<SharedAccount>> = runCatching {
        val res = api.sharedAccounts()
        if (res.error != null && res.accounts.isEmpty()) throw IllegalStateException(res.error)
        res.accounts
    }

    suspend fun saveSharedAccounts(accounts: List<SharedAccount>): Result<List<SharedAccount>> {
        return runCatching {
            val res = api.sharedAccountsAction(buildJsonObject {
                put("accounts", siteJson.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(SharedAccount.serializer()), accounts))
            })
            if (res.error != null) throw IllegalStateException(res.error)
            res.accounts
        }
    }

    suspend fun youtubeClientId(): Result<String> = runCatching {
        val res = api.youtubeConfig()
        if (res.error != null) throw IllegalStateException(res.error)
        res.clientId
    }

    suspend fun saveYoutubeClientId(clientId: String): Result<String> {
        return runCatching {
            val res = api.youtubeConfigAction(buildJsonObject { put("clientId", clientId) })
            if (res.error != null) throw IllegalStateException(res.error)
            res.clientId
        }
    }

    /** Best-effort server-side logout, like profile.html does. */
    suspend fun logoutRemote() {
        runCatching { api.logout() }
    }

    // --- Batch C: would-you-rather (functions/api/would-you-rather.js) ---
    // GET returns the shared {days} state; pick posts {action: "pick",
    // user, choice} and returns the new state. A match earns 2 tokens
    // each via the question-room playful-award (see awardTokens).

    suspend fun wouldYouRather(today: String): Result<Map<String, Map<String, String>>> = runCatching {
        val res = api.wouldYouRather()
        if (res.error != null && res.days.isEmpty()) throw IllegalStateException(res.error)
        com.charlotte.luke.nativeapp.logic.normalizeWyrState(res.days, today)
    }

    suspend fun pickWouldYouRather(user: String, choice: String, today: String): Result<Map<String, Map<String, String>>> {
        return runCatching {
            val res = api.wouldYouRatherAction(buildJsonObject {
                put("action", "pick"); put("user", user); put("choice", choice)
            })
            if (res.error != null) throw IllegalStateException(res.error)
            com.charlotte.luke.nativeapp.logic.normalizeWyrState(res.days, today)
        }
    }

    // --- Batch C: playful tokens (question-room-worker playful-award) ---

    suspend fun playfulTokens(user: String): Result<Int> = runCatching {
        api.playfulState().tokens[user] ?: 0
    }

    /** The whole playful state: both token balances plus every find. */
    suspend fun playfulState(): Result<PlayfulStateResponse> = runCatching {
        api.playfulState()
    }

    suspend fun awardTokens(user: String, amount: Int): Result<Int> {
        return runCatching {
            val res = api.questionRoomPost(buildJsonObject {
                put("action", "playful-award"); put("user", user); put("amount", amount)
            })
            val state = res["state"]?.jsonObject
            val tokens = state?.get("tokens")?.jsonObject?.get(user)?.jsonPrimitive?.content?.toIntOrNull()
            if (tokens == null) throw IllegalStateException(res["error"]?.jsonPrimitive?.content ?: "Could not award tokens.")
            tokens
        }
    }

    // --- Batch D: playful token spending (bubble-pop.html power-ups) ---
    // POST {action: "playful-spend", user, amount} — returns ok + state
    // like playful-award; the worker rejects it when the balance is short.

    suspend fun spendTokens(user: String, amount: Int): Result<Int> {
        return runCatching {
            val res = api.questionRoomPost(buildJsonObject {
                put("action", "playful-spend"); put("user", user); put("amount", amount)
            })
            if (res["ok"]?.jsonPrimitive?.content != "true") {
                throw IllegalStateException(res["error"]?.jsonPrimitive?.content ?: "Could not spend tokens.")
            }
            val state = res["state"]?.jsonObject
            val tokens = state?.get("tokens")?.jsonObject?.get(user)?.jsonPrimitive?.content?.toIntOrNull()
            if (tokens == null) throw IllegalStateException(res["error"]?.jsonPrimitive?.content ?: "Could not spend tokens.")
            tokens
        }
    }

    // --- Batch E (parity): two truths & a lie (two-truths.html) ---
    // The live game lives in the question room. POSTs return the
    // public state merged in, so the reply is decoded as the state
    // (plus ok / correct / lieStatement for a guess). The worker
    // answers a bad set or guess with 400 {error}, which Retrofit
    // surfaces as an HttpException — read the plain-word error out
    // of the body so the screen can show it, instead of the generic
    // "HTTP 400" text. The same applies to every endpoint that
    // answers non-2xx with a plain-word error: question-night
    // questions (423 when the room isn't open yet), notes (403/404/
    // 409/400), timeline and apart (403/404/400), profile (400/500).
    // The other endpoints always answer 200 with {error} in the
    // body, which the callers already check — they need no wrapping.

    /** The plain-word error the server put in a failed reply, if any. */
    private fun serverErrorMessage(e: Throwable): String? {
        val http = e as? retrofit2.HttpException ?: return null
        val body = runCatching { http.response()?.errorBody()?.string() }.getOrNull() ?: return null
        return runCatching {
            siteJson.parseToJsonElement(body).jsonObject["error"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    /**
     * Run an API call, turning an HTTP failure into the server's
     * plain-word error instead of the bare "HTTP 423" text. Only for
     * calls whose server answers non-2xx — calendar(), moodAction,
     * questionRoomPost and customMoodAction keep their existing
     * behaviour (cache fallback and offline-queue retry).
     */
    private suspend fun <T> withServerError(block: suspend () -> T): T {
        try {
            return block()
        } catch (e: retrofit2.HttpException) {
            throw IllegalStateException(serverErrorMessage(e) ?: "HTTP ${e.code()}")
        }
    }

    suspend fun twoTruthsState(user: String): Result<TwoTruthsState> = runCatching {
        val res = api.twoTruthsState(user = user)
        if (res.error != null) throw IllegalStateException(res.error)
        // The real room always answers with both players' slots,
        // even when empty; a reply without them is the wrong view
        // (e.g. the old Worker, or another view's JSON) and must
        // fail into demo mode instead of painting an empty "Live"
        // game.
        if (!res.sets.containsKey("Luke") || !res.sets.containsKey("Charlotte")) {
            throw IllegalStateException("Live two-truths is not available yet.")
        }
        res
    }

    suspend fun submitTwoTruthsSet(user: String, statements: List<String>, lie: Int): Result<TwoTruthsState> {
        return runCatching {
            val res = api.questionRoomPost(buildJsonObject {
                put("action", "two-truths-set")
                put("user", user)
                put("statements", buildJsonArray { statements.forEach { add(it) } })
                put("lie", lie)
            })
            if (res["ok"]?.jsonPrimitive?.content != "true") {
                throw IllegalStateException(res["error"]?.jsonPrimitive?.content ?: "Could not save your three.")
            }
            siteJson.decodeFromJsonElement(TwoTruthsState.serializer(), res)
        }.recoverCatching { e ->
            throw IllegalStateException(serverErrorMessage(e) ?: e.message ?: "Could not save your three.")
        }
    }

    suspend fun guessTwoTruthsLie(user: String, pick: Int): Result<TwoTruthsGuessResponse> {
        return runCatching {
            val res = api.questionRoomPost(buildJsonObject {
                put("action", "two-truths-guess")
                put("user", user)
                put("pick", pick)
            })
            if (res["ok"]?.jsonPrimitive?.content != "true") {
                throw IllegalStateException(res["error"]?.jsonPrimitive?.content ?: "Could not guess.")
            }
            siteJson.decodeFromJsonElement(TwoTruthsGuessResponse.serializer(), res)
        }.recoverCatching { e ->
            throw IllegalStateException(serverErrorMessage(e) ?: e.message ?: "Could not guess.")
        }
    }

    // --- Batch D: shared whiteboard (functions/api/whiteboard.js) ---
    // GET polls the whole board; POST add/undo/clear returns the new
    // board. The server retries version clashes itself (up to 5 times),
    // so one call per stroke is enough — the site saves strokes one at
    // a time, in draw order, for the same reason.

    suspend fun whiteboard(): Result<WhiteboardResponse> = runCatching {
        val res = api.whiteboard()
        if (res.error != null) throw IllegalStateException(res.error)
        res
    }

    private fun whiteboardResult(json: JsonObject): WhiteboardResponse {
        val decoded = siteJson.decodeFromJsonElement(WhiteboardResponse.serializer(), json)
        if (decoded.error != null) throw IllegalStateException(decoded.error)
        return decoded
    }

    suspend fun addWhiteboardStroke(user: String, stroke: WhiteboardStroke): Result<WhiteboardResponse> = runCatching {
        val body = buildJsonObject {
            put("action", "add")
            put("user", user)
            put("stroke", siteJson.encodeToJsonElement(WhiteboardStroke.serializer(), stroke))
        }
        whiteboardResult(api.whiteboardAction(body))
    }

    suspend fun undoWhiteboardStroke(user: String): Result<WhiteboardResponse> = runCatching {
        whiteboardResult(api.whiteboardAction(buildJsonObject {
            put("action", "undo"); put("user", user)
        }))
    }

    suspend fun clearWhiteboard(user: String): Result<WhiteboardResponse> = runCatching {
        whiteboardResult(api.whiteboardAction(buildJsonObject {
            put("action", "clear"); put("user", user)
        }))
    }

    // --- Batch C: secrets + journey discoveries (question-room-worker) ---
    // Best-effort mirrors of the local progress, so finds stay shared
    // between both phones when online (secrets.js reportDiscovery).

    suspend fun discoveries(user: String): Result<List<String>> = runCatching {
        api.discoveries(user = user).found
    }

    suspend fun reportDiscovery(user: String, id: String) {
        runCatching {
            api.questionRoomPost(buildJsonObject {
                put("action", "discover"); put("user", user); put("id", id)
            })
        }
    }

    suspend fun reportRareFind(user: String, emoji: String) {
        runCatching {
            api.questionRoomPost(buildJsonObject {
                put("action", "playful-find"); put("user", user); put("emoji", emoji); put("rare", true)
            })
        }
    }

    // --- Batch E: love store (love-store.html) ---
    // Buy posts {action: "love-buy", user, item, cost, dueDate, dueTime,
    // note} to /api/question-room; the worker deducts tokens, creates
    // the promise (assignee is the other person) and returns {ok, task,
    // state}. The site then adds a calendar event for it, exactly like
    // calendar.html's add (title "Love promise: <item> (for <other>)").
    // Complete posts {action: "love-complete", user, id}.

    suspend fun loveTasks(): Result<List<LoveTask>> = runCatching {
        api.loveTasks().tasks
    }

    suspend fun buyLovePromise(
        user: String,
        item: LoveStoreItem,
        dueDate: String,
        dueTime: String,
        note: String,
    ): Result<Int> {
        return runCatching {
            val res = api.questionRoomPost(buildJsonObject {
                put("action", "love-buy")
                put("user", user)
                put("item", item.title)
                put("cost", item.cost)
                put("dueDate", dueDate)
                put("dueTime", dueTime)
                put("note", note)
            })
            if (res["ok"]?.jsonPrimitive?.content != "true") {
                throw IllegalStateException(res["error"]?.jsonPrimitive?.content ?: "Could not buy that.")
            }
            val other = lovePromiseAssignee(user)
            runCatching {
                addCalendarEvent(
                    dueDate,
                    buildJsonObject {
                        put("title", lovePromiseCalendarTitle(item.title, other))
                        put("startTime", dueTime)
                        put("author", user)
                    },
                )
            }
            val state = res["state"]?.jsonObject
            state?.get("tokens")?.jsonObject?.get(user)?.jsonPrimitive?.content?.toIntOrNull()
                ?: throw IllegalStateException("Bought, but the new balance did not come back.")
        }
    }

    suspend fun completeLovePromise(user: String, id: String): Result<Unit> = runCatching {
        val res = api.questionRoomPost(buildJsonObject {
            put("action", "love-complete"); put("user", user); put("id", id)
        })
        if (res["ok"]?.jsonPrimitive?.content != "true") {
            throw IllegalStateException(res["error"]?.jsonPrimitive?.content ?: "Could not mark that done.")
        }
    }

    suspend fun kissState(user: String): Result<KissState?> = runCatching {
        api.kissPermission(user).state
    }

    suspend fun setKissWelcome(welcome: Boolean): Result<KissState?> = runCatching {
        val res = api.kissPermissionAction(buildJsonObject {
            put("user", "Charlotte"); put("welcome", welcome)
        })
        if (!res.ok) throw IllegalStateException(res.error ?: "Could not update this setting.")
        res.state
    }

    // --- Batch E: TikTok plans (tiktok.html + functions/api/tiktok.js) ---
    // Save posts {action: "save", plan} — the server fills in the id,
    // looks up a title from TikTok when none is given, and syncs a
    // dated plan to the calendar. Delete posts {action: "delete", id}
    // and removes the calendar entry too.

    suspend fun tiktokPlans(): Result<List<TikTokPlan>> = runCatching {
        val res = api.tiktokPlans()
        if (res.error != null && res.plans.isEmpty()) throw IllegalStateException(res.error)
        res.plans
    }

    suspend fun saveTikTokPlan(plan: TikTokPlan): Result<TikTokPlansResponse> = runCatching {
        val res = api.tiktokAction(buildJsonObject {
            put("action", "save")
            put("plan", siteJson.encodeToJsonElement(TikTokPlan.serializer(), plan))
        })
        if (!res.ok) throw IllegalStateException(res.error ?: "Could not save that plan.")
        res
    }

    suspend fun deleteTikTokPlan(id: String): Result<TikTokPlansResponse> = runCatching {
        val res = api.tiktokAction(buildJsonObject {
            put("action", "delete"); put("id", id)
        })
        if (!res.ok) throw IllegalStateException(res.error ?: "Could not delete that plan.")
        res
    }

    // --- Batch E: stickers (stickers.html + question-room-worker) ---
    // The shared sticker store: owned emoji stickers, imported images
    // and canvas placements. Placements live in the site canvas's
    // pixel space (reference 900 x 600 on the website); the screen
    // scales them to its own canvas.

    suspend fun stickerState(user: String): Result<StickerStateResponse> = runCatching {
        api.stickerState(user = user)
    }

    /**
     * The sticker actions answer {ok: true, ...} on success; a 200
     * with ok: false is a rejection, not a success — check it the
     * way placeSticker does instead of returning the raw reply.
     */
    private fun requireStickerOk(res: JsonObject, fallback: String): JsonObject {
        if (res["ok"]?.jsonPrimitive?.content != "true") {
            throw IllegalStateException(res["error"]?.jsonPrimitive?.content ?: fallback)
        }
        return res
    }

    suspend fun placeSticker(user: String, kind: String, stickerId: String, x: Double, y: Double): Result<String> = runCatching {
        val res = api.questionRoomPost(buildJsonObject {
            put("action", "sticker-place")
            put("user", user)
            put("placement", buildJsonObject {
                put("stickerId", stickerId)
                put("kind", if (kind == "image") "image" else "emoji")
                put("page", "stickers")
                put("x", x)
                put("y", y)
            })
        })
        if (res["ok"]?.jsonPrimitive?.content != "true") {
            throw IllegalStateException(res["error"]?.jsonPrimitive?.content ?: "Could not place that sticker.")
        }
        res["placementId"]?.jsonPrimitive?.content ?: ""
    }

    suspend fun moveSticker(user: String, placementId: String, x: Double, y: Double, size: Double? = null): Result<Unit> = runCatching {
        requireStickerOk(api.questionRoomPost(buildJsonObject {
            put("action", "sticker-move")
            put("user", user)
            put("placementId", placementId)
            put("x", x)
            put("y", y)
            if (size != null) put("size", size)
        }), "Could not move that sticker.")
    }

    suspend fun removeStickerPlacement(user: String, placementId: String): Result<Unit> = runCatching {
        requireStickerOk(api.questionRoomPost(buildJsonObject {
            put("action", "sticker-remove"); put("user", user); put("placementId", placementId)
        }), "Could not remove that sticker.")
    }

    suspend fun deleteImportedSticker(user: String, stickerId: String): Result<Unit> = runCatching {
        requireStickerOk(api.questionRoomPost(buildJsonObject {
            put("action", "sticker-delete"); put("user", user); put("stickerId", stickerId)
        }), "Could not delete that sticker.")
    }

    suspend fun unlockSticker(user: String, stickerId: String): Result<Unit> = runCatching {
        requireStickerOk(api.questionRoomPost(buildJsonObject {
            put("action", "sticker-unlock"); put("user", user); put("stickerId", stickerId)
        }), "Could not unlock that sticker.")
    }

    suspend fun importSticker(user: String, name: String, dataUrl: String): Result<ImportedSticker> = runCatching {
        val res = try {
            api.questionRoomPost(buildJsonObject {
                put("action", "sticker-import"); put("user", user); put("name", name); put("dataUrl", dataUrl)
            })
        } catch (e: retrofit2.HttpException) {
            // Retrofit throws before the body is ever seen, so a 413
            // arrives as bare "HTTP 413" — the size ladder only steps
            // down on "too large", so translate it here.
            if (e.code() == 413) throw IllegalStateException("That sticker is too large to save.")
            throw e
        }
        if (res["ok"]?.jsonPrimitive?.content != "true") {
            throw IllegalStateException(res["error"]?.jsonPrimitive?.content ?: "Could not save that sticker.")
        }
        val stickerEl = res["sticker"] ?: throw IllegalStateException("Could not save that sticker.")
        siteJson.decodeFromJsonElement(ImportedSticker.serializer(), stickerEl)
    }

    /**
     * Make a whole-photo sticker from image bytes, exactly the way
     * photo-stickers.js does it for 'whole' mode: downscale the
     * longest side through 512 → 384 → 256 → 192, encode as WebP,
     * and import the first size whose data URL fits the server's
     * 350,000-character limit (a 413 from the server drops to the
     * next smaller size). For the background cut-out version of this
     * flow, see [makePhotoStickerCutout].
     */
    suspend fun makeStickerFromImageBytes(user: String, name: String, bytes: ByteArray): Result<ImportedSticker> = runCatching {
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IllegalStateException("That photo could not be read for a sticker.")
        var lastError: Exception? = null
        for (attempt in STICKER_SIZE_STEPS.indices) {
            val maxSide = stickerSizeStepForAttempt(attempt) ?: break
            val (width, height) = stickerDownscaleSize(bitmap.width, bitmap.height, maxSide)
            val scaled = Bitmap.createScaledBitmap(bitmap, width, height, true)
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.WEBP, 85, out)
            if (scaled != bitmap) scaled.recycle()
            val dataUrl = "data:image/webp;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            if (!stickerDataUrlFits(dataUrl) && attempt < STICKER_SIZE_STEPS.size - 1) continue
            val imported = importSticker(user, name, dataUrl)
            if (imported.isSuccess) {
                bitmap.recycle()
                return@runCatching imported.getOrThrow()
            }
            lastError = imported.exceptionOrNull() as? Exception
                ?: IllegalStateException("Could not save that sticker.")
            if (!lastError.message.orEmpty().contains("too large", ignoreCase = true)) break
        }
        bitmap.recycle()
        throw lastError ?: IllegalStateException("That sticker is too large to save.")
    }

    /**
     * Read a gallery photo's bytes through the same-origin
     * /api/sticker-photo proxy (the photo hosts send no CORS headers,
     * so a direct download cannot be decoded the way the browser
     * needs — the proxy reads the bytes server-side, where CORS does
     * not apply).
     */
    private suspend fun fetchGalleryPhotoBytes(photo: GalleryPhoto): ByteArray {
        val url = photo.fullUrl.ifBlank { photo.url }
        if (url.isBlank()) throw IllegalStateException("That photo has no image to turn into a sticker yet.")
        val response = api.stickerPhoto(mapOf("url" to url))
        if (!response.isSuccessful) {
            val detail = runCatching { response.errorBody()?.string() }.getOrNull()
            throw IllegalStateException(detail?.takeIf { it.isNotBlank() } ?: "The photo proxy could not read that photo (HTTP ${response.code()}).")
        }
        return response.body()?.bytes()
            ?: throw IllegalStateException("The photo proxy returned no image.")
    }

    /** Make a whole-photo sticker from a gallery photo. */
    suspend fun makePhotoSticker(user: String, photo: GalleryPhoto): Result<ImportedSticker> = runCatching {
        val bytes = fetchGalleryPhotoBytes(photo)
        makeStickerFromImageBytes(user, stickerNameFor(photo), bytes).getOrThrow()
    }

    /**
     * Make a background cut-out sticker from a gallery photo, the way
     * photo-stickers.js does it for 'cutout' mode: the photo is cut
     * out on-device with ML Kit Subject Segmentation (see
     * logic/Cutout.kt), then encoded preserving transparency and
     * imported through the same size ladder as the whole-photo flow.
     * Throws when the cut-out itself fails — the caller falls back to
     * the whole photo, exactly like the website does.
     */
    suspend fun makePhotoStickerCutout(user: String, photo: GalleryPhoto): Result<ImportedSticker> = runCatching {
        val bytes = fetchGalleryPhotoBytes(photo)
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IllegalStateException("That photo could not be read for a sticker.")
        try {
            val cutout = SubjectCutout.cutout(bitmap).getOrThrow()
            try {
                importTransparentSticker(user, stickerNameFor(photo), cutout).getOrThrow()
            } finally {
                cutout.recycle()
            }
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * Import a transparent bitmap as a sticker, walking the same
     * 512 → 384 → 256 → 192 size ladder as the whole-photo flow.
     * Encoded losslessly (WebP lossless on API 30+, PNG below) so
     * the alpha channel the cut-out made survives — lossy WebP would
     * smear it. The first size whose data URL fits the server's
     * 350,000-character limit wins; a "too large" from the server
     * drops to the next smaller size.
     */
    private suspend fun importTransparentSticker(
        user: String,
        name: String,
        bitmap: Bitmap,
    ): Result<ImportedSticker> = runCatching {
        val encode = cutoutEncodeFor(Build.VERSION.SDK_INT)
        val format = when (encode) {
            CutoutEncode.WEBP_LOSSLESS -> Bitmap.CompressFormat.WEBP_LOSSLESS
            CutoutEncode.PNG -> Bitmap.CompressFormat.PNG
        }
        var lastError: Exception? = null
        for (attempt in STICKER_SIZE_STEPS.indices) {
            val maxSide = stickerSizeStepForAttempt(attempt) ?: break
            val (width, height) = stickerDownscaleSize(bitmap.width, bitmap.height, maxSide)
            val scaled = Bitmap.createScaledBitmap(bitmap, width, height, true)
            val out = ByteArrayOutputStream()
            scaled.compress(format, 100, out)
            if (scaled != bitmap) scaled.recycle()
            val dataUrl = encode.dataUrlPrefix + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            if (!stickerDataUrlFits(dataUrl) && attempt < STICKER_SIZE_STEPS.size - 1) continue
            val imported = importSticker(user, name, dataUrl)
            if (imported.isSuccess) return@runCatching imported.getOrThrow()
            lastError = imported.exceptionOrNull() as? Exception
                ?: IllegalStateException("Could not save that sticker.")
            if (!lastError.message.orEmpty().contains("too large", ignoreCase = true)) break
        }
        throw lastError ?: IllegalStateException("That sticker is too large to save.")
    }

    // --- Batch E: rules & boundaries (rules.html + functions/api/rules.js) ---
    // Two shared lists — rules (things we both agree to do) and
    // boundaries (things we need to feel safe and respected). Add
    // posts {action: "add", section, item: {text}, currentUser, sha};
    // delete posts {action: "delete", section, id, currentUser, sha}.

    suspend fun rules(): Result<RulesResponse> = runCatching {
        api.rules()
    }

    suspend fun addRule(user: String, section: String, text: String, sha: String?): Result<RulesResponse> = runCatching {
        val res = api.rulesAction(buildJsonObject {
            put("action", "add")
            put("section", section)
            put("item", buildJsonObject { put("text", text) })
            put("currentUser", user)
            if (sha != null) put("sha", sha)
        })
        if (!res.ok) throw IllegalStateException(res.error ?: "Failed to save.")
        res
    }

    suspend fun deleteRule(user: String, section: String, id: String, sha: String?): Result<RulesResponse> = runCatching {
        val res = api.rulesAction(buildJsonObject {
            put("action", "delete")
            put("section", section)
            put("id", id)
            put("currentUser", user)
            if (sha != null) put("sha", sha)
        })
        if (!res.ok) throw IllegalStateException(res.error ?: "Failed to delete.")
        res
    }

    // --- Batch C: open-when letters (functions/api/open-when.js) ---

    suspend fun openWhenLetters(): Result<List<OpenWhenLetterApi>> = runCatching {
        val res = api.openWhen()
        if (res.error != null && res.letters.isEmpty()) throw IllegalStateException(res.error)
        res.letters
    }

    suspend fun editOpenWhenLetter(id: String, body: List<String>): Result<List<OpenWhenLetterApi>> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching {
            val res = api.openWhenAction(buildJsonObject {
                put("action", "edit")
                put("user", user)
                put("id", id)
                put("body", buildJsonArray { body.forEach { add(it) } })
            })
            if (res.error != null) throw IllegalStateException(res.error)
            res.letters
        }
    }

    // --- Batch C: messages / notes (functions/api/notes.js) ---

    suspend fun notes(): Result<NotesResponse> = runCatching {
        api.notes().also { runCatching { offlineStore.saveCachedNotes(it.notes) } }
    }

    suspend fun addNote(title: String, body: String, author: String, sha: String?): Result<NotesResponse> {
        return runCatching {
            val res = withServerError {
                api.notesAction(buildJsonObject {
                    put("note", buildJsonObject {
                        put("id", "${System.currentTimeMillis()}-${(0..999999).random()}")
                        put("title", title)
                        put("body", body)
                        put("date", java.time.Instant.now().toString())
                        put("author", author)
                    })
                    if (sha != null) put("sha", sha)
                })
            }
            if (res.error != null) throw IllegalStateException(res.error)
            // The note already saved: if only the refetch fails,
            // report the cached notes as a success instead of
            // failing and inviting a retry that would save a
            // duplicate. notes() refreshes the cache on success.
            notes().getOrElse { refetchError ->
                val cached = offlineStore.loadCachedNotes() ?: throw refetchError
                NotesResponse(notes = cached)
            }
        }
    }

    suspend fun editNote(id: String, title: String, body: String, sha: String?): Result<NotesResponse> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching {
            val res = withServerError {
                api.notesAction(buildJsonObject {
                    put("action", "edit")
                    put("id", id)
                    put("note", buildJsonObject { put("title", title); put("body", body) })
                    put("currentUser", user)
                    if (sha != null) put("sha", sha)
                })
            }
            if (res.error != null) throw IllegalStateException(res.error)
            api.notes()
        }
    }

    suspend fun deleteNote(note: Note, sha: String?): Result<NotesResponse> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching {
            val res = withServerError {
                api.notesAction(buildJsonObject {
                    put("action", "delete")
                    put("id", note.id)
                    put("note", siteJson.encodeToJsonElement(Note.serializer(), note))
                    put("currentUser", user)
                    if (sha != null) put("sha", sha)
                })
            }
            if (res.error != null) throw IllegalStateException(res.error)
            api.notes()
        }
    }

    suspend fun setNoteLock(note: Note, lock: Boolean, sha: String?): Result<NotesResponse> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching {
            val res = withServerError {
                api.notesAction(buildJsonObject {
                    put("action", if (lock) "lock" else "unlock")
                    put("id", note.id)
                    put("currentUser", user)
                    if (sha != null) put("sha", sha)
                })
            }
            if (res.error != null) throw IllegalStateException(res.error)
            api.notes()
        }
    }

    // --- Batch C: quiet days / apart (functions/api/apart.js) ---

    suspend fun apart(): Result<ApartResponse> = runCatching { api.apart() }

    suspend fun addApart(from: String, until: String, note: String, sha: String?): Result<ApartResponse> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching {
            val res = withServerError {
                api.apartAction(buildJsonObject {
                    put("entry", buildJsonObject {
                        put("from", from); put("until", until); put("note", note); put("author", user)
                    })
                    if (sha != null) put("sha", sha)
                })
            }
            if (!res.ok && res.error != null) throw IllegalStateException(res.error)
            res
        }
    }

    suspend fun deleteApart(id: String, sha: String?): Result<ApartResponse> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching {
            val res = withServerError {
                api.apartAction(buildJsonObject {
                    put("action", "delete"); put("id", id); put("currentUser", user)
                    if (sha != null) put("sha", sha)
                })
            }
            if (!res.ok && res.error != null) throw IllegalStateException(res.error)
            res
        }
    }

    // --- Batch C: bathroom tracker (question-room-worker) ---
    // The worker answers a flip with the updated state and/or the new
    // event; like the calendar, the app refetches after a write so what
    // it shows is always the server's record.

    suspend fun bathroom(): Result<BathroomResponse> {
        return try {
            val res = api.bathroom()
            // The cache write encodes the whole response: keep it
            // off the main thread, where the screens call this from.
            withContext(Dispatchers.IO) { offlineStore.saveCachedBathroom(res) }
            Result.success(res)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Flip a bathroom check-in, queuing it when offline. The queue
     * stores the DESIRED state, not a toggle, so two taps offline
     * collapse to one final state. The worker no-ops when the state
     * already matches, so replaying a queued flip after the other
     * person already flipped the same way is harmless.
     */
    suspend fun saveBathroomCheckIn(active: Boolean): Result<BathroomWriteResult> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        val flippedAt = System.currentTimeMillis()
        return try {
            val data = postBathroomState(user, active)
            offlineStore.saveCachedBathroom(data)
            // A queued desired state from before this flip is stale
            // now: a later flush replaying it would override this
            // newer online state (and the partner's newer flips)
            // with the old one. Only ops created before the flip go;
            // anything queued during it is newer and stays.
            offlineSyncMutex.withLock {
                removeQueuedOpsLocked { op ->
                    op.kind == QUEUE_KIND_BATHROOM_STATE && op.user == user && op.createdAt < flippedAt
                }
            }
            refreshPendingCount()
            Result.success(BathroomWriteResult(data, queued = false))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isNetworkError(e)) return Result.failure(e)
            val op = QueuedOp(
                id = UUID.randomUUID().toString(),
                kind = QUEUE_KIND_BATHROOM_STATE,
                user = user,
                active = active,
                createdAt = System.currentTimeMillis(),
            )
            offlineSyncMutex.withLock {
                offlineStore.saveQueue(enqueueOp(offlineStore.loadQueue(), op))
            }
            refreshPendingCount()
            val data = applyBathroomStateToCache(
                offlineStore.loadCachedBathroom(), user, active, Instant.now().toString(),
            )
            offlineStore.saveCachedBathroom(data)
            Result.success(BathroomWriteResult(data, queued = true))
        }
    }

    /** The raw bathroom flip, shared by the screen and the flush. */
    private suspend fun postBathroomState(user: String, active: Boolean): BathroomResponse {
        val res = api.questionRoomPost(buildJsonObject {
            put("action", "bathroom"); put("user", user); put("active", active)
        })
        if (res["error"] != null) throw WorkerErrorException(res["error"]!!.jsonPrimitive.content)
        // Only the POST decides whether this flip is queued: the
        // flip already landed, so a failed refetch must not queue a
        // replay that could override the partner's newer flip.
        // Return the cached state with the flip applied instead.
        return try {
            api.bathroom()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            applyBathroomStateToCache(offlineStore.loadCachedBathroom(), user, active, Instant.now().toString())
        }
    }

    /**
     * Flush the bathroom/mood outbox, in order. Holds the queue mutex
     * for the whole flush, so nothing can enqueue mid-flush and be
     * erased by a stale snapshot: each op is removed by its own id
     * from a freshly loaded queue the moment it lands (or is dropped
     * as a definite rejection), so a cancelled or killed flush never
     * replays a mood already sent. A temporary failure (no connection,
     * a 5xx, a timeout) stops the flush and keeps the op — only known
     * permanent rejections (HTTP 400/422, worker error replies) are
     * dropped, so one bad op can never block the queue forever and a
     * shaky connection never eats a good one. When the queue empties,
     * the mood entries and bathroom state are refetched — the server
     * is the source of truth, and the refetch also picks up anything
     * the other person did while we were offline.
     */
    suspend fun syncOfflineQueue(): OfflineSyncResult = offlineSyncMutex.withLock {
        val stored = offlineStore.loadQueue()
        val ops = collapseOps(stored)
        // collapseOps can discard ops (an older bathroom state, a log
        // cancelled by a later delete): drop those ids from the stored
        // queue now, from a freshly loaded copy.
        val discardedIds = stored.map { it.id }.toSet() - ops.map { it.id }.toSet()
        if (discardedIds.isNotEmpty()) {
            removeQueuedOpsLocked { it.id in discardedIds }
        }
        var synced = 0
        var dropped = 0
        for (op in ops) {
            try {
                when (op.kind) {
                    QUEUE_KIND_MOOD_LOG -> postMoodLog(op.user, op.date, op.mood, op.intensity, op.note, op.entryId)
                    QUEUE_KIND_MOOD_DELETE -> postMoodDelete(op.user, op.date, op.entryId)
                    QUEUE_KIND_BATHROOM_STATE -> postBathroomState(op.user, op.active)
                    else -> Unit
                }
                synced++
                removeQueuedOpsLocked { it.id == op.id }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isPermanentQueueRejection(e)) {
                    dropped++
                    removeQueuedOpsLocked { it.id == op.id }
                } else {
                    break
                }
            }
        }
        val remaining = offlineStore.loadQueue()
        refreshPendingCount()
        if (remaining.isEmpty() && synced > 0) {
            for (u in ops.map { it.user }.distinct()) {
                try {
                    moodEntries(u)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // A failed refetch leaves the last-known entries in place.
                }
            }
            try {
                bathroom()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // A failed refetch leaves the last-known check-ins in place.
            }
        }
        OfflineSyncResult(synced = synced, dropped = dropped, remaining = remaining.size)
    }

    suspend fun addBathroomHistorySession(startAt: String, returnAt: String?): Result<BathroomResponse> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return try {
            val res = api.questionRoomPost(buildJsonObject {
                put("action", "bathroom-history-session")
                put("user", user)
                put("startAt", startAt)
                put("returnAt", returnAt ?: "")
            })
            if (res["error"] != null) throw WorkerErrorException(res["error"]!!.jsonPrimitive.content)
            // The session already saved: if only the refetch fails,
            // report the cached bathroom state as a success instead
            // of failing and inviting a retry that would save a
            // duplicate. bathroom() refreshes the cache on success.
            Result.success(
                bathroom().getOrElse { refetchError ->
                    offlineStore.loadCachedBathroom() ?: throw refetchError
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: retrofit2.HttpException) {
            // A worker 400 used to surface as the bare "HTTP 400":
            // show the worker's own error instead, or a plain
            // fallback when it has none.
            Result.failure(
                WorkerErrorException(
                    serverErrorMessage(e) ?: "That break couldn't be saved — check the times and try again."
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- Batch C: vault (functions/api/vault.js) ---
    // The blob is opaque; the repository just carries it. Encryption
    // happens in the screen via logic/VaultCrypto.kt.

    suspend fun vaultBlob(): Result<JsonObject?> = runCatching {
        val res = api.vault()
        if (res.error != null) throw IllegalStateException(res.error)
        res.vault
    }

    suspend fun saveVaultBlob(blob: JsonObject): Result<Unit> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching {
            val res = api.vaultAction(buildJsonObject {
                put("action", "save"); put("vault", blob); put("updatedBy", user)
            })
            if (res.error != null) throw IllegalStateException(res.error)
        }
    }

    suspend fun eraseVault(): Result<Unit> = runCatching {
        val res = api.vaultAction(buildJsonObject { put("action", "erase") })
        if (res.error != null) throw IllegalStateException(res.error)
    }

    // --- Batch C: question night (question-night.html) ---

    suspend fun questionNightMeta(user: String): Result<QuestionNightMeta> = runCatching {
        val res = api.questionNightMeta(user = user)
        if (res.error != null && res.questionItems.isEmpty()) throw IllegalStateException(res.error)
        res
    }

    suspend fun questionNightHistory(): Result<QuestionNightHistoryResponse> = runCatching {
        api.questionNightHistory()
    }

    suspend fun questionNightQuestions(sessionDate: String): Result<QuestionNightQuestionsResponse> = runCatching {
        // 423 when the room isn't open yet — surface the worker's
        // "We both need to be online and ready first", not "HTTP 423".
        withServerError { api.questionNightQuestions(sessionDate = sessionDate) }
    }

    suspend fun addQuestionNightQuestion(body: String): Result<Unit> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching {
            val res = api.questionRoomPost(buildJsonObject {
                put("action", "add"); put("question", body); put("author", user)
            })
            if (res["error"] != null) throw IllegalStateException(res["error"]!!.jsonPrimitive.content)
        }
    }

    suspend fun deleteQuestionNightQuestion(id: String): Result<Unit> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching {
            val res = api.questionRoomPost(buildJsonObject {
                put("action", "delete"); put("id", id); put("author", user)
            })
            if (res["error"] != null) throw IllegalStateException(res["error"]!!.jsonPrimitive.content)
        }
    }

    suspend fun drawQuestionNight(sessionDate: String): Result<Unit> {
        return runCatching {
            val res = api.questionRoomPost(buildJsonObject {
                put("action", "draw"); put("sessionDate", sessionDate)
            })
            if (res["error"] != null) throw IllegalStateException(res["error"]!!.jsonPrimitive.content)
        }
    }

    suspend fun answerQuestionNight(sessionDate: String, questionId: String, response: String): Result<Unit> {
        val user = requireUser() ?: return Result.failure(IllegalStateException("Sign in first."))
        return runCatching {
            val res = api.questionRoomPost(buildJsonObject {
                put("action", "answer")
                put("sessionDate", sessionDate)
                put("questionId", questionId)
                put("author", user)
                put("response", response)
            })
            if (res["error"] != null) throw IllegalStateException(res["error"]!!.jsonPrimitive.content)
        }
    }

    // --- Batch A (parity): site-wide notifications (functions/api/notifications.js) ---
    // GET ?user=… returns the recipient's items newest first. A failed
    // fetch is the caller's problem to swallow quietly — the bell keeps
    // its last state and never shows an error (see NotificationBell).

    suspend fun notifications(user: String): Result<NotificationsResponse> = runCatching {
        val res = api.notifications(user)
        if (res.error != null && res.items.isEmpty()) throw IllegalStateException(res.error)
        res
    }

    suspend fun markNotificationRead(id: String, user: String): Result<Unit> = runCatching {
        val res = api.notificationAction(buildJsonObject {
            put("action", "read"); put("id", id); put("user", user)
        })
        if (!res.ok) throw IllegalStateException(res.error ?: "Could not mark that notification read.")
    }

    suspend fun markAllNotificationsRead(user: String): Result<Int> = runCatching {
        val res = api.notificationAction(buildJsonObject {
            put("action", "read-all"); put("user", user)
        })
        if (!res.ok) throw IllegalStateException(res.error ?: "Could not mark notifications read.")
        res.read ?: 0
    }

    suspend fun removeNotification(id: String, user: String): Result<Unit> = runCatching {
        val res = api.notificationAction(buildJsonObject {
            put("action", "remove"); put("id", id); put("user", user)
        })
        if (!res.ok) throw IllegalStateException(res.error ?: "Could not remove that notification.")
    }

    /**
     * Send a notification to the other person (assets/js/notifications.js
     * sendNotification). Throws when the send fails — the calling feature
     * decides what that means (a hug already sent stays sent even if its
     * notification is lost).
     */
    suspend fun sendNotification(
        kind: String,
        from: String,
        to: String,
        title: String,
        body: String,
        link: String,
    ): Result<NotificationItem> = runCatching {
        val res = api.notificationAction(buildJsonObject {
            put("action", "create")
            put("kind", kind)
            put("from", from)
            put("to", to)
            put("title", title)
            put("body", body)
            put("link", link)
        })
        if (!res.ok || res.item == null) {
            throw IllegalStateException(res.error ?: "Could not send that notification.")
        }
        res.item
    }

    // --- Batch A (parity): send a hug (functions/api/hugs.js) ---
    // GET returns {totalHugs, log}. A hug POST is unlimited and free.
    // On API failure the screen shows an error + Try again — no silent
    // per-device demo mode, unlike the website's preview fallback.

    suspend fun hugs(): Result<HugsResponse> = runCatching {
        val res = api.hugs()
        if (res.error != null && res.log.isEmpty()) throw IllegalStateException(res.error)
        res
    }

    /**
     * Send a hug, then best-effort tell the other person through the
     * site-wide notifications — exactly like assets/js/hugs.js does.
     * A notification failure is swallowed: a hug already sent stays
     * sent even if its notification is lost.
     */
    suspend fun sendHug(user: String): Result<HugsResponse> {
        val other = if (user == "Luke") "Charlotte" else "Luke"
        return runCatching {
            val res = api.hugAction(buildJsonObject {
                put("action", "hug"); put("user", user)
            })
            if (res.error != null) throw IllegalStateException(res.error)
            runCatching {
                sendNotification(
                    kind = "hug",
                    from = user,
                    to = other,
                    title = "$user sent you a hug 🤗",
                    body = "Tap to open hugs and hug them back.",
                    link = "hugs.html",
                )
            }
            res
        }
    }

    // --- Batch C (parity): wish upon a star (functions/api/wishes.js) ---
    // GET → {items, sha}. POST add/grant/ungrant/remove answers
    // {ok, sha, items, ...}. Unknown id → 404 "Wish not found",
    // unknown action → 400 — the plain server message is kept (see
    // wishErrorMessage) instead of a bare HTTP status. Wishes do NOT
    // send notifications — the website doesn't either.

    suspend fun wishes(): Result<WishesResponse> = runCatching {
        val response = api.wishes()
        if (!response.isSuccessful) throw IllegalStateException(wishErrorMessage(response))
        response.body() ?: throw IllegalStateException("Could not load wishes.")
        // Let cancellation propagate instead of wrapping it in a failed
        // Result: the screens catch it to stop writing state after
        // disposal. (Most other repository calls still swallow it —
        // out of scope for this batch.)
    }.onFailure { if (it is CancellationException) throw it }

    suspend fun addWish(text: String, addedBy: String): Result<WishActionResponse> =
        wishPost(buildJsonObject {
            put("action", "add"); put("text", text); put("addedBy", addedBy)
        })

    suspend fun grantWish(id: String, grantedBy: String): Result<WishActionResponse> =
        wishPost(buildJsonObject {
            put("action", "grant"); put("id", id); put("grantedBy", grantedBy)
        })

    suspend fun ungrantWish(id: String): Result<WishActionResponse> =
        wishPost(buildJsonObject {
            put("action", "ungrant"); put("id", id)
        })

    suspend fun removeWish(id: String): Result<WishActionResponse> =
        wishPost(buildJsonObject {
            put("action", "remove"); put("id", id)
        })

    private suspend fun wishPost(body: JsonObject): Result<WishActionResponse> = runCatching {
        val response = api.wishAction(body)
        if (!response.isSuccessful) throw IllegalStateException(wishErrorMessage(response))
        val res = response.body() ?: throw IllegalStateException("Could not save that wish.")
        if (!res.ok) throw IllegalStateException(res.error ?: "Could not save that wish.")
        res
        // See wishes(): let cancellation propagate.
    }.onFailure { if (it is CancellationException) throw it }

    /**
     * The server's plain error from a non-2xx wishes response
     * ("Wish not found", "Make a wish first", ...), falling back to
     * the HTTP status when the body carries no message.
     */
    private fun wishErrorMessage(response: retrofit2.Response<*>): String {
        val text = runCatching { response.errorBody()?.string() }.getOrNull().orEmpty()
        val parsed = runCatching {
            siteJson.parseToJsonElement(text).jsonObject["error"]?.jsonPrimitive?.content
        }.getOrNull()
        return parsed?.takeIf { it.isNotBlank() } ?: "HTTP ${response.code()}"
    }

    /**
     * Same as [wishErrorMessage] for the newer GitHub-JSON features
     * (sweet dreams, date bingo, photo hunt, love coupons): the
     * server's plain error from a non-2xx response, falling back to
     * the HTTP status when the body carries no message.
     */
    private fun plainApiErrorMessage(response: retrofit2.Response<*>): String {
        val text = runCatching { response.errorBody()?.string() }.getOrNull().orEmpty()
        val parsed = runCatching {
            siteJson.parseToJsonElement(text).jsonObject["error"]?.jsonPrimitive?.content
        }.getOrNull()
        return parsed?.takeIf { it.isNotBlank() } ?: "HTTP ${response.code()}"
    }

    // --- Sweet dreams (functions/api/sweet-dreams.js) ---
    // GET → {dreams, sha}. POST add {text, feeling, by} → {ok, sha,
    // dreams, id, dream}; remove {id, by} → {ok, sha, dreams, id}.
    // Only the dreamer can remove their own dream (enforced by the
    // server against the name sent; the plain message is kept).

    suspend fun sweetDreams(): Result<SweetDreamsResponse> = runCatching {
        val response = api.sweetDreams()
        if (!response.isSuccessful) throw IllegalStateException(plainApiErrorMessage(response))
        response.body() ?: throw IllegalStateException("Could not load dreams.")
        // Let cancellation propagate instead of wrapping it in a failed
        // Result: the screens catch it to stop writing state after
        // disposal.
    }.onFailure { if (it is CancellationException) throw it }

    suspend fun addDream(text: String, feeling: String, by: String): Result<SweetDreamActionResponse> =
        sweetDreamPost(buildJsonObject {
            put("action", "add"); put("text", text); put("feeling", feeling); put("by", by)
        })

    suspend fun removeDream(id: String, by: String): Result<SweetDreamActionResponse> =
        sweetDreamPost(buildJsonObject {
            put("action", "remove"); put("id", id); put("by", by)
        })

    private suspend fun sweetDreamPost(body: JsonObject): Result<SweetDreamActionResponse> = runCatching {
        val response = api.sweetDreamAction(body)
        if (!response.isSuccessful) throw IllegalStateException(plainApiErrorMessage(response))
        val res = response.body() ?: throw IllegalStateException("Could not save that dream.")
        if (!res.ok) throw IllegalStateException(res.error ?: "Could not save that dream.")
        res
        // See sweetDreams(): let cancellation propagate.
    }.onFailure { if (it is CancellationException) throw it }

    // --- Date bingo (functions/api/date-bingo.js) ---
    // GET → {card, claimed, cardsPlayed, sha}. POST tick / untick /
    // new-card → {ok, cardsPlayed, sha, card, claimed, newLines}.
    // Every write sends the cardsPlayed the screen is showing, so
    // a tap never lands on a square from a newer card the partner
    // dealt meanwhile — a stale card is refused with 409 and the
    // screen reloads. A finished line is claimed by the server and
    // pays 5 tokens per line, awarded by the screen via
    // playful-award (see awardTokens) for the lines the tick
    // completed.

    suspend fun dateBingo(): Result<DateBingoResponse> = runCatching {
        val response = api.dateBingo()
        if (!response.isSuccessful) throw IllegalStateException(plainApiErrorMessage(response))
        response.body() ?: throw IllegalStateException("Could not load the bingo card.")
    }.onFailure { if (it is CancellationException) throw it }

    suspend fun bingoTick(index: Int, by: String, cardsPlayed: Int): Result<DateBingoActionResponse> =
        bingoPost(buildJsonObject {
            put("action", "tick"); put("index", index); put("by", by); put("cardsPlayed", cardsPlayed)
        })

    suspend fun bingoUntick(index: Int, by: String, cardsPlayed: Int): Result<DateBingoActionResponse> =
        bingoPost(buildJsonObject {
            put("action", "untick"); put("index", index); put("by", by); put("cardsPlayed", cardsPlayed)
        })

    suspend fun bingoNewCard(by: String, cardsPlayed: Int): Result<DateBingoActionResponse> =
        bingoPost(buildJsonObject {
            put("action", "new-card"); put("by", by); put("cardsPlayed", cardsPlayed)
        })

    private suspend fun bingoPost(body: JsonObject): Result<DateBingoActionResponse> = runCatching {
        val response = api.dateBingoAction(body)
        if (!response.isSuccessful) throw IllegalStateException(plainApiErrorMessage(response))
        val res = response.body() ?: throw IllegalStateException("Could not save that square.")
        if (!res.ok) throw IllegalStateException(res.error ?: "Could not save that square.")
        res
        // See dateBingo(): let cancellation propagate.
    }.onFailure { if (it is CancellationException) throw it }

    // --- Photo hunt (functions/api/photo-hunt.js) ---
    // GET → {missions, doneCount, allDone, sha}. POST tick / untick
    // {id, by} → {ok, sha, missions, allDone}. Only the person who
    // ticked a mission can untick it — the server enforces it and
    // the screen hides the other person's ticks from unticking too.

    suspend fun photoHunt(): Result<PhotoHuntResponse> = runCatching {
        val response = api.photoHunt()
        if (!response.isSuccessful) throw IllegalStateException(plainApiErrorMessage(response))
        response.body() ?: throw IllegalStateException("Could not load the photo hunt.")
    }.onFailure { if (it is CancellationException) throw it }

    suspend fun huntTick(id: String, by: String): Result<PhotoHuntActionResponse> =
        huntPost(buildJsonObject { put("action", "tick"); put("id", id); put("by", by) })

    suspend fun huntUntick(id: String, by: String): Result<PhotoHuntActionResponse> =
        huntPost(buildJsonObject { put("action", "untick"); put("id", id); put("by", by) })

    private suspend fun huntPost(body: JsonObject): Result<PhotoHuntActionResponse> = runCatching {
        val response = api.photoHuntAction(body)
        if (!response.isSuccessful) throw IllegalStateException(plainApiErrorMessage(response))
        val res = response.body() ?: throw IllegalStateException("Could not save that mission.")
        if (!res.ok) throw IllegalStateException(res.error ?: "Could not save that mission.")
        res
        // See photoHunt(): let cancellation propagate.
    }.onFailure { if (it is CancellationException) throw it }

    // --- Love coupons (functions/api/love-coupons.js) ---
    // GET → {coupons, activeCount, redeemedCount, sha}. POST add /
    // redeem / remove → {ok, sha, coupons}. Only the other person
    // can redeem a coupon; only the giver can take it back while it
    // is unused — the server enforces both, and the screen only
    // shows the buttons to the person who may use them.

    suspend fun loveCoupons(): Result<LoveCouponsResponse> = runCatching {
        val response = api.loveCoupons()
        if (!response.isSuccessful) throw IllegalStateException(plainApiErrorMessage(response))
        response.body() ?: throw IllegalStateException("Could not load the coupon book.")
    }.onFailure { if (it is CancellationException) throw it }

    suspend fun addCoupon(from: String, title: String, note: String, emoji: String): Result<LoveCouponActionResponse> =
        couponPost(buildJsonObject {
            put("action", "add"); put("from", from); put("title", title); put("note", note); put("emoji", emoji)
        })

    suspend fun redeemCoupon(id: String, by: String): Result<LoveCouponActionResponse> =
        couponPost(buildJsonObject { put("action", "redeem"); put("id", id); put("by", by) })

    suspend fun removeCoupon(id: String, by: String): Result<LoveCouponActionResponse> =
        couponPost(buildJsonObject { put("action", "remove"); put("id", id); put("by", by) })

    private suspend fun couponPost(body: JsonObject): Result<LoveCouponActionResponse> = runCatching {
        val response = api.loveCouponAction(body)
        if (!response.isSuccessful) throw IllegalStateException(plainApiErrorMessage(response))
        val res = response.body() ?: throw IllegalStateException("Could not save that coupon.")
        if (!res.ok) throw IllegalStateException(res.error ?: "Could not save that coupon.")
        res
        // See loveCoupons(): let cancellation propagate.
    }.onFailure { if (it is CancellationException) throw it }

    private fun requireUser(): String? = sessionStore.user?.takeIf { it.isNotBlank() }
}

data class ResolvedPhoto(
    val photo: GalleryPhoto,
    val thumbUrl: String,
    val fullUrl: String,
)

/** The event object a drag-move sends: same event, new date (see moveCalendarEvent). */
fun moveCalendarEventBody(ev: CalendarEvent, author: String): kotlinx.serialization.json.JsonObject =
    calendarEventBody(
        title = ev.title,
        startTime = ev.startTime,
        endTime = ev.endTime,
        details = ev.time,
        forPerson = ev.forPerson ?: "both",
        author = author,
    )

/**
 * Whether an event can be dragged (calendar.html: only real stored
 * events — yearly special dates and quiet days are not draggable).
 * Events without a server id cannot be moved either: the site's drop
 * handler bails when payload.id is empty.
 */
fun dragMoveAllowed(ev: CalendarEvent): Boolean =
    ev.id != null && !ev.specialDate && !ev.quietDay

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
