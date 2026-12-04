package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.LocalGameStore
import com.charlotte.luke.nativeapp.logic.HangmanGuessResult
import com.charlotte.luke.nativeapp.logic.HangmanState
import com.charlotte.luke.nativeapp.logic.SAVE_THE_HEART_MAX_WRONG
import com.charlotte.luke.nativeapp.logic.SAVE_THE_HEART_WIN_TOKENS
import com.charlotte.luke.nativeapp.logic.hangmanGuess
import com.charlotte.luke.nativeapp.logic.hangmanIsLost
import com.charlotte.luke.nativeapp.logic.hangmanIsOver
import com.charlotte.luke.nativeapp.logic.hangmanIsWon
import com.charlotte.luke.nativeapp.logic.hangmanLivesLeft
import com.charlotte.luke.nativeapp.logic.hangmanWrongLetters
import com.charlotte.luke.nativeapp.logic.pickSaveTheHeartWord
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.launch

private val KEYBOARD_ROWS = listOf("QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM")

/**
 * Save the heart (hangman.html + assets/js/hangman.js). A love word
 * hides behind blank tiles; guess it one letter at a time. Six wrong
 * guesses and the heart breaks; save it and earn 5 tokens. The word
 * list is the site's 30 love words, bundled like the site's. Wins,
 * streak and best streak live on this device only, like the site's
 * localStorage keys; the 5-token win goes through
 * /api/question-room playful-award like every other game.
 */
@Composable
fun SaveTheHeartScreen(repository: CharlotteRepository, user: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gameStore = remember { LocalGameStore(context) }

    var state by remember { mutableStateOf(HangmanState(pickSaveTheHeartWord())) }
    var wins by remember { mutableStateOf(gameStore.loadHangmanWins()) }
    var streak by remember { mutableStateOf(gameStore.loadHangmanStreak()) }
    var bestStreak by remember { mutableStateOf(gameStore.loadHangmanBestStreak()) }
    var tokens by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf("Guess a letter to start saving the heart.") }

    LaunchedEffect(Unit) {
        repository.playfulTokens(user).onSuccess { tokens = it }
    }

    fun onGuess(letter: Char) {
        if (hangmanIsOver(state)) return
        val (next, result) = hangmanGuess(state, letter)
        if (result == HangmanGuessResult.ALREADY || result == HangmanGuessResult.INVALID) return
        state = next
        if (hangmanIsWon(state)) {
            wins += 1
            streak += 1
            if (streak > bestStreak) bestStreak = streak
            gameStore.saveHangmanWins(wins)
            gameStore.saveHangmanStreak(streak)
            gameStore.saveHangmanBestStreak(bestStreak)
            scope.launch {
                repository.awardTokens(user, SAVE_THE_HEART_WIN_TOKENS).onSuccess { tokens = it }
            }
            status = "You saved the heart! The word was ${state.word}. +$SAVE_THE_HEART_WIN_TOKENS tokens 💖"
        } else if (hangmanIsLost(state)) {
            streak = 0
            gameStore.saveHangmanStreak(streak)
            status = "The heart broke… the word was ${state.word}. Tap “New word” to try again."
        } else if (result == HangmanGuessResult.WRONG) {
            val lives = hangmanLivesLeft(state)
            status = "No $letter in there — $lives ${if (lives == 1) "chance" else "chances"} left."
        } else {
            status = "Nice — $letter is in the word!"
        }
    }

    fun newWord() {
        // The site never repeats the previous word back-to-back.
        var next = pickSaveTheHeartWord()
        while (next == state.word) next = pickSaveTheHeartWord()
        state = HangmanState(next)
        status = "Guess a letter to start saving the heart."
    }

    val lives = hangmanLivesLeft(state)
    val wrong = hangmanWrongLetters(state)
    val over = hangmanIsOver(state)

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Save the heart 💌", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text(
                "A love word is hiding behind those blank tiles. Guess it one letter at a time — six wrong guesses and the heart breaks. Save it and earn 5 tokens. No timer, no rush.",
                color = SiteMuted,
                fontSize = 13.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("🪙 $tokens tokens")
                Pill("💖 Saved: $wins")
                Pill("🔥 Streak: $streak")
            }
        }
        item {
            SiteCard {
                SiteCardInner {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            when {
                                hangmanIsWon(state) -> "💖"
                                hangmanIsLost(state) -> "💔"
                                else -> "💗"
                            },
                            fontSize = 64.sp,
                        )
                        Text(
                            "🩷".repeat(lives) + "🤍".repeat(SAVE_THE_HEART_MAX_WRONG - lives),
                            fontSize = 20.sp,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 12.dp),
                        ) {
                            state.word.forEach { ch ->
                                val revealed = ch in state.guessed
                                Box(
                                    modifier = Modifier.width(44.dp).height(54.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (revealed) Color(0xFFEAFaf0) else Color.White)
                                        .border(
                                            2.dp,
                                            if (revealed) Color(0xFF2E9E5B) else Color(0xFFCDDFE8),
                                            RoundedCornerShape(12.dp),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        if (revealed) ch.toString() else "",
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = SiteNavyHeading,
                                    )
                                }
                            }
                        }
                        Text(
                            if (wrong.isEmpty()) "No wrong guesses yet — good luck!"
                            else "Wrong guesses: " + wrong.joinToString(" · "),
                            color = Color(0xFF8A5A6B),
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                        )
                        KEYBOARD_ROWS.forEach { row ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                row.forEach { ch ->
                                    val guessed = ch in state.guessed
                                    val correct = guessed && ch in state.word
                                    Box(
                                        modifier = Modifier.weight(1f).height(52.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                when {
                                                    correct -> Color(0xFF2E9E5B)
                                                    guessed -> Color(0xFFC0392B)
                                                    else -> Color(0xFFD5E3EC)
                                                },
                                            )
                                            .clickable(enabled = !guessed && !over) { onGuess(ch) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            ch.toString(),
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (guessed) Color.White else SiteNavyHeading,
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            status,
                            color = Color(0xFF73591F),
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                        )
                        Button(
                            onClick = { newWord() },
                            colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("New word ↻") }
                        Text(
                            "Best streak: $bestStreak · Words saved: $wins",
                            color = SiteMuted,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Pill(text: String) {
    Text(
        text,
        color = SiteNavyHeading,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        modifier = Modifier.background(Color.White.copy(alpha = 0.9f), RoundedCornerShape(999.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
    )
}
