package com.charlotte.luke.nativeapp.logic

import com.charlotte.luke.nativeapp.data.calendarEventBody
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.json.JsonObject

// Roster screenshot parser — a faithful Kotlin port of the website's
// assets/js/roster-scan.js (pure functions, no DOM, no network).
// It turns the text read from a McDonald's myJob roster screenshot
// into calendar shifts. The screenshot itself is never uploaded or
// stored anywhere; only the shift details the user confirms are saved
// as calendar events (see ui/RosterScanScreen.kt).
//
// Porting notes (keep these in step with roster-scan.js):
// - Same regexes, same OCR-quirk handling (0 read as O, ':' read as
//   '.', "PI" misread as "Pl"/"P1"), same event shape.
// - The JS exports DATE_RE for its node tests; it is kept here as
//   ROSTER_DATE_RE and covered by RosterScanTest for the same reason.
//   The parser itself uses HEADER_RE, exactly like the JS parse path.
// - Overnight shifts are stored VERBATIM (start and end as parsed),
//   exactly like the website's buildShiftEvent does. The group site's
//   port is different on purpose: it clears a cross-midnight end time
//   and puts "Ends … (next day)" in its notes, because its calendar
//   API shape is flat ({action, title, date, startTime, endTime,
//   notes, addedBy}). The Charlotte site stores the times as-is — its
//   API only normalises the HH:MM format, its calendar page renders
//   "start – end" verbatim, and its eventStatus only guards the
//   status label (end <= start reads as start + 60 minutes). The
//   app's formatEventTime renders the same verbatim pair, so the
//   scanner matches the site by storing the times unchanged.

/** One shift parsed from a roster screenshot. Times are 24-hour "HH:MM". */
data class RosterShift(
    val date: String,
    val startTime: String = "",
    val endTime: String = "",
    val location: String = "",
    val role: String = "",
    val breakText: String = "",
    val hours: String = "",
)

private val MONTHS = mapOf(
    "jan" to "01", "feb" to "02", "mar" to "03", "apr" to "04",
    "may" to "05", "jun" to "06", "jul" to "07", "aug" to "08",
    "sep" to "09", "sept" to "09", "oct" to "10", "nov" to "11",
    "dec" to "12",
)

private val WEEKDAYS = listOf(
    "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
    "mon", "tue", "tues", "wed", "thu", "thur", "thurs", "fri", "sat", "sun",
)

// A date like "04/Dec/2026", "4 Dec 2026" or "04-Dec-2026".
// OCR sometimes reads 0 as O, so digits allow O/o and are fixed up.
internal val ROSTER_DATE_RE = Regex(
    """^(\d{1,2}|[Oo]\d|\d[Oo])\s*[/\-\s]\s*([A-Za-z]{3,9})\s*[/\-\s]\s*([0-9Oo]{4})$""",
)

// A shift block starts with a weekday + date, or a bare date, at the
// start of a line: "Friday 04/Dec/2026" or "04/Dec/2026".
private val HEADER_RE = Regex(
    """^(?:(${WEEKDAYS.joinToString("|")})\s+)?(\d{1,2}|[Oo]\d|\d[Oo])\s*[/\-\s]\s*([A-Za-z]{3,9})\s*[/\-\s]\s*([0-9Oo]{4})""",
    RegexOption.IGNORE_CASE,
)

// "4:00 PM", "4:00PM", "4.00 PM" (OCR often reads ':' as '.').
private val TIME_RE = Regex(
    """(\d{1,2})\s*[:.]\s*(\d{2})\s*([AP])\.?\s*M\.?""",
    RegexOption.IGNORE_CASE,
)

private val WHITESPACE_RE = Regex("""\s+""")

private fun fixDigits(value: String): String = value.replace("O", "0").replace("o", "0")

private fun monthNumber(name: String): String? = MONTHS[name.lowercase()]

private fun parseRosterDate(day: String, monthName: String, year: String): String? {
    val month = monthNumber(monthName) ?: return null
    val d = fixDigits(day).toIntOrNull() ?: return null
    val y = fixDigits(year).toIntOrNull() ?: return null
    if (d < 1 || d > 31) return null
    if (y < 2000 || y > 2100) return null
    // LocalDate.of throws on an impossible date (31 Feb, 31 Apr),
    // the same guard as the JS Date.UTC rollover check.
    return runCatching { LocalDate.of(y, month.toInt(), d).toString() }.getOrNull()
}

// Match a 12-hour time ("4:00 PM") anywhere in a value.
private fun matchTime(value: String) = TIME_RE.find(value.trim())

