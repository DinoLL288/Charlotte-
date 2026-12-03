package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.BucketItem
import com.charlotte.luke.nativeapp.data.CalendarEvent
import com.charlotte.luke.nativeapp.data.MoodEntry
import com.charlotte.luke.nativeapp.data.TimelineMoment
import com.charlotte.luke.nativeapp.logic.StoryInput
import com.charlotte.luke.nativeapp.logic.boughtCount
import com.charlotte.luke.nativeapp.logic.buildShareText
import com.charlotte.luke.nativeapp.logic.buildStoryEntries
import com.charlotte.luke.nativeapp.logic.daysTogether
import com.charlotte.luke.nativeapp.logic.formatEntryDateTime
import com.charlotte.luke.nativeapp.logic.formatLongDate
import com.charlotte.luke.nativeapp.logic.formatWishlistPrice
import com.charlotte.luke.nativeapp.logic.groupEntriesByMonth
import com.charlotte.luke.nativeapp.logic.isStoryCalendarEvent
import com.charlotte.luke.nativeapp.logic.moodStreaks
import com.charlotte.luke.nativeapp.logic.nextMilestone
import com.charlotte.luke.nativeapp.logic.nextOccurrence
import com.charlotte.luke.nativeapp.logic.parseWishlistPrice
import com.charlotte.luke.nativeapp.logic.sortBucketItems
import com.charlotte.luke.nativeapp.logic.totalEvents
import com.charlotte.luke.nativeapp.logic.totalMoods
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Batch B tests: ports of the website's own pure helpers
 * (assets/js/milestones.js, wishlist.js, bucket-list.js, story.js)
 * so the native logic matches the site exactly.
 */
class BatchBTest {

    // --- Dates ---

    @Test
    fun journalDateFormatsPerth12Hour() {
        // 2026-11-27T14:41:00Z is 22:41 AWST.
        assertEquals("27 Nov 2026, 10:41 PM", formatEntryDateTime("2026-11-27T14:41:00Z"))
        assertEquals("", formatEntryDateTime("not-a-date"))
    }

    @Test
    fun longDateFormatsFromKey() {
        assertEquals("27 November 2026", formatLongDate("2026-11-27"))
        assertEquals("garbage", formatLongDate("garbage"))
    }

    // --- Milestones (assets/js/milestones.js) ---

    @Test
    fun daysTogetherCountsFrom26Oct2026() {
        assertEquals(0L, daysTogether(LocalDate.of(2026, 10, 26), LocalDate.of(2026, 10, 26)))
        assertEquals(38L, daysTogether(LocalDate.of(2026, 10, 26), LocalDate.of(2026, 12, 3)))
        assertEquals(0L, daysTogether(LocalDate.of(2026, 10, 26), LocalDate.of(2026, 10, 25)))
    }

    @Test
    fun nextMilestonePicksRoundNumbers() {
        val next = nextMilestone(38, LocalDate.of(2026, 10, 26))
        assertEquals(50L, next?.target)
        assertEquals(12L, next?.inDays)
        assertEquals(LocalDate.of(2026, 12, 15), next?.date)
        assertEquals(7L, nextMilestone(0)?.target)
        assertEquals(350L, nextMilestone(300)?.target)
        assertEquals(365L, nextMilestone(360)?.target)
    }

    @Test
    fun moodStreaksWalkBackLikeTheSite() {
        // Today unlogged is fine; the streak breaks at the first empty
        // day before today.
        val keys = setOf("2026-12-01", "2026-12-02", "2026-11-20", "2026-11-21", "2026-11-22", "2026-11-23")
        val streaks = moodStreaks(keys, LocalDate.of(2026, 12, 3))
        assertEquals(2, streaks.current)
        assertEquals(4, streaks.longest)
        assertEquals(0, moodStreaks(emptySet(), LocalDate.of(2026, 12, 3)).current)
    }

    @Test
    fun milestoneTotalsCountRealData() {
        val moods = mapOf(
            "Luke" to mapOf("2026-12-01" to listOf(MoodEntry(mood = "😊"), MoodEntry(mood = "🥰"))),
            "Charlotte" to mapOf("2026-12-01" to listOf(MoodEntry(mood = "💛"))),
        )
        assertEquals(3, totalMoods(moods))
        assertEquals(0, totalMoods(emptyMap()))
        assertEquals(3, totalEvents(mapOf("2026-12-01" to listOf(1, 2), "2026-12-02" to listOf(3))))
    }

    // --- Wishlist (assets/js/wishlist.js) ---

    @Test
    fun wishlistPriceParsesLikeTheSite() {
        assertEquals(25.0, parseWishlistPrice("\$25"))
        assertEquals(25.0, parseWishlistPrice("25"))
        assertEquals(25.5, parseWishlistPrice("25.50"))
        assertEquals(1299.99, parseWishlistPrice("\$1,299.99"))
        assertEquals(null, parseWishlistPrice(""))
        assertEquals(null, parseWishlistPrice("free"))
        assertEquals(null, parseWishlistPrice("25.999"))
        assertEquals(null, parseWishlistPrice("-5"))
    }

