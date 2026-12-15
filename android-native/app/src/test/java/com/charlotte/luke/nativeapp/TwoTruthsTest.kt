package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.TwoTruthsGuessed
import com.charlotte.luke.nativeapp.data.TwoTruthsSet
import com.charlotte.luke.nativeapp.data.TwoTruthsState
import com.charlotte.luke.nativeapp.logic.applyLocalTwoTruthsGuess
import com.charlotte.luke.nativeapp.logic.applyLocalTwoTruthsSet
import com.charlotte.luke.nativeapp.logic.canGuessTwoTruths
import com.charlotte.luke.nativeapp.logic.canWriteTwoTruthsSet
import com.charlotte.luke.nativeapp.logic.defaultTwoTruthsState
import com.charlotte.luke.nativeapp.logic.displayTwoTruthsStatements
import com.charlotte.luke.nativeapp.logic.normalizeTwoTruthsSet
import com.charlotte.luke.nativeapp.logic.normalizeTwoTruthsState
import com.charlotte.luke.nativeapp.logic.randomTwoTruthsOrder
import com.charlotte.luke.nativeapp.logic.validateTwoTruthsStatements
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TwoTruthsTest {

    private fun scriptedRandom(vararg values: Double): () -> Double {
        var i = 0
        return {
            if (i < values.size) values[i++] else 0.5
        }
    }

    private fun sampleSet(
        lie: Int? = 1,
        order: List<Int> = listOf(0, 1, 2),
        statements: List<String> = listOf("I can juggle", "I have a cat", "I hate pizza"),
    ): TwoTruthsSet = TwoTruthsSet(statements = statements, lie = lie, order = order, at = "2026-12-15T00:00:00Z")

    @Test
    fun validateAcceptsThreeDifferentTrimmedStatements() {
        val checked = validateTwoTruthsStatements(listOf("  one ", "two", "three"))
        assertTrue(checked.ok)
        assertEquals(listOf("one", "two", "three"), checked.statements)
        assertNull(checked.error)
    }

    @Test
    fun validateRejectsWrongCountEmptyTooLongAndDuplicates() {
        assertFalse(validateTwoTruthsStatements(listOf("one", "two")).ok)
        assertEquals(
            "Write three things about yourself.",
            validateTwoTruthsStatements(listOf("one", "two")).error,
        )
        assertEquals(
            "Fill in all three — two truths and one lie.",
            validateTwoTruthsStatements(listOf("one", "  ", "three")).error,
        )
        assertEquals(
            "Keep each one under 140 characters.",
            validateTwoTruthsStatements(listOf("one", "two", "x".repeat(141))).error,
        )
        assertTrue(validateTwoTruthsStatements(listOf("one", "two", "x".repeat(140))).ok)
        assertEquals(
            "Make all three different from each other.",
            validateTwoTruthsStatements(listOf("Same", "two", "same")).error,
        )
    }

    @Test
    fun randomOrderIsAPermutationAndScriptedOrderMatches() {
        // Random source always 0.0: i=2 swaps 2<->0 ([2,1,0]), then
        // i=1 swaps 1<->0 ([1,2,0]).
        assertEquals(listOf(1, 2, 0), randomTwoTruthsOrder(scriptedRandom(0.0, 0.0)))
        repeat(50) {
            assertEquals(listOf(0, 1, 2), randomTwoTruthsOrder().sorted())
        }
    }

    @Test
    fun displayStatementsFollowTheOrder() {
        val set = sampleSet(order = listOf(2, 0, 1))
        assertEquals(listOf("I hate pizza", "I can juggle", "I have a cat"), displayTwoTruthsStatements(set))
        assertEquals(emptyList<String>(), displayTwoTruthsStatements(null))
    }

    @Test
    fun normalizeDropsInvalidSetsAndKeepsValidOnes() {
        val raw = TwoTruthsState(
            sets = mapOf(
                "Luke" to sampleSet(statements = listOf("same", "SAME", "other")),
                "Charlotte" to sampleSet(lie = null),
            ),
            guesses = listOf(
                TwoTruthsGuessed(by = "Luke", about = "Charlotte", pick = 0, correct = true, at = "2026-12-15T00:00:00Z"),
                TwoTruthsGuessed(by = "Nobody", about = "Charlotte", pick = 0, correct = true, at = "2026-12-15T00:00:00Z"),
                TwoTruthsGuessed(by = "Luke", about = "Charlotte", pick = 5, correct = true, at = "2026-12-15T00:00:00Z"),
            ),
            score = mapOf("Luke" to 2, "Charlotte" to -3),
        )
        val cleaned = normalizeTwoTruthsState(raw)
        assertNull(cleaned.sets["Luke"])
        assertEquals(sampleSet(lie = null), cleaned.sets["Charlotte"])
        assertEquals(1, cleaned.guesses.size)
        assertEquals("Luke", cleaned.guesses[0].by)
        assertEquals(2, cleaned.score["Luke"])
        assertEquals(0, cleaned.score["Charlotte"])
    }

    @Test
    fun normalizeCapsGuessesAtFifty() {
        val many = (1..60).map {
            TwoTruthsGuessed(by = "Luke", about = "Charlotte", pick = 0, correct = true, at = "2026-12-15T00:00:00Z")
        }
        val cleaned = normalizeTwoTruthsState(TwoTruthsState(guesses = many))
        assertEquals(50, cleaned.guesses.size)
    }

    @Test
    fun normalizeSetRejectsBadLieBadOrderAndBadGuessed() {
        assertNull(normalizeTwoTruthsSet(sampleSet(lie = 3)))
        assertNull(normalizeTwoTruthsSet(sampleSet(order = listOf(0, 1, 1))))
        assertNull(normalizeTwoTruthsSet(sampleSet(statements = listOf("a", "b"))))
        val withBadGuess = sampleSet().copy(
            guessed = TwoTruthsGuessed(by = "Nobody", pick = 0, correct = true, at = "2026-12-15T00:00:00Z"),
        )
        assertNull(normalizeTwoTruthsSet(withBadGuess)?.guessed)
        val withGoodGuess = sampleSet().copy(
            guessed = TwoTruthsGuessed(by = "Charlotte", pick = 1, correct = false, at = "2026-12-15T00:00:00Z"),
        )
        assertEquals("Charlotte", normalizeTwoTruthsSet(withGoodGuess)?.guessed?.by)
    }

    @Test
    fun canWriteOnlyWhenNoSetOrPreviousSetGuessed() {
        assertTrue(canWriteTwoTruthsSet(defaultTwoTruthsState(), "Luke"))
        assertFalse(canWriteTwoTruthsSet(defaultTwoTruthsState(), "Nobody"))
        val waiting = defaultTwoTruthsState().copy(sets = mapOf("Luke" to sampleSet()))
        assertFalse(canWriteTwoTruthsSet(waiting, "Luke"))
        assertTrue(canWriteTwoTruthsSet(waiting, "Charlotte"))
        val guessed = waiting.copy(
            sets = mapOf("Luke" to sampleSet().copy(guessed = TwoTruthsGuessed(by = "Charlotte", pick = 0, correct = true, at = "2026-12-15T00:00:00Z"))),
        )
        assertTrue(canWriteTwoTruthsSet(guessed, "Luke"))
    }

    @Test
    fun canGuessOnlyWhenOthersSetIsUnguessed() {
        val empty = defaultTwoTruthsState()
        assertFalse(canGuessTwoTruths(empty, "Luke"))
        val waiting = empty.copy(sets = mapOf("Charlotte" to sampleSet()))
        assertTrue(canGuessTwoTruths(waiting, "Luke"))
        assertFalse(canGuessTwoTruths(waiting, "Charlotte"))
        val guessed = waiting.copy(
            sets = mapOf("Charlotte" to sampleSet().copy(guessed = TwoTruthsGuessed(by = "Luke", pick = 0, correct = true, at = "2026-12-15T00:00:00Z"))),
        )
        assertFalse(canGuessTwoTruths(guessed, "Luke"))
    }

    @Test
    fun localSetStoresStatementsLieOrderAndBlocksWhileWaiting() {
        val result = applyLocalTwoTruthsSet(
            defaultTwoTruthsState(), "Luke",
            listOf("one", "two", "three"), lie = 2,
            at = "2026-12-15T01:00:00Z", random = scriptedRandom(0.0, 0.0),
        )
        assertTrue(result.ok)
        val set = result.state!!.sets["Luke"]!!
        assertEquals(listOf("one", "two", "three"), set.statements)
        assertEquals(2, set.lie)
        assertEquals(listOf(1, 2, 0), set.order)
        assertEquals("2026-12-15T01:00:00Z", set.at)
        assertNull(set.guessed)
        // A second set while the first is unguessed is refused, with
        // the server's plain-word reason.
        val blocked = applyLocalTwoTruthsSet(result.state, "Luke", listOf("a", "b", "c"), lie = 0)
        assertFalse(blocked.ok)
        assertEquals("Charlotte hasn't guessed your last one yet.", blocked.error)
        // Bad lie and bad statements are refused too.
        assertEquals(
            "Pick which one is the lie.",
            applyLocalTwoTruthsSet(defaultTwoTruthsState(), "Luke", listOf("a", "b", "c"), lie = null).error,
        )
        assertFalse(applyLocalTwoTruthsSet(defaultTwoTruthsState(), "Nobody", listOf("a", "b", "c"), lie = 0).ok)
    }

    @Test
    fun localGuessScoresAndRevealsTheLie() {
        // Charlotte's set, lie at index 1, display order [2, 0, 1]:
        // display position 2 shows the lie.
        val start = defaultTwoTruthsState().copy(
            sets = mapOf("Charlotte" to sampleSet(lie = 1, order = listOf(2, 0, 1))),
        )
        val right = applyLocalTwoTruthsGuess(start, "Luke", pick = 2, at = "2026-12-15T02:00:00Z")
        assertTrue(right.ok)
        assertTrue(right.correct)
        assertEquals("I have a cat", right.lieStatement)
        assertEquals(1, right.state!!.score["Luke"])
        assertEquals(1, right.state.guesses.size)
        assertEquals("Charlotte", right.state.guesses[0].about)
        assertEquals("Luke", right.state.sets["Charlotte"]!!.guessed?.by)
        assertEquals(2, right.state.sets["Charlotte"]!!.guessed?.pick)
        // A second guess on the same set is refused.
        assertEquals(
            "You already guessed this one.",
            applyLocalTwoTruthsGuess(right.state, "Luke", pick = 0).error,
        )
        // A wrong pick: no score, lie still revealed.
        val wrong = applyLocalTwoTruthsGuess(start, "Luke", pick = 0)
        assertTrue(wrong.ok)
        assertFalse(wrong.correct)
        assertEquals("I have a cat", wrong.lieStatement)
        assertEquals(0, wrong.state!!.score["Luke"])
        assertEquals(1, wrong.state.guesses.size)
        assertFalse(wrong.state.guesses[0].correct)
    }

    @Test
    fun localGuessWithoutASetFailsPlainly() {
        assertEquals(
            "Charlotte hasn't written one yet — nudge them!",
            applyLocalTwoTruthsGuess(defaultTwoTruthsState(), "Luke", pick = 0).error,
        )
        assertEquals(
            "Tap one of the three to guess.",
            applyLocalTwoTruthsGuess(defaultTwoTruthsState(), "Luke", pick = 3).error,
        )
    }

    @Test
    fun localGuessWithHiddenLieFailsPlainly() {
        // A live state hides the other person's lie (null): demo
        // guessing it would burn the round showing "The lie was:
        // null", so it is refused instead and nothing is recorded.
        val start = defaultTwoTruthsState().copy(
            sets = mapOf("Charlotte" to sampleSet(lie = null)),
        )
        val result = applyLocalTwoTruthsGuess(start, "Luke", pick = 0)
        assertFalse(result.ok)
        assertEquals("Can't check this one offline.", result.error)
        assertNull(result.state)
        assertNull(result.lieStatement)
    }

    @Test
    fun localSetAfterGuessedRoundStartsANewRound() {
        // Write, get guessed, then write again — a second round
        // must be allowed once the first one is guessed.
        val first = applyLocalTwoTruthsSet(
            defaultTwoTruthsState(), "Luke",
            listOf("one", "two", "three"), lie = 2,
            at = "2026-12-15T01:00:00Z", random = scriptedRandom(0.0, 0.0),
        )
        assertTrue(first.ok)
        val guessed = applyLocalTwoTruthsGuess(first.state!!, "Charlotte", pick = 1, at = "2026-12-15T02:00:00Z")
        assertTrue(guessed.ok)
        val second = applyLocalTwoTruthsSet(
            guessed.state!!, "Luke",
            listOf("a", "b", "c"), lie = 0,
            at = "2026-12-15T03:00:00Z", random = scriptedRandom(0.0, 0.0),
        )
        assertTrue(second.ok)
        assertEquals(listOf("a", "b", "c"), second.state!!.sets["Luke"]!!.statements)
        assertNull(second.state.sets["Luke"]!!.guessed)
    }
}
