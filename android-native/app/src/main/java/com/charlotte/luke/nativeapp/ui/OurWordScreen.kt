package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.LocalGameStore
import com.charlotte.luke.nativeapp.data.OurWordSavedState
import com.charlotte.luke.nativeapp.data.OurWordSavedStreak
import com.charlotte.luke.nativeapp.logic.OUR_WORD_LENGTH
import com.charlotte.luke.nativeapp.logic.OUR_WORD_MAX_GUESSES
import com.charlotte.luke.nativeapp.logic.OUR_WORD_WIN_TOKENS
import com.charlotte.luke.nativeapp.logic.OurWordMark
import com.charlotte.luke.nativeapp.logic.OurWordStreak
import com.charlotte.luke.nativeapp.logic.buildOurWordShareGrid
import com.charlotte.luke.nativeapp.logic.evaluateOurWordGuess
import com.charlotte.luke.nativeapp.logic.formatOurWordDateKey
import com.charlotte.luke.nativeapp.logic.isValidOurWordGuess
import com.charlotte.luke.nativeapp.logic.perthDateKey
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.logic.pickOurWordForDate
import com.charlotte.luke.nativeapp.logic.recordOurWordLoss
import com.charlotte.luke.nativeapp.logic.recordOurWordWin
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.launch

private val WORD_CORRECT = Color(0xFF2E9E5B)
private val WORD_PRESENT = Color(0xFFC9A227)
private val WORD_ABSENT = Color(0xFF8A9AA5)

private val KEYBOARD_ROWS = listOf("QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM")

/**
 * Our Word (love-wordle.html + assets/js/our-word.js). One shared
 * five-letter word a day for Luke & Charlotte — the same word for
 * both, picked from the date with an FNV-1a hash, so they can
 * compare notes. 6 guesses, Wordle-style scoring (repeated letters
 * capped by the answer), a streak that only survives back-to-back
 * winning days, and +5 tokens for a win. Progress is saved on this
 * device, so a refresh mid-game picks up where it left off — like
 * the site. The share grid copies to the clipboard.
 */
