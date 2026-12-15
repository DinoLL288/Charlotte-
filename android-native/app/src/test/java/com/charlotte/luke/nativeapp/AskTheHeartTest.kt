package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.logic.ANSWERS
import com.charlotte.luke.nativeapp.logic.AskTheHeartRecentEntry
import com.charlotte.luke.nativeapp.logic.ENDING_PHRASES
import com.charlotte.luke.nativeapp.logic.REASSURING
import com.charlotte.luke.nativeapp.logic.isEndingQuestion
import com.charlotte.luke.nativeapp.logic.pickAnswer
import com.charlotte.luke.nativeapp.logic.pushRecent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AskTheHeartTest {

    @Test
    fun answersAre24WithEightOfEachMood() {
        assertEquals(24, ANSWERS.size)
        assertEquals(8, ANSWERS.count { it.mood == "yes" })
        assertEquals(8, ANSWERS.count { it.mood == "maybe" })
        assertEquals(8, ANSWERS.count { it.mood == "no" })
        assertEquals(24, ANSWERS.map { it.text }.toSet().size)
    }

    @Test
    fun reassuringAnswersAreFourNosNeverInTheGeneralPool() {
        assertEquals(4, REASSURING.size)
        assertTrue(REASSURING.all { it.mood == "no" })
        assertTrue(REASSURING.none { it in ANSWERS })
    }

    @Test
    fun endingPhrasesAreTwenty() {
        // The audit said 19, but the website file actually lists 20 —
        // counted straight from assets/js/ask-the-heart.js.
        assertEquals(20, ENDING_PHRASES.size)
    }

    @Test
    fun isEndingQuestionMatchesEveryPhraseCaseInsensitively() {
        for (phrase in ENDING_PHRASES) {
            assertTrue("phrase '$phrase' should mark an ending question", isEndingQuestion("Will we $phrase?"))
            assertTrue(
                "phrase '$phrase' should match case-insensitively",
                isEndingQuestion("WILL WE ${phrase.uppercase()}?"),
            )
        }
    }

    @Test
    fun isEndingQuestionLeavesOrdinaryQuestionsAlone() {
        assertFalse(isEndingQuestion("does she still love me"))
        assertFalse(isEndingQuestion("will it rain on our next date"))
        assertFalse(isEndingQuestion("should we watch that film tonight"))
        assertFalse(isEndingQuestion("is it snack time"))
        assertFalse(isEndingQuestion(""))
        assertFalse(isEndingQuestion("   "))
        assertFalse(isEndingQuestion(null))
    }

    // The bias test — the critical one: for every ending phrase, the
    // heart must only ever answer from REASSURING ∪ the no-answers,
    // never yes or maybe, no matter what the random draw is. Sweeping
    // the random value across the whole pool covers every slot.
    @Test
    fun endingQuestionsOnlyEverYieldReassuringOrNoAnswers() {
        val allowed = (REASSURING + ANSWERS.filter { it.mood == "no" }).map { it.text }.toSet()
        for (phrase in ENDING_PHRASES) {
            val question = "Are we going to $phrase?"
            for (slot in 0 until 100) {
                val picked = pickAnswer(random = { slot / 100.0 }, question = question)
                assertTrue("ending phrase '$phrase' yielded '${picked?.text}'", picked?.text in allowed)
                assertTrue(picked?.mood == "no")
            }
        }
    }

    @Test
    fun endingQuestionsStillVaryAcrossTheBiasedPool() {
        // Sweeping the draw must reach both reassuring answers and
        // ordinary no-answers — the bias narrows the pool, it does
        // not pin it to one answer.
        val seen = (0 until 100).mapNotNull {
            pickAnswer(random = { it / 100.0 }, question = "are we going to break up?")?.text
        }.toSet()
        assertTrue(seen.intersect(REASSURING.map { it.text }.toSet()).isNotEmpty())
        assertTrue(seen.intersect(ANSWERS.filter { it.mood == "no" }.map { it.text }.toSet()).isNotEmpty())
    }

    @Test
    fun nonEndingQuestionsCanReachTheFullPool() {
        val seen = (0 until 100).mapNotNull {
            pickAnswer(random = { it / 100.0 }, question = "will it rain on our next date?")?.text
        }.toSet()
        assertEquals(ANSWERS.map { it.text }.toSet(), seen)
        assertTrue(seen.intersect(ANSWERS.filter { it.mood == "yes" }.map { it.text }.toSet()).isNotEmpty())
        assertTrue(seen.intersect(ANSWERS.filter { it.mood == "maybe" }.map { it.text }.toSet()).isNotEmpty())
    }

    @Test
    fun noQuestionDrawsFromTheFullPool() {
        val seen = (0 until 100).mapNotNull {
            pickAnswer(random = { it / 100.0 }, question = null)?.text
        }.toSet()
        assertEquals(ANSWERS.map { it.text }.toSet(), seen)
    }

    @Test
    fun pickAnswerNeverRepeatsThePreviousAnswerStraightAway() {
        // A draw landing on the previous answer moves one slot along.
        val previous = ANSWERS[0].text
        val picked = pickAnswer(random = { 0.0 }, previousText = previous, question = null)
        assertEquals(ANSWERS[1].text, picked?.text)
        // And it wraps around at the end of the pool.
        val last = ANSWERS.last().text
        val wrapped = pickAnswer(random = { 0.99 }, previousText = last, question = null)
        assertEquals(ANSWERS[0].text, wrapped?.text)
        // A draw that is not the previous answer is left alone.
        val other = pickAnswer(random = { 0.0 }, previousText = ANSWERS[5].text, question = null)
        assertEquals(ANSWERS[0].text, other?.text)
    }

    @Test
    fun pickAnswerDoesNotRepeatInsideTheBiasedPoolEither() {
        val previous = REASSURING[0].text
        val picked = pickAnswer(random = { 0.0 }, previousText = previous, question = "will you break up with me?")
        assertNotEquals(previous, picked?.text)
        assertEquals(REASSURING[1].text, picked?.text)
    }

    @Test
    fun pushRecentIsNewestFirstCappedAtThree() {
        val first = AskTheHeartRecentEntry("q1", "a1", "yes")
        val second = AskTheHeartRecentEntry("q2", "a2", "maybe")
        val third = AskTheHeartRecentEntry("q3", "a3", "no")
        val fourth = AskTheHeartRecentEntry("q4", "a4", "yes")
        val list = pushRecent(pushRecent(pushRecent(pushRecent(emptyList(), first), second), third), fourth)
        assertEquals(listOf(fourth, third, second), list)
        assertEquals(listOf(second, first), pushRecent(pushRecent(emptyList(), first), second, max = 3))
        assertEquals(listOf(first), pushRecent(emptyList(), first, max = 1))
    }
}