/** "4:00 PM" -> "16:00". Returns "" when the value is not a 12-hour time. */
fun to24Hour(value: String): String {
    val match = matchTime(value) ?: return ""
    var hours = match.groupValues[1].toIntOrNull() ?: return ""
    val minutes = match.groupValues[2].toIntOrNull() ?: return ""
    if (hours < 1 || hours > 12 || minutes > 59) return ""
    val isPm = match.groupValues[3].uppercase() == "P"
    if (isPm && hours != 12) hours += 12
    if (!isPm && hours == 12) hours = 0
    return String.format(Locale.ROOT, "%02d:%02d", hours, minutes)
}

private fun cleanTimeDisplay(value: String): String {
    val match = matchTime(value) ?: return ""
    val hours = match.groupValues[1].toIntOrNull() ?: return ""
    val minutes = match.groupValues[2].padStart(2, '0')
    val meridiem = if (match.groupValues[3].uppercase() == "P") "PM" else "AM"
    return "$hours:$minutes $meridiem"
}

private fun isNoiseLine(line: String): Boolean {
    val lower = line.lowercase()
    return lower.contains("roster period") ||
        lower.contains("been rostered") ||
        lower.contains("last published") ||
        lower.contains("initially viewed") ||
        lower == "pm" ||
        lower == "am"
}

// A location line is a mostly-uppercase line, e.g. "EAST VICTORIA PARK WA".
private fun looksLikeLocation(line: String): Boolean {
    if (line.length < 4 || line.length > 60) return false
    if (Regex("start|finish|break|roster|initially|published|hrs|:", RegexOption.IGNORE_CASE).containsMatchIn(line)) return false
    val letters = line.filter { it.isLetter() }
    if (letters.length < 4) return false
    val upper = letters.count { it.isUpperCase() }
    return upper.toDouble() / letters.length >= 0.8
}

private fun parseShiftBlock(lines: List<String>): RosterShift {
    var startTime = ""
    var endTime = ""
    var location = ""
    var role = ""
    var breakText = ""
    var hours = ""

    for (rawLine in lines) {
        val line = rawLine.trim()
        if (line.isEmpty() || isNoiseLine(line)) continue

        val startMatch = Regex("""^start\s+(.+)$""", RegexOption.IGNORE_CASE).find(line)
        if (startMatch != null) {
            startTime = to24Hour(startMatch.groupValues[1])
            continue
        }

        val finishMatch = Regex("""^finish\s+(.+)$""", RegexOption.IGNORE_CASE).find(line)
        if (finishMatch != null) {
            endTime = to24Hour(finishMatch.groupValues[1])
            continue
        }

        val breakMatch = Regex("""break\s*time\s+(.+?)\s*[-–—]\s*(.+)$""", RegexOption.IGNORE_CASE).find(line)
        if (breakMatch != null) {
            val from = cleanTimeDisplay(breakMatch.groupValues[1])
            val to = cleanTimeDisplay(breakMatch.groupValues[2])
            if (from.isNotEmpty() && to.isNotEmpty()) breakText = "$from - $to"
            continue
        }

        val hoursMatch = Regex(
            """(\d{1,2}\s*[:.]\s*\d{2}\s*hrs(?:\s*\+\s*\d{1,2}\s*[:.]\s*\d{2}\s*hrs\s*break)?)""",
            RegexOption.IGNORE_CASE,
        ).find(line)
        if (hoursMatch != null) {
            hours = hoursMatch.groupValues[1]
                .replace(WHITESPACE_RE, "")
                // "5.30hrs" -> "5:30hrs": a dot before two digits is a
                // misread colon. (A lambda, not ":$1": "$1" is not a
                // valid Kotlin string template.)
                .replace(Regex("""\.(\d{2})""")) { ":${it.groupValues[1]}" }
                // The JS replaces only the first occurrence here
                // (no /g flag); replaceFirst matches it exactly.
                .replaceFirst(Regex("""hrs\+""", RegexOption.IGNORE_CASE), "hrs + ")
                .replaceFirst(Regex("""hrsBreak""", RegexOption.IGNORE_CASE), "hrs Break")
            continue
        }

        // Role line, e.g. "PI:Production Intermediate" or "PI: Production Intermediate".
        // OCR often misreads the code ("PI" as "Pl" or "P1") or the colon (";" for ":").
        val roleMatch = Regex("""^([A-Za-z0-9]{1,3})\s*[:;]\s*(.+)$""").find(line)
        if (
            roleMatch != null &&
            roleMatch.groupValues[1].any { it.isLetter() } &&
            roleMatch.groupValues[2].any { it.isLetter() } &&
            !Regex("start|finish|break", RegexOption.IGNORE_CASE).containsMatchIn(line)
        ) {
            val code = roleMatch.groupValues[1].replace("l", "I").replace("1", "I").uppercase()
            role = "$code: ${roleMatch.groupValues[2].trim()}"
            continue
        }

        // Fallback: a line naming the role with no readable code still counts.
        if (Regex("production\\s+intermediate", RegexOption.IGNORE_CASE).containsMatchIn(line)) {
            val cleaned = line
                .replace(Regex("""^[A-Za-z0-9]{1,3}\s*[:;]\s*"""), "")
                .replace(WHITESPACE_RE, " ")
                .trim()
            role = "PI: $cleaned"
            continue
        }

        if (location.isEmpty() && looksLikeLocation(line)) {
            location = line.replace(WHITESPACE_RE, " ").trim()
        }
    }

    return RosterShift(
        date = "",
        startTime = startTime,
        endTime = endTime,
        location = location,
        role = role,
        breakText = breakText,
        hours = hours,
    )
}

