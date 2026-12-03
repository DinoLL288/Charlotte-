package com.charlotte.luke.nativeapp.logic

import kotlinx.serialization.Serializable

// Port of assets/js/date-spinner.js (pure helpers + idea list).
// The wheel is drawn from the same 10 default ideas and 4 categories;
// custom ideas live on this device only, exactly like the website
// (localStorage 'date-spinner-custom'), and the locked-in plan under
// 'date-spinner-plan'.

@Serializable
data class DateIdea(
    val label: String,
    val emoji: String,
    val category: String,
    val line: String,
    val custom: Boolean = false,
)

data class SpinnerCategory(val id: String, val label: String, val emoji: String)

val SPINNER_CATEGORIES = listOf(
    SpinnerCategory("all", "Anything", "🎡"),
    SpinnerCategory("home", "Cosy at home", "🏠"),
    SpinnerCategory("out", "Out & about", "🌳"),
    SpinnerCategory("treats", "Sweet treats", "🍦"),
)

val DEFAULT_DATE_IDEAS = listOf(
    DateIdea("Movie night", "🍿", "home", "Popcorn, blankets, and you — perfect night in."),
    DateIdea("Cook together", "🍳", "home", "Pick a recipe, make a mess, eat the results."),
    DateIdea("Game night", "🎲", "home", "Loser does the dishes. Winner picks the next game."),
    DateIdea("Blanket fort", "🏰", "home", "Pillows, fairy lights, and nowhere else to be."),
    DateIdea("Stargazing", "✨", "out", "Find the brightest star and name it after us."),
    DateIdea("Walk & talk", "🚶", "out", "No destination, just us and a good chat."),
    DateIdea("Picnic", "🧺", "out", "Pack snacks, find a sunny spot, stay a while."),
    DateIdea("Sunset watch", "🌅", "out", "Golden hour looks even better with you in it."),
    DateIdea("Dessert run", "🍦", "treats", "Ice cream tastes better when it is shared."),
    DateIdea("Bubble tea", "🧋", "treats", "Two straws, one very large cup."),
)

const val MAX_DATE_IDEAS = 12

fun filterIdeas(ideas: List<DateIdea>, category: String): List<DateIdea> {
    if (category.isBlank() || category == "all") return ideas.toList()
    return ideas.filter { it.category == category }
}

fun pickIndex(count: Int, random: () -> Double = Math::random): Int =
    (random() * count).toInt().coerceIn(0, count - 1)

/** Normalise an angle to [0, 360). */
fun normaliseAngle(deg: Float): Float = ((deg % 360f) + 360f) % 360f

/** Segment size in degrees for a wheel with `count` segments. */
fun segmentSize(count: Int): Float = 360f / count

/**
 * Which segment sits under the pointer (at the top of the wheel) when the
 * wheel has been rotated `rotation` degrees clockwise.
 */
fun segmentForRotation(rotation: Float, count: Int): Int {
    val size = segmentSize(count)
    val pointerAngle = normaliseAngle(-rotation)
    val index = (pointerAngle / size).toInt()
    return index.coerceAtMost(count - 1)
}

/**
 * Final rotation (degrees, clockwise) that lands segment `index` under the
 * pointer, after `extraTurns` full spins from `currentRotation`.
 */
fun spinTargetRotation(currentRotation: Float, index: Int, count: Int, extraTurns: Int = 5): Float {
    val size = segmentSize(count)
    val centre = (index + 0.5f) * size
    val base = normaliseAngle(-centre)
    val delta = normaliseAngle(base - normaliseAngle(currentRotation))
    return currentRotation + extraTurns * 360f + delta
}

/**
 * Split a wheel label into at most two lines, breaking at the space nearest
 * the middle. Single words come back untouched (truncated to 12 chars).
 */
fun splitLabel(label: String): List<String> {
    val text = label.trim()
    if (text.isEmpty()) return listOf("")
    if (text.length <= 8) return listOf(text)
    val mid = text.length / 2
    var best = -1
    var bestDist = Int.MAX_VALUE
    for (i in text.indices) {
        if (text[i] == ' ') {
            val d = kotlin.math.abs(i - mid)
            if (d < bestDist) { bestDist = d; best = i }
        }
    }
    if (best == -1) return listOf(if (text.length > 12) text.take(11) + "…" else text)
    val lines = listOf(text.substring(0, best).trim(), text.substring(best + 1).trim())
    if (lines[0].isEmpty() || lines[1].isEmpty()) return listOf(text)
    return lines.map { if (it.length > 12) it.take(11) + "…" else it }
}

fun isDuplicateIdea(ideas: List<DateIdea>, label: String): Boolean {
    val wanted = label.trim().lowercase()
    if (wanted.isEmpty()) return true
    return ideas.any { it.label.trim().lowercase() == wanted }
}
