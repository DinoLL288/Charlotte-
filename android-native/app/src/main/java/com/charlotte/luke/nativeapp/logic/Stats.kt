package com.charlotte.luke.nativeapp.logic

import com.charlotte.luke.nativeapp.data.Note
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// Stats (stats.html): our numbers, counted and celebrated. The seven
// stat cards come from the same live sources as the site (notes,
// gallery photos, playful-state tokens and finds, bathroom events,
// days together, the vault), the activity heatmap is built from this
// month's bathroom check-ins, and the recent milestones are the last
// three notes.

data class StatMilestone(
    val icon: String,
    val text: String,
    val date: String,
)

/** Heatmap level for a day, exactly like stats.html's buildHeatmap:
 * 0 = none, 1–4 = quartiles of the month's busiest day. */
fun heatmapLevel(count: Int, maxCount: Int): Int {
    if (count == 0) return 0
    val max = maxOf(1, maxCount)
    return when {
        count <= max * 0.25 -> 1
        count <= max * 0.5 -> 2
        count <= max * 0.75 -> 3
        else -> 4
    }
}

data class HeatmapCell(
    val day: Int, // 0 = blank padding cell before the 1st
    val count: Int,
    val level: Int,
)

/** One cell per calendar slot of the given month (blank padding first,
 * so the 1st lands under the right weekday — Sunday first, like the
 * site's getDay()). [eventDays] are ISO timestamps of the events. */
fun buildHeatmapCells(year: Int, month: Int, eventDays: List<String>): List<HeatmapCell> {
    val first = LocalDate.of(year, month, 1)
    val daysInMonth = first.lengthOfMonth()
    // java.time: Monday=1..Sunday=7; the site's getDay() is Sunday=0.
    val firstDay = first.dayOfWeek.value % 7
    val counts = mutableMapOf<Int, Int>()
    eventDays.forEach { iso ->
        val date = runCatching { java.time.Instant.parse(iso) }
            .getOrNull()?.atZone(PERTH)?.toLocalDate()
            ?: parseDateKey(iso.take(10))
            ?: return@forEach
        if (date.year == year && date.monthValue == month) {
            counts[date.dayOfMonth] = (counts[date.dayOfMonth] ?: 0) + 1
        }
    }
    val maxCount = maxOf(1, counts.values.maxOrNull() ?: 0)
    val cells = mutableListOf<HeatmapCell>()
    repeat(firstDay) { cells.add(HeatmapCell(day = 0, count = 0, level = 0)) }
    for (day in 1..daysInMonth) {
        val count = counts[day] ?: 0
        cells.add(HeatmapCell(day = day, count = count, level = heatmapLevel(count, maxCount)))
    }
    return cells
}

private val milestoneDate = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

/** The last three notes, newest first, as milestones — the site shows
 * `Note: "<title or body, first 40 chars>"` with a "d MMM" date. */
fun recentNoteMilestones(notes: List<Note>): List<StatMilestone> {
    return notes.takeLast(3).reversed().map { note ->
        val date = runCatching { java.time.Instant.parse(note.date) }
            .getOrNull()?.atZone(PERTH)?.toLocalDate()
            ?: parseDateKey(note.date.take(10))
        StatMilestone(
            icon = "✉️",
            text = "Note: \"${(note.title.ifBlank { note.body }).take(40)}\"",
            date = date?.format(milestoneDate) ?: "",
        )
    }
}
