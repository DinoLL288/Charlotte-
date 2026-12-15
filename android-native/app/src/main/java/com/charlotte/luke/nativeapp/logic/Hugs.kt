package com.charlotte.luke.nativeapp.logic

import com.charlotte.luke.nativeapp.data.HugLogEntry
import java.time.LocalDate
import java.time.ZonedDateTime

// Send a hug — port of the pure helpers in assets/js/hugs.js.
// friendlyAgo lives in Notifications.kt and is reused here, not duplicated.
//
// Naming note: Countdown.kt already has perthToday(): LocalDate, so the
// YYYY-MM-DD string version is perthTodayKey — same Perth date, string form.

/** Today's date in Perth (where Luke and Charlotte both are), as YYYY-MM-DD. */
fun perthTodayKey(now: ZonedDateTime = perthNow()): String =
    now.withZoneSameInstant(PERTH).toLocalDate().toString()

/** The Perth date (YYYY-MM-DD) an ISO timestamp falls on. */
fun perthDateOf(iso: String): String {
    val instant = runCatching { java.time.Instant.parse(iso) }.getOrNull() ?: return ""
    return instant.atZone(PERTH).toLocalDate().toString()
}

/** The other person — hugs always go to the one who isn't you. */
fun otherPerson(user: String): String = if (user == "Luke") "Charlotte" else "Luke"

/** How many hugs were sent on a Perth date. */
fun hugsOnDay(log: List<HugLogEntry>, day: String): Int =
    log.count { perthDateOf(it.at) == day }

/** How many hugs one person sent on a Perth date. */
fun hugsFromOnDay(log: List<HugLogEntry>, person: String, day: String): Int =
    log.count { it.by == person && perthDateOf(it.at) == day }

/** The most recent hug from anyone, or null. */
fun lastHug(log: List<HugLogEntry>): HugLogEntry? = log.lastOrNull()

/** The most recent hug from one person, or null. */
fun lastHugFrom(log: List<HugLogEntry>, person: String): HugLogEntry? =
    log.lastOrNull { it.by == person }

/**
 * Days in a row (Perth dates) with at least one hug, counting back from
 * today — or from yesterday if nobody has hugged yet today. A gap breaks
 * the streak; missing a day is fine, it just restarts.
 */
fun hugStreak(log: List<HugLogEntry>, today: String): Int {
    val days = log.map { perthDateOf(it.at) }.filter { it.isNotEmpty() }.toSet()
    if (days.isEmpty()) return 0
    var cursor = runCatching { LocalDate.parse(today) }.getOrNull() ?: return 0
    if (cursor.toString() !in days) cursor = cursor.minusDays(1)
    if (cursor.toString() !in days) return 0
    var streak = 0
    while (cursor.toString() in days) {
        streak += 1
        cursor = cursor.minusDays(1)
    }
    return streak
}

/**
 * Hugs from the other person sent after the viewer last looked
 * (ISO timestamp), oldest first. With no last-seen time there is
 * nothing to call "waiting" — the latest hug line covers it.
 */
fun waitingHugs(log: List<HugLogEntry>, user: String, lastSeenIso: String?): List<HugLogEntry> {
    if (lastSeenIso.isNullOrBlank()) return emptyList()
    val seen = runCatching { java.time.Instant.parse(lastSeenIso) }.getOrNull() ?: return emptyList()
    val other = otherPerson(user)
    return log.filter { entry ->
        entry.by == other &&
            (runCatching { java.time.Instant.parse(entry.at) }.getOrNull()?.isAfter(seen) ?: false)
    }
}
