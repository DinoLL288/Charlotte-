package com.charlotte.luke.nativeapp.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitPointerEventScope
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.LocalGameStore
import com.charlotte.luke.nativeapp.logic.CLAW_STEP
import com.charlotte.luke.nativeapp.logic.CLAW_Y
import com.charlotte.luke.nativeapp.logic.EMPTY_SHELF_MESSAGE
import com.charlotte.luke.nativeapp.logic.HINT_MESSAGE
import com.charlotte.luke.nativeapp.logic.IDLE_MS
import com.charlotte.luke.nativeapp.logic.MISS_MESSAGE
import com.charlotte.luke.nativeapp.logic.PileItem
import com.charlotte.luke.nativeapp.logic.REFILL_MESSAGE
import com.charlotte.luke.nativeapp.logic.applyCatch
import com.charlotte.luke.nativeapp.logic.clampClaw
import com.charlotte.luke.nativeapp.logic.clawPositionFromFraction
import com.charlotte.luke.nativeapp.logic.createPile
import com.charlotte.luke.nativeapp.logic.pickPlushie
import com.charlotte.luke.nativeapp.logic.plushiesFromShelf
import com.charlotte.luke.nativeapp.logic.shelfTotal
import com.charlotte.luke.nativeapp.logic.shelfUnique
import com.charlotte.luke.nativeapp.logic.shouldHold
import com.charlotte.luke.nativeapp.logic.topUpPile
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Plushie claw (plushie-claw.html + assets/js/plushie-claw.js). Move
 * the claw, drop it, and try to grab a plushie for the shelf. Free
 * plays, no timer. The shelf lives on this device, per signed-in
 * user, versioned like the website's localStorage shelf; catches
 * earn tokens through /api/question-room playful-award, like every
 * other game (SaveTheHeartScreen is the pattern).
 */
