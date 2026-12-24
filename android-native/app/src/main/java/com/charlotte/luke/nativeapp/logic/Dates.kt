package com.charlotte.luke.nativeapp.logic

import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dateTime12h = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", Locale.ENGLISH)
private val longDate = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)
private val monthYear = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
private val shortDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

/** "27 Nov 2026, 10:41 PM" in Perth time — the journal's entry dates. */
fun formatEntryDateTime(iso: String): String {
    val instant = runCatching { Instant.parse(iso) }.getOrNull() ?: return ""
    return instant.atZone(PERTH).format(dateTime12h)
}

/** "27 November 2026" from a "YYYY-MM-DD" key (timeline / story dates). */
fun formatLongDate(dateKey: String): String {
    val date = parseDateKey(dateKey) ?: return dateKey
    return date.format(longDate)
}

/** "27 Nov 2026" from an ISO instant. */
fun formatShortDate(iso: String): String {
    val instant = runCatching { Instant.parse(iso) }.getOrNull() ?: return ""
    return instant.atZone(PERTH).format(shortDate)
}

private val dayMonth = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

/** "22 Dec" from an ISO instant, in Perth time; "" when it cannot be parsed. */
fun formatDayMonth(iso: String): String {
    val instant = runCatching { Instant.parse(iso) }.getOrNull() ?: return ""
    return instant.atZone(PERTH).format(dayMonth)
}

/** "October 2026" from a "YYYY-MM" key (story month headings). */
fun formatMonthYear(monthKey: String): String {
    val date = runCatching { LocalDate.parse("$monthKey-01") }.getOrNull() ?: return monthKey
    return date.format(monthYear)
}

fun parseDateKey(dateKey: String): LocalDate? =
    runCatching { LocalDate.parse(dateKey) }.getOrNull()
