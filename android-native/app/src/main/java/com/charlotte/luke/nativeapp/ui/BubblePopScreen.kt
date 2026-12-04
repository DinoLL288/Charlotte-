package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.PopSoundPlayer
import com.charlotte.luke.nativeapp.logic.BUBBLE_POP_EMOJIS
import com.charlotte.luke.nativeapp.logic.BUBBLE_POP_EXTRA_TIME_COST
import com.charlotte.luke.nativeapp.logic.BUBBLE_POP_EXTRA_TIME_SECONDS
import com.charlotte.luke.nativeapp.logic.BUBBLE_POP_FRENZY_COST
import com.charlotte.luke.nativeapp.logic.BUBBLE_POP_FRENZY_SECONDS
import com.charlotte.luke.nativeapp.logic.BUBBLE_POP_SECONDS
import com.charlotte.luke.nativeapp.logic.bubblePopGain
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.random.Random

private data class PopBubble(
    val id: Int,
    val x: Float,
    val y: Float,
    val size: Float,
    val speed: Float,
    val drift: Float,
    val emoji: String,
    val popping: Boolean = false,
    val popT: Float = 0f, // 0..1 pop animation progress
)

/**
 * Bubble Pop (bubble-pop.html). Bubbles rise for 60 seconds; pop
 * them for points. A pop scores (2 during Frenzy, else 1) ×
 * (1 + combo / 5); the combo resets when a bubble escapes off the
 * top or you tap empty space. At the end, one love token is earned
 * per bubble popped, awarded through /api/question-room like the
 * site. Power-ups spend tokens: Frenzy (5 tokens, 2× for 10s) and
 * +10s (3 tokens). Every pop plays the site's little triangle tone,
 * pitched up with the combo (400 + combo*30 Hz); power-ups play the
 * site's two-note jingle and time running out plays its two-note
 * ending — all through a SoundPool, with a mute toggle up top.
 */
