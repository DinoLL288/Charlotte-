package com.charlotte.luke.nativeapp.logic

import java.time.LocalDate
import java.time.temporal.ChronoUnit

// Achievements (achievements.html): the badge collection. The eighteen
// badges and their conditions are the site's own list, verbatim —
// same icons, names, descriptions and thresholds. Stats come from the
// same live sources the site reads: notes, gallery photos,
// playful-state tokens and finds, bathroom events, the vault,
// journal entries, and this person's mood days.

data class AchievementStats(
    val notes: Int = 0,
    val photos: Int = 0,
    val games: Int = 0,
    val tokens: Int = 0,
    val checkins: Int = 0,
    val hasVault: Boolean = false,
    val days: Int = 0,
    val journal: Int = 0,
    val moods: Int = 0,
)

data class AchievementCheck(
    val unlocked: Boolean,
    val progress: Int,
    val total: Int,
)

data class AchievementBadge(
    val id: String,
    val icon: String,
    val name: String,
    val desc: String,
    val check: (AchievementStats) -> AchievementCheck,
)

private fun threshold(value: Int, total: Int): AchievementCheck =
    AchievementCheck(unlocked = value >= total, progress = minOf(value, total), total = total)

val ACHIEVEMENT_BADGES: List<AchievementBadge> = listOf(
    AchievementBadge("first-note", "✉️", "First words", "Leave your first note") { s -> threshold(s.notes, 1) },
    AchievementBadge("note-10", "📝", "Chatterbox", "Leave 10 notes") { s -> threshold(s.notes, 10) },
    AchievementBadge("note-50", "📖", "Novelist", "Leave 50 notes") { s -> threshold(s.notes, 50) },
    AchievementBadge("first-photo", "📷", "Memory keeper", "Save your first photo") { s -> threshold(s.photos, 1) },
    AchievementBadge("photo-10", "🖼️", "Album builder", "Save 10 photos") { s -> threshold(s.photos, 10) },
    AchievementBadge("first-game", "🎮", "Player one", "Play your first game") { s -> threshold(s.games, 1) },
    AchievementBadge("game-5", "🏆", "Gamer", "Play 5 games") { s -> threshold(s.games, 5) },
    AchievementBadge("game-25", "🎯", "Champion", "Play 25 games") { s -> threshold(s.games, 25) },
    AchievementBadge("token-50", "🪙", "Token collector", "Earn 50 tokens") { s -> threshold(s.tokens, 50) },
    AchievementBadge("token-200", "💰", "Treasure hunter", "Earn 200 tokens") { s -> threshold(s.tokens, 200) },
    AchievementBadge("first-checkin", "🚻", "Checked in", "Log your first bathroom check-in") { s -> threshold(s.checkins, 1) },
    AchievementBadge("safe-created", "🔐", "Safe keeper", "Create our safe") { s ->
        AchievementCheck(unlocked = s.hasVault, progress = if (s.hasVault) 1 else 0, total = 1)
    },
    AchievementBadge("days-7", "📅", "One week", "Together for 7 days") { s -> threshold(s.days, 7) },
    AchievementBadge("days-30", "🗓️", "One month", "Together for 30 days") { s -> threshold(s.days, 30) },
    AchievementBadge("days-100", "🌟", "Centurion", "Together for 100 days") { s -> threshold(s.days, 100) },
    AchievementBadge("first-journal", "📖", "Dear diary", "Write your first journal entry") { s -> threshold(s.journal, 1) },
    AchievementBadge("first-mood", "💛", "Mood logger", "Log your first mood") { s -> threshold(s.moods, 1) },
    AchievementBadge("mood-7", "📊", "Mood master", "Log moods for 7 days") { s -> threshold(s.moods, 7) },
)

/** Days together, like the site: since 26 October 2026, 5:46 pm. */
fun achievementDaysTogether(today: LocalDate = perthToday()): Int =
    ChronoUnit.DAYS.between(LocalDate.of(2026, 10, 26), today).toInt()

fun splitAchievements(stats: AchievementStats): Pair<List<AchievementBadge>, List<AchievementBadge>> {
    val earned = mutableListOf<AchievementBadge>()
    val locked = mutableListOf<AchievementBadge>()
    ACHIEVEMENT_BADGES.forEach { badge ->
        if (badge.check(stats).unlocked) earned.add(badge) else locked.add(badge)
    }
    return earned to locked
}
