package com.charlotte.luke.nativeapp.logic

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * YouTube video upload (assets/js/gallery-videos.js): the browser flow
 * the native uploader mirrors — a resumable upload to the YouTube Data
 * API with 16 MB chunks, a 308 resume with a Range header, and up to
 * 3 recoveries. Everything here is pure: no network, no Android, so
 * the unit tests can cover the exact bytes the upload sends.
 */

// The scopes a minted token must carry before Google will accept a
// YouTube upload. The shared server connection asks for these since
// the youtube-upload-scope site change; older Photos-only tokens
// fail this check and the upload screen says so plainly.
const val YOUTUBE_UPLOAD_SCOPE = "https://www.googleapis.com/auth/youtube.upload"
const val YOUTUBE_READONLY_SCOPE = "https://www.googleapis.com/auth/youtube.readonly"

// Our shared YouTube channel. The site checks the channel handle
// before uploading (gallery-videos.js) and warns when it is not
// this one, so a video never lands on a personal channel by mistake.
const val EXPECTED_YOUTUBE_CHANNEL_HANDLE = "secretdino.ll27"

// The site uploads in 16 MB chunks (gallery-videos.js).
const val YOUTUBE_UPLOAD_CHUNK_BYTES = 16 * 1024 * 1024

// How many times a broken chunk is retried before the upload gives
// up, mirroring the site.
const val YOUTUBE_UPLOAD_MAX_RECOVERIES = 3

/** True when a space-separated granted scope string covers YouTube upload. */
fun hasYoutubeUploadScope(scope: String): Boolean {
    val granted = scope.split(' ').filter { it.isNotBlank() }
    return granted.contains(YOUTUBE_UPLOAD_SCOPE) && granted.contains(YOUTUBE_READONLY_SCOPE)
}

/**
 * The metadata the resumable upload starts with: the video's title
 * and description, category 22 (People & Blogs, like the site), as an
 * unlisted video that is not made for kids.
 */
fun youtubeUploadMetadataJson(title: String, description: String): String =
    buildJsonObject {
        put("snippet", buildJsonObject {
            put("title", title)
            put("description", description)
            put("categoryId", "22")
        })
        put("status", buildJsonObject {
            put("privacyStatus", "unlisted")
            put("selfDeclaredMadeForKids", false)
        })
    }.toString()

/** The Content-Range header for one chunk: bytes offset..end-1 of total. */
fun youtubeContentRange(offset: Long, endExclusive: Long, total: Long): String =
    "bytes $offset-${endExclusive - 1}/$total"

/** The Content-Range header for asking YouTube where a broken upload got to. */
fun youtubeResumeRange(total: Long): String = "bytes */$total"

/**
 * Reads a resume answer's Range header ("bytes=0-123") and returns
 * the next byte to send (124), or null when YouTube has nothing yet
 * or the header is not shaped like that — then the upload restarts
 * from the beginning. Mirrors the site's /bytes=0-(\d+)/ match.
 */
fun parseResumeOffset(rangeHeader: String?): Long? {
    if (rangeHeader.isNullOrBlank()) return null
    val match = Regex("bytes=0-(\\d+)", RegexOption.IGNORE_CASE).find(rangeHeader.trim())
    val last = match?.groupValues?.getOrNull(1)?.toLongOrNull() ?: return null
    return last + 1
}

/** True when a channel handle is our shared channel (case-insensitive). */
fun isExpectedYoutubeChannel(handle: String?): Boolean =
    handle?.lowercase()?.contains(EXPECTED_YOUTUBE_CHANNEL_HANDLE) == true

/** A YouTube video ID is 11 URL-safe characters. Mirrors the server's check. */
fun isValidYoutubeVideoId(id: String): Boolean =
    Regex("^[A-Za-z0-9_-]{11}$").matches(id)

/**
 * The video ID from a finished upload's answer, or null when the
 * answer has none or it is not shaped like a video ID.
 */
fun parseYoutubeUploadVideoId(body: String): String? {
    return try {
        val id = kotlinx.serialization.json.Json.parseToJsonElement(body)
            .jsonObject["id"]?.jsonPrimitive?.content
        id?.takeIf { isValidYoutubeVideoId(it) }
    } catch (_: Exception) {
        null
    }
}

/**
 * Google's error message from an API answer ({error: {message}}),
 * or the fallback when the answer has none — so a failed upload
 * explains itself in plain words instead of showing raw JSON.
 */
fun youtubeApiErrorMessage(body: String, fallback: String): String {
    return try {
        kotlinx.serialization.json.Json.parseToJsonElement(body)
            .jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
            ?.takeIf { it.isNotBlank() } ?: fallback
    } catch (_: Exception) {
        fallback
    }
}

/**
 * The title the site prefills from a picked file: the name without
 * its extension, at most 100 characters.
 */
fun videoTitleFromFileName(name: String): String {
    val withoutExtension = name.substringBeforeLast('.', name).ifBlank { name }
    return withoutExtension.take(100)
}
