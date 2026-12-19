package com.charlotte.luke.nativeapp.logic

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// Bathroom tracker — port of assets/js/bathroom.js (pure helpers).
// Events are {id, user, action: "start"|"return", at, addedLater}.
// A break pairs a start with the next return; a start with no return
// is still open (return missing). Leaderboard counts start events only.

data class BathroomBreak(
    val user: String,
    val startAt: String?,
    val endAt: String?,
    val returnMissing: Boolean,
    val startAddedLater: Boolean = false,
    val endAddedLater: Boolean = false,
)

data class BathroomEvent(
    val id: String = "",
    val user: String = "",
    val action: String = "",
    val at: String = "",
    val addedLater: Boolean = false,
)

// Pair start/return events into breaks, newest first — same rules as
// bathroom.js buildBreaks, including the dedupe of added-later events
// that share an action and a minute.
fun buildBathroomBreaks(events: List<BathroomEvent>): List<BathroomBreak> {
    val perUser = mutableMapOf<String, MutableList<BathroomBreak>>()
    for (name in listOf("Charlotte", "Luke")) {
        var open: BathroomBreak? = null
        val seen = mutableSetOf<String>()
        val mine = events.filter { it.user == name }
            .sortedBy { runCatching { Instant.parse(it.at) }.getOrNull() ?: Instant.EPOCH }
            .filter { event ->
                if (!event.addedLater) return@filter true
                val minute = runCatching { Instant.parse(event.at).epochSecond / 60 }.getOrNull() ?: 0L
                val signature = "${event.action}:$minute"
                if (seen.contains(signature)) return@filter false
                seen.add(signature)
                true
            }
        val list = mutableListOf<BathroomBreak>()
        for (event in mine) {
            if (event.action == "start") {
                // A start while one is still open closes the old
                // break as "Return not recorded": the copy has to be
                // written back into the list — the old code only
                // copied the local variable, so the list kept the
                // open break. lastIndexOf, not indexOf: two breaks
                // can hold identical fields, and the open one is
                // always the most recently added.
                if (open != null) {
                    val idx = list.lastIndexOf(open)
                    if (idx >= 0) list[idx] = open.copy(returnMissing = true)
                }
                open = BathroomBreak(user = name, startAt = event.at, endAt = null, returnMissing = false, startAddedLater = event.addedLater)
                list.add(open)
            } else if (event.action == "return") {
                if (open != null) {
                    val idx = list.lastIndexOf(open)
                    val finished = open.copy(endAt = event.at, returnMissing = false, endAddedLater = event.addedLater)
                    if (idx >= 0) list[idx] = finished
                    open = null
                } else {
                    list.add(BathroomBreak(user = name, startAt = null, endAt = event.at, returnMissing = false, endAddedLater = event.addedLater))
                }
            }
        }
        if (open != null) {
            val idx = list.lastIndexOf(open)
            if (idx >= 0) list[idx] = open.copy(returnMissing = true)
        }
        perUser[name] = list
    }
    return listOf("Charlotte", "Luke").flatMap { perUser[it] ?: emptyList() }
        .sortedByDescending { runCatching { Instant.parse(it.startAt ?: it.endAt ?: "") }.getOrNull() ?: Instant.EPOCH }
}

// Leaderboard counts for one period: 'day' | 'month' | 'year' | 'all'.
fun bathroomLeaderboardCounts(
    daily: Map<String, Map<String, Int>>,
    allTime: Map<String, Int>,
    period: String,
    today: LocalDate,
): Map<String, Int> {
    val counts = mutableMapOf("Charlotte" to 0, "Luke" to 0)
    if (period == "all") {
        for (name in counts.keys) counts[name] = allTime[name] ?: 0
    } else {
        val todayKey = today.toString()
        val month = todayKey.substring(0, 7)
        val year = todayKey.substring(0, 4)
        for ((day, users) in daily) {
            val include = (period == "day" && day == todayKey) ||
                (period == "month" && day.startsWith(month)) ||
                (period == "year" && day.startsWith(year))
            if (include) {
                for (name in counts.keys) counts[name] = (counts[name] ?: 0) + (users[name] ?: 0)
            }
        }
    }
    return counts
}

fun bathroomLeaderboardLabel(period: String): String = when (period) {
    "day" -> "Today"
    "month" -> "This month"
    "year" -> "This year"
    else -> "All time"
}

// "Today" / "Yesterday" / long date for a history day group.
fun bathroomDayLabel(dayKey: String, today: LocalDate): String {
    val date = parseDateKey(dayKey) ?: return dayKey
    return when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH))
    }
}

// Perth date key (YYYY-MM-DD) for an ISO instant, like bathroom.js dateKey.
fun bathroomDayKey(iso: String): String {
    val instant = runCatching { Instant.parse(iso) }.getOrNull() ?: return ""
    return instant.atZone(ZoneId.of("Australia/Perth")).toLocalDate().toString()
}
