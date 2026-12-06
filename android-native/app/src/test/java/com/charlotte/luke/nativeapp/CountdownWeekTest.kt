package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.CalendarEvent
import com.charlotte.luke.nativeapp.logic.PERTH
import com.charlotte.luke.nativeapp.logic.countdownText
import com.charlotte.luke.nativeapp.logic.describeCountdown
import com.charlotte.luke.nativeapp.logic.findNextUp
import com.charlotte.luke.nativeapp.logic.isCountdownEvent
import com.charlotte.luke.nativeapp.logic.isWeekEvent
import com.charlotte.luke.nativeapp.logic.plantStage
import com.charlotte.luke.nativeapp.logic.weekDays
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ports of the countdown/week maths in assets/js/next-up.js and
 * assets/js/calendar-hub.js, plus the plant stages.
 */
class CountdownWeekTest {

    private val now = ZonedDateTime.of(2026, 12, 3, 9, 0, 0, 0, PERTH)

    private fun event(
        title: String,
        startTime: String = "",
        endTime: String = "",
        forPerson: String? = null,
        kind: String? = null,
        quietDay: Boolean = false,
    ) = CalendarEvent(title = title, startTime = startTime, endTime = endTime, forPerson = forPerson, kind = kind, quietDay = quietDay)

    @Test
    fun countdownSkipsShiftsCallsAndSinglePersonEvents() {
        assertFalse(isCountdownEvent(event("Job shift", startTime = "15:00")))
        assertFalse(isCountdownEvent(event("WhatsApp video call", kind = "whatsapp-call")))
        assertFalse(isCountdownEvent(event("Wash hair", forPerson = "Luke")))
        assertTrue(isCountdownEvent(event("Date night", startTime = "18:00")))
        assertTrue(isCountdownEvent(event("Quiet day", quietDay = true)))
    }

    @Test
    fun findNextUpPicksEarliestTogetherPlan() {
        val events = mapOf(
            "2026-12-05" to listOf(event("Date night", startTime = "18:00")),
            "2026-12-04" to listOf(event("Job shift", startTime = "15:00")),
            "2026-12-03" to listOf(event("Morning plan", startTime = "08:00")),
        )
        val next = findNextUp(events, now = now)
        assertEquals("Date night", next?.title)
        assertEquals("2026-12-05", next?.dateKey)
    }

    @Test
    fun findNextUpCountsSpecialDates() {
        // 3 Dec 2026: the next yearly date is Charlotte's birthday, 9 Mar 2027
        // (anniversary 26 Oct and Luke's birthday 21 Jul both fall later).
        val next = findNextUp(emptyMap(), now = now)
        assertEquals("Charlotte’s birthday", next?.title)
        assertEquals("2027-03-09", next?.dateKey)
    }

    @Test
    fun countdownTextFormatsDaysHoursMinutes() {
        val at = ZonedDateTime.of(2026, 12, 5, 13, 30, 0, 0, PERTH)
        assertEquals("2d 4h 30m 0s", countdownText(at, now))
        assertEquals("0d 0h 0m 0s", countdownText(now.minusHours(1), now))
    }

    @Test
    fun describeCountdownTodayCases() {
        // Today, timed, 45 minutes away — the old code showed "0m" here.
        val in45 = findNextUp(
            mapOf("2026-12-03" to listOf(event("Lunch", startTime = "09:45"))),
            now = now,
        )!!
        assertEquals("in 45 minutes", describeCountdown(in45, now).headline)
        assertEquals("Lunch · Thu 3 Dec, 9:45 AM", describeCountdown(in45, now).detail)

        // Today, timed, hours away.
        val evening = findNextUp(
            mapOf("2026-12-03" to listOf(event("Date night", startTime = "18:00"))),
            now = now,
        )!!
        val words = describeCountdown(evening, now)
        assertEquals("today at 6:00 PM", words.headline)
        assertEquals("Date night · Thu 3 Dec, 6:00 PM · in 9h", words.detail)

        // Today, all-day: the old code showed "0m" for this too.
        val allDay = findNextUp(
            mapOf("2026-12-03" to listOf(event("Day out"))),
            now = now,
        )!!
        assertEquals("Today!", describeCountdown(allDay, now).headline)
        assertEquals("Day out · Thu 3 Dec", describeCountdown(allDay, now).detail)
    }

    @Test
    fun describeCountdownTomorrowAndLater() {
        val tomorrow = findNextUp(
            mapOf("2026-12-04" to listOf(event("Day out"))),
            now = now,
        )!!
        assertEquals("Tomorrow · 0d 15h 0m 0s", describeCountdown(tomorrow, now).headline)
        assertEquals("Day out · Fri 4 Dec", describeCountdown(tomorrow, now).detail)

        val later = findNextUp(
            mapOf("2026-12-06" to listOf(event("Trip"))),
            now = now,
        )!!
        assertEquals("2d 15h 0m 0s", describeCountdown(later, now).headline)
    }

    @Test
    fun weekDaysSkipsCallsAndEndedEvents() {
        val events = mapOf(
            "2026-12-03" to listOf(
                event("WhatsApp video call", kind = "whatsapp-call"),
                event("Morning plan", startTime = "08:00"),
                event("Evening plan", startTime = "18:00", endTime = "20:00"),
            ),
            "2026-12-04" to listOf(event("Day out")),
        )
        val days = weekDays(events, now)
        assertEquals(2, days.size)
        assertEquals("Today", days[0].label)
        // The 8am plan has already passed at 9am; the call is excluded.
        assertEquals(listOf("Evening plan"), days[0].items.map { it.title })
        assertEquals("Tomorrow", days[1].label)
        assertEquals("6:00 PM – 8:00 PM", days[0].items[0].time)
    }

    @Test
    fun invalidClockTimesDoNotCrashCountdownOrWeek() {
        val events = mapOf(
            "2026-12-04" to listOf(
                event("Midnight-ish", startTime = "24:00", endTime = "24:30"),
                event("Bad minutes", startTime = "12:60", endTime = "99:99"),
            ),
        )
        // Invalid times are treated as all-day/no-clock-time rather
        // than throwing DateTimeException during composition.
        assertEquals("Midnight-ish", findNextUp(events, now = now)?.title)
        val days = weekDays(events, now)
        assertEquals(listOf("Midnight-ish", "Bad minutes"), days[0].items.map { it.title })
        assertEquals(listOf("All day", "All day"), days[0].items.map { it.time })
    }

    @Test
    fun weekDaysReturnsEmptyWhenNothingIsOn() {
        assertTrue(weekDays(emptyMap(), now).isEmpty())
    }

    @Test
    fun plantStagesFollowWaterCounts() {
        assertEquals("A tiny seed", plantStage(0).label)
        assertEquals("First sprout", plantStage(1).label)
        assertEquals("Little leaves", plantStage(3).label)
        assertEquals("Growing strong", plantStage(6).label)
        assertEquals("First buds", plantStage(10).label)
        assertEquals("In full bloom", plantStage(15).label)
        assertEquals("Tall and sunny", plantStage(25).label)
        assertEquals("Tall and sunny", plantStage(40).label)
    }

    @Test
    fun isWeekEventKeepsEverythingExceptCalls() {
        assertTrue(isWeekEvent(event("Job shift", startTime = "15:00")))
        assertFalse(isWeekEvent(event("Call", kind = "whatsapp-call")))
    }
}