private class RosterBlock(val date: String, val lines: MutableList<String> = mutableListOf())

/**
 * Parse OCR text from a roster screenshot into shifts, in order.
 * Each shift carries { date, startTime, endTime, location, role,
 * breakText, hours }.
 */
fun parseRosterText(text: String): List<RosterShift> {
    val lines = text.replace("\r", "")
        .split("\n")
        .map { it.trim().replace(WHITESPACE_RE, " ") }
        .filter { it.isNotEmpty() }

    val blocks = mutableListOf<RosterBlock>()
    var current: RosterBlock? = null

    for (line in lines) {
        if (isNoiseLine(line)) continue
        val header = HEADER_RE.find(line)
        if (header != null) {
            val date = parseRosterDate(header.groupValues[2], header.groupValues[3], header.groupValues[4])
            if (date != null) {
                // The header line may also carry a time, but a bare
                // date line is clean — the rest of the line after the
                // date is not a shift detail.
                current = RosterBlock(date)
                blocks.add(current)
                continue
            }
        }
        current?.lines?.add(line)
    }

    return blocks
        .map { block -> parseShiftBlock(block.lines).copy(date = block.date) }
        .filter { it.date.isNotEmpty() && (it.startTime.isNotEmpty() || it.endTime.isNotEmpty()) }
}

// Just the break, if there is one — the calendar shows the start/end times itself.
fun formatShiftDetails(shift: RosterShift): String =
    if (shift.breakText.isNotEmpty()) "Break ${shift.breakText}" else ""

/**
 * True when the parsed end time is earlier than the start time, i.e.
 * the shift runs past midnight. The times are stored verbatim (like
 * the website); this is display-only, for the scan preview.
 * HH:MM is zero-padded, so a plain string comparison is the time
 * comparison.
 */
fun isOvernightShift(shift: RosterShift): Boolean =
    shift.startTime.isNotBlank() && shift.endTime.isNotBlank() && shift.endTime < shift.startTime

/**
 * The event object for a shift — the inner `event` of the
 * { date, event } payload addCalendarEvent posts, in the same shape
 * as the website's buildShiftEvent: title "<name>'s job shift", the
 * parsed start/end times verbatim, the break as the event's `time`,
 * author and `for` set to the signed-in user (a scanned shift belongs
 * to the one person on the roster, never both). Built through the
 * app's calendarEventBody so the field order and names match every
 * other calendar add exactly.
 */
fun rosterShiftEventBody(shift: RosterShift, author: String): JsonObject {
    val name = author.trim().ifBlank { "Us" }
    return calendarEventBody(
        title = "${name}'s job shift",
        startTime = shift.startTime,
        endTime = shift.endTime,
        details = formatShiftDetails(shift),
        forPerson = if (name == "Luke" || name == "Charlotte") name else "both",
        author = name,
    )
}

private val rosterDayLabelFormat = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ENGLISH)
private val rosterClockFormat = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

/** "2026-12-04" -> "Friday 4 December 2026" (the preview's day label). */
fun formatRosterDayLabel(isoDate: String): String {
    val date = runCatching { LocalDate.parse(isoDate) }.getOrNull() ?: return isoDate
    return date.format(rosterDayLabelFormat)
}

/** "16:00" -> "4:00 PM". The stored times stay 24-hour; only the display changes. */
fun formatRosterClock(value: String): String {
    if (value.isBlank()) return ""
    val parts = value.split(":")
    val hours = parts.getOrNull(0)?.toIntOrNull() ?: return value
    val minutes = parts.getOrNull(1)?.toIntOrNull() ?: return value
    if (hours !in 0..23 || minutes !in 0..59) return value
    return LocalTime.of(hours, minutes).format(rosterClockFormat)
}
