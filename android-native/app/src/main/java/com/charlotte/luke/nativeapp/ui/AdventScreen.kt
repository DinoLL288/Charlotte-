package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.LocalGameStore
import com.charlotte.luke.nativeapp.logic.ADVENT_DOOR_COUNT
import com.charlotte.luke.nativeapp.logic.ADVENT_GRID_ORDER
import com.charlotte.luke.nativeapp.logic.ADVENT_TOKEN_CAP
import com.charlotte.luke.nativeapp.logic.AdventDoorState
import com.charlotte.luke.nativeapp.logic.AdventSurprise
import com.charlotte.luke.nativeapp.logic.adventDoorOpensLabel
import com.charlotte.luke.nativeapp.logic.adventDoorState
import com.charlotte.luke.nativeapp.logic.adventKindEmoji
import com.charlotte.luke.nativeapp.logic.adventOpenDoor
import com.charlotte.luke.nativeapp.logic.adventSurpriseForDay
import com.charlotte.luke.nativeapp.logic.adventTotalTokens
import com.charlotte.luke.nativeapp.logic.isAdventToday
import com.charlotte.luke.nativeapp.logic.normalizeAdventOpened
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.launch

/**
 * Advent calendar (advent.html + assets/js/advent.js).
 * Twenty-five doors, one for each day of December 2026. A door opens on
 * its day and stays open after that. Each door hides a tiny surprise: a
 * few tokens, a little note, something small to do together, or a game
 * to play. Opened doors are saved on this device only — each of them
 * opens their own copy. Token doors add to the same balance the games
 * use, via the question-room playful-award (capped at 50 per award).
 * Game doors that live in the native app open there; the rest are
 * website games, so the surprise says so plainly.
 */
@Composable
fun AdventScreen(repository: CharlotteRepository, user: String, onNavigate: (String) -> Unit = {}) {
    val context = LocalContext.current
    val gameStore = remember { LocalGameStore(context) }
    val today = perthToday()
    var opened by remember { mutableStateOf(normalizeAdventOpened(gameStore.loadAdventOpened())) }
    var tokens by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var dialog by remember { mutableStateOf<AdventDialog?>(null) }
    val scope = rememberCoroutineScope()

    fun loadTokens() {
        scope.launch {
            repository.playfulTokens(user).onSuccess { tokens = it }
        }
    }

    LaunchedEffect(Unit) {
        loadTokens()
        loading = false
    }

    val statusText = when {
        opened.size >= ADVENT_DOOR_COUNT -> "Every door is open — Merry Christmas! 🎄"
        today.year == 2026 && today.monthValue == 12 -> if (opened.isEmpty()) {
            "Door ${today.dayOfMonth} is ready — tap it to open today’s surprise."
        } else {
            "${opened.size} of 25 doors open. Come back tomorrow for the next one."
        }
        today.year > 2026 -> "${opened.size} of 25 doors open."
        else -> "The first door opens on 1 December — come back then!"
    }

    fun onDoorTap(day: Int) {
        val surprise = adventSurpriseForDay(day) ?: return
        if (adventDoorState(day, today, opened) == AdventDoorState.LOCKED) {
            dialog = AdventDialog(
                title = "Not yet!",
                eyebrow = "Door $day",
                text = "${adventDoorOpensLabel(day, today)} — a little patience!",
                confirm = "Got it",
                surprise = null,
            )
            return
        }
        val firstOpen = !opened.contains(day)
        if (firstOpen) {
            opened = adventOpenDoor(opened, day, today)
            gameStore.saveAdventOpened(opened)
            if (surprise.kind == "tokens") {
                scope.launch {
                    repository.awardTokens(user, minOf(surprise.tokens, ADVENT_TOKEN_CAP))
                        .onSuccess { tokens = it }
                        .onFailure { status = "Tokens could not be added just now — the door still counts as opened." }
                }
            }
        }
        dialog = AdventDialog(
            title = surprise.title,
            eyebrow = "Door $day · $day December",
            text = surprise.text,
            confirm = if (surprise.kind == "game") "Play it →" else "Got it",
            surprise = surprise,
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Advent calendar", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text("One little surprise a day until Christmas.", color = SiteMuted)
            Text(
                "${opened.size} of 25 doors open · 🪙 $tokens tokens · ${adventTotalTokens()} tokens in total to find",
                color = SiteMuted, fontSize = 13.sp,
            )
            Text(statusText, color = SiteNavyHeading, fontWeight = FontWeight.Bold)
            if (status != null) Text(status!!, color = SiteMuted, fontSize = 13.sp)
        }
        if (loading) {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = SiteBlue)
                }
            }
        } else {
            item {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    modifier = Modifier.fillMaxWidth().height(430.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(ADVENT_GRID_ORDER) { day ->
                        val surprise = adventSurpriseForDay(day)
                        val state = adventDoorState(day, today, opened)
                        val isToday = isAdventToday(day, today) && state != AdventDoorState.LOCKED
                        Button(
                            onClick = { onDoorTap(day) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = when (state) {
                                    AdventDoorState.LOCKED -> androidx.compose.ui.graphics.Color(0xFFDCE8EF)
                                    AdventDoorState.READY -> androidx.compose.ui.graphics.Color(0xFFFFF3CF)
                                    AdventDoorState.OPENED -> androidx.compose.ui.graphics.Color(0xFFEAF6E3)
                                },
                                contentColor = SiteNavyHeading,
                            ),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp),
                            modifier = Modifier.height(78.dp),
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    if (state == AdventDoorState.LOCKED) "🔒"
                                    else if (state == AdventDoorState.OPENED) adventKindEmoji(surprise?.kind ?: "")
                                    else "🎁",
                                    fontSize = 20.sp,
                                )
                                Text(
                                    "$day${if (isToday) " ★" else ""}",
                                    fontWeight = FontWeight.Bold, fontSize = 15.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    dialog?.let { d ->
        AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(d.title, fontFamily = FontFamily.Serif, color = SiteNavyHeading) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(d.eyebrow, color = SiteMuted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(d.text, color = SiteNavyHeading)
                    if (d.surprise?.kind == "game" && d.surprise.link.isNotBlank()) {
                        val route = adventGameRoute(d.surprise.link)
                        if (route == null) {
                            Text("That game lives on the website — open it from the Games page there.", color = SiteMuted, fontSize = 13.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    dialog = null
                    val link = d.surprise?.link.orEmpty()
                    if (d.surprise?.kind == "game" && link.isNotBlank()) {
                        adventGameRoute(link)?.let { onNavigate(it) }
                    }
                }) { Text(d.confirm, color = SiteBlue) }
            },
            dismissButton = {
                if (d.surprise?.kind == "game") {
                    TextButton(onClick = { dialog = null }) { Text("Not now", color = SiteMuted) }
                }
            },
        )
    }
}

private data class AdventDialog(
    val title: String,
    val eyebrow: String,
    val text: String,
    val confirm: String,
    val surprise: AdventSurprise?,
)

// Game doors that already live in the native app open there; the rest
// (Four in a row, Our Word, Bubble Pop, Ball course) are website games.
private fun adventGameRoute(link: String): String? = when (link) {
    "date-spinner.html" -> "spinner"
    "would-you-rather.html" -> "wyr"
    else -> null
}
