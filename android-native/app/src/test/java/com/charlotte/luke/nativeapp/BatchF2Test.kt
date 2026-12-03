package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.ApartEntry
import com.charlotte.luke.nativeapp.data.CalendarEvent
import com.charlotte.luke.nativeapp.data.buildSyncItems
import com.charlotte.luke.nativeapp.data.deviceEventTimes
import com.charlotte.luke.nativeapp.data.deviceSyncDescription
import com.charlotte.luke.nativeapp.data.deviceSyncTitle
import com.charlotte.luke.nativeapp.data.dragMoveAllowed
import com.charlotte.luke.nativeapp.data.moveCalendarEventBody
import com.charlotte.luke.nativeapp.data.quietDaySyncItems
import com.charlotte.luke.nativeapp.data.specialSyncItems
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Batch F2 — calendar drag-to-move + device calendar sync.
 * All expectations are read off the website: calendar.html dragstart/drop,
 * functions/api/calendar.js update, functions/api/calendar-feed.ics.js,
 * functions/api/calendar-sync.js, assets/js/special-dates.js.
 */
class BatchF2Test {

    private val perth = ZoneId.of("Australia/Perth")

    private fun at(millis: Long) = Instant.ofEpochMilli(millis).atZone(perth).toLocalDateTime()

    // ---- Drag-to-move (calendar.html: draggable only for real events) ----

    @Test
    fun dragMoveAllowedForOrdinaryStoredEvents() {
        assertTrue(dragMoveAllowed(CalendarEvent(id = "e1", title = "Date night")))
    }

    @Test
    fun dragMoveRefusedWithoutAnId() {
        // The site's drop handler bails when payload.id is empty.
        assertFalse(dragMoveAllowed(CalendarEvent(title = "No id yet")))
    }

    @Test
    fun dragMoveRefusedForSpecialDatesAndQuietDays() {
        assertFalse(dragMoveAllowed(CalendarEvent(id = "s1", specialDate = true)))
        assertFalse(dragMoveAllowed(CalendarEvent(id = "q1", quietDay = true)))
    }

    @Test
    fun moveBodyKeepsTheEventAndOnlyTheDateChanges() {
        // The site sends the stored event object as the update body;
        // the server merges over the stored event, so kind/callType
        // survive even though the body only carries the edit fields.
        val ev = CalendarEvent(
            id = "e1", title = "McDonald's shift", startTime = "15:00",
            endTime = "21:00", time = "EVP", forPerson = "Luke",
        )
        val body = moveCalendarEventBody(ev, "Luke")
        assertEquals(JsonPrimitive("McDonald's shift"), body["title"])
        assertEquals(JsonPrimitive("15:00"), body["startTime"])
        assertEquals(JsonPrimitive("21:00"), body["endTime"])
        assertEquals(JsonPrimitive("EVP"), body["time"])
        assertEquals(JsonPrimitive("Luke"), body["for"])
        assertEquals(JsonPrimitive("Luke"), body["author"])
        assertFalse(body.containsKey("repeat"))
    }

    // ---- Device sync times (calendar-feed.ics.js rules) ----

    @Test
    fun timedEventKeepsItsPerthTimes() {
        val day = LocalDate.of(2026, 12, 4)
        val times = deviceEventTimes(day, "15:00", "21:00")
        assertFalse(times.allDay)
        assertEquals("2026-12-04T15:00", at(times.startMillis).toString())
        assertEquals("2026-12-04T21:00", at(times.endMillis).toString())
    }

    @Test
    fun missingEndDefaultsToSixtyMinutes() {
        val day = LocalDate.of(2026, 12, 4)
        val times = deviceEventTimes(day, "15:00", "")
        assertEquals("2026-12-04T16:00", at(times.endMillis).toString())
    }

    @Test
    fun endBeforeStartRollsToTheNextDay() {
        // Overnight shift 21:00–02:00, like the feed's endTotal += 24h.
        val day = LocalDate.of(2026, 12, 4)
        val times = deviceEventTimes(day, "21:00", "02:00")
        assertEquals("2026-12-04T21:00", at(times.startMillis).toString())
        assertEquals("2026-12-05T02:00", at(times.endMillis).toString())
    }

