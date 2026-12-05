package com.charlotte.luke.nativeapp.logic

import com.charlotte.luke.nativeapp.data.CalendarEvent
import com.charlotte.luke.nativeapp.data.CalendarResponse

/**
 * What a calendar load resolved to: fresh data from the site,
 * last-saved data, or nothing at all.
 *
 * A first fetch that fails (dead Wi-Fi, a dropped request) must not
 * leave the calendar empty until a manual retry: the calendar always
 * has events, so a successful-but-empty answer is treated as
 * suspicious too, and the last-saved events win over it.
 */
data class CalendarLoadOutcome(
    val events: Map<String, List<CalendarEvent>>,
    /** Showing last-saved events instead of fresh ones. */
    val stale: Boolean,
    /** The fetch itself failed (no fresh answer at all). */
    val failed: Boolean,
)

fun decideCalendarLoad(
    result: Result<CalendarResponse>,
    cache: Map<String, List<CalendarEvent>>?,
): CalendarLoadOutcome {
    val fresh = result.getOrNull()
    if (fresh != null && fresh.events.isNotEmpty()) {
        return CalendarLoadOutcome(fresh.events, stale = false, failed = false)
    }
    val cached = cache?.takeIf { it.isNotEmpty() }
    if (cached != null) {
        return CalendarLoadOutcome(cached, stale = true, failed = result.isFailure)
    }
    return CalendarLoadOutcome(emptyMap(), stale = false, failed = result.isFailure)
}
