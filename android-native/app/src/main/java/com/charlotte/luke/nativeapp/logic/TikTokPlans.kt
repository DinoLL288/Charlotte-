package com.charlotte.luke.nativeapp.logic

import com.charlotte.luke.nativeapp.data.TikTokPlan
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// TikTok plans (tiktok.html): saved TikTok links we want to dance to,
// grouped the way the site groups them — Upcoming (dated today or
// later, soonest first), Not planned yet, Past (newest first).
// Picking a date adds the plan to the calendar automatically, server-side.

data class TikTokPlanGroup(
    val title: String,
    val plans: List<TikTokPlan>,
)

fun groupTikTokPlans(plans: List<TikTokPlan>, today: LocalDate): List<TikTokPlanGroup> {
    val todayKey = perthDateKey(today)
    val upcoming = plans
        .filter { it.date.isNotBlank() && it.date >= todayKey }
        .sortedWith(compareBy({ it.date }, { it.time }))
    val unplanned = plans.filter { it.date.isBlank() }
    val past = plans
        .filter { it.date.isNotBlank() && it.date < todayKey }
        .sortedByDescending { it.date }
    return listOf(
        TikTokPlanGroup("Upcoming", upcoming),
        TikTokPlanGroup("Not planned yet", unplanned),
        TikTokPlanGroup("Past", past),
    ).filter { it.plans.isNotEmpty() }
}

/** The site shortens a long link to 45 chars + "…" after stripping the scheme. */
fun displayTikTokUrl(url: String): String {
    val clean = url.replace(Regex("^https?://", RegexOption.IGNORE_CASE), "").trimEnd('/')
    return if (clean.length > 48) clean.take(45) + "..." else clean
}

private val planDateFormat = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)

/** "2026-12-04" → "Fri, 4 Dec", like the site's formatDate. */
fun formatPlanDate(dateKey: String): String {
    val date = parseDateKey(dateKey) ?: return dateKey
    return date.format(planDateFormat)
}

/** "18:30" → "6:30 PM" — 12-hour, never the device's 24-hour setting. */
fun formatPlanTime(time: String): String {
    if (time.isBlank()) return ""
    val parsed = runCatching { LocalTime.parse(time) }.getOrNull() ?: return time
    return parsed.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))
}
