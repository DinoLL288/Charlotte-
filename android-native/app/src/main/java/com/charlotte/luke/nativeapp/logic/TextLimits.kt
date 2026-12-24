package com.charlotte.luke.nativeapp.logic

// Text limits shared by the screens with a capped field. A plain
// String.take() counts UTF-16 units, so it can cut an emoji in half
// at the limit and leave a lone surrogate behind — these helpers
// count code points instead, so an emoji at the limit is dropped
// whole.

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
