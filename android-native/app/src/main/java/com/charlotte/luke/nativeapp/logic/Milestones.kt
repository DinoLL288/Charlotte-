package com.charlotte.luke.nativeapp.logic

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Port of assets/js/milestones.js: every number on the milestones page
 * is computed live from real stored data, never invented.
 */

const val TOGETHER_SINCE_KEY = "2026-10-26"
val TOGETHER_SINCE: LocalDate = LocalDate.of(2026, 10, 26)

/** Full days from `since` to `now`; before `since` clamps to 0. */
fun daysTogether(since: LocalDate = TOGETHER_SINCE, now: LocalDate = perthToday()): Long =
    maxOf(0, ChronoUnit.DAYS.between(since, now))

data class NextMilestone(val target: Long, val inDays: Long, val date: LocalDate)

private fun milestoneTargets(): List<Long> {
    val targets = mutableListOf(7L, 14L, 30L)
    var d = 50L
    while (d <= 1000) { targets += d; d += 50 }
    var e = 1100L
    while (e <= 10000) { targets += e; e += 100 }
    for (y in 1..10) targets += 365L * y
    return targets.distinct().sorted()
}

/** The next round-number milestone after `days` days together. */
fun nextMilestone(days: Long, since: LocalDate = TOGETHER_SINCE): NextMilestone? {
    for (target in milestoneTargets()) {
        if (target > days) {
            return NextMilestone(target, target - days, since.plusDays(target))
        }
    }
    return null
}

data class MoodStreaks(val current: Int, val longest: Int)

/**
 * Current and longest mood streaks from the days with at least one
 * entry. Current walks back from `today` the way mood.html does: today
 * may still be unlogged, but the streak breaks at the first empty day
 * before today.
 */
fun moodStreaks(dateKeys: Set<String>, today: LocalDate = perthToday()): MoodStreaks {
    val days = dateKeys.filter { parseDateKey(it) != null }.toSet()
    var current = 0
    for (i in 0 until 400) {
        val date = today.minusDays(i.toLong())
        if (days.contains(date.toString())) current++ else if (i == 0) continue else break
    }
    val sorted = days.mapNotNull { parseDateKey(it) }.sorted()
    var longest = 0
    var run = 0
    var prev: LocalDate? = null
    for (d in sorted) {
        run = if (prev != null && ChronoUnit.DAYS.between(prev, d) == 1L) run + 1 else 1
        if (run > longest) longest = run
        prev = d
    }
    return MoodStreaks(current, longest)
}

/** Total mood entries across both people, from the normalised mood map. */
fun totalMoods(moods: Map<String, Map<String, List<*>>>): Int =
    moods.values.sumOf { byDate -> byDate.values.sumOf { it.size } }

/** Total calendar events. `events` is { "YYYY-MM-DD": [event, ...] }. */
fun totalEvents(events: Map<String, List<*>>): Int =
    events.values.sumOf { it.size }
