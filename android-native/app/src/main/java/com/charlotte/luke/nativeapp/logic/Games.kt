package com.charlotte.luke.nativeapp.logic

// Bubble Pop — scoring ported from bubble-pop.html. Bubbles rise for
// 60 seconds; popping one scores (2 during Frenzy, else 1) ×
// (1 + combo / 5), where combo is the current pop streak. The combo
// resets when a bubble escapes off the top or the player taps empty
// space. At the end, one love token is earned per bubble popped.

const val BUBBLE_POP_SECONDS = 60
const val BUBBLE_POP_FRENZY_COST = 5
const val BUBBLE_POP_FRENZY_SECONDS = 10
const val BUBBLE_POP_EXTRA_TIME_COST = 3
const val BUBBLE_POP_EXTRA_TIME_SECONDS = 10

val BUBBLE_POP_EMOJIS = listOf("🫧", "💙", "🩵", "✨", "🩷")

// Points for popping one bubble at the given combo and frenzy state.
fun bubblePopGain(combo: Int, frenzySecondsLeft: Int): Int {
    val multiplier = if (frenzySecondsLeft > 0) 2 else 1
    return multiplier * (1 + combo / 5)
}

// Playback rate for the one bundled 400 Hz pop sample: the site plays
// a fresh triangle tone at 400 + combo*30 Hz per pop, so the rate
// scales the sample to that pitch (combo is the streak after the pop,
// like popSound(combo) in bubble-pop.html). SoundPool rates run
// 0.5–2.0, so very long combos top out at 800 Hz instead of climbing
// forever, and a negative combo just plays the base note.
fun popSoundRate(combo: Int): Float =
    ((400 + combo.coerceAtLeast(0) * 30) / 400f).coerceIn(0.5f, 2.0f)

// ---- Color Tap (color-tap.html) ----
// A colour word appears in a different colour. Tap the button matching
// the WORD — not the colour it is written in. 30 seconds, as many as
// you can. Wrong taps do not score — just keep going. Best score is
// kept on this device (localStorage 'color-tap-best' on the site).

const val COLOR_TAP_SECONDS = 30
const val COLOR_TAP_BEST_KEY = "color-tap-best"

data class TapColor(val name: String, val hex: String, val textHex: String)

val COLOR_TAP_COLORS: List<TapColor> = listOf(
    TapColor("RED", "#e74c3c", "#ffffff"),
    TapColor("BLUE", "#3498db", "#ffffff"),
    TapColor("GREEN", "#2ecc71", "#ffffff"),
    TapColor("YELLOW", "#f1c40f", "#123a58"),
)

// ---- Memory Match (games.html, Memory match tab) ----
// 6 emoji pairs, 12 cards. Flip two; a match scores +1 token and the
// pair stays face up, a miss flips back after 800ms. Finding all 6
// pairs scores a +5 bonus (11 tokens for a perfect round).

const val MEMORY_MATCH_MISMATCH_MS = 800L
const val MEMORY_MATCH_PAIR_TOKENS = 1
const val MEMORY_MATCH_WIN_BONUS_TOKENS = 5

val MEMORY_MATCH_EMOJIS = listOf("🩷", "💙", "💚", "💛", "💜", "🧡")

// A shuffled deck: each emoji twice, in random order.
fun buildMemoryDeck(random: kotlin.random.Random = kotlin.random.Random.Default): List<String> =
    (MEMORY_MATCH_EMOJIS + MEMORY_MATCH_EMOJIS).shuffled(random)
