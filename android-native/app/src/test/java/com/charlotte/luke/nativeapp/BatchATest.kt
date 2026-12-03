package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.logic.DateIdea
import com.charlotte.luke.nativeapp.logic.filterIdeas
import com.charlotte.luke.nativeapp.logic.isDuplicateIdea
import com.charlotte.luke.nativeapp.logic.pickIndex
import com.charlotte.luke.nativeapp.logic.segmentForRotation
import com.charlotte.luke.nativeapp.logic.spinTargetRotation
import com.charlotte.luke.nativeapp.logic.splitLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Batch A tests: ports of the website's own pure helpers
 * (assets/js/date-spinner.js, watch-together.js, on-this-day.js,
 * mood.html inline stats, gallery-load.js) so the native logic matches
 * the site exactly.
 */
class BatchATest {

    // --- Date spinner (assets/js/date-spinner.js) ---

    private val ideas = listOf(
        DateIdea("Movie night", "🍿", "home", "Popcorn."),
        DateIdea("Picnic", "🧺", "out", "Sunny spot."),
        DateIdea("Dessert run", "🍦", "treats", "Shared ice cream."),
    )

    @Test
    fun spinnerFiltersByCategory() {
        assertEquals(3, filterIdeas(ideas, "all").size)
        assertEquals(listOf("Picnic"), filterIdeas(ideas, "out").map { it.label })
        assertEquals(listOf("Movie night"), filterIdeas(ideas, "home").map { it.label })
    }

    @Test
    fun spinnerPickIndexStaysInRange() {
        assertEquals(0, pickIndex(10) { 0.0 })
        assertEquals(9, pickIndex(10) { 0.999 })
        assertEquals(5, pickIndex(10) { 0.5 })
    }

    @Test
    fun spinnerSegmentUnderPointer() {
        // 10 segments of 36°: no rotation -> segment 0 at the top.
        assertEquals(0, segmentForRotation(0f, 10))
        // Rotated 36° clockwise, the pointer sits over segment 9.
        assertEquals(9, segmentForRotation(36f, 10))
        // Rotated 18° clockwise, the pointer sits over segment 9 still
        // (segment 9 covers pointer angles 324–360).
        assertEquals(9, segmentForRotation(18f, 10))
        // Rotated -36° (counter-clockwise), segment 1 is at the top.
        assertEquals(1, segmentForRotation(-36f, 10))
    }

    @Test
    fun spinnerTargetLandsOnChosenSegment() {
        // From rest, 5 turns landing on segment 3 of 10 must put
        // segment 3 under the pointer when the wheel stops.
        val target = spinTargetRotation(0f, 3, 10, 5)
        assertTrue(target >= 5 * 360f)
        assertEquals(3, segmentForRotation(target, 10))
        // From an arbitrary rotation it still lands on the segment.
        val target2 = spinTargetRotation(1234f, 0, 4, 5)
        assertEquals(0, segmentForRotation(target2, 4))
    }

    @Test
    fun spinnerSplitLabel() {
        assertEquals(listOf("Movie night"), splitLabel("Movie night"))
        assertEquals(listOf("Cook", "together"), splitLabel("Cook together"))
        assertEquals(listOf("Walk & talk"), splitLabel("Walk & talk"))
        assertEquals(listOf("Stargazing"), splitLabel("Stargazing"))
        assertEquals(listOf("Sunset", "watch"), splitLabel("Sunset watch"))
    }

    @Test
    fun spinnerDuplicateCheckIsCaseInsensitive() {
        assertTrue(isDuplicateIdea(ideas, "movie night"))
        assertTrue(isDuplicateIdea(ideas, "  Picnic "))
        assertFalse(isDuplicateIdea(ideas, "Bowling"))
        assertTrue(isDuplicateIdea(ideas, ""))
    }
}
