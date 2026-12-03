package com.charlotte.luke.nativeapp.logic

import java.time.LocalDate

// Advent calendar — port of assets/js/advent.js (pure helpers).
// Twenty-five doors, one for each day of December 2026. A door opens on
// its day and stays open after that. Opened doors are saved on this device
// only, exactly like the website's localStorage.

const val ADVENT_YEAR = 2026
const val ADVENT_DOOR_COUNT = 25
const val ADVENT_TOKEN_CAP = 50

fun adventSurpriseForDay(day: Int): AdventSurprise? =
    ADVENT_SURPRISES.firstOrNull { it.day == day }

fun isValidAdventDay(day: Int): Boolean = day in 1..ADVENT_DOOR_COUNT

// A door opens on its day in December and stays open after that.
// Before December it is locked; after Christmas every door is open.
fun isAdventDoorUnlocked(day: Int, now: LocalDate): Boolean {
    if (!isValidAdventDay(day)) return false
    if (now.year > ADVENT_YEAR) return true
    if (now.year < ADVENT_YEAR) return false
    if (now.monthValue != 12) return false
    return now.dayOfMonth >= day
}

fun isAdventToday(day: Int, now: LocalDate): Boolean =
    now.year == ADVENT_YEAR && now.monthValue == 12 && now.dayOfMonth == day

// What a locked door says: how long until it opens.
fun adventDoorOpensLabel(day: Int, now: LocalDate): String {
    if (!isValidAdventDay(day)) return "Opens $day December"
    if (now.year == ADVENT_YEAR && now.monthValue == 12 && now.dayOfMonth < day) {
        val remaining = day - now.dayOfMonth
        return if (remaining == 1) "Opens tomorrow" else "Opens in $remaining days"
    }
    return "Opens $day December"
}

enum class AdventDoorState { LOCKED, READY, OPENED }

// 'locked' | 'ready' | 'opened' for one door, given the saved opens.
fun adventDoorState(day: Int, now: LocalDate, opened: List<Int>): AdventDoorState {
    if (!isAdventDoorUnlocked(day, now)) return AdventDoorState.LOCKED
    if (opened.contains(day)) return AdventDoorState.OPENED
    return AdventDoorState.READY
}

// Clean a saved opens list: only real day numbers, sorted, no repeats.
fun normalizeAdventOpened(raw: List<Int>?): List<Int> {
    if (raw == null) return emptyList()
    return raw.filter { isValidAdventDay(it) }.distinct().sorted()
}

fun adventOpenDoor(opened: List<Int>, day: Int, now: LocalDate): List<Int> {
    val clean = normalizeAdventOpened(opened).toMutableList()
    if (!isAdventDoorUnlocked(day, now)) return clean
    if (!clean.contains(day)) clean.add(day)
    return clean.sorted()
}

fun adventTotalTokens(): Int =
    ADVENT_SURPRISES.sumOf { if (it.kind == "tokens") it.tokens else 0 }

fun adventKindEmoji(kind: String): String = when (kind) {
    "tokens" -> "\uD83E\uDE99"
    "note" -> "\uD83D\uDC8C"
    "do" -> "✨"
    "game" -> "\uD83C\uDFAE"
    else -> "\uD83C\uDF81"
}
