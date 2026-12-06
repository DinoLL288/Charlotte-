package com.charlotte.luke.nativeapp.logic

import com.charlotte.luke.nativeapp.data.CalendarEvent
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

val PERTH: ZoneId = ZoneId.of("Australia/Perth")

fun perthToday(): LocalDate = ZonedDateTime.now(PERTH).toLocalDate()
fun perthNow(): ZonedDateTime = ZonedDateTime.now(PERTH)
fun perthDateKey(date: LocalDate): String = date.toString() // YYYY-MM-DD

/** Yearly special dates from assets/js/special-dates.js. */
data class SpecialDate(val id: String, val title: String, val monthDay: String, val icon: String)

val SPECIAL_DATES = listOf(
    SpecialDate("charlotte-birthday", "Charlotte’s birthday", "03-09", "🎂"),
    SpecialDate("luke-birthday", "Luke’s birthday", "07-21", "🎂"),
    SpecialDate("anniversary", "Our anniversary", "10-26", "💛"),
)

data class NextUp(
    val icon: String,
    val title: String,
    val dateKey: String,
    val startTime: String,
    val at: ZonedDateTime,
    val special: Boolean,
)

// Port of assets/js/next-up.js: only plans for both of us, or quiet days,
// drive the countdown. Job shifts, WhatsApp calls and single-person events
// never do.
fun isCountdownEvent(ev: CalendarEvent): Boolean {
    if (ev.specialDate) return false
    if (ev.kind == "whatsapp-call") return false
    if (ev.title.lowercase().contains("job shift")) return false
    if (ev.quietDay) return true
    if (ev.forPerson == "Luke" || ev.forPerson == "Charlotte") return false
    return true
}

// parseDateKey lives in Dates.kt (same package) — the identical
// private copy that used to sit here conflicted with it and broke
// the build, so it was removed.
private fun applyStartTime(day: LocalDate, startTime: String): ZonedDateTime? {
    val match = Regex("""^(\d{1,2}):(\d{2})""").find(startTime) ?: return null
    val hour = match.groupValues[1].toInt()
    val minute = match.groupValues[2].toInt()
    // Bad stored times (24:00, 12:60, 99:99) must read as "no clock
    // time", never throw during Hub composition.
    if (hour !in 0..23 || minute !in 0..59) return null
    return ZonedDateTime.of(LocalDateTime.of(day, java.time.LocalTime.of(hour, minute)), PERTH)
}

fun nextOccurrence(monthDay: String, now: ZonedDateTime): ZonedDateTime {
    val parts = monthDay.split("-")
    val month = parts[0].toInt()
    val day = parts[1].toInt()
    var at = ZonedDateTime.of(LocalDate.of(now.year, month, day), java.time.LocalTime.MIDNIGHT, PERTH)
    if (at < now.toLocalDate().atStartOfDay(PERTH)) {
        at = ZonedDateTime.of(LocalDate.of(now.year + 1, month, day), java.time.LocalTime.MIDNIGHT, PERTH)
    }
    return at
}

fun findNextUp(
    events: Map<String, List<CalendarEvent>>,
    specialDates: List<SpecialDate> = SPECIAL_DATES,
    now: ZonedDateTime = perthNow(),
): NextUp? {
    val today = now.toLocalDate()
    val candidates = mutableListOf<NextUp>()
    for ((dateKey, list) in events) {
        val day = parseDateKey(dateKey) ?: continue
        for (ev in list) {
            if (!isCountdownEvent(ev)) continue
            val at = applyStartTime(day, ev.startTime) ?: day.atStartOfDay(PERTH)
            if (ev.startTime.isNotBlank() && at <= now) continue
            if (ev.startTime.isBlank() && day < today) continue
            candidates += NextUp(
                icon = "💛",
                title = ev.title.trim().ifBlank { "Something lovely" },
                dateKey = dateKey,
                startTime = ev.startTime,
                at = at,
                special = false,
            )
        }
    }
    for (item in specialDates) {
        val at = nextOccurrence(item.monthDay, now)
        candidates += NextUp(
            icon = item.icon,
            title = item.title,
            dateKey = at.toLocalDate().toString(),
            startTime = "",
            at = at,
            special = true,
        )
    }
    if (candidates.isEmpty()) return null
    return candidates.sortedWith(
        compareBy<NextUp> { it.at.toLocalDate() }
            .thenBy { if (it.special) 1 else 0 }
            .thenBy { it.at },
    ).first()
}

/** "2d 4h 12m" style countdown text. */
fun countdownText(at: ZonedDateTime, now: ZonedDateTime = perthNow()): String {
    var seconds = java.time.Duration.between(now, at).seconds.coerceAtLeast(0)
    val days = seconds / 86400
    seconds %= 86400
    val hours = seconds / 3600
    seconds %= 3600
    val minutes = seconds / 60
    val secs = seconds % 60
    return buildList {
        add("${days}d")
        add("${hours}h")
        add("${minutes}m")
        add("${secs}s")
    }.joinToString(" ")
}

data class CountdownWords(val headline: String, val detail: String)

private val countdownDayFormat = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.ENGLISH)
private val countdownClockFormat = java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH)

// Port of describeCountdown in assets/js/next-up.js — human words for how
// far away `target` is. Headline is the big countdown, detail names the
// plan and when it is ("Date night · Sat 5 Dec, 6:00 PM").
fun describeCountdown(target: NextUp, now: ZonedDateTime = perthNow()): CountdownWords {
    val diffMs = java.time.Duration.between(now, target.at).toMillis()
    val whenText = target.at.format(countdownDayFormat) +
        if (target.startTime.isNotBlank()) ", ${target.at.format(countdownClockFormat)}" else ""
    val detail = "${target.title} · $whenText"
    val today = now.toLocalDate()
    val targetDay = target.at.toLocalDate()
    val dayDiff = java.time.temporal.ChronoUnit.DAYS.between(today, targetDay)
    if (dayDiff <= 0) {
        if (target.startTime.isNotBlank() && diffMs > 0) {
            val mins = diffMs / 60000
            if (mins < 60) {
                return CountdownWords(
                    headline = "in $mins ${if (mins == 1L) "minute" else "minutes"}",
                    detail = detail,
                )
            }
            val hours = mins / 60
            val rem = mins % 60
            val inText = "in ${hours}h" + if (rem > 0) " ${rem}m" else ""
            return CountdownWords(
                headline = "today at ${target.at.format(countdownClockFormat)}",
                detail = "$detail · $inText",
            )
        }
        return CountdownWords(headline = "Today!", detail = detail)
    }
    if (dayDiff == 1L) return CountdownWords(headline = "Tomorrow · ${countdownText(target.at, now)}", detail = detail)
    return CountdownWords(headline = countdownText(target.at, now), detail = detail)
}
