package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.logic.truncateCodePoints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextLimitsTest {

    @Test
    fun truncateKeepsShortStringsWhole() {
        assertEquals("", truncateCodePoints("", 500))
        assertEquals("hello", truncateCodePoints("hello", 500))
    }

    @Test
    fun truncateCountsEmojiAsOneCodePoint() {
        // 500 emoji are 500 code points but 1000 UTF-16 units — a
        // plain take(500) would cut the 250th emoji in half.
        val emojis = "😊".repeat(600)
        val cut = truncateCodePoints(emojis, 500)
        assertEquals("😊".repeat(500), cut)
        assertEquals(500, cut.codePointCount(0, cut.length))
    }

    @Test
    fun truncateDropsAStraddlingEmojiWhole() {
        // 499 letters plus one emoji is exactly 500 code points.
        val exact = "a".repeat(499) + "😊"
        assertEquals(exact, truncateCodePoints(exact, 500))
        // One more letter pushes the emoji past the limit — it is
        // dropped whole, never cut in half.
        val over = "a".repeat(500) + "😊"
        val cut = truncateCodePoints(over, 500)
        assertEquals("a".repeat(500), cut)
        assertTrue(cut.codePointCount(0, cut.length) == 500)
        // No lone surrogate is left behind.
        assertTrue(cut.none { it.isHighSurrogate() || it.isLowSurrogate() })
    }

    @Test
    fun truncateHandlesMixedTextAndEmoji() {
        assertEquals("ab😊", truncateCodePoints("ab😊cd", 3))
        assertEquals("😊", truncateCodePoints("😊😊", 1))
    }
}
