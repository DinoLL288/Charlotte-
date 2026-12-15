package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.HugLogEntry
import com.charlotte.luke.nativeapp.logic.friendlyAgo
import com.charlotte.luke.nativeapp.logic.hugStreak
import com.charlotte.luke.nativeapp.logic.hugsFromOnDay
import com.charlotte.luke.nativeapp.logic.hugsOnDay
import com.charlotte.luke.nativeapp.logic.lastHug
import com.charlotte.luke.nativeapp.logic.lastHugFrom
import com.charlotte.luke.nativeapp.logic.otherPerson
import com.charlotte.luke.nativeapp.logic.perthDateOf
import com.charlotte.luke.nativeapp.logic.perthTodayKey
import com.charlotte.luke.nativeapp.logic.waitingHugs
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HugsTest {

    // 2026-12-15 04:00 UTC is 12:00 in Perth (UTC+8), so the Perth
    // date of a 2026-12-14T20:00Z hug is 2026-12-15.
    private fun log(vararg entries: Pair<String, String>) =
        entries.map { HugLogEntry(by = it.first, at = it.second) }

    @Test
    fun perthTodayKeyUsesPerthTime() {
        val now = ZonedDateTime.of(2026, 12, 15, 0, 30, 0, 0, java.time.ZoneId.of("Australia/Perth"))
        assertEquals("2026-12-15", perthTodayKey(now))
        val justBeforeMidnightUtc = ZonedDateTime.of(2026, 12, 14, 20, 0, 0, 0, java.time.ZoneId.of("UTC"))
        assertEquals("2026-12-15", perthTodayKey(justBeforeMidnightUtc))
    }

    @Test
    fun perthDateOfConvertsIsoToPerthDate() {
        assertEquals("2026-12-15", perthDateOf("2026-12-14T20:00:00Z"))
        assertEquals("2026-12-14", perthDateOf("2026-12-14T10:00:00Z"))
        assertEquals("", perthDateOf("not-a-date"))
        assertEquals("", perthDateOf(""))
    }

    @Test
    fun otherPersonIsAlwaysTheOtherOne() {
        assertEquals("Charlotte", otherPerson("Luke"))
        assertEquals("Luke", otherPerson("Charlotte"))
    }

    @Test
    fun hugsOnDayCountsByPerthDate() {
        val entries = log(
            "Luke" to "2026-12-14T20:00:00Z", // Perth 2026-12-15
            "Charlotte" to "2026-12-15T02:00:00Z", // Perth 2026-12-15
            "Luke" to "2026-12-13T10:00:00Z", // Perth 2026-12-13
        )
        assertEquals(2, hugsOnDay(entries, "2026-12-15"))
        assertEquals(1, hugsOnDay(entries, "2026-12-13"))
        assertEquals(0, hugsOnDay(entries, "2026-12-14"))
        assertEquals(0, hugsOnDay(emptyList(), "2026-12-15"))
    }

    @Test
    fun hugsFromOnDayCountsOnePerson() {
        val entries = log(
            "Luke" to "2026-12-14T20:00:00Z",
            "Charlotte" to "2026-12-15T02:00:00Z",
            "Luke" to "2026-12-15T03:00:00Z",
        )
        assertEquals(2, hugsFromOnDay(entries, "Luke", "2026-12-15"))
        assertEquals(1, hugsFromOnDay(entries, "Charlotte", "2026-12-15"))
    }

    @Test
    fun lastHugIsTheNewestEntry() {
        val entries = log(
            "Luke" to "2026-12-14T20:00:00Z",
            "Charlotte" to "2026-12-15T02:00:00Z",
        )
        assertEquals("Charlotte", lastHug(entries)?.by)
        assertEquals("Luke", lastHugFrom(entries, "Luke")?.by)
        assertNull(lastHug(emptyList()))
        assertNull(lastHugFrom(entries, "Nobody"))
    }

    @Test
    fun hugStreakCountsBackFromToday() {
        val entries = log(
            "Luke" to "2026-12-14T20:00:00Z", // Perth 2026-12-15
            "Charlotte" to "2026-12-13T20:00:00Z", // Perth 2026-12-14
            "Luke" to "2026-12-12T20:00:00Z", // Perth 2026-12-13
        )
        assertEquals(3, hugStreak(entries, "2026-12-15"))
    }

    @Test
    fun hugStreakCountsBackFromYesterdayWhenNoneToday() {
        val entries = log(
            "Charlotte" to "2026-12-13T20:00:00Z", // Perth 2026-12-14
            "Luke" to "2026-12-12T20:00:00Z", // Perth 2026-12-13
        )
        assertEquals(2, hugStreak(entries, "2026-12-15"))
    }

    @Test
    fun hugStreakBreaksOnAGap() {
        val entries = log(
            "Luke" to "2026-12-14T20:00:00Z", // Perth 2026-12-15
            "Charlotte" to "2026-12-11T20:00:00Z", // Perth 2026-12-12
        )
        assertEquals(1, hugStreak(entries, "2026-12-15"))
        assertEquals(0, hugStreak(emptyList(), "2026-12-15"))
    }

    @Test
    fun waitingHugsAreTheOthersSinceLastSeenOldestFirst() {
        val entries = log(
            "Charlotte" to "2026-12-14T10:00:00Z",
            "Luke" to "2026-12-14T11:00:00Z",
            "Charlotte" to "2026-12-14T12:00:00Z",
            "Charlotte" to "2026-12-14T13:00:00Z",
        )
        val waiting = waitingHugs(entries, "Luke", "2026-12-14T11:30:00Z")
        assertEquals(2, waiting.size)
        assertEquals("2026-12-14T12:00:00Z", waiting.first().at)
        assertTrue(waiting.all { it.by == "Charlotte" })
    }

    @Test
    fun waitingHugsIsEmptyWithoutALastSeen() {
        val entries = log("Charlotte" to "2026-12-14T12:00:00Z")
        assertTrue(waitingHugs(entries, "Luke", null).isEmpty())
        assertTrue(waitingHugs(entries, "Luke", "").isEmpty())
        assertTrue(waitingHugs(entries, "Luke", "not-a-date").isEmpty())
        assertTrue(waitingHugs(entries, "Luke", "2026-12-14T13:00:00Z").isEmpty())
    }

    @Test
    fun hugsReuseTheNotificationsFriendlyAgo() {
        val now = java.time.Instant.parse("2026-12-15T12:00:00Z").toEpochMilli()
        assertEquals("just now", friendlyAgo("2026-12-15T11:59:30Z", now))
        assertEquals("yesterday", friendlyAgo("2026-12-14T12:00:00Z", now))
    }
}
