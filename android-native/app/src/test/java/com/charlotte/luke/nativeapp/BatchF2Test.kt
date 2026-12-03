package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.CalendarEvent
import com.charlotte.luke.nativeapp.data.dragMoveAllowed
import com.charlotte.luke.nativeapp.data.moveCalendarEventBody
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
}
