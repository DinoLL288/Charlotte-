package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.calendarCallBody
import com.charlotte.luke.nativeapp.logic.DateIdea
import com.charlotte.luke.nativeapp.logic.NowPlayingState
import com.charlotte.luke.nativeapp.logic.describeWhen
import com.charlotte.luke.nativeapp.logic.filterIdeas
import com.charlotte.luke.nativeapp.logic.isDuplicateIdea
import com.charlotte.luke.nativeapp.logic.monthGrid
import com.charlotte.luke.nativeapp.logic.moodStats
import com.charlotte.luke.nativeapp.logic.moodTrend
import com.charlotte.luke.nativeapp.logic.parseYouTubeId
import com.charlotte.luke.nativeapp.logic.pickIndex
import com.charlotte.luke.nativeapp.logic.pickOnThisDay
import com.charlotte.luke.nativeapp.logic.pickPhotoOfTheDay
import com.charlotte.luke.nativeapp.logic.segmentForRotation
import com.charlotte.luke.nativeapp.logic.spinTargetRotation
import com.charlotte.luke.nativeapp.logic.splitLabel
import com.charlotte.luke.nativeapp.logic.syncPosition
import com.charlotte.luke.nativeapp.logic.watchPollDelayMs
import java.time.LocalDate
import kotlinx.serialization.json.jsonPrimitive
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

    // --- Photo of the day (assets/js/photo-of-the-day.js) ---

    private fun resolved(id: String, uploadedAt: String) = ResolvedPhoto(
        GalleryPhoto(id = id, uploadedAt = uploadedAt),
        thumbUrl = "https://example.invalid/$id.jpg",
        fullUrl = "https://example.invalid/$id-full.jpg",
    )

    @Test
    fun photoOfTheDayIsDeterministicAndShared() {
        val photos = (1..5).map { resolved("p$it", "2026-11-0$it") }
        // Same date on both devices picks the same photo; it is one of the list.
        val first = pickPhotoOfTheDay(photos, "2026-12-03")
        val second = pickPhotoOfTheDay(photos, "2026-12-03")
        assertEquals(first?.photo?.id, second?.photo?.id)
        assertTrue(photos.any { it.photo.id == first?.photo?.id })
        // Different dates spread across the list (not always the first).
        val picks = (1..10).map { pickPhotoOfTheDay(photos, "2026-12-${"%02d".format(it)}")?.photo?.id }.toSet()
        assertTrue(picks.size > 1)
    }

    @Test
    fun photoOfTheDaySkipsImagelessAndDedupes() {
        val photos = listOf(
            resolved("a", "2026-11-01"),
            resolved("a", "2026-11-01"), // same id twice (two albums)
            ResolvedPhoto(GalleryPhoto(id = "b", uploadedAt = "2026-11-02"), thumbUrl = "", fullUrl = ""),
        )
        assertEquals("a", pickPhotoOfTheDay(photos, "2026-12-03")?.photo?.id)
        assertEquals(null, pickPhotoOfTheDay(emptyList(), "2026-12-03"))
    }

    // --- On this day (assets/js/on-this-day.js) ---

    @Test
    fun describeWhenLabels() {
        val today = LocalDate.of(2026, 12, 3)
        assertEquals("today", describeWhen(LocalDate.of(2026, 12, 3), today))
        assertEquals("a year ago today", describeWhen(LocalDate.of(2025, 12, 3), today))
        assertEquals("2 years ago today", describeWhen(LocalDate.of(2024, 12, 3), today))
        assertEquals("yesterday", describeWhen(LocalDate.of(2026, 12, 2), today))
        assertEquals("3 days ago", describeWhen(LocalDate.of(2026, 11, 30), today))
        assertEquals("last week", describeWhen(LocalDate.of(2026, 11, 25), today))
        assertEquals("last month", describeWhen(LocalDate.of(2026, 10, 20), today))
        assertEquals("last year", describeWhen(LocalDate.of(2025, 11, 1), today))
    }

    @Test
    fun onThisDayPrefersSameDateLastYear() {
        val today = LocalDate.of(2026, 12, 3)
        val moods = mapOf(
            "Luke" to mapOf(
                "2025-12-03" to listOf(MoodEntry(mood = "😊", intensity = 4, note = "Beach day")),
                "2026-12-01" to listOf(MoodEntry(mood = "🌙", intensity = 2)),
            ),
            "Charlotte" to mapOf(
                "2025-12-03" to listOf(MoodEntry(mood = "🥰", intensity = 5)),
            ),
        )
        val picked = pickOnThisDay(moods, emptyList(), today)
        assertEquals("same-day", picked.kind)
        assertEquals("a year ago today", picked.heading)
        assertEquals(2, picked.moods.size)
        assertEquals("😊", picked.moods.first { it.person == "Luke" }.emoji)
        assertEquals("Happy", picked.moods.first { it.person == "Luke" }.label)
    }

    @Test
    fun onThisDayFallsBackToMostRecent() {
        val today = LocalDate.of(2026, 12, 3)
        val moods = mapOf(
            "Luke" to mapOf("2026-12-01" to listOf(MoodEntry(mood = "🌙", intensity = 2))),
        )
        val photos = listOf(resolved("p1", "2026-11-28T10:00:00.000Z"))
        val picked = pickOnThisDay(moods, photos, today)
        assertEquals("recent", picked.kind)
        assertEquals("A look back", picked.heading)
        assertEquals("🌙", picked.moods.first().emoji)
        assertEquals("2 days ago", picked.moods.first().whenText)
        assertEquals("https://example.invalid/p1.jpg", picked.photo?.url)
    }

    @Test
    fun onThisDayEmptyWhenNothingExists() {
        val picked = pickOnThisDay(emptyMap(), emptyList(), LocalDate.of(2026, 12, 3))
        assertEquals("none", picked.kind)
        assertTrue(picked.moods.isEmpty())
        assertEquals(null, picked.photo)
    }

    // --- Calendar month grid + WhatsApp calls (calendar.html) ---

    @Test
    fun monthGridStartsSundayBeforeTheFirst() {
        // December 2026 starts on a Tuesday, so the grid opens with
        // Sunday 29 and Monday 30 November, then 1 December.
        val december = monthGrid(2026, 12)
        assertEquals(5, december.size)
        assertEquals(LocalDate.of(2026, 11, 29), december[0][0].date)
        assertEquals(false, december[0][0].inMonth)
        assertEquals(LocalDate.of(2026, 12, 1), december[0][2].date)
        assertEquals(true, december[0][2].inMonth)
        assertEquals(LocalDate.of(2027, 1, 2), december[4][6].date)
        assertEquals(false, december[4][6].inMonth)
        // February 2026 starts on a Sunday with 28 days: exactly 4 rows.
        val february = monthGrid(2026, 2)
        assertEquals(4, february.size)
        assertEquals(LocalDate.of(2026, 2, 1), february[0][0].date)
        assertEquals(LocalDate.of(2026, 2, 28), february[3][6].date)
    }

    @Test
    fun whatsappCallBodyMatchesWebsiteShape() {
        val body = calendarCallBody("video", "18:30", 45, "Luke")
        assertEquals("WhatsApp video call", body["title"]?.jsonPrimitive?.content)
        assertEquals("whatsapp-call", body["kind"]?.jsonPrimitive?.content)
        assertEquals("video", body["callType"]?.jsonPrimitive?.content)
        assertEquals(45, body["durationMinutes"]?.jsonPrimitive?.int)
        assertEquals("Luke", body["initiatedBy"]?.jsonPrimitive?.content)
        assertEquals("18:30", body["startTime"]?.jsonPrimitive?.content)
        assertEquals("Luke", body["author"]?.jsonPrimitive?.content)
        // Duration is optional, like the website's empty field.
        val noDuration = calendarCallBody("voice", "", null, "Charlotte")
        assertEquals(null, noDuration["durationMinutes"])
    }

    // --- Mood stats + trend (mood.html renderStats / renderTrend) ---

    private fun moodMap(vararg days: Pair<String, List<MoodEntry>>) = mapOf(*days)

    @Test
    fun moodStatsCountDaysStreakTopAndAverage() {
        val today = LocalDate.of(2026, 12, 3)
        val entries = moodMap(
            "2026-12-03" to listOf(MoodEntry(mood = "😊", intensity = 4)),
            "2026-12-02" to listOf(MoodEntry(mood = "😊", intensity = 2), MoodEntry(mood = "🌙", intensity = 3)),
            "2026-12-01" to listOf(MoodEntry(mood = "🥰", intensity = 5)),
            "2026-11-20" to listOf(MoodEntry(mood = "😊", intensity = 3)),
            // Older than 30 days: outside the window.
            "2026-10-01" to listOf(MoodEntry(mood = "😢", intensity = 1)),
        )
        val stats = moodStats(entries, today)
        assertEquals(4, stats.loggedDays) // 4 days inside the last 30
        assertEquals(3, stats.streak) // 1, 2, 3 Dec in a row
        assertEquals("😊", stats.topMood)
        assertEquals("3.4", stats.avgIntensity) // (4+2+3+5+3)/5
    }

    @Test
    fun moodStreakSkipsTodayWhenNotLogged() {
        val today = LocalDate.of(2026, 12, 3)
        val entries = moodMap(
            "2026-12-02" to listOf(MoodEntry(mood = "😊", intensity = 3)),
            "2026-12-01" to listOf(MoodEntry(mood = "😊", intensity = 3)),
        )
        assertEquals(2, moodStats(entries, today).streak)
        assertEquals(2, moodStats(entries, today).loggedDays)
    }

    @Test
    fun moodStatsEmptyIsHonest() {
        val stats = moodStats(emptyMap(), LocalDate.of(2026, 12, 3))
        assertEquals(0, stats.loggedDays)
        assertEquals(0, stats.streak)
        assertEquals(null, stats.topMood)
        assertEquals("—", stats.avgIntensity)
        assertTrue(moodTrend(emptyMap(), LocalDate.of(2026, 12, 3)).isEmpty())
    }

    @Test
    fun moodTrendRanksTopSix() {
        val today = LocalDate.of(2026, 12, 3)
        val entries = moodMap(
            "2026-12-03" to listOf(MoodEntry(mood = "😊", intensity = 3), MoodEntry(mood = "😊", intensity = 4)),
            "2026-12-02" to listOf(MoodEntry(mood = "🌙", intensity = 2)),
            "2026-12-01" to listOf(MoodEntry(mood = "😊", intensity = 3), MoodEntry(mood = "🥰", intensity = 5)),
        )
        val trend = moodTrend(entries, today)
        assertEquals("😊", trend[0].mood)
        assertEquals(3, trend[0].count)
        assertEquals(3, trend.size)
    }

    // --- Gallery videos + albums (functions/api/youtube-videos.js) ---

    @Test
    fun youtubeVideoAlbumsFallBackToSingleAlbum() {
        val withAlbums = siteJson.decodeFromString<com.charlotte.luke.nativeapp.data.YoutubeVideo>(
            """{"videoId":"dQw4w9WgXcQ","title":"Our video","uploader":"Luke","uploadedAt":"2026-12-01T00:00:00.000Z","albums":["Trips","General"]}""",
        )
        assertEquals(listOf("Trips", "General"), withAlbums.albumList)
        // Older entries carry a single `album` field.
        val single = siteJson.decodeFromString<com.charlotte.luke.nativeapp.data.YoutubeVideo>(
            """{"videoId":"dQw4w9WgXcQ","title":"Our video","album":"General"}""",
        )
        assertEquals(listOf("General"), single.albumList)
        val bare = siteJson.decodeFromString<com.charlotte.luke.nativeapp.data.YoutubeVideo>(
            """{"videoId":"dQw4w9WgXcQ","title":"Our video"}""",
        )
        assertEquals(listOf("General"), bare.albumList)
    }

    @Test
    fun youtubeVideosResponseParses() {
        val response = siteJson.decodeFromString<com.charlotte.luke.nativeapp.data.YoutubeVideosResponse>(
            """{"ok":true,"videos":[{"videoId":"dQw4w9WgXcQ","title":"Beach day","uploader":"Charlotte","uploadedAt":"2026-11-28T00:00:00.000Z","privacy":"unlisted","albums":["General"]}]}""",
        )
        assertTrue(response.ok)
        assertEquals(1, response.videos.size)
        assertEquals("Beach day", response.videos[0].title)
        assertEquals("Charlotte", response.videos[0].uploader)
    }

    @Test
    fun galleryResponseCarriesFolders() {
        val response = siteJson.decodeFromString<com.charlotte.luke.nativeapp.data.GalleryResponse>(
            """{"photos":[],"folders":["General","Trips","Old Photos"],"googlePhotosCount":0}""",
        )
        assertEquals(listOf("General", "Trips", "Old Photos"), response.folders)
    }

    // --- Plant water log (functions/api/plant.js) ---

    @Test
    fun waterLogTimeFormatsInPerth() {
        // 2026-12-03T06:15:00Z is 14:15 in Perth (UTC+8).
        assertEquals(
            "3 Dec 2026, 2:15 PM",
            com.charlotte.luke.nativeapp.logic.formatWaterLogTime("2026-12-03T06:15:00.000Z"),
        )
        // An unparseable stamp passes through unchanged.
        assertEquals("soon", com.charlotte.luke.nativeapp.logic.formatWaterLogTime("soon"))
    }
}