    @Test
    fun wishlistPriceFormatsLikeTheSite() {
        assertEquals("\$25", formatWishlistPrice(25.0))
        assertEquals("\$25.50", formatWishlistPrice(25.5))
        assertEquals(null, formatWishlistPrice(null))
    }

    @Test
    fun wishlistBoughtCount() {
        assertEquals(2 to 3, boughtCount(listOf(true, false, true)))
        assertEquals(0 to 0, boughtCount(emptyList()))
    }

    // --- Bucket list (assets/js/bucket-list.js) ---

    @Test
    fun bucketSortPutsUndoneFirstAndDoneNewestFirst() {
        val items = listOf(
            BucketItem(id = "a", text = "Done old", done = true, doneAt = "2026-11-01T00:00:00Z", addedAt = "2026-10-01T00:00:00Z"),
            BucketItem(id = "b", text = "Todo 1", addedAt = "2026-10-02T00:00:00Z"),
            BucketItem(id = "c", text = "Done new", done = true, doneAt = "2026-12-01T00:00:00Z", addedAt = "2026-10-03T00:00:00Z"),
            BucketItem(id = "d", text = "Todo 2", addedAt = "2026-10-04T00:00:00Z"),
        )
        assertEquals(listOf("b", "d", "c", "a"), sortBucketItems(items).map { it.id })
    }

    // --- Story (assets/js/story.js) ---

    @Test
    fun storySkipsCallsQuietDaysShiftsAndTests() {
        assertFalse(isStoryCalendarEvent(CalendarEvent(title = "WhatsApp voice call", kind = "whatsapp-call")))
        assertFalse(isStoryCalendarEvent(CalendarEvent(title = "Quiet day", quietDay = true)))
        assertFalse(isStoryCalendarEvent(CalendarEvent(title = "Lukes Job")))
        assertFalse(isStoryCalendarEvent(CalendarEvent(title = "Testing 1 2")))
        assertFalse(isStoryCalendarEvent(CalendarEvent(title = "Wash Hair")))
        assertFalse(isStoryCalendarEvent(CalendarEvent(title = "eu.org renewal", specialDate = true)))
        assertTrue(isStoryCalendarEvent(CalendarEvent(title = "Picnic at Kings Park")))
        assertTrue(isStoryCalendarEvent(CalendarEvent(title = "Our first date anniversary dinner")))
    }

    @Test
    fun storyBuildMergesSourcesOldestFirst() {
        val entries = buildStoryEntries(
            StoryInput(
                moments = listOf(
                    TimelineMoment(id = "m1", date = "2026-11-15", title = "First walk", body = "Lovely.", author = "Luke"),
                ),
                calendarEvents = mapOf(
                    "2026-11-20" to listOf(CalendarEvent(title = "Picnic", startTime = "12:00")),
                    "2026-11-21" to listOf(CalendarEvent(title = "Lukes Job", startTime = "09:00")),
                ),
                moodsByPerson = mapOf(
                    "Luke" to mapOf("2026-11-10" to listOf(MoodEntry(mood = "😊", note = "Good day"))),
                ),
                now = LocalDate.of(2026, 12, 3),
            ),
        )
        val titles = entries.map { it.title }
        assertTrue(titles.contains("We started dating"))
        assertTrue(titles.contains("First walk"))
        assertTrue(titles.contains("Picnic"))
        assertTrue(titles.contains("Luke felt 😊 · Happy"))
        assertTrue(titles.contains("Charlotte’s birthday"))
        assertTrue(titles.contains("Our anniversary"))
        assertFalse(titles.contains("Lukes Job"))
        // Oldest first.
        assertEquals("We started dating", entries.first().title)
    }

    @Test
    fun storyGroupsByMonthOldestFirst() {
        val entries = buildStoryEntries(
            StoryInput(
                moments = listOf(
                    TimelineMoment(id = "m1", date = "2026-11-15", title = "First walk", author = "Luke"),
                    TimelineMoment(id = "m2", date = "2026-10-27", title = "Second date", author = "Charlotte"),
                ),
                now = LocalDate.of(2026, 12, 3),
            ),
        )
        val groups = groupEntriesByMonth(entries)
        assertEquals(listOf("2026-10", "2026-11", "2027-03", "2027-10"), groups.map { it.key })
        assertEquals("October 2026", groups.first().label)
    }

    @Test
    fun storyNextOccurrenceStaysThisYearWhenAhead() {
        assertEquals(LocalDate.of(2027, 3, 9), nextOccurrence("03-09", LocalDate.of(2026, 12, 3)))
        assertEquals(LocalDate.of(2026, 10, 26), nextOccurrence("10-26", LocalDate.of(2026, 10, 26)))
        assertEquals(LocalDate.of(2027, 10, 26), nextOccurrence("10-26", LocalDate.of(2026, 10, 27)))
    }

    @Test
    fun storyShareTextCountsDaysAndMoments() {
        assertEquals(
            "Luke & Charlotte — together since 26 Oct 2026, 38 days and counting 💛 · 5 moments in our story",
            buildShareText(LocalDate.of(2026, 12, 3), 5),
        )
        assertEquals(
            "Luke & Charlotte — together since 26 Oct 2026, 1 day and counting 💛",
            buildShareText(LocalDate.of(2026, 10, 27), 0),
        )
    }
}
