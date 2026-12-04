package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.siteJson
import com.charlotte.luke.nativeapp.logic.YOUTUBE_UPLOAD_CHUNK_BYTES
import com.charlotte.luke.nativeapp.logic.hasYoutubeUploadScope
import com.charlotte.luke.nativeapp.logic.isExpectedYoutubeChannel
import com.charlotte.luke.nativeapp.logic.isValidYoutubeVideoId
import com.charlotte.luke.nativeapp.logic.parseResumeOffset
import com.charlotte.luke.nativeapp.logic.parseYoutubeUploadVideoId
import com.charlotte.luke.nativeapp.logic.videoTitleFromFileName
import com.charlotte.luke.nativeapp.logic.youtubeApiErrorMessage
import com.charlotte.luke.nativeapp.logic.youtubeContentRange
import com.charlotte.luke.nativeapp.logic.youtubeResumeRange
import com.charlotte.luke.nativeapp.logic.youtubeUploadMetadataJson
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YoutubeUploadTest {

    // ---- Resumable upload metadata (gallery-videos.js beginUpload) ----

    @Test
    fun metadataJsonMatchesTheSiteUpload() {
        val json = siteJson.parseToJsonElement(
            youtubeUploadMetadataJson("Our trip", "At the beach"),
        ).jsonObject
        val snippet = json["snippet"]!!.jsonObject
        assertEquals("Our trip", snippet["title"]!!.jsonPrimitive.content)
        assertEquals("At the beach", snippet["description"]!!.jsonPrimitive.content)
        assertEquals("22", snippet["categoryId"]!!.jsonPrimitive.content)
        val status = json["status"]!!.jsonObject
        assertEquals("unlisted", status["privacyStatus"]!!.jsonPrimitive.content)
        assertEquals(false, status["selfDeclaredMadeForKids"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun metadataJsonEscapesQuotesAndNewlines() {
        val json = siteJson.parseToJsonElement(
            youtubeUploadMetadataJson("A \"quoted\" title", "line one\nline two"),
        ).jsonObject
        assertEquals("A \"quoted\" title", json["snippet"]!!.jsonObject["title"]!!.jsonPrimitive.content)
        assertEquals("line one\nline two", json["snippet"]!!.jsonObject["description"]!!.jsonPrimitive.content)
    }

    // ---- Chunking (16 MB chunks, like the site) ----

    @Test
    fun chunkSizeIsSixteenMegabytes() {
        assertEquals(16 * 1024 * 1024, YOUTUBE_UPLOAD_CHUNK_BYTES)
    }

    @Test
    fun contentRangeCoversOneChunk() {
        assertEquals("bytes 0-16777215/104857600", youtubeContentRange(0, 16 * 1024 * 1024, 100 * 1024 * 1024))
        assertEquals("bytes 16777216-33554431/104857600", youtubeContentRange(16 * 1024 * 1024, 32 * 1024 * 1024, 100 * 1024 * 1024))
    }

    @Test
    fun contentRangeHandlesALastPartialChunk() {
        assertEquals("bytes 100-149/150", youtubeContentRange(100, 150, 150))
        assertEquals("bytes 0-149/150", youtubeContentRange(0, 150, 150))
    }

    @Test
    fun resumeRangeAsksForTheWholeFile() {
        assertEquals("bytes */150", youtubeResumeRange(150))
    }

    @Test
    fun resumeOffsetParsesTheRangeHeader() {
        assertEquals(124L, parseResumeOffset("bytes=0-123"))
        assertEquals(1L, parseResumeOffset("bytes=0-0"))
        assertEquals(6L, parseResumeOffset("Bytes=0-5"))
        assertNull(parseResumeOffset(null))
        assertNull(parseResumeOffset(""))
        assertNull(parseResumeOffset("bytes=0-abc"))
        assertNull(parseResumeOffset("bytes 0-123"))
    }

    // ---- Scope gate (the minted token must carry YouTube upload) ----

    @Test
    fun scopeCheckNeedsBothYoutubeScopes() {
        val full = "https://www.googleapis.com/auth/photoslibrary.appendonly " +
            "https://www.googleapis.com/auth/photoslibrary.readonly.appcreateddata " +
            "https://www.googleapis.com/auth/youtube.upload " +
            "https://www.googleapis.com/auth/youtube.readonly"
        assertTrue(hasYoutubeUploadScope(full))
        assertFalse(hasYoutubeUploadScope("https://www.googleapis.com/auth/photoslibrary.appendonly https://www.googleapis.com/auth/photoslibrary.readonly.appcreateddata"))
        assertFalse(hasYoutubeUploadScope("https://www.googleapis.com/auth/youtube.upload"))
        assertFalse(hasYoutubeUploadScope(""))
    }

    // ---- Channel check (must be our shared channel) ----

    @Test
    fun channelHandleMatchesOurSharedChannel() {
        assertTrue(isExpectedYoutubeChannel("@secretdino.ll27"))
        assertTrue(isExpectedYoutubeChannel("secretdino.ll27"))
        assertTrue(isExpectedYoutubeChannel("@SecretDino.LL27"))
        assertFalse(isExpectedYoutubeChannel("@someone-else"))
        assertFalse(isExpectedYoutubeChannel(null))
        assertFalse(isExpectedYoutubeChannel(""))
    }

    // ---- Video IDs and upload answers ----

    @Test
    fun videoIdValidationMatchesTheServer() {
        assertTrue(isValidYoutubeVideoId("dQw4w9WgXcQ"))
        assertTrue(isValidYoutubeVideoId("aB3_-x9QwEr"))
        assertFalse(isValidYoutubeVideoId("short"))
        assertFalse(isValidYoutubeVideoId("dQw4w9WgXcQ1"))
        assertFalse(isValidYoutubeVideoId("dQw4w9WgXc!"))
        assertFalse(isValidYoutubeVideoId(""))
    }

    @Test
    fun uploadAnswerVideoIdParses() {
        assertEquals("dQw4w9WgXcQ", parseYoutubeUploadVideoId("""{"kind":"youtube#video","id":"dQw4w9WgXcQ"}"""))
        assertNull(parseYoutubeUploadVideoId("""{"id":"short"}"""))
        assertNull(parseYoutubeUploadVideoId("""{}"""))
        assertNull(parseYoutubeUploadVideoId("not json"))
    }

    @Test
    fun googleErrorMessageComesThroughOrFallsBack() {
        assertEquals("boom", youtubeApiErrorMessage("""{"error":{"message":"boom"}}""", "fallback"))
        assertEquals("fallback", youtubeApiErrorMessage("""{}""", "fallback"))
        assertEquals("fallback", youtubeApiErrorMessage("garbage", "fallback"))
        assertEquals("fallback", youtubeApiErrorMessage("""{"error":{}}""", "fallback"))
    }

    // ---- Title prefill from a picked file ----

    @Test
    fun titleComesFromTheFileNameWithoutItsExtension() {
        assertEquals("holiday", videoTitleFromFileName("holiday.mp4"))
        assertEquals("a.b.c", videoTitleFromFileName("a.b.c.mp4"))
        assertEquals("noext", videoTitleFromFileName("noext"))
        assertEquals("x".repeat(100), videoTitleFromFileName("x".repeat(150) + ".mp4"))
    }
}
