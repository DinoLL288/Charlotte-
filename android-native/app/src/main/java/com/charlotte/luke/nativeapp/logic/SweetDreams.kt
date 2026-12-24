package com.charlotte.luke.nativeapp.logic

import com.charlotte.luke.nativeapp.data.DreamItem
import java.time.Instant

// Sweet dreams — port of the pure helpers in assets/js/sweet-dreams.js
// and functions/api/sweet-dreams.js. A dream is some words and a
// feeling, written down in the morning before it fades; newest first,
// and only the person who dreamt it can remove it.

/** A nightly diary fills 100 entries in about three months, so the cap is a year of dreams. */
const val MAX_DREAMS = 365
const val MAX_DREAM_TEXT = 500

val DREAM_FEELINGS = listOf("sweet", "funny", "weird", "scary")

val DREAM_FEELING_LABELS = mapOf(
    "sweet" to "Sweet 😊",
    "funny" to "Funny 😂",
    "weird" to "Weird 🤪",
    "scary" to "Scary 😨",
)

fun normalizeDreamPerson(value: String): String =
    if (value == "Luke" || value == "Charlotte") value else "Unknown"

fun normalizeDreamFeeling(value: String): String? =
    if (value in DREAM_FEELINGS) value else null

/**
 * Cut a string to [max] code points, so an emoji at the limit is
 * dropped whole instead of being cut in half into a replacement
 * character. Counts surrogate pairs as one code point.
 */
fun truncateCodePoints(value: String, max: Int): String {
    var count = 0
    var end = 0
    while (end < value.length && count < max) {
        val c = value[end]
        end += if (c.isHighSurrogate() && end + 1 < value.length && value[end + 1].isLowSurrogate()) 2 else 1
        count++
    }
    return value.substring(0, end)
}

// Is this dream valid to add — some words and a feeling, from a
// known person?
fun isValidDream(text: String, feeling: String, by: String): Boolean {
    if (normalizeDreamPerson(by) == "Unknown") return false
    if (text.trim().isEmpty()) return false
    if (normalizeDreamFeeling(feeling) == null) return false
    return true
}

// Normalise one stored dream the way the site does, so a damaged
// entry is dropped from the list instead of breaking the page.
fun normalizeDream(value: DreamItem?): DreamItem? {
    if (value == null) return null
    if (value.id.isBlank()) return null
    val from = normalizeDreamPerson(value.from)
    if (from == "Unknown") return null
    val text = truncateCodePoints(value.text.trim(), MAX_DREAM_TEXT)
    if (text.isEmpty()) return null
    val feeling = normalizeDreamFeeling(value.feeling) ?: return null
    return DreamItem(
        id = value.id,
        text = text,
        feeling = feeling,
        from = from,
        at = value.at,
    )
}

// Newest dreams first, by the time they were added. Dreams with
// no usable date keep their stored order at the end.
fun sortDreamsNewest(dreams: List<DreamItem>): List<DreamItem> {
    val list = dreams.mapNotNull { normalizeDream(it) }
    val dated = ArrayList<Pair<DreamItem, Instant>>()
    val undated = ArrayList<DreamItem>()
    for (dream in list) {
        val time = runCatching { Instant.parse(dream.at) }.getOrNull()
        if (time == null) undated.add(dream) else dated.add(dream to time)
    }
    dated.sortByDescending { it.second }
    return dated.map { it.first } + undated
}

// A short Perth date for a dream, or '' when there is none.
fun formatDreamDate(at: String): String = formatShortDate(at)
