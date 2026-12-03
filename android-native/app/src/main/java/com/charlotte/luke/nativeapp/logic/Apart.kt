package com.charlotte.luke.nativeapp.logic

import java.time.LocalDate

// Quiet days (Apart) — port of apart.html's inline helpers.
// Entries: {id, from, until, note, author, createdAt}, both dates
// included. Only the person who adds a set can remove it.

enum class ApartStatus { ACTIVE, UPCOMING, PAST }

fun apartStatusOf(from: String, until: String, today: LocalDate): ApartStatus {
    val todayKey = today.toString()
    return when {
        todayKey >= from && todayKey <= until -> ApartStatus.ACTIVE
        todayKey < from -> ApartStatus.UPCOMING
        else -> ApartStatus.PAST
    }
}

fun apartStatusLabel(status: ApartStatus): String = when (status) {
    ApartStatus.ACTIVE -> "On now"
    ApartStatus.UPCOMING -> "Upcoming"
    ApartStatus.PAST -> "Past"
}

// Active first, then upcoming, then past; newest start first within each.
fun <T> sortApartEntries(
    entries: List<T>,
    fromOf: (T) -> String,
    statusOf: (T) -> ApartStatus,
): List<T> {
    val order = mapOf(ApartStatus.ACTIVE to 0, ApartStatus.UPCOMING to 1, ApartStatus.PAST to 2)
    return entries.sortedWith(
        compareBy<T> { order[statusOf(it)] ?: 2 }
            .thenByDescending { fromOf(it) }
    )
}

// "Day N of M" while a set of quiet days is active (both ends included).
fun apartActiveDayCount(from: String, until: String, today: LocalDate): Pair<Int, Int> {
    val fromDate = parseDateKey(from) ?: return 1 to 1
    val untilDate = parseDateKey(until) ?: return 1 to 1
    val elapsed = java.time.temporal.ChronoUnit.DAYS.between(fromDate, today).toInt() + 1
    val total = java.time.temporal.ChronoUnit.DAYS.between(fromDate, untilDate).toInt() + 1
    return elapsed to total
}
