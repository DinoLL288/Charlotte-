package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.BingoSquare
import com.charlotte.luke.nativeapp.logic.BINGO_CARD_SIZE
import com.charlotte.luke.nativeapp.logic.BINGO_FREE_INDEX
import com.charlotte.luke.nativeapp.logic.BINGO_LINES
import com.charlotte.luke.nativeapp.logic.bingoCanUntick
import com.charlotte.luke.nativeapp.logic.bingoCompletedLines
import com.charlotte.luke.nativeapp.logic.bingoCountDone
import com.charlotte.luke.nativeapp.logic.bingoLineLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DateBingoTest {

    private fun square(doneBy: String = "", free: Boolean = false) =
        BingoSquare(text = "Test", emoji = "🎱", free = free, doneBy = doneBy)

    private fun emptyCard(): List<BingoSquare> =
        List(BINGO_CARD_SIZE) { index ->
            if (index == BINGO_FREE_INDEX) square(doneBy = "Free", free = true) else square()
        }

    @Test
    fun lineLabelsReadAsWords() {
        assertEquals("Row 1", bingoLineLabel("row-0"))
        assertEquals("Row 5", bingoLineLabel("row-4"))
        assertEquals("Column 3", bingoLineLabel("col-2"))
        assertEquals("Diagonal ↘", bingoLineLabel("diag-0"))
        assertEquals("Diagonal ↙", bingoLineLabel("diag-1"))
        assertEquals("", bingoLineLabel("nope"))
        assertEquals("", bingoLineLabel("row-x"))
    }

    @Test
    fun twelveLinesCoverEveryRowColumnAndDiagonal() {
        assertEquals(12, BINGO_LINES.size)
        assertEquals(listOf(0, 1, 2, 3, 4), BINGO_LINES.first { it.first == "row-0" }.second)
        assertEquals(listOf(4, 8, 12, 16, 20), BINGO_LINES.first { it.first == "diag-1" }.second)
        // Every cell belongs to at least one line; the middle belongs to four.
        val counts = IntArray(BINGO_CARD_SIZE)
        for ((_, cells) in BINGO_LINES) for (index in cells) counts[index]++
        assertTrue(counts.all { it >= 1 })
        assertEquals(4, counts[BINGO_FREE_INDEX])
    }

    @Test
    fun canUntickOnlyOwnSquareNeverTheFreeOne() {
        assertTrue(bingoCanUntick(square(doneBy = "Luke"), "Luke"))
        assertFalse(bingoCanUntick(square(doneBy = "Luke"), "Charlotte"))
        assertFalse(bingoCanUntick(square(doneBy = "Charlotte"), "Luke"))
        assertFalse(bingoCanUntick(square(), "Luke"))
        assertFalse(bingoCanUntick(square(doneBy = "Free", free = true), "Luke"))
        assertFalse(bingoCanUntick(null, "Luke"))
    }

    @Test
    fun countDoneIncludesTheFreeSquare() {
        val card = emptyCard()
        assertEquals(1, bingoCountDone(card))
        assertEquals(0, bingoCountDone(emptyList()))
        assertEquals(0, bingoCountDone(null))
        val ticked = card.toMutableList()
        ticked[0] = square(doneBy = "Luke")
        ticked[24] = square(doneBy = "Charlotte")
        assertEquals(3, bingoCountDone(ticked))
    }

    @Test
    fun completedLinesNeedsAllFiveSquares() {
        // Row 2 is complete once 10, 11, 13, 14 are ticked — 12 is the free square.
        val card = emptyCard().toMutableList()
        for (index in listOf(10, 11, 13)) card[index] = square(doneBy = "Luke")
        assertEquals(emptyList<String>(), bingoCompletedLines(card))
        card[14] = square(doneBy = "Charlotte")
        assertEquals(listOf("row-2"), bingoCompletedLines(card))
    }

    @Test
    fun completedLinesFindsColumnAndDiagonal() {
        val card = emptyCard().toMutableList()
        // Column 0: 0, 5, 10, 15, 20. Diagonal ↘: 0, 6, 12, 18, 24.
        for (index in listOf(0, 5, 10, 15, 20, 6, 18, 24)) card[index] = square(doneBy = "Luke")
        assertEquals(listOf("col-0", "diag-0"), bingoCompletedLines(card))
    }

    @Test
    fun completedLinesRejectsShortOrNullCards() {
        assertEquals(emptyList<String>(), bingoCompletedLines(emptyList()))
        assertEquals(emptyList<String>(), bingoCompletedLines(null))
        assertEquals(emptyList<String>(), bingoCompletedLines(List(24) { square() }))
    }
}