@Composable
fun OurWordScreen(repository: CharlotteRepository, user: String) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val gameStore = remember { LocalGameStore(context) }
    val scope = rememberCoroutineScope()
    val today = perthDateKey(perthToday())
    val answer = pickOurWordForDate(today)

    var guesses by remember {
        mutableStateOf(gameStore.loadOurWordState(today)?.guesses ?: emptyList())
    }
    var status by remember {
        mutableStateOf(gameStore.loadOurWordState(today)?.status ?: "playing")
    }
    var streak by remember {
        mutableStateOf(
            gameStore.loadOurWordStreak().let { OurWordStreak(it.current, it.best, it.lastWonDate) },
        )
    }
    var current by remember { mutableStateOf("") }
    var tokens by remember { mutableStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }

    val over = status != "playing"

    LaunchedEffect(Unit) {
        repository.playfulTokens(user).onSuccess { tokens = it }
    }

    fun persist(nextGuesses: List<String>, nextStatus: String) {
        gameStore.saveOurWordState(OurWordSavedState(date = today, guesses = nextGuesses, status = nextStatus))
    }

    fun persistStreak(next: OurWordStreak) {
        streak = next
        gameStore.saveOurWordStreak(OurWordSavedStreak(next.current, next.best, next.lastWonDate))
    }

    fun submitGuess() {
        if (over) return
        if (current.length < OUR_WORD_LENGTH) {
            message = "Not enough letters yet."
            return
        }
        val guess = current.lowercase()
        if (!isValidOurWordGuess(guess)) {
            message = "Not in the word list — try another word."
            return
        }
        val nextGuesses = guesses + guess
        current = ""
        if (guess == answer) {
            guesses = nextGuesses
            status = "won"
            persist(nextGuesses, "won")
            persistStreak(recordOurWordWin(streak, today))
            scope.launch {
                repository.awardTokens(user, OUR_WORD_WIN_TOKENS).onSuccess { tokens = it }
            }
            message = "You got it in ${nextGuesses.size} — +$OUR_WORD_WIN_TOKENS tokens! 🎉 Same word for both of you today, so go compare."
        } else if (nextGuesses.size >= OUR_WORD_MAX_GUESSES) {
            guesses = nextGuesses
            status = "lost"
            persist(nextGuesses, "lost")
            persistStreak(recordOurWordLoss(streak))
            message = "Out of guesses — today's word was ${answer.uppercase()}. Come back tomorrow for a new one."
        } else {
            guesses = nextGuesses
            persist(nextGuesses, "playing")
            message = "Guess ${nextGuesses.size + 1} of $OUR_WORD_MAX_GUESSES — keep going!"
        }
    }

    fun handleKey(key: String) {
        if (over) return
        when (key) {
            "ENTER" -> submitGuess()
            "⌫" -> current = current.dropLast(1)
            else -> if (current.length < OUR_WORD_LENGTH) current += key.lowercase()
        }
    }

    // Best mark each keyboard letter has earned — green beats yellow
    // beats grey, like the site.
    val keyMarks = remember(guesses) {
        val marks = mutableMapOf<Char, OurWordMark>()
        for (guess in guesses) {
            val scored = evaluateOurWordGuess(guess, answer)
            for (i in guess.indices) {
                val letter = guess[i].uppercaseChar()
                val mark = scored[i]
                val prev = marks[letter]
                marks[letter] = when {
                    mark == OurWordMark.CORRECT -> OurWordMark.CORRECT
                    mark == OurWordMark.PRESENT && prev != OurWordMark.CORRECT -> OurWordMark.PRESENT
                    prev == null -> mark
                    else -> prev
                }
            }
        }
        marks
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            Text("Our Word", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text(formatOurWordDateKey(today), color = SiteMuted)
            Text("🔥 Streak: ${streak.current} · Best: ${streak.best} · 🪙 $tokens tokens", color = SiteMuted, fontSize = 13.sp)
            Text(
                when {
                    status == "won" -> "Already solved today in ${guesses.size} — come back tomorrow for a new word."
                    status == "lost" -> "Today's word was ${answer.uppercase()}. Come back tomorrow for a new one."
                    guesses.isNotEmpty() -> "Welcome back — guess ${guesses.size + 1} of $OUR_WORD_MAX_GUESSES."
                    else -> "One word a day, shared by both of you. Guess it in $OUR_WORD_MAX_GUESSES tries."
                },
                color = SiteNavyHeading, fontWeight = FontWeight.Bold,
            )
            if (message != null) Text(message!!, color = SiteMuted, fontSize = 13.sp)
        }
        item {
            // The 6×5 board.
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (row in 0 until OUR_WORD_MAX_GUESSES) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val submitted = guesses.getOrNull(row)
                        val marks = submitted?.let { evaluateOurWordGuess(it, answer) }
                        for (col in 0 until OUR_WORD_LENGTH) {
                            val letter = when {
                                submitted != null -> submitted[col].uppercaseChar().toString()
                                row == guesses.size && col < current.length -> current[col].uppercaseChar().toString()
                                else -> ""
                            }
                            val mark = marks?.getOrNull(col)
                            Box(
                                Modifier.size(52.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        when (mark) {
                                            OurWordMark.CORRECT -> WORD_CORRECT
                                            OurWordMark.PRESENT -> WORD_PRESENT
                                            OurWordMark.ABSENT -> WORD_ABSENT
                                            null -> Color.White
                                        },
                                    )
                                    .border(2.dp, Color(0xFFCDDFE8), RoundedCornerShape(8.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    letter,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (mark != null) Color.White else SiteNavyHeading,
                                )
                            }
                        }
                    }
                }
            }
        }
        item {
            // On-screen keyboard.
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((rowIndex, letters) in KEYBOARD_ROWS.withIndex()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (rowIndex == 2) {
                            KeyButton("ENTER", null, 1.6f, over) { handleKey("ENTER") }
                        }
                        for (letter in letters) {
                            KeyButton(letter.toString(), keyMarks[letter], 1f, over) { handleKey(letter.toString()) }
                        }
                        if (rowIndex == 2) {
                            KeyButton("⌫", null, 1.6f, over) { handleKey("⌫") }
                        }
                    }
                }
            }
        }
        if (over) {
            item {
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(buildOurWordShareGrid(guesses, answer, today)))
                        message = "Copied! Send it to the other one and compare. 💙🩷"
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                ) { Text("Share my grid") }
            }
        }
    }
}

@Composable
private fun RowScope.KeyButton(
    label: String,
    mark: OurWordMark?,
    weight: Float,
    disabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier.weight(weight).height(52.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(
                when (mark) {
                    OurWordMark.CORRECT -> WORD_CORRECT
                    OurWordMark.PRESENT -> WORD_PRESENT
                    OurWordMark.ABSENT -> WORD_ABSENT
                    null -> Color(0xFFDDE8EF)
                },
            )
            .clickable(enabled = !disabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = if (label.length > 1) 12.sp else 18.sp,
            fontWeight = FontWeight.Bold,
            color = if (mark != null) Color.White else SiteNavyHeading,
        )
    }
}
