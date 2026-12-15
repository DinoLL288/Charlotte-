package com.charlotte.luke.nativeapp.logic

import com.charlotte.luke.nativeapp.data.WishItem
import kotlin.math.floor

// Wish upon a star — port of the pure helpers in assets/js/wishes.js
// and functions/api/wishes.js. The server computes the same star
// positions, so a star never jumps between loads; keep them in sync.

/** A star's spot in the sky, as percentages of the sky's width/height. */
data class StarPosition(val x: Double, val y: Double)

/**
 * Deterministic star position for a wish id (FNV-1a: offset 2166136261,
 * prime 16777619). x: 4–96%, y: 6–88%, each rounded to 1 decimal.
 * Kotlin Int multiplication wraps exactly like JS Math.imul, and the
 * hash is read unsigned (JS `>>> 0`) before the modulo, so a negative
 * intermediate never skews the spot.
 */
fun starPosition(id: String): StarPosition {
    // 2166136261 as a signed 32-bit int: the literal itself exceeds
    // Int.MAX_VALUE, so it must be written signed — Long arithmetic
    // would never wrap and the hash would drift from the website's.
    var hash = -2128831035
    for (ch in id) {
        hash = hash xor ch.code
        hash *= 16777619
    }
    val unsigned = hash.toUInt()
    // JS Math.round is floor(x + 0.5) — kotlin.math.round rounds ties
    // to even, which would put a star half a tenth off the website's
    // spot whenever the pre-round value lands exactly on .5.
    val x = floor((4.0 + (unsigned % 9200u).toDouble() / 100.0) * 10.0 + 0.5) / 10.0
    val y = floor((6.0 + ((unsigned shr 8) % 8200u).toDouble() / 100.0) * 10.0 + 0.5) / 10.0
    return StarPosition(x, y)
}

/**
 * Where a wish's star sits: the stored x/y when the server sent them,
 * otherwise the hash position (the website does the same per axis).
 */
fun wishPosition(item: WishItem): StarPosition {
    val fallback = starPosition(item.id)
    return StarPosition(item.x ?: fallback.x, item.y ?: fallback.y)
}

/**
 * Ungranted wishes first, in the order they were made; granted wishes
 * after, most recently granted first (grantedAt, else addedAt).
 * Returns a new list, never mutates the input.
 */
fun sortWishes(items: List<WishItem>): List<WishItem> {
    val ungranted = items.filter { !it.granted }
    val granted = items.filter { it.granted }.sortedWith(
        compareByDescending<WishItem> {
            it.grantedAt?.ifBlank { null } ?: it.addedAt.ifBlank { "" }
        },
    )
    return ungranted + granted
}
