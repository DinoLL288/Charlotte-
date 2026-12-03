package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.logic.BALL_COURSE_GRAVITY
import com.charlotte.luke.nativeapp.logic.CourseBall
import com.charlotte.luke.nativeapp.logic.OurWordMark
import com.charlotte.luke.nativeapp.logic.OurWordStreak
import com.charlotte.luke.nativeapp.logic.ballCourseCollideBalls
import com.charlotte.luke.nativeapp.logic.ballCourseCollideCircle
import com.charlotte.luke.nativeapp.logic.ballCourseStep
import com.charlotte.luke.nativeapp.logic.bubblePopGain
import com.charlotte.luke.nativeapp.logic.buildMemoryDeck
import com.charlotte.luke.nativeapp.logic.createFourBoard
import com.charlotte.luke.nativeapp.logic.evaluateOurWordGuess
import com.charlotte.luke.nativeapp.logic.formatOurWordDateKey
import com.charlotte.luke.nativeapp.logic.fourDropDisc
import com.charlotte.luke.nativeapp.logic.fourFallDurationMs
import com.charlotte.luke.nativeapp.logic.fourFindWinner
import com.charlotte.luke.nativeapp.logic.fourIsBoardFull
import com.charlotte.luke.nativeapp.logic.fourLowestEmptyRow
import com.charlotte.luke.nativeapp.logic.isValidOurWordGuess
import com.charlotte.luke.nativeapp.logic.lightenHex
import com.charlotte.luke.nativeapp.logic.pickOurWordForDate
import com.charlotte.luke.nativeapp.logic.recordOurWordLoss
import com.charlotte.luke.nativeapp.logic.recordOurWordWin
import com.charlotte.luke.nativeapp.logic.whiteboardArrowPoints
import com.charlotte.luke.nativeapp.logic.whiteboardCirclePoints
import com.charlotte.luke.nativeapp.logic.whiteboardRectPoints
import com.charlotte.luke.nativeapp.logic.whiteboardShapePoints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchDTest {

    // ---- Four in a Row (assets/js/four-in-a-row.js) ----

    @Test
    fun fourHorizontalWin() {
        val board = createFourBoard()
        for (col in 0..3) fourDropDisc(board, col, "Luke")
        val win = fourFindWinner(board)
        assertEquals("Luke", win?.player)
        assertEquals(4, win?.cells?.size)
    }

    @Test
    fun fourVerticalWin() {
        val board = createFourBoard()
        repeat(4) { fourDropDisc(board, 2, "Charlotte") }
        assertEquals("Charlotte", fourFindWinner(board)?.player)
    }

    @Test
    fun fourDiagonalWin() {
        val board = createFourBoard()
        // Build a diagonal: (5,0) (4,1) (3,2) (2,3) for Luke.
        fourDropDisc(board, 0, "Luke")
        fourDropDisc(board, 1, "Charlotte"); fourDropDisc(board, 1, "Luke")
        fourDropDisc(board, 2, "Charlotte"); fourDropDisc(board, 2, "Charlotte"); fourDropDisc(board, 2, "Luke")
        fourDropDisc(board, 3, "Charlotte"); fourDropDisc(board, 3, "Charlotte"); fourDropDisc(board, 3, "Charlotte"); fourDropDisc(board, 3, "Luke")
        assertEquals("Luke", fourFindWinner(board)?.player)
    }

    @Test
    fun fourThreeInARowIsNotAWin() {
        val board = createFourBoard()
        for (col in 0..2) fourDropDisc(board, col, "Luke")
        assertNull(fourFindWinner(board))
    }

    @Test
    fun fourFullColumnRejectsDrop() {
        val board = createFourBoard()
        repeat(6) { fourDropDisc(board, 0, if (it % 2 == 0) "Luke" else "Charlotte") }
        assertEquals(-1, fourLowestEmptyRow(board, 0))
        assertEquals(-1, fourDropDisc(board, 0, "Luke"))
    }

    @Test
    fun fourFullBoardDetected() {
        val board = createFourBoard()
        for (col in 0 until 7) {
            for (row in 0 until 6) {
                // Alternate players so no winner is needed for this check.
                board[5 - row][col] = if ((row + col) % 2 == 0) "Luke" else "Charlotte"
            }
        }
        assertTrue(fourIsBoardFull(board))
    }

    @Test
    fun fourFallDurationIsClamped() {
        assertEquals(220, fourFallDurationMs(10f))
        assertEquals(700, fourFallDurationMs(1000f))
        assertTrue(fourFallDurationMs(300f) in 221..699)
    }

    @Test
    fun fourLightenHex() {
        assertEquals("#ffffff", lightenHex("#000000", 1f))
        assertEquals("#2a78a8", lightenHex("#2a78a8", 0f))
        assertNull(lightenHex("not-a-colour", 0.5f))
    }

    // ---- Our Word (assets/js/our-word.js) ----

    @Test
    fun ourWordPicksSameWordAsSite() {
        // Verified against the site's JS with node: the same FNV-1a
        // hash of the date key picks the same answer.
        assertEquals("stars", pickOurWordForDate("2026-12-03"))
        assertEquals("hoops", pickOurWordForDate("2026-12-04"))
        assertEquals("icing", pickOurWordForDate("2026-01-01"))
        assertEquals("trust", pickOurWordForDate("2027-02-14"))
        assertEquals(pickOurWordForDate("2026-12-03"), pickOurWordForDate("2026-12-03"))
    }

    @Test
    fun ourWordScoringMatchesSite() {
        // Also verified against the site's JS with node.
        assertEquals(
            listOf(OurWordMark.CORRECT, OurWordMark.PRESENT, OurWordMark.PRESENT, OurWordMark.PRESENT, OurWordMark.PRESENT),
            evaluateOurWordGuess("hater", "heart"),
        )
        // Repeated letters are capped by the answer's count.
        assertEquals(
            listOf(OurWordMark.PRESENT, OurWordMark.PRESENT, OurWordMark.CORRECT, OurWordMark.PRESENT, OurWordMark.PRESENT),
            evaluateOurWordGuess("peels", "sleep"),
        )
    }

    @Test
    fun ourWordGuessValidity() {
        assertTrue(isValidOurWordGuess("heart"))
        assertTrue(isValidOurWordGuess("HEART"))
        assertFalse(isValidOurWordGuess("zzzzz"))
        assertFalse(isValidOurWordGuess("hear"))
    }

    @Test
    fun ourWordStreakRules() {
        val empty = OurWordStreak()
        val first = recordOurWordWin(empty, "2026-12-03")
        assertEquals(1, first.current)
        assertEquals(1, first.best)
        // Same day twice counts once.
        assertEquals(first, recordOurWordWin(first, "2026-12-03"))
        // Back-to-back day extends the streak.
        val second = recordOurWordWin(first, "2026-12-04")
        assertEquals(2, second.current)
        // A gap restarts it.
        val gap = recordOurWordWin(second, "2026-12-06")
        assertEquals(1, gap.current)
        assertEquals(2, gap.best)
        // A loss breaks it but keeps the best.
        val lost = recordOurWordLoss(second)
        assertEquals(0, lost.current)
        assertEquals(2, lost.best)
    }

    @Test
    fun ourWordDateFormatting() {
        assertEquals("30 Nov 2026", formatOurWordDateKey("2026-11-30"))
        assertEquals("3 Dec 2026", formatOurWordDateKey("2026-12-03"))
    }

    // ---- Bubble Pop + Color Tap + Memory Match (bubble-pop.html,
    // color-tap.html, games.html) ----

    @Test
    fun bubblePopGainScalesWithComboAndFrenzy() {
        assertEquals(1, bubblePopGain(0, 0))
        assertEquals(1, bubblePopGain(4, 0))
        assertEquals(2, bubblePopGain(5, 0))
        assertEquals(3, bubblePopGain(10, 0))
        assertEquals(2, bubblePopGain(0, 5))
        assertEquals(6, bubblePopGain(10, 5))
    }

    @Test
    fun memoryDeckHasSixPairs() {
        val deck = buildMemoryDeck(kotlin.random.Random(42))
        assertEquals(12, deck.size)
        assertEquals(6, deck.toSet().size)
        for (emoji in deck.toSet()) {
            assertEquals(2, deck.count { it == emoji })
        }
    }

    // ---- Ball course physics (assets/js/ball-course.js) ----

    @Test
    fun ballFallsUnderGravity() {
        val ball = CourseBall(x = 100f, y = 100f, vx = 0f, vy = 0f, r = 10f, hue = 0f)
        ballCourseStep(ball, 16.667f, 400f, 600f, emptyList())
        assertTrue(ball.vy > 0f)
        assertTrue(ball.y > 100f)
        assertEquals(BALL_COURSE_GRAVITY, ball.vy, 0.001f)
    }

    @Test
    fun ballRestsOnTheFloor() {
        val ball = CourseBall(x = 100f, y = 589f, vx = 0f, vy = 0.5f, r = 10f, hue = 0f)
        repeat(10) { ballCourseStep(ball, 16.667f, 400f, 600f, emptyList()) }
        assertEquals(590f, ball.y, 0.01f)
        assertTrue(ball.restMs > 0f)
    }

    @Test
    fun ballBouncesOffSticker() {
        val ball = CourseBall(x = 100f, y = 80f, vx = 0f, vy = 5f, r = 10f, hue = 0f)
        ballCourseCollideCircle(ball, 100f, 100f, 26f, 0.8f)
        // Pushed out to exactly r + sticker radius, moving away.
        assertEquals(64f, ball.y, 0.01f)
        assertTrue(ball.vy < 0f)
    }

    @Test
    fun ballsPushApart() {
        val a = CourseBall(x = 100f, y = 100f, vx = 0f, vy = 0f, r = 10f, hue = 0f)
        val b = CourseBall(x = 115f, y = 100f, vx = 0f, vy = 0f, r = 10f, hue = 0f)
        ballCourseCollideBalls(a, b)
        assertTrue(a.x < 100f)
        assertTrue(b.x > 115f)
    }

    // ---- Whiteboard shapes (assets/js/whiteboard-shapes.js) ----

    @Test
    fun whiteboardRectIsClosed() {
        val pts = whiteboardRectPoints(0.1f to 0.1f, 0.4f to 0.3f)
        assertEquals(5, pts.size)
        assertEquals(pts.first(), pts.last())
    }

    @Test
    fun whiteboardCircleCloses() {
        val pts = whiteboardCirclePoints(0.2f to 0.2f, 0.6f to 0.6f, 1.5f)
        assertEquals(49, pts.size)
        assertEquals(pts.first().first, pts.last().first, 0.0001f)
        assertEquals(pts.first().second, pts.last().second, 0.0001f)
    }

    @Test
    fun whiteboardArrowHasFivePoints() {
        val pts = whiteboardArrowPoints(0.1f to 0.1f, 0.5f to 0.5f, 1f)
        assertEquals(5, pts.size)
        assertEquals(0.1f to 0.1f, pts[0])
        assertEquals(0.5f to 0.5f, pts[1])
    }

    @Test
    fun whiteboardShapePointsHandlesTapAndUnknownTool() {
        // A tap is a dot, not an invisible shape.
        assertEquals(listOf(0.2f to 0.2f), whiteboardShapePoints("line", 0.2f to 0.2f, 0.201f to 0.201f, 1f))
        assertNull(whiteboardShapePoints("pen", 0.1f to 0.1f, 0.5f to 0.5f, 1f))
        assertEquals(2, whiteboardShapePoints("line", 0.1f to 0.1f, 0.5f to 0.5f, 1f)?.size)
    }
}
