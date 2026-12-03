package com.charlotte.luke.nativeapp.logic

// Our Word — pure helpers ported from assets/js/our-word.js.
// One shared five-letter word a day for Luke & Charlotte, picked from
// the date with an FNV-1a hash, so both phones get the same puzzle.

const val OUR_WORD_LENGTH = 5
const val OUR_WORD_MAX_GUESSES = 6
const val OUR_WORD_WIN_TOKENS = 5
const val OUR_WORD_STATE_KEY = "our-word-state"
const val OUR_WORD_STREAK_KEY = "our-word-streak"

enum class OurWordMark { CORRECT, PRESENT, ABSENT }

fun isValidOurWordGuess(word: String): Boolean =
    word.length == OUR_WORD_LENGTH && OUR_WORD_VALID_WORDS.contains(word.lowercase())

// FNV-1a hash, the same idea as photo-of-the-day: a date always maps to
// the same word, so Luke and Charlotte get the same puzzle each day.
fun ourWordHashString(str: String): Int {
    var hash = 0x811c9dc5.toInt()
    for (ch in str) {
        hash = hash xor ch.code
        hash = (hash * 0x01000193.toInt())
    }
    return hash
}

// The day's word, from a 'YYYY-MM-DD' key.
fun pickOurWordForDate(dateKey: String): String {
    val hash = ourWordHashString(dateKey).toUInt()
    return OUR_WORD_ANSWERS[(hash % OUR_WORD_ANSWERS.size.toUInt()).toInt()]
}

// Whole days since the epoch, for streak maths.
fun ourWordDayNumber(dateKey: String): Long {
    val parts = dateKey.split("-")
    if (parts.size != 3) return 0
    val epochDays = java.time.LocalDate.of(
        parts[0].toIntOrNull() ?: 1970,
        parts[1].toIntOrNull() ?: 1,
        parts[2].toIntOrNull() ?: 1,
    ).toEpochDay()
    return epochDays
}

fun ourWordIsYesterday(prevKey: String?, dateKey: String): Boolean {
    if (prevKey.isNullOrEmpty() || dateKey.isEmpty()) return false
    return ourWordDayNumber(dateKey) - ourWordDayNumber(prevKey) == 1L
}

private val OUR_WORD_MONTHS = listOf(
    "Jan", "Feb", "Mar", "Apr", "May", "Jun",
    "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
)

// '2026-11-30' -> '30 Nov 2026'.
fun formatOurWordDateKey(dateKey: String): String {
    val parts = dateKey.split("-")
    if (parts.size != 3) return dateKey
    val month = OUR_WORD_MONTHS.getOrNull((parts[1].toIntOrNull() ?: 0) - 1) ?: return dateKey
    return "${parts[2].toIntOrNull() ?: parts[2]} $month ${parts[0]}"
}

// Score one guess against the answer, Wordle-style. Repeated letters are
// capped by how many times they appear in the answer, so a guess with
// two E's against an answer with one E scores one 'present' at most
// (after any 'correct' E is counted first).
fun evaluateOurWordGuess(guess: String, answer: String): List<OurWordMark> {
    val g = guess.lowercase()
    val a = answer.lowercase()
    val result = MutableList(OUR_WORD_LENGTH) { OurWordMark.ABSENT }
    val remaining = mutableMapOf<Char, Int>()
    for (i in 0 until OUR_WORD_LENGTH) {
        if (g[i] == a[i]) {
            result[i] = OurWordMark.CORRECT
        } else {
            remaining[a[i]] = (remaining[a[i]] ?: 0) + 1
        }
    }
    for (j in 0 until OUR_WORD_LENGTH) {
        if (result[j] == OurWordMark.CORRECT) continue
        if ((remaining[g[j]] ?: 0) > 0) {
            result[j] = OurWordMark.PRESENT
            remaining[g[j]] = (remaining[g[j]] ?: 0) - 1
        }
    }
    return result
}

private val OUR_WORD_SHARE_TILE = mapOf(
    OurWordMark.CORRECT to "🟩",
    OurWordMark.PRESENT to "🟨",
    OurWordMark.ABSENT to "⬜",
)

// The shareable grid, e.g. "Our Word — 30 Nov 2026\n3/6\n🟩🟨⬜⬜⬜\n…".
fun buildOurWordShareGrid(guesses: List<String>, answer: String, dateKey: String): String {
    val won = guesses.isNotEmpty() && guesses.last().lowercase() == answer.lowercase()
    val score = if (won) "${guesses.size}/$OUR_WORD_MAX_GUESSES" else "X/$OUR_WORD_MAX_GUESSES"
    val lines = mutableListOf("Our Word — ${formatOurWordDateKey(dateKey)}", score, "")
    for (guess in guesses) {
        lines.add(evaluateOurWordGuess(guess, answer).joinToString("") { OUR_WORD_SHARE_TILE.getValue(it) })
    }
    lines.add("")
    lines.add("💙🩷 Charlotte & Luke")
    return lines.joinToString("\n")
}

data class OurWordStreak(val current: Int = 0, val best: Int = 0, val lastWonDate: String? = null)

// A win today: keep the streak going only when yesterday was also a win.
fun recordOurWordWin(streak: OurWordStreak, dateKey: String): OurWordStreak {
    if (streak.lastWonDate == dateKey) return streak // already counted today
    val current = if (ourWordIsYesterday(streak.lastWonDate, dateKey)) streak.current + 1 else 1
    return OurWordStreak(current = current, best = maxOf(streak.best, current), lastWonDate = dateKey)
}

// A loss today breaks the streak.
fun recordOurWordLoss(streak: OurWordStreak): OurWordStreak =
    streak.copy(current = 0)
