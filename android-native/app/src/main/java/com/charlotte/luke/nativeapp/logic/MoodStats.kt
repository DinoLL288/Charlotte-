package com.charlotte.luke.nativeapp.logic

import com.charlotte.luke.nativeapp.data.MoodEntry
import java.time.LocalDate

// Port of mood.html's renderStats / renderTrend (inline JS).
// "This month" and the 30-day trend both look at the last 30 days
// (today minus 29 days), exactly like the website.

data class MoodStats(
    val loggedDays: Int,
    val streak: Int,
    val topMood: String?,
    val avgIntensity: String, // "3.4" or "—"
)

data class MoodTrendRow(val mood: String, val count: Int)

/** Entries from the last 30 days, as (dateKey, entries) pairs, oldest first. */
fun recentMoodDays(
    entries: Map<String, List<MoodEntry>>,
    today: LocalDate,
): List<Pair<String, List<MoodEntry>>> {
    val start = today.minusDays(29)
    return entries.entries
        .filter { (dateKey, _) ->
            runCatching { LocalDate.parse(dateKey) }.getOrNull()?.let { !it.isBefore(start) } ?: false
        }
        .sortedBy { it.key }
        .map { it.key to it.value }
}

fun moodStats(myEntries: Map<String, List<MoodEntry>>, today: LocalDate): MoodStats {
    val recent = recentMoodDays(myEntries, today)
    var streak = 0
    for (i in 0 until 400) {
        val date = today.minusDays(i.toLong())
        if (!myEntries[date.toString()].isNullOrEmpty()) {
            streak++
        } else if (i == 0) {
            continue // today not logged yet: the streak runs from yesterday
        } else {
            break
        }
    }
    val counts = mutableMapOf<String, Int>()
    val all = recent.flatMap { it.second }
    all.forEach { counts[it.mood] = (counts[it.mood] ?: 0) + 1 }
    val top = counts.entries.maxByOrNull { it.value }?.key
    val average = if (all.isNotEmpty()) {
        "%.1f".format(all.sumOf { it.intensity }.toDouble() / all.size)
    } else {
        "—"
    }
    return MoodStats(loggedDays = recent.size, streak = streak, topMood = top, avgIntensity = average)
}

/** The 30-day trend: mood counts, most common first, top 6. */
fun moodTrend(myEntries: Map<String, List<MoodEntry>>, today: LocalDate): List<MoodTrendRow> {
    val counts = mutableMapOf<String, Int>()
    recentMoodDays(myEntries, today).forEach { (_, entries) ->
        entries.forEach { if (it.mood.isNotBlank()) counts[it.mood] = (counts[it.mood] ?: 0) + 1 }
    }
    return counts.entries
        .sortedByDescending { it.value }
        .take(6)
        .map { MoodTrendRow(it.key, it.value) }
}
