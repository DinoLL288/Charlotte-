package com.charlotte.luke.nativeapp.logic

// Four in a Row — pure helpers ported from assets/js/four-in-a-row.js.
// A board is ROWS rows of COLS cells; each cell is null or a player name
// ("Luke" / "Charlotte"). Row 0 is the top, discs fall to the lowest
// empty row in a column.

const val FOUR_ROWS = 6
const val FOUR_COLS = 7
const val FOUR_WIN_LENGTH = 4
const val FOUR_WIN_TOKENS = 5
const val FOUR_DRAW_TOKENS = 1
const val FOUR_WINS_KEY = "four-in-a-row-wins"
const val FOUR_COLOURS_KEY = "four-in-a-row-colours"

val FOUR_DEFAULT_COLOURS = mapOf("Luke" to "#2a78a8", "Charlotte" to "#e56b9d")
val FOUR_PLAYERS = listOf("Luke" to "💙", "Charlotte" to "🩷")

// Only a six-digit #rrggbb colour counts as a stored disc colour.
fun isValidHex(hex: String?): Boolean =
    hex != null && Regex("^#[0-9a-fA-F]{6}$").matches(hex)

// Mix a #rrggbb colour toward white by amount (0 = unchanged, 1 = white),
// for the light top of a disc. Returns null for invalid input.
fun lightenHex(hex: String, amount: Float): String? {
    if (!isValidHex(hex)) return null
    val t = amount.coerceIn(0f, 1f)
    val out = StringBuilder("#")
    for (i in 1..5 step 2) {
        val channel = hex.substring(i, i + 2).toInt(16)
        out.append((channel + (255 - channel) * t).toInt().toString(16).padStart(2, '0'))
    }
    return out.toString()
}

fun defaultFourColours(): Map<String, String> = FOUR_DEFAULT_COLOURS

// How long a disc takes to fall, in ms, for a drop of distancePx pixels.
// Short drops still take a beat so the motion reads; long drops cap out.
fun fourFallDurationMs(distancePx: Float): Int =
    maxOf(220, minOf(700, (distancePx * 1.4f).toInt()))

fun createFourBoard(): Array<Array<String?>> =
    Array(FOUR_ROWS) { arrayOfNulls<String>(FOUR_COLS) }

// Lowest empty row in a column (row 0 is the top), or -1 when full.
fun fourLowestEmptyRow(board: Array<Array<String?>>, col: Int): Int {
    if (col < 0 || col >= FOUR_COLS) return -1
    for (row in FOUR_ROWS - 1 downTo 0) {
        if (board[row][col] == null) return row
    }
    return -1
}

// Drop a disc; returns the row it landed on, or -1 when the column is full.
fun fourDropDisc(board: Array<Array<String?>>, col: Int, playerName: String): Int {
    val row = fourLowestEmptyRow(board, col)
    if (row < 0) return -1
    board[row][col] = playerName
    return row
}

private val FOUR_DIRECTIONS = listOf(
    0 to 1, // across
    1 to 0, // down
    1 to 1, // diagonal down-right
    1 to -1, // diagonal down-left
)

data class FourWin(val player: String, val cells: List<Pair<Int, Int>>)

// The first four-in-a-row found, or null.
fun fourFindWinner(board: Array<Array<String?>>): FourWin? {
    for (row in 0 until FOUR_ROWS) {
        for (col in 0 until FOUR_COLS) {
            val player = board[row][col] ?: continue
            for ((dr, dc) in FOUR_DIRECTIONS) {
                val cells = mutableListOf(row to col)
                var ok = true
                for (step in 1 until FOUR_WIN_LENGTH) {
                    val r = row + dr * step
                    val c = col + dc * step
                    if (r !in 0 until FOUR_ROWS || c !in 0 until FOUR_COLS || board[r][c] != player) {
                        ok = false
                        break
                    }
                    cells.add(r to c)
                }
                if (ok) return FourWin(player, cells)
            }
        }
    }
    return null
}

fun fourIsBoardFull(board: Array<Array<String?>>): Boolean {
    for (col in 0 until FOUR_COLS) {
        if (fourLowestEmptyRow(board, col) >= 0) return false
    }
    return true
}