@Composable
fun PlushieClawScreen(repository: CharlotteRepository, user: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gameStore = remember { LocalGameStore(context) }

    var pile by remember { mutableStateOf(createPile()) }
    var clawX by remember { mutableStateOf(50.0) }
    var shelf by remember { mutableStateOf(gameStore.loadPlushieShelf(user)) }
    var tokens by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf(HINT_MESSAGE) }
    var busy by remember { mutableStateOf(false) }
    var cableDropped by remember { mutableStateOf(false) }
    var heldPlushie by remember { mutableStateOf<PileItem?>(null) }
    var lastInteraction by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        repository.playfulTokens(user).onSuccess { tokens = it }
    }

    // Idle top-up, like the site: every 1s, when idle for over 12s
    // and the pile is under 5, add non-overlapping plushies.
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            if (!busy && pile.size < 5 && System.currentTimeMillis() - lastInteraction > IDLE_MS) {
                pile = topUpPile(pile)
            }
        }
    }

    fun touch() {
        lastInteraction = System.currentTimeMillis()
    }

    fun moveClaw(direction: Int) {
        if (busy) return
        clawX = clampClaw(clawX + direction * CLAW_STEP)
        touch()
    }

    fun aimAt(fraction: Float) {
        if (busy) return
        clawX = clawPositionFromFraction(fraction.toDouble())
        touch()
    }

    fun refill() {
        if (busy) return
        pile = createPile()
        status = REFILL_MESSAGE
        touch()
    }

    fun drop() {
        if (busy || pile.isEmpty()) return
        busy = true
        cableDropped = true
        status = "Dropping…"
        touch()
        scope.launch {
            delay(900)
            val picked = pickPlushie(pile, clawX, CLAW_Y)
            if (picked == null) {
                cableDropped = false
                busy = false
                status = MISS_MESSAGE
                return@launch
            }
            if (!shouldHold(picked.distance)) {
                cableDropped = false
                busy = false
                status = MISS_MESSAGE
                return@launch
            }
            // Caught: lift it with the claw, then put it on the shelf.
            heldPlushie = picked.item
            status = if (picked.plushie.rare) {
                "✨ Rare! ${picked.plushie.name} caught — +5 tokens!"
            } else {
                "${picked.plushie.name} caught! +1 token!"
            }
            cableDropped = false
            delay(700)
            val result = applyCatch(shelf, picked.plushie.id)
            shelf = result.shelf
            gameStore.savePlushieShelf(user, result.shelf)
            pile = pile.filter { it.id != picked.item.id }
            // Auto top-up when the pile drops under 3 after a catch.
            if (pile.size < 3) pile = topUpPile(pile, min = 5)
            scope.launch {
                repository.awardTokens(user, result.reward).onSuccess { tokens = it }
            }
            delay(900)
            heldPlushie = null
            busy = false
        }
    }

    val shelfPlushies = plushiesFromShelf(shelf)
    val cableHeight by animateDpAsState(if (cableDropped) 200.dp else 32.dp, label = "clawCable")

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Plushie claw 🧸", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text(
                "Move the claw over a plushie and drop it — if it holds, the plushie joins your shelf. Rare ones are worth 5 tokens, common ones 1. Free plays, no timer.",
                color = SiteMuted,
                fontSize = 13.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "🪙 $tokens tokens",
                    color = SiteNavyHeading,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier.background(Color.White.copy(alpha = 0.9f), RoundedCornerShape(999.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
                )
                Text(
                    "🧸 ${shelfTotal(shelf)} plushies · ${shelfUnique(shelf)} of 12",
                    color = SiteNavyHeading,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier.background(Color.White.copy(alpha = 0.9f), RoundedCornerShape(999.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        item {
            SiteCard {
                SiteCardInner {
                    // The machine: plushies at their x%/y% spots, the claw
                    // assembly riding along the top at clawX%.
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(320.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFFDCEEF7))
                            .border(2.dp, Color(0xFFB7D6E8), RoundedCornerShape(14.dp))
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        if (event.type == PointerEventType.Press || event.type == PointerEventType.Move) {
                                            val change = event.changes.firstOrNull() ?: continue
                                            if (change.pressed) {
                                                aimAt(change.position.x / size.width.toFloat())
                                                change.consume()
                                            }
                                        }
                                    }
                                }
                            },
                    ) {
                        val widthPx = constraints.maxWidth
                        val heightPx = constraints.maxHeight
                        pile.forEach { item ->
                            Box(
                                modifier = Modifier.offset {
                                    IntOffset(
                                        (widthPx * item.x / 100.0).roundToInt() - 20,
                                        (heightPx * item.y / 100.0).roundToInt() - 20,
                                    )
                                }.size(40.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    com.charlotte.luke.nativeapp.logic.getPlushieById(item.plushieId)?.emoji ?: "🧸",
                                    fontSize = 30.sp,
                                )
                            }
                        }
                        // Claw assembly: cable + hook, riding at clawX%.
                        Column(
                            modifier = Modifier.offset {
                                IntOffset((widthPx * clawX / 100.0).roundToInt() - 20, 0)
                            }.width(40.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier.width(4.dp).height(cableHeight)
                                    .background(Color(0xFF8A9BA8)),
                            )
                            Text("🪝", fontSize = 26.sp)
                            heldPlushie?.let { held ->
                                Text(
                                    com.charlotte.luke.nativeapp.logic.getPlushieById(held.plushieId)?.emoji ?: "🧸",
                                    fontSize = 30.sp,
                                )
                            }
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        HoldButton("◀", Modifier.weight(1f)) { moveClaw(-1) }
                        Button(
                            onClick = { drop() },
                            enabled = !busy && pile.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                            modifier = Modifier.weight(2f).height(52.dp),
                        ) { Text("DROP", fontWeight = FontWeight.Bold) }
                        HoldButton("▶", Modifier.weight(1f)) { moveClaw(1) }
                    }
                    Button(
                        onClick = { refill() },
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD5E3EC), contentColor = SiteNavyHeading),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Refill pile ↻") }
                    Text(
                        HINT_MESSAGE,
                        color = SiteMuted,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        status,
                        color = Color(0xFF73591F),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        item {
            SiteCard {
                SiteCardInner {
                    SiteSectionTitle("Your shelf")
                    if (shelfPlushies.isEmpty()) {
                        Text(EMPTY_SHELF_MESSAGE, color = SiteMuted, fontSize = 14.sp)
                    } else {
                        shelfPlushies.chunked(3).forEach { row ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                row.forEach { entry ->
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (entry.rare) Color(0xFFFFF3C4) else Color.White)
                                            .border(
                                                2.dp,
                                                if (entry.rare) Color(0xFFE8B93C) else Color(0xFFCDDFE8),
                                                RoundedCornerShape(12.dp),
                                            )
                                            .padding(vertical = 10.dp, horizontal = 4.dp),
                                    ) {
                                        Text(entry.emoji, fontSize = 30.sp)
                                        Text(
                                            entry.name,
                                            fontWeight = FontWeight.Bold,
                                            color = SiteNavyHeading,
                                            fontSize = 13.sp,
                                            textAlign = TextAlign.Center,
                                        )
                                        Text(
                                            "×${entry.count}" + if (entry.rare) " ✨ rare" else "",
                                            color = SiteMuted,
                                            fontSize = 12.sp,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                                // Keep ragged rows the same width.
                                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * A hold-to-move button: moves once on press, then repeats every
 * ~90ms while held, like the website's ◀/▶ buttons.
 */
@Composable
private fun HoldButton(label: String, modifier: Modifier = Modifier, onMove: () -> Unit) {
    val scope = rememberCoroutineScope()
    Box(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(SiteBlue)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        onMove()
                        val job = scope.launch {
                            while (true) {
                                delay(90)
                                onMove()
                            }
                        }
                        try {
                            awaitRelease()
                        } finally {
                            job.cancel()
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
    }
}