@Composable
fun BubblePopScreen(repository: CharlotteRepository, user: String) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val sounds = remember { PopSoundPlayer(context) }
    var soundOn by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    var score by remember { mutableStateOf(0) }
    var combo by remember { mutableStateOf(0) }
    var timeLeft by remember { mutableStateOf(BUBBLE_POP_SECONDS) }
    var frenzy by remember { mutableStateOf(0) }
    var running by remember { mutableStateOf(true) }
    var tokens by remember { mutableStateOf(0) }
    var popped by remember { mutableStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var earned by remember { mutableStateOf<Int?>(null) }
    var round by remember { mutableStateOf(0) }
    val bubbles = remember { mutableStateListOf<PopBubble>() }
    var nextId by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        repository.playfulTokens(user).onSuccess { tokens = it }
    }

    DisposableEffect(Unit) {
        onDispose { sounds.release() }
    }

    fun endGame() {
        running = false
        earned = popped
        if (soundOn) sounds.end()
        if (popped > 0) {
            scope.launch {
                repository.awardTokens(user, popped).onSuccess { tokens = it }
            }
        }
    }

    // One-second timer, like the site's setInterval.
    LaunchedEffect(running, round) {
        if (!running) return@LaunchedEffect
        while (running) {
            delay(1000)
            if (!running) break
            timeLeft -= 1
            if (frenzy > 0) frenzy -= 1
            if (timeLeft <= 0) {
                endGame()
                break
            }
        }
    }

    fun reset() {
        bubbles.clear()
        score = 0
        combo = 0
        timeLeft = BUBBLE_POP_SECONDS
        frenzy = 0
        popped = 0
        earned = null
        message = null
        running = true
        round++
    }

    fun buyPowerUp(cost: Int, apply: () -> Unit, label: String) {
        if (tokens < cost) {
            message = "Need $cost tokens"
            return
        }
        scope.launch {
            repository.spendTokens(user, cost)
                .onSuccess {
                    tokens = it
                    apply()
                    if (soundOn) sounds.power()
                    message = label
                }
                .onFailure { message = it.message ?: "Could not spend" }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Bubble Pop", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text("Pop the bubbles as they rise — 60 seconds, as many as you can.", color = SiteMuted, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("⭐ Score: $score")
                Pill("⏱ $timeLeft s")
                Pill("🪙 $tokens")
                Pill("Combo: $combo")
                Pill("Popped: $popped")
            }
            if (frenzy > 0) Text("Frenzy! 2× points for ${frenzy}s", color = SiteNavyHeading, fontWeight = FontWeight.Bold)
            TextButton(onClick = { soundOn = !soundOn }) {
                Text(if (soundOn) "🔊 Sound on" else "🔇 Sound off", color = SiteBlue)
            }
            if (message != null) Text(message!!, color = SiteNavyHeading, fontWeight = FontWeight.Bold)
        }
        item {
            BoxWithConstraints(
                Modifier.fillMaxWidth().height(480.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFFC3E6FB)),
            ) {
                val fieldW = with(density) { maxWidth.toPx() }
                val fieldH = with(density) { maxHeight.toPx() }

                // Spawn a bubble every 900ms, like the site.
                LaunchedEffect(running, round) {
                    if (!running) return@LaunchedEffect
                    while (running) {
                        delay(900)
                        if (!running) break
                        val size = 44f + Random.nextFloat() * 40f
                        bubbles.add(
                            PopBubble(
                                id = nextId++,
                                x = Random.nextFloat() * (fieldW - size).coerceAtLeast(1f),
                                y = fieldH + 20f,
                                size = size,
                                speed = 1.6f + Random.nextFloat() * 2.0f,
                                drift = (Random.nextFloat() - 0.5f) * 0.8f,
                                emoji = BUBBLE_POP_EMOJIS.random(),
                            ),
                        )
                    }
                }

                // Frame loop: bubbles rise, drift, and pop away.
                LaunchedEffect(running, round) {
                    if (!running) return@LaunchedEffect
                    var last = withFrameNanos { it }
                    while (running) {
                        val now = withFrameNanos { it }
                        val dt = ((now - last).coerceAtMost(50_000_000L) / 16_666_667f)
                        last = now
                        var escaped = false
                        for (i in bubbles.indices.reversed()) {
                            val b = bubbles[i]
                            if (b.popping) {
                                val t = b.popT + dt / 16f
                                if (t >= 1f) bubbles.removeAt(i) else bubbles[i] = b.copy(popT = t)
                            } else {
                                val ny = b.y - b.speed * dt
                                val nx = b.x + b.drift * dt
                                if (ny < -80f) {
                                    bubbles.removeAt(i)
                                    escaped = true
                                } else {
                                    bubbles[i] = b.copy(x = nx, y = ny)
                                }
                            }
                        }
                        if (escaped) combo = 0
                    }
                }

                Box(
                    Modifier.fillMaxSize()
                        .pointerInput(running, round) {
                            detectTapGestures { offset ->
                                if (!running) return@detectTapGestures
                                // All taps are handled here: a tap inside a
                                // bubble pops it, a tap on empty space
                                // resets the combo — like the site.
                                val hit = bubbles.indexOfFirst { b ->
                                    !b.popping && hypot(
                                        offset.x - (b.x + b.size / 2),
                                        offset.y - (b.y + b.size / 2),
                                    ) <= b.size / 2
                                }
                                if (hit >= 0) {
                                    val b = bubbles[hit]
                                    score += bubblePopGain(combo, frenzy)
                                    combo += 1
                                    popped += 1
                                    if (soundOn) sounds.pop(combo)
                                    bubbles[hit] = b.copy(popping = true, popT = 0f)
                                } else {
                                    combo = 0
                                }
                            }
                        },
                ) {
                    for (b in bubbles) {
                        Box(
                            Modifier
                                .offset { IntOffset(b.x.toInt(), b.y.toInt()) }
                                .size(with(density) { b.size.toDp() })
                                .graphicsLayer {
                                    if (b.popping) {
                                        scaleX = 1f + 0.6f * b.popT
                                        scaleY = 1f + 0.6f * b.popT
                                        alpha = 1f - b.popT
                                    }
                                }
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.75f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(b.emoji, fontSize = 22.sp)
                        }
                    }
                    if (!running && earned != null) {
                        Column(
                            Modifier.fillMaxSize().background(Color(0x8C12283A)).padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text("Time's up!", fontFamily = FontFamily.Serif, fontSize = 28.sp, color = Color.White)
                            Text("Final score: $score", color = Color.White, fontWeight = FontWeight.Bold)
                            Text("Bubbles popped: $popped", color = Color.White)
                            Text("Love tokens earned: $earned", color = Color.White, fontWeight = FontWeight.Bold)
                            Button(
                                onClick = { reset() },
                                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = SiteNavyHeading),
                            ) { Text("Play again") }
                        }
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        buyPowerUp(BUBBLE_POP_FRENZY_COST, { frenzy = BUBBLE_POP_FRENZY_SECONDS }, "Frenzy! 2× points for 10s")
                    },
                    enabled = running,
                    modifier = Modifier.weight(1f),
                ) { Text("5 tokens: Frenzy (2×, 10s)") }
                OutlinedButton(
                    onClick = {
                        buyPowerUp(BUBBLE_POP_EXTRA_TIME_COST, { timeLeft += BUBBLE_POP_EXTRA_TIME_SECONDS }, "+10 seconds!")
                    },
                    enabled = running,
                    modifier = Modifier.weight(1f),
                ) { Text("3 tokens: +10s") }
            }
            Text(
                "One token per bubble popped, paid at the end. Tapping empty space breaks your combo.",
                color = SiteMuted, fontSize = 13.sp,
            )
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
