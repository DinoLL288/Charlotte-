package com.charlotte.luke.nativeapp.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.LocalGameStore
import com.charlotte.luke.nativeapp.logic.FOUR_COLS
import com.charlotte.luke.nativeapp.logic.FOUR_DRAW_TOKENS
import com.charlotte.luke.nativeapp.logic.FOUR_PLAYERS
import com.charlotte.luke.nativeapp.logic.FOUR_ROWS
import com.charlotte.luke.nativeapp.logic.FOUR_WIN_TOKENS
import com.charlotte.luke.nativeapp.logic.createFourBoard
import com.charlotte.luke.nativeapp.logic.defaultFourColours
import com.charlotte.luke.nativeapp.logic.fourFallDurationMs
import com.charlotte.luke.nativeapp.logic.fourFindWinner
import com.charlotte.luke.nativeapp.logic.fourIsBoardFull
import com.charlotte.luke.nativeapp.logic.fourLowestEmptyRow
import com.charlotte.luke.nativeapp.logic.isValidHex
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavy
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.random.Random

private data class FallingDisc(val col: Int, val row: Int, val player: String)

private val FOUR_PRESETS = listOf(
    "#2a78a8", "#e56b9d", "#e74c3c", "#2ecc71",
    "#f1c40f", "#9b59b6", "#e67e22", "#1abc9c",
    "#34495e", "#c9a24b",
)

private fun hexToColor(hex: String): Color {
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (e: IllegalArgumentException) {
        SiteBlue
    }
}

private fun colorToHex(color: Color): String {
    val r = (color.red * 255).roundToInt().coerceIn(0, 255)
    val g = (color.green * 255).roundToInt().coerceIn(0, 255)
    val b = (color.blue * 255).roundToInt().coerceIn(0, 255)
    return "#%02x%02x%02x".format(r, g, b)
}

/**
 * Four in a Row (four-in-a-row.html + assets/js/four-in-a-row.js).
 * Two-player pass-and-play on one phone: drop discs into the 7×6
 * grid, first to four in a row wins. Each player picks any disc
 * colour (remembered on this device), discs fall with a ghost preview
 * and column highlight, and a win fires emoji confetti. A win earns
 * the winner 5 love tokens, a draw 1 token for whoever holds the
 * phone — awarded through /api/question-room like the site.
 */
