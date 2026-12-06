package com.charlotte.luke.nativeapp.logic

import com.charlotte.luke.nativeapp.data.CalendarEvent
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class WeekDay(val dateKey: String, val label: String, val items: List<WeekItem>)
data class WeekItem(val title: String, val time: String)

// Port of assets/js/calendar-hub.js: the week panel is an agenda — job
// shifts, kisses and quiet days belong in it. Logged WhatsApp calls are
// history, not plans, so they stay out.
fun isWeekEvent(ev: CalendarEvent): Boolean = ev.kind != "whatsapp-call"

private fun applyTime(day: LocalDate, hhmm: String): ZonedDateTime? {
    val match = Regex("""^(\d{1,2}):(\d{2})""").find(hhmm) ?: return null
    val hour = match.groupValues[1].toInt()
    val minute = match.groupValues[2].toInt()
    // Bad stored times (24:00, 12:60, 99:99) must read as "no clock
    // time", never throw during Hub composition.
    if (hour !in 0..23 || minute !in 0..59) return null
    return ZonedDateTime.of(day, LocalTime.of(hour, minute), PERTH)
}

private val clockFormat = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

// "3:00 PM – 9:00 PM", "3:00 PM", or "All day". Clock times win when they
// exist: the roster scanner stores a shift's break note in `time`, and the
// panel must still show the shift's hours.
fun formatEventTime(ev: CalendarEvent, day: LocalDate): String {
    val start = applyTime(day, ev.startTime)
    if (start != null) {
        val end = applyTime(day, ev.endTime)
        return if (end != null) "${start.format(clockFormat)} – ${end.format(clockFormat)}"
        else start.format(clockFormat)
    }
    if (ev.time.isNotBlank()) return ev.time
    return "All day"
}

private val dayLabelFormat = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

fun weekDays(
    events: Map<String, List<CalendarEvent>>,
    now: ZonedDateTime = perthNow(),
): List<WeekDay> {
    val today = now.toLocalDate()
    val days = mutableListOf<WeekDay>()
    for (offset in 0 until 7) {
        val day = today.plusDays(offset.toLong())
        val list = events[day.toString()] ?: emptyList()
        val items = mutableListOf<Triple<String, String, Long>>()
        for (ev in list) {
            if (!isWeekEvent(ev)) continue
            val start = applyTime(day, ev.startTime)
            val end = applyTime(day, ev.endTime)
            // An event that has already ended is behind us; an all-day
            // event counts for the whole day, and a timed event with no end
            // counts until its start passes.
            if (end != null && end <= now) continue
            if (end == null && start != null && start <= now) continue
            items += Triple(
                ev.title.trim().ifBlank { "Something" },
                formatEventTime(ev, day),
                start?.toEpochSecond() ?: 0,
            )
        }
        if (items.isEmpty()) continue
        // All-day events first, then by start time.
        val sorted = items.sortedWith(compareBy<Triple<String, String, Long>> { if (it.third == 0L) 0 else 1 }.thenBy { it.third })
        val label = when (offset) {
            0 -> "Today"
            1 -> "Tomorrow"
            else -> day.format(dayLabelFormat)
        }
        days += WeekDay(day.toString(), label, sorted.map { WeekItem(it.first, it.second) })
    }
    return days
}
