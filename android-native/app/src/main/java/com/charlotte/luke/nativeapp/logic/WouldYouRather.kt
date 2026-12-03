package com.charlotte.luke.nativeapp.logic

import java.time.LocalDate
import java.time.ZoneOffset

// Would you rather — port of assets/js/would-you-rather.js (pure helpers).
// One shared question a day, same for both: the day's index is the day
// number modulo the list length, so consecutive days walk through the
// list in order and no question repeats within any year. A match earns
// each of them 2 tokens.

const val WOULD_YOU_RATHER_MATCH_TOKENS = 2
const val WOULD_YOU_RATHER_MAX_STORED_DAYS = 120
const val WOULD_YOU_RATHER_HISTORY_DAYS = 7

// Whole days since the epoch, for streak maths.
fun wyrDayNumber(dateKey: String): Long {
    val parts = dateKey.split("-")
    if (parts.size != 3) return 0L
    val y = parts[0].toIntOrNull() ?: return 0L
    val m = parts[1].toIntOrNull() ?: return 0L
    val d = parts[2].toIntOrNull() ?: return 0L
    return LocalDate.of(y, m, d).toEpochDay()
}

// 'YYYY-MM-DD' for a day number.
fun wyrDateKeyForDayNumber(n: Long): String = LocalDate.ofEpochDay(n).toString()

// The day's question, from a 'YYYY-MM-DD' key.
fun pickWouldYouRatherForDate(dateKey: String): WouldYouRatherQuestion {
    val index = ((wyrDayNumber(dateKey) % WOULD_YOU_RATHER_QUESTIONS.size) + WOULD_YOU_RATHER_QUESTIONS.size) % WOULD_YOU_RATHER_QUESTIONS.size
    return WOULD_YOU_RATHER_QUESTIONS[index.toInt()]
}

private val WYR_MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

// '2026-12-02' -> '2 Dec 2026'.
fun formatWyrDateKey(dateKey: String): String {
    val parts = dateKey.split("-")
    if (parts.size != 3) return dateKey
    val month = WYR_MONTHS.getOrNull((parts[1].toIntOrNull() ?: 0) - 1) ?: return dateKey
    return "${parts[2].toIntOrNull() ?: parts[2]} $month ${parts[0]}"
}

// One day's picks: person -> 'a' | 'b'. State is days: {dateKey: {person: choice}}.
typealias WyrState = Map<String, Map<String, String>>

// A state read from the server may be missing fields or hold junk; fill
// the gaps so the page never breaks. Only the last MAX_STORED_DAYS days
// are kept.
fun normalizeWyrState(raw: Map<String, Map<String, String>>?, today: String): WyrState {
    if (raw == null) return emptyMap()
    val cutoff = wyrDateKeyForDayNumber(wyrDayNumber(today) - WOULD_YOU_RATHER_MAX_STORED_DAYS)
    val out = mutableMapOf<String, Map<String, String>>()
    for ((key, entry) in raw) {
        if (!Regex("""^\d{4}-\d{2}-\d{2}$""").matches(key)) continue
        if (key < cutoff) continue
        val clean = mutableMapOf<String, String>()
        for (person in listOf("Luke", "Charlotte")) {
            val choice = entry[person]
            if (choice == "a" || choice == "b") clean[person] = choice
        }
        if (clean.isNotEmpty()) out[key] = clean
    }
    return out
}

fun wyrDayEntry(state: WyrState, dateKey: String): Map<String, String>? = state[dateKey]

fun wyrHasPicked(entry: Map<String, String>?, person: String): Boolean =
    entry?.get(person) == "a" || entry?.get(person) == "b"

fun wyrBothPicked(entry: Map<String, String>?): Boolean =
    wyrHasPicked(entry, "Luke") && wyrHasPicked(entry, "Charlotte")

// True when both picked the same option.
fun wyrIsMatch(entry: Map<String, String>?): Boolean =
    wyrBothPicked(entry) && entry?.get("Luke") == entry?.get("Charlotte")

// How many days in total ended in a match.
fun wyrTotalMatches(state: WyrState): Int = state.values.count { wyrIsMatch(it) }

// Consecutive matched days, counting back from today. If today is not a
// completed match yet, the streak starts from yesterday — today's
// unanswered question does not break it.
fun wyrMatchStreak(state: WyrState, todayKey: String): Int {
    var n = wyrDayNumber(todayKey)
    if (!wyrIsMatch(wyrDayEntry(state, todayKey))) n -= 1
    var streak = 0
    while (true) {
        if (!wyrIsMatch(wyrDayEntry(state, wyrDateKeyForDayNumber(n)))) break
        streak += 1
        n -= 1
    }
    return streak
}

// Past days with picks, newest first, skipping today, up to `count`.
fun wyrHistoryEntries(state: WyrState, todayKey: String, count: Int = WOULD_YOU_RATHER_HISTORY_DAYS): List<Pair<String, Map<String, String>>> {
    return state.keys.filter { it < todayKey }.sortedDescending()
        .take(count)
        .map { it to (state[it] ?: emptyMap()) }
}

// Friendly line for today's picks so far.
fun wyrPickedLine(entry: Map<String, String>?, user: String): String {
    val other = if (user == "Luke") "Charlotte" else "Luke"
    if (entry == null) return "Nobody has picked yet today — be the first!"
    if (wyrHasPicked(entry, user) && !wyrHasPicked(entry, other)) {
        return "You picked — now waiting for $other…"
    }
    if (!wyrHasPicked(entry, user) && wyrHasPicked(entry, other)) {
        return "$other already picked — your turn!"
    }
    if (wyrBothPicked(entry)) {
        return if (wyrIsMatch(entry)) "You matched! Great minds think alike 💛"
        else "Opposites today — you picked differently!"
    }
    return "Nobody has picked yet today — be the first!"
}