@Composable
fun FourInARowScreen(repository: CharlotteRepository, user: String) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val gameStore = remember { LocalGameStore(context) }
    val scope = rememberCoroutineScope()

    // The board itself is plain mutable state; `version` is bumped
    // after every mutation so Compose re-reads it.
    val board = remember { createFourBoard() }
    var version by remember { mutableStateOf(0) }
    var current by remember { mutableStateOf(0) }
    var startingPlayer by remember { mutableStateOf(0) }
    var over by remember { mutableStateOf(false) }
    var animating by remember { mutableStateOf(false) }
    var falling by remember { mutableStateOf<FallingDisc?>(null) }
    var hoverCol by remember { mutableStateOf(-1) }
    var winCells by remember { mutableStateOf<Set<Pair<Int, Int>>>(emptySet()) }
    var status by remember { mutableStateOf("Tap a column to drop your disc. First to four in a row wins!") }
    var tokens by remember { mutableStateOf(0) }
    var wins by remember {
        mutableStateOf(
            gameStore.loadFourWins().let { mapOf("Luke" to (it["Luke"] ?: 0), "Charlotte" to (it["Charlotte"] ?: 0)) },
        )
    }
    var colours by remember {
        mutableStateOf(
            gameStore.loadFourColours().let {
                mapOf(
                    "Luke" to (it["Luke"]?.takeIf { hex -> isValidHex(hex) } ?: defaultFourColours().getValue("Luke")),
                    "Charlotte" to (it["Charlotte"]?.takeIf { hex -> isValidHex(hex) } ?: defaultFourColours().getValue("Charlotte")),
                )
            },
        )
    }
    var confettiPieces by remember { mutableStateOf<List<Triple<Float, Float, String>>>(emptyList()) }
    val confettiAnim = remember { Animatable(0f) }
    var editingPlayer by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        repository.playfulTokens(user).onSuccess { tokens = it }
    }

    // Confetti falls once after a win, then clears.
    LaunchedEffect(confettiPieces) {
        if (confettiPieces.isEmpty()) return@LaunchedEffect
        confettiAnim.snapTo(0f)
        confettiAnim.animateTo(1f, tween(3200))
        confettiPieces = emptyList()
    }

    val player = FOUR_PLAYERS[current]
    val turnText = if (over) "" else "${player.second} ${player.first} — your turn"

    fun award(winner: String, amount: Int) {
        scope.launch {
            repository.awardTokens(winner, amount).onSuccess { tokens = it }
        }
    }

    fun afterLanding() {
        val winner = fourFindWinner(board)
        if (winner != null) {
            over = true
            winCells = winner.cells.toSet()
            val updated = wins.toMutableMap()
            updated[winner.player] = (updated[winner.player] ?: 0) + 1
            wins = updated
            gameStore.saveFourWins(updated)
            award(winner.player, FOUR_WIN_TOKENS)
            confettiPieces = List(26) {
                Triple(Random.nextFloat(), Random.nextFloat() * 0.5f, listOf("🎉", "✨", "💙", "🩷", "⭐", "💫")[it % 6])
            }
            status = "${winner.player} takes the game — $FOUR_WIN_TOKENS tokens for ${winner.player}. Tap Play again for a rematch."
            return
        }
        if (fourIsBoardFull(board)) {
            over = true
            award(user, FOUR_DRAW_TOKENS)
            status = "Board full, nobody got four. $FOUR_DRAW_TOKENS token for a hard-fought draw — tap Play again."
            return
        }
        current = 1 - current
    }

    fun newGame() {
        for (row in board) row.fill(null)
        over = false
        animating = false
        falling = null
        hoverCol = -1
        winCells = emptySet()
        confettiPieces = emptyList()
        startingPlayer = 1 - startingPlayer
        current = startingPlayer
        status = "Tap a column to drop your disc. First to four in a row wins!"
        version++
    }

    // pitchDp is the full column pitch in dp (cell + gap); the fall
    // distance is measured in the same units and converted with density.
    fun playColumn(col: Int, pitchDp: Float, density: Float) {
        if (over || animating) return
        val row = fourLowestEmptyRow(board, col)
        if (row < 0) {
            status = "That column is full — pick another one."
            return
        }
        hoverCol = -1
        animating = true
        val disc = FallingDisc(col, row, player.first)
        falling = disc
        val distancePx = (row + 1) * pitchDp
        scope.launch {
            // The visible fall is driven by the UI's own Animatable
            // (below); this just waits the same duration, then lands.
            kotlinx.coroutines.delay(fourFallDurationMs(distancePx).toLong())
            board[row][col] = player.first
            falling = null
            animating = false
            version++
            afterLanding()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Four in a Row", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text(
                "Luke ${wins.getValue("Luke")} — ${wins.getValue("Charlotte")} Charlotte · 🪙 $tokens tokens",
                color = SiteMuted, fontSize = 13.sp,
            )
            Text(turnText, color = SiteNavyHeading, fontWeight = FontWeight.Bold)
            Text(status, color = SiteMuted, fontSize = 13.sp)
        }
        item {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                // pitch includes the 4dp gap; the board's 6dp padding is
                // outside the grid, so 7 pitches fill the inner width.
                val pitch = (maxWidth - 12.dp) / FOUR_COLS
                val cell = pitch - 4.dp
                val pitchPx = with(density) { pitch.toPx() }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Drop buttons along the top, like the site's ▼ row,
                    // lined up with the columns below.
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (col in 0 until FOUR_COLS) {
                            Box(
                                Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = !over && !animating) { playColumn(col, pitch.value, density.density) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("▼", color = hexToColor(colours.getValue(player.first)), fontSize = 18.sp)
                            }
                        }
                    }
                    // The board. Press-and-hold a column for the ghost
                    // preview + highlight; tap to drop.
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(SiteNavy)
                            .padding(6.dp)
                            .pointerInput(over, animating, pitchPx) {
                                detectTapGestures(
                                    onPress = { offset ->
                                        if (!over && !animating) {
                                            hoverCol = (offset.x / pitchPx).toInt().coerceIn(0, FOUR_COLS - 1)
                                            tryAwaitRelease()
                                            hoverCol = -1
                                        }
                                    },
                                    onTap = { offset ->
                                        val col = (offset.x / pitchPx).toInt().coerceIn(0, FOUR_COLS - 1)
                                        playColumn(col, pitch.value, density.density)
                                    },
                                )
                            },
                    ) {
                        @Suppress("UNUSED_EXPRESSION")
                        version
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (row in 0 until FOUR_ROWS) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    for (col in 0 until FOUR_COLS) {
                                        val owner = board[row][col]
                                        val isWinCell = winCells.contains(row to col)
                                        val isGhost = hoverCol == col && row == fourLowestEmptyRow(board, col) && owner == null
                                        Box(
                                            Modifier
                                                .size(cell)
                                                .clip(CircleShape)
                                                .background(
                                                    when {
                                                        isWinCell -> Color(0xFFFFC94D)
                                                        hoverCol == col -> Color.White.copy(alpha = 0.22f)
                                                        else -> Color.White.copy(alpha = 0.12f)
                                                    },
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (owner != null) {
                                                DiscView(colour = hexToColor(colours.getValue(owner)), size = cell - 4.dp)
                                            } else if (isGhost) {
                                                DiscView(
                                                    colour = hexToColor(colours.getValue(player.first)).copy(alpha = 0.45f),
                                                    size = cell - 4.dp,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        // The falling disc, animated from above the board.
                        val fallingDisc = falling
                        if (fallingDisc != null) {
                            val fallAnim = remember(fallingDisc) { Animatable(-((fallingDisc.row + 1) * pitch.value)) }
                            LaunchedEffect(fallingDisc) {
                                fallAnim.animateTo(0f, tween(fourFallDurationMs((fallingDisc.row + 1) * pitch.value)))
                            }
                            Box(
                                Modifier
                                    .offset {
                                        IntOffset(
                                            (fallingDisc.col * pitchPx).roundToInt(),
                                            (fallingDisc.row * pitchPx + fallAnim.value * density.density).roundToInt(),
                                        )
                                    }
                                    .size(cell),
                                contentAlignment = Alignment.Center,
                            ) {
                                DiscView(colour = hexToColor(colours.getValue(fallingDisc.player)), size = cell - 4.dp)
                            }
                        }
                        // Emoji confetti on a win.
                        if (confettiPieces.isNotEmpty()) {
                            BoxWithConstraints(Modifier.fillMaxSize()) {
                                val wPx = with(density) { maxWidth.toPx() }
                                val hPx = with(density) { maxHeight.toPx() }
                                for ((x, delay, emoji) in confettiPieces) {
                                    val progress = (confettiAnim.value - delay).coerceIn(0f, 1f)
                                    Text(
                                        emoji,
                                        fontSize = 18.sp,
                                        modifier = Modifier.offset {
                                            IntOffset((x * wPx).roundToInt(), (progress * hPx).roundToInt())
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                if (over) {
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = { newGame() },
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Play again") }
                }
            }
        }
        item {
            SiteCard {
                SiteCardInner {
                    Text("Disc colours", fontWeight = FontWeight.Bold, color = SiteNavyHeading)
                    Text("Each player picks any colour — remembered on this phone.", color = SiteMuted, fontSize = 13.sp)
                    for ((name, emoji) in FOUR_PLAYERS) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DiscView(colour = hexToColor(colours.getValue(name)), size = 28.dp)
                            Text("$emoji $name", fontWeight = FontWeight.Bold, color = SiteNavyHeading, modifier = Modifier.weight(1f))
                            TextButton(onClick = { editingPlayer = if (editingPlayer == name) null else name }) {
                                Text(if (editingPlayer == name) "Done" else "Change")
                            }
                        }
                        if (editingPlayer == name) {
                            val base = hexToColor(colours.getValue(name))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (preset in FOUR_PRESETS) {
                                    Box(
                                        Modifier.size(28.dp).clip(CircleShape)
                                            .background(hexToColor(preset))
                                            .clickable {
                                                val updated = colours.toMutableMap()
                                                updated[name] = preset
                                                colours = updated
                                                gameStore.saveFourColours(updated)
                                            },
                                    )
                                }
                            }
                            ColourSliderRow("Red", base.red) { v ->
                                val updated = colours.toMutableMap()
                                updated[name] = colorToHex(base.copy(red = v))
                                colours = updated
                                gameStore.saveFourColours(updated)
                            }
                            ColourSliderRow("Green", base.green) { v ->
                                val updated = colours.toMutableMap()
                                updated[name] = colorToHex(base.copy(green = v))
                                colours = updated
                                gameStore.saveFourColours(updated)
                            }
                            ColourSliderRow("Blue", base.blue) { v ->
                                val updated = colours.toMutableMap()
                                updated[name] = colorToHex(base.copy(blue = v))
                                colours = updated
                                gameStore.saveFourColours(updated)
                            }
                            Text(colours.getValue(name), color = SiteMuted, fontSize = 13.sp)
                        }
                    }
                    OutlinedButton(onClick = {
                        wins = mapOf("Luke" to 0, "Charlotte" to 0)
                        gameStore.saveFourWins(emptyMap())
                        status = "Tally wiped clean — fresh rivalry, same love."
                    }) { Text("Reset tally") }
                    Text(
                        "Starting player alternates each game, like the site, so nobody always starts.",
                        color = SiteMuted, fontSize = 13.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscView(colour: Color, size: Dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(colour),
        contentAlignment = Alignment.Center,
    ) {
        // Light top of the disc, like the site's gradient — the face is
        // a white heart so it reads on any colour.
        Box(
            Modifier.size(size * 0.62f).clip(CircleShape)
                .background(Color.White.copy(alpha = 0.25f)),
            contentAlignment = Alignment.Center,
        ) {
            Text("🤍", fontSize = (size.value * 0.42f).sp)
        }
    }
}

@Composable
private fun ColourSliderRow(label: String, value: Float, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, color = SiteMuted, fontSize = 13.sp, modifier = Modifier.size(40.dp))
        Slider(value = value, onValueChange = onChange, modifier = Modifier.weight(1f))
    }
}
