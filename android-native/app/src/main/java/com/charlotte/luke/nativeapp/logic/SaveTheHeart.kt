package com.charlotte.luke.nativeapp.logic

// Save the heart — pure game logic ported from assets/js/hangman.js.
// A love word hides behind blank tiles; guess it one letter at a
// time. Six wrong guesses and the heart breaks; save it and earn
// 5 tokens. No timer, no rush. The word list is bundled, exactly
// like the site — the same 30 five-letter love words.

// The site's WORDS list, verbatim (assets/js/hangman.js).
val SAVE_THE_HEART_WORDS = listOf(
    "HEART", "SWEET", "ANGEL", "ADORE", "HONEY", "CANDY", "SMILE", "LOVED",
    "DREAM", "MAGIC", "CHARM", "ROSES", "CUPID", "DATES", "PEACH", "BLISS",
    "TRUST", "CRUSH", "FLIRT", "AMOUR", "MUSHY", "LOVES", "SUGAR", "BERRY",
    "SUNNY", "TULIP", "DAISY", "WALTZ", "SONGS", "HAPPY",
)

const val SAVE_THE_HEART_MAX_WRONG = 6
const val SAVE_THE_HEART_WIN_TOKENS = 5

// Local stats keys — the site's hangman.js localStorage keys, mirrored
// in LocalGameStore so the names stay the same on both sides.
const val SAVE_THE_HEART_WINS_KEY = "hangman-wins"
const val SAVE_THE_HEART_STREAK_KEY = "hangman-streak"
const val SAVE_THE_HEART_BEST_STREAK_KEY = "hangman-best-streak"

enum class HangmanGuessResult { CORRECT, WRONG, ALREADY, INVALID, OVER }

data class HangmanState(
    val word: String,
    val guessed: Set<Char> = emptySet(),
    val wrong: Int = 0,
)

// A random word from the list, like the site's pickWord().
fun pickSaveTheHeartWord(random: kotlin.random.Random = kotlin.random.Random.Default): String =
    SAVE_THE_HEART_WORDS[random.nextInt(SAVE_THE_HEART_WORDS.size)]

// Guess one letter. Returns the new state and what happened:
// CORRECT / WRONG / ALREADY (guessed before) / INVALID (not A–Z) /
// OVER (the game already ended — the state is unchanged).
fun hangmanGuess(state: HangmanState, letter: Char): Pair<HangmanState, HangmanGuessResult> {
    if (hangmanIsOver(state)) return state to HangmanGuessResult.OVER
    val ch = letter.uppercaseChar()
    if (ch !in 'A'..'Z') return state to HangmanGuessResult.INVALID
    if (ch in state.guessed) return state to HangmanGuessResult.ALREADY
    val next = state.copy(guessed = state.guessed + ch)
    if (ch in state.word) return next to HangmanGuessResult.CORRECT
    return next.copy(wrong = state.wrong + 1) to HangmanGuessResult.WRONG
}

// The word with unguessed letters as blanks, like the site's slots.
fun hangmanMaskedWord(state: HangmanState): String =
    state.word.map { if (it in state.guessed) it else '_' }.joinToString(" ")

fun hangmanIsWon(state: HangmanState): Boolean =
    state.word.all { it in state.guessed }

fun hangmanIsLost(state: HangmanState): Boolean =
    state.wrong >= SAVE_THE_HEART_MAX_WRONG

fun hangmanIsOver(state: HangmanState): Boolean =
    hangmanIsWon(state) || hangmanIsLost(state)

// Wrong guesses, in the order they were made.
fun hangmanWrongLetters(state: HangmanState): List<Char> =
    state.guessed.filter { it !in state.word }

fun hangmanLivesLeft(state: HangmanState): Int =
    maxOf(0, SAVE_THE_HEART_MAX_WRONG - state.wrong)