    @Test
    fun noStartTimeBecomesAnAllDayEvent() {
        val day = LocalDate.of(2026, 12, 25)
        val times = deviceEventTimes(day, "", "")
        assertTrue(times.allDay)
        assertEquals("2026-12-25T00:00", at(times.startMillis).toString())
        assertEquals("2026-12-26T00:00", at(times.endMillis).toString())
    }

    @Test
    fun invalidStartTimeBecomesAnAllDayEvent() {
        val day = LocalDate.of(2026, 12, 25)
        assertTrue(deviceEventTimes(day, "25:99", "26:00").allDay)
    }

    // ---- Device sync titles/descriptions (feed wording) ----

    @Test
    fun callTitleMatchesTheFeed() {
        val ev = CalendarEvent(id = "c1", kind = "whatsapp-call", callType = "video", title = "WhatsApp video call")
        assertEquals("WhatsApp video call", deviceSyncTitle(ev))
    }

    @Test
    fun blankTitleFallsBackToOurEvent() {
        assertEquals("Our event", deviceSyncTitle(CalendarEvent(id = "e1")))
    }

    @Test
    fun callDescriptionListsDurationAndStarter() {
        val ev = CalendarEvent(
            id = "c1", kind = "whatsapp-call", callType = "voice",
            durationMinutes = 42, initiatedBy = "Charlotte",
        )
        assertEquals("Duration: 42 minutes · Started by: Charlotte", deviceSyncDescription(ev))
    }

    // ---- Yearly specials (special-dates.js, feed RRULE:FREQ=YEARLY) ----

    @Test
    fun specialsAreYearlyAllDayEvents() {
        val items = specialSyncItems(2026)
        assertEquals(3, items.size)
        assertEquals("special:charlotte-birthday", items[0].key)
        assertEquals("🎂 Charlotte’s birthday", items[0].title)
        assertEquals("FREQ=YEARLY", items[0].rrule)
        assertTrue(items.all { it.allDay })
        assertEquals("2026-03-09T00:00", at(items[0].startMillis).toString())
        assertEquals("2026-07-21T00:00", at(items[1].startMillis).toString())
        assertEquals("2026-10-26T00:00", at(items[2].startMillis).toString())
    }

    // ---- Quiet days (apart ranges, feed all-day ranges) ----

    @Test
    fun quietDaysBecomeOneAllDayRangeEach() {
        val items = quietDaySyncItems(
            listOf(ApartEntry(id = "a1", from = "2026-12-10", until = "2026-12-12", note = "Exams", author = "Charlotte")),
        )
        assertEquals(1, items.size)
        assertEquals("quiet:a1", items[0].key)
        assertEquals("🌙 Charlotte · quiet days", items[0].title)
        assertEquals("Exams", items[0].description)
        assertEquals("2026-12-10T00:00", at(items[0].startMillis).toString())
        assertEquals("2026-12-13T00:00", at(items[0].endMillis).toString())
    }

    @Test
    fun quietDaysSkipBadRanges() {
        val items = quietDaySyncItems(
            listOf(
                ApartEntry(id = "bad", from = "2026-12-12", until = "2026-12-10"),
                ApartEntry(id = "", from = "2026-12-10", until = "2026-12-12"),
                ApartEntry(id = "nope", from = "not-a-date", until = "2026-12-12"),
            ),
        )
        assertTrue(items.isEmpty())
    }

    // ---- Whole feed flattening ----

    @Test
    fun buildSyncItemsCoversEventsQuietDaysAndSpecials() {
        val events = mapOf(
            "2026-12-04" to listOf(
                CalendarEvent(id = "e1", title = "Shift", startTime = "15:00", endTime = "21:00"),
                CalendarEvent(title = "No id — untrackable, skipped"),
                CalendarEvent(id = "e2", title = "Special", specialDate = true),
            ),
            "bad-date" to listOf(CalendarEvent(id = "e3", title = "Bad date, skipped")),
        )
        val items = buildSyncItems(
            events,
            listOf(ApartEntry(id = "a1", from = "2026-12-10", until = "2026-12-10", author = "Luke")),
            2026,
        )
        // 1 stored event + 1 quiet range + 3 yearly specials.
        assertEquals(5, items.size)
        assertEquals(listOf("event:e1", "quiet:a1", "special:charlotte-birthday", "special:luke-birthday", "special:anniversary"), items.map { it.key })
    }
}
