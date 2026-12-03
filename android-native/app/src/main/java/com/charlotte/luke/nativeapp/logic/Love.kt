package com.charlotte.luke.nativeapp.logic

// The Love page (love.html): a quiet room — one photo, one heart.
// Tapping the heart cycles the line on it; "One more thing…" opens a
// reel of gallery photos in a fresh random order each visit, never
// letting the same photo follow itself when the reel loops.

val LOVE_HEART_PHRASES: List<String> = listOf(
    "Us, always",
    "Our love 🤍",
    "I love you",
    "Us, always",
)

fun nextLovePhrase(index: Int): Int = (index + 1) % LOVE_HEART_PHRASES.size

/** Shuffle a copy in place, like love.html's shuffleReel. When the reel
 * loops, [avoidFirst] is the photo just shown, so it never follows itself. */
fun <T> shuffleReelPhotos(photos: List<T>, avoidFirst: T? = null): List<T> {
    val shuffled = photos.toMutableList()
    for (i in shuffled.size - 1 downTo 1) {
        val j = (0..i).random()
        val swap = shuffled[i]
        shuffled[i] = shuffled[j]
        shuffled[j] = swap
    }
    if (avoidFirst != null && shuffled.size > 1 && shuffled[0] == avoidFirst) {
        val j = 1 + (0 until shuffled.size - 1).random()
        val swap = shuffled[0]
        shuffled[0] = shuffled[j]
        shuffled[j] = swap
    }
    return shuffled
}
