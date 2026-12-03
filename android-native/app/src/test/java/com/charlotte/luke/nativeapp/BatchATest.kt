package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.logic.DateIdea
import com.charlotte.luke.nativeapp.logic.NowPlayingState
import com.charlotte.luke.nativeapp.logic.filterIdeas
import com.charlotte.luke.nativeapp.logic.isDuplicateIdea
import com.charlotte.luke.nativeapp.logic.parseYouTubeId
import com.charlotte.luke.nativeapp.logic.pickIndex
import com.charlotte.luke.nativeapp.logic.segmentForRotation
import com.charlotte.luke.nativeapp.logic.spinTargetRotation
import com.charlotte.luke.nativeapp.logic.splitLabel
import com.charlotte.luke.nativeapp.logic.syncPosition
import com.charlotte.luke.nativeapp.logic.watchPollDelayMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Batch A tests: ports of the website's own pure helpers
 * (assets/js/date-spinner.js, watch-together.js, on-this-day.js,
 * mood.html inline stats, gallery-load.js) so the native logic matches
 * the site exactly.
 */
class BatchATest {

    // --- Date spinner (assets/js/date-spinner.js) ---

    private val ideas = listOf(
        DateIdea("Movie night", "🍿", "home", "Popcorn."),
        DateIdea("Picnic", "🧺", "out", "Sunny spot."),
        DateIdea("Dessert run", "🍦", "treats", "Shared ice cream."),
    )

    @Test
    fun spinnerFiltersByCategory() {
        assertEquals(3, filterIdeas(ideas, "all").size)
        assertEquals(listOf("Picnic"), filterIdeas(ideas, "out").map { it.label })
        assertEquals(listOf("Movie night"), filterIdeas(ideas, "home").map { it.label })
    }

    @Test
    fun spinnerPickIndexStaysInRange() {
        assertEquals(0, pickIndex(10) { 0.0 })
        assertEquals(9, pickIndex(10) { 0.999 })
        assertEquals(5, pickIndex(10) { 0.5 })
    }

    @Test
    fun spinnerSegmentUnderPointer() {
        // 10 segments of 36°: no rotation -> segment 0 at the top.
        assertEquals(0, segmentForRotation(0f, 10))
        // Rotated 36° clockwise, the pointer sits over segment 9.
        assertEquals(9, segmentForRotation(36f, 10))
        // Rotated 18° clockwise, the pointer sits over segment 9 still
        // (segment 9 covers pointer angles 324–360).
        assertEquals(9, segmentForRotation(18f, 10))
        // Rotated -36° (counter-clockwise), segment 1 is at the top.
        assertEquals(1, segmentForRotation(-36f, 10))
    }

    @Test
    fun spinnerTargetLandsOnChosenSegment() {
        // From rest, 5 turns landing on segment 3 of 10 must put
        // segment 3 under the pointer when the wheel stops.
        val target = spinTargetRotation(0f, 3, 10, 5)
        assertTrue(target >= 5 * 360f)
        assertEquals(3, segmentForRotation(target, 10))
        // From an arbitrary rotation it still lands on the segment.
        val target2 = spinTargetRotation(1234f, 0, 4, 5)
        assertEquals(0, segmentForRotation(target2, 4))
    }

    @Test
    fun spinnerSplitLabel() {
        assertEquals(listOf("Movie night"), splitLabel("Movie night"))
        assertEquals(listOf("Cook", "together"), splitLabel("Cook together"))
        assertEquals(listOf("Walk & talk"), splitLabel("Walk & talk"))
        assertEquals(listOf("Stargazing"), splitLabel("Stargazing"))
        assertEquals(listOf("Sunset", "watch"), splitLabel("Sunset watch"))
    }

    @Test
    fun spinnerDuplicateCheckIsCaseInsensitive() {
        assertTrue(isDuplicateIdea(ideas, "movie night"))
        assertTrue(isDuplicateIdea(ideas, "  Picnic "))
        assertFalse(isDuplicateIdea(ideas, "Bowling"))
        assertTrue(isDuplicateIdea(ideas, ""))
    }

    // --- Watch together (assets/js/watch-together.js) ---

    @Test
    fun youtubeIdParsesEveryUrlShape() {
        assertEquals("dQw4w9WgXcQ", parseYouTubeId("dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", parseYouTubeId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", parseYouTubeId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s"))
        assertEquals("dQw4w9WgXcQ", parseYouTubeId("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", parseYouTubeId("https://www.youtube.com/shorts/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", parseYouTubeId("https://www.youtube.com/embed/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", parseYouTubeId("https://m.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", parseYouTubeId("https://www.youtube.com/live/dQw4w9WgXcQ"))
    }

    @Test
    fun youtubeIdRejectsNonYouTube() {
        assertEquals(null, parseYouTubeId(""))
        assertEquals(null, parseYouTubeId("not a link"))
        assertEquals(null, parseYouTubeId("https://example.com/watch?v=dQw4w9WgXcQ"))
        assertEquals(null, parseYouTubeId("https://www.youtube.com/watch?v=short"))
        assertEquals(null, parseYouTubeId("https://youtu.be/too-short"))
    }

    @Test
    fun syncPositionAdvancesWhilePlaying() {
        val playing = NowPlayingState("dQw4w9WgXcQ", "playing", 100.0, "2026-12-03T10:00:00.000Z")
        // 30 seconds after the state was written, the follower should be at 130s.
        val at = syncPosition(playing, 1_796_292_030_000L) // 2026-12-03T10:00:30Z
        assertEquals(130.0, at!!, 0.001)
        val paused = playing.copy(state = "paused")
        assertEquals(100.0, syncPosition(paused, 1_796_292_030_000L)!!, 0.001)
        assertEquals(null, syncPosition(null, 1_796_292_030_000L))
        assertEquals(null, syncPosition(playing.copy(videoId = ""), 1_796_353_230_000L))
    }

    @Test
    fun watchPollBacksOffWhenIdle() {
        assertEquals(5000L, watchPollDelayMs(isPlaying = true, hasVideo = true))
        assertEquals(15000L, watchPollDelayMs(isPlaying = false, hasVideo = true))
        assertEquals(30000L, watchPollDelayMs(isPlaying = false, hasVideo = false))
    }
}
