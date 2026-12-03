package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.LocalGameStore
import com.charlotte.luke.nativeapp.logic.COLOR_TAP_COLORS
import com.charlotte.luke.nativeapp.logic.COLOR_TAP_SECONDS
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.delay

/**
 * Color Tap (color-tap.html). A colour word appears in a different
 * colour. Tap the button matching the WORD — not the colour it is
 * written in. 30 seconds, as many as you can. Wrong taps do not
 * score — just keep going. Best score is kept on this device, like
 * the site's localStorage 'color-tap-best'.
 */
@Composable
fun ColorTapScreen() {
    val context = LocalContext.current
    val gameStore = remember { LocalGameStore(context) }
    var score by remember { mutableStateOf(0) }
    var timeLeft by remember { mutableStateOf(COLOR_TAP_SECONDS) }
    var playing by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf(false) }
    var round by remember { mutableStateOf(0) }
    var word by remember { mutableStateOf("") }
    var ink by remember { mutableStateOf(COLOR_TAP_COLORS[0]) }
    var answer by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Tap Start to play.") }
    var best by remember { mutableStateOf(gameStore.loadColorTapBest()) }
    var wrongKey by remember { mutableStateOf<String?>(null) }

    fun nextWord() {
        val w = COLOR_TAP_COLORS.random()
        val i = COLOR_TAP_COLORS.random()
        word = w.name
        ink = i
        answer = w.name
    }

    LaunchedEffect(playing, round) {
        if (!playing) return@LaunchedEffect
        while (playing) {
            delay(1000)
            if (!playing) break
            timeLeft -= 1
            if (timeLeft <= 0) {
                playing = false
                word = "Time’s up!"
                if (score > best) {
                    best = score
                    gameStore.saveColorTapBest(best)
                    status = "New best! $score correct in 30 seconds. 🎉"
                } else {
                    status = "Done! $score correct in 30 seconds. Tap Play again to beat it."
                }
                break
            }
        }
    }

    fun start() {
        score = 0
        timeLeft = COLOR_TAP_SECONDS
        status = "Go! Tap the button matching the WORD."
        playing = true
        started = true
        round++
        nextWord()
    }

    fun onTap(name: String) {
        if (!playing) return
        if (name == answer) {
            score++
            status = "Nice! Score: $score"
            wrongKey = null
            nextWord()
        } else {
            status = "Not quite — tap the WORD, not the ink colour."
            wrongKey = name
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Color Tap", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text(
                "A colour word appears in a different colour. Tap the button matching the word — not the colour it is written in.",
                color = SiteMuted, fontSize = 13.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("⭐ Score: $score")
                Pill("⏱ Time: $timeLeft s")
                Pill("🏆 Best: $best")
            }
        }
        item {
            SiteCard {
                SiteCardInner {
                    Text("Tap the word", fontWeight = FontWeight.Bold, color = SiteNavyHeading)
                    Text(
                        "If the word says BLUE but it is written in red, tap the blue button. Wrong taps do not score — just keep going.",
                        color = SiteMuted, fontSize = 13.sp,
                    )
                    Text(
                        word.ifEmpty { "Tap Start to play." },
                        fontSize = 44.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (word.isEmpty() || word == "Time’s up!") SiteNavyHeading else Color(
                            android.graphics.Color.parseColor(ink.hex),
                        ),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (row in COLOR_TAP_COLORS.chunked(2)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                for (c in row) {
                                    Button(
                                        onClick = { onTap(c.name) },
                                        enabled = playing,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(android.graphics.Color.parseColor(c.hex)),
                                            contentColor = Color(android.graphics.Color.parseColor(c.textHex)),
                                            disabledContainerColor = Color(android.graphics.Color.parseColor(c.hex)).copy(alpha = 0.55f),
                                            disabledContentColor = Color(android.graphics.Color.parseColor(c.textHex)).copy(alpha = 0.7f),
                                        ),
                                        modifier = Modifier.weight(1f).height(72.dp),
                                        shape = RoundedCornerShape(14.dp),
                                    ) {
                                        Text(c.name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                    if (wrongKey != null) {
                        Text("Not quite — tap the WORD, not the ink colour.", color = Color(0xFFB00020), fontWeight = FontWeight.Bold)
                    }
                    Text(status, color = SiteMuted, fontWeight = FontWeight.Bold)
                    Button(
                        onClick = { start() },
                        enabled = !playing,
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (!started) "Start" else if (playing) "Playing…" else "Play again")
                    }
                    Text("Best score on this device: $best", color = SiteMuted, fontSize = 13.sp)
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
