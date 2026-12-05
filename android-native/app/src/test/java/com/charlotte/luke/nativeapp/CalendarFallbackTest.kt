package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.CalendarEvent
import com.charlotte.luke.nativeapp.data.CalendarResponse
import com.charlotte.luke.nativeapp.logic.decideCalendarLoad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The calendar must not go empty on a failed first fetch: the
 * last-saved events win over a failure and over a suspicious
 * successful-but-empty answer.
 */
class CalendarFallbackTest {

    private val cache = mapOf(
        "2026-12-05" to listOf(CalendarEvent(title = "Date night", startTime = "18:00")),
    )
    private val fresh = mapOf(
        "2026-12-06" to listOf(CalendarEvent(title = "Trip")),
    )

    @Test
    fun freshEventsWinWhenTheFetchSucceeds() {
        val outcome = decideCalendarLoad(Result.success(CalendarResponse(events = fresh)), cache)
        assertEquals(fresh, outcome.events)
        assertFalse(outcome.stale)
        assertFalse(outcome.failed)
    }

    @Test
    fun failedFetchFallsBackToTheCache() {
        val outcome = decideCalendarLoad(Result.failure(IllegalStateException("No connection")), cache)
        assertEquals(cache, outcome.events)
        assertTrue(outcome.stale)
        assertTrue(outcome.failed)
    }

    @Test
    fun successfulButEmptyAnswerFallsBackToTheCache() {
        val outcome = decideCalendarLoad(Result.success(CalendarResponse(events = emptyMap())), cache)
        assertEquals(cache, outcome.events)
        assertTrue(outcome.stale)
        assertFalse(outcome.failed)
    }

    @Test
    fun failedFetchWithNoCacheStaysEmpty() {
        val outcome = decideCalendarLoad(Result.failure(IllegalStateException("No connection")), null)
        assertTrue(outcome.events.isEmpty())
        assertFalse(outcome.stale)
        assertTrue(outcome.failed)
    }

    @Test
    fun successfulEmptyAnswerWithNoCacheIsGenuinelyEmpty() {
        val outcome = decideCalendarLoad(Result.success(CalendarResponse(events = emptyMap())), null)
        assertTrue(outcome.events.isEmpty())
        assertFalse(outcome.stale)
        assertFalse(outcome.failed)
    }

    @Test
    fun emptyCacheCountsAsNoCache() {
        val outcome = decideCalendarLoad(Result.failure(IllegalStateException("No connection")), emptyMap())
        assertTrue(outcome.events.isEmpty())
        assertFalse(outcome.stale)
        assertTrue(outcome.failed)
    }
}
