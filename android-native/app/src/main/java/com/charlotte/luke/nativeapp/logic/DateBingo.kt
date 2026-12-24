package com.charlotte.luke.nativeapp.logic

import com.charlotte.luke.nativeapp.data.BingoSquare

// Date bingo — port of the pure helpers in assets/js/date-bingo.js
// and functions/api/date-bingo.js. A shared 5×5 card of cute
// things to do together; tick a square when done, finish a row,
// column or diagonal and the line is claimed for 5 tokens. The
// server deals the card and claims the lines — this file only
// carries the display and rule helpers the screen needs. The 40
// square pool and the deal live server-side (buildCard in the
// endpoint), so they are not ported.

/** Tokens paid for each finished line. */
const val LINE_TOKENS = 5

/** The middle square of every card — already ticked, a hug is always done. */
const val BINGO_FREE_INDEX = 12
const val BINGO_CARD_SIZE = 25

/** The 12 winning lines on a 5×5 card: 5 rows, 5 columns, 2 diagonals. */
val BINGO_LINES = listOf(
    "row-0" to listOf(0, 1, 2, 3, 4),
    "row-1" to listOf(5, 6, 7, 8, 9),
    "row-2" to listOf(10, 11, 12, 13, 14),
    "row-3" to listOf(15, 16, 17, 18, 19),
    "row-4" to listOf(20, 21, 22, 23, 24),
    "col-0" to listOf(0, 5, 10, 15, 20),
    "col-1" to listOf(1, 6, 11, 16, 21),
    "col-2" to listOf(2, 7, 12, 17, 22),
    "col-3" to listOf(3, 8, 13, 18, 23),
    "col-4" to listOf(4, 9, 14, 19, 24),
    "diag-0" to listOf(0, 6, 12, 18, 24),
    "diag-1" to listOf(4, 8, 12, 16, 20),
)

// A line key ("row-2", "col-4", "diag-0") as words for the page.
fun bingoLineLabel(key: String): String {
    if (key.startsWith("row-")) {
        val n = key.removePrefix("row-").toIntOrNull() ?: return ""
        return "Row ${n + 1}"
    }
    if (key.startsWith("col-")) {
        val n = key.removePrefix("col-").toIntOrNull() ?: return ""
        return "Column ${n + 1}"
    }
    if (key == "diag-0") return "Diagonal ↘"
    if (key == "diag-1") return "Diagonal ↙"
    return ""
}

// Can this person untick this square? Only the person who ticked
// it can — and the free square stays ticked.
fun bingoCanUntick(square: BingoSquare?, user: String): Boolean {
    if (square == null || square.free) return false
    if (square.doneBy.isBlank()) return false
    return square.doneBy == user
}

// How many squares are ticked, free square included.
fun bingoCountDone(card: List<BingoSquare>?): Int {
    if (card == null) return 0
    return card.count { it.doneBy.isNotBlank() }
}

// Which lines are fully ticked on this card? A square counts when
// someone ticked it (doneBy is set) — the free square starts ticked.
fun bingoCompletedLines(card: List<BingoSquare>?): List<String> {
    if (card == null || card.size != BINGO_CARD_SIZE) return emptyList()
    val done = card.map { it.doneBy.isNotBlank() }
    return BINGO_LINES.filter { (_, cells) -> cells.all { done[it] } }.map { it.first }
}
