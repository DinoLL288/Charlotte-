package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.logic.HangmanGuessResult
import com.charlotte.luke.nativeapp.logic.HangmanState
import com.charlotte.luke.nativeapp.logic.SAVE_THE_HEART_MAX_WRONG
import com.charlotte.luke.nativeapp.logic.SAVE_THE_HEART_WORDS
import com.charlotte.luke.nativeapp.logic.hangmanGuess
import com.charlotte.luke.nativeapp.logic.hangmanIsLost
import com.charlotte.luke.nativeapp.logic.hangmanIsOver
import com.charlotte.luke.nativeapp.logic.hangmanIsWon
import com.charlotte.luke.nativeapp.logic.hangmanLivesLeft
import com.charlotte.luke.nativeapp.logic.hangmanMaskedWord
import com.charlotte.luke.nativeapp.logic.hangmanWrongLetters
import com.charlotte.luke.nativeapp.logic.pickSaveTheHeartWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveTheHeartTest {

    @Test
    fun wordListMatchesTheSite() {
        // The same 30 five-letter love words as assets/js/hangman.js.
        assertEquals(30, SAVE_THE_HEART_WORDS.size)
        assertEquals(30, SAVE_THE_HEART_WORDS.toSet().size)
        assertTrue(SAVE_THE_HEART_WORDS.all { it.length == 5 && it.all { ch -> ch in 'A'..'Z' } })
        assertTrue(SAVE_THE_HEART_WORDS.contains("HEART"))
        assertTrue(SAVE_THE_HEART_WORDS.contains("HAPPY"))
    }

    @Test
    fun pickWordComesFromTheList() {
        val random = kotlin.random.Random(42)
        repeat(20) {
            assertTrue(SAVE_THE_HEART_WORDS.contains(pickSaveTheHeartWord(random)))
        }
    }

    @Test
    fun correctGuessRevealsTheLetter() {
        val (next, result) = hangmanGuess(HangmanState("HEART"), 'E')
        assertEquals(HangmanGuessResult.CORRECT, result)
        assertEquals(0, next.wrong)
        assertEquals(" _ E A _ _", hangmanMaskedWord(next))
    }

    @Test
    fun lowercaseGuessesCount() {
        // The site uppercases input, so 'a' guesses A.
        val (next, result) = hangmanGuess(HangmanState("HEART"), 'a')
        assertEquals(HangmanGuessResult.CORRECT, result)
        assertTrue(next.guessed.contains('A'))
    }

    @Test
    fun wrongGuessCostsALife() {
        val (next, result) = hangmanGuess(HangmanState("HEART"), 'Z')
        assertEquals(HangmanGuessResult.WRONG, result)
        assertEquals(1, next.wrong)
        assertEquals(5, hangmanLivesLeft(next))
        assertEquals(listOf('Z'), hangmanWrongLetters(next))
    }

    @Test
    fun repeatGuessChangesNothing() {
        val start = HangmanState("HEART", guessed = setOf('E'))
        val (next, result) = hangmanGuess(start, 'E')
        assertEquals(HangmanGuessResult.ALREADY, result)
        assertEquals(start, next)
    }

    @Test
    fun nonLettersAreInvalid() {
        val start = HangmanState("HEART")
        val (next, result) = hangmanGuess(start, '3')
        assertEquals(HangmanGuessResult.INVALID, result)
        assertEquals(start, next)
    }

    @Test
    fun guessingEveryLetterWins() {
        var state = HangmanState("SWEET")
        // SWEET has a repeated E — guessing S, W, E, T wins.
        for (ch in "SWET") {
            val (next, _) = hangmanGuess(state, ch)
            state = next
        }
        assertTrue(hangmanIsWon(state))
        assertTrue(hangmanIsOver(state))
        assertEquals("S W E E T", hangmanMaskedWord(state))
    }

    @Test
    fun sixWrongGuessesLosesTheHeart() {
        var state = HangmanState("HEART")
        for (ch in "ZXQWYB") {
            val (next, result) = hangmanGuess(state, ch)
            state = next
            assertEquals(HangmanGuessResult.WRONG, result)
        }
        assertEquals(SAVE_THE_HEART_MAX_WRONG, state.wrong)
        assertEquals(0, hangmanLivesLeft(state))
        assertTrue(hangmanIsLost(state))
        assertTrue(hangmanIsOver(state))
        assertFalse(hangmanIsWon(state))
    }

    @Test
    fun noGuessesAfterTheGameIsOver() {
        val wonFive = HangmanState("LOVED", guessed = setOf('L', 'O', 'V', 'E', 'D'))
        assertTrue(hangmanIsWon(wonFive))
        val (next, result) = hangmanGuess(wonFive, 'Z')
        assertEquals(HangmanGuessResult.OVER, result)
        assertEquals(wonFive, next)
    }

    @Test
    fun maskedWordStartsBlank() {
        assertEquals("_ _ _ _ _", hangmanMaskedWord(HangmanState("HEART")))
        assertEquals(6, hangmanLivesLeft(HangmanState("HEART")))
    }
}
