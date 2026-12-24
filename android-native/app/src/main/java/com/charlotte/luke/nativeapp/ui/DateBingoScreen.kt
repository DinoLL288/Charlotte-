package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.charlotte.luke.nativeapp.data.BingoSquare
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.DateBingoActionResponse
import com.charlotte.luke.nativeapp.logic.LINE_TOKENS
import com.charlotte.luke.nativeapp.logic.bingoCanUntick
import com.charlotte.luke.nativeapp.logic.bingoCountDone
import com.charlotte.luke.nativeapp.logic.bingoLineLabel
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Date bingo (date-bingo.html + assets/js/date-bingo.js). A shared
 * 5×5 card of cute things to do together. Tick a square when done;
 * finish a row, column or diagonal and the line is claimed for 5
 * tokens. Only the person who ticked a square can untick it; the
 * free square stays ticked. Either person can deal a fresh card
 * when the board is done.
 */
@Composable
fun DateBingoScreen(repository: CharlotteRepository, user: String) {
    val scope = rememberCoroutineScope()

    var card by remember { mutableStateOf<List<BingoSquare>>(emptyList()) }
    var claimed by remember { mutableStateOf<List<String>>(emptyList()) }
    var cardsPlayed by remember { mutableStateOf(0) }
    var tokens by remember { mutableStateOf(0) }
    var pendingTokens by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var confirmDeal by remember { mutableStateOf(false) }

    // Pay out tokens a finished line earned. One award call pays at
    // most 50; anything over that stays queued for the next flush
    // instead of being dropped. A failed award keeps its tokens
    // queued — the next refresh tries again. (The site retries on a
    // 5-second timer; the app retries on the next refresh instead.)
    fun flushTokens() {
        if (pendingTokens <= 0) return
        val amount = minOf(pendingTokens, 50)
        scope.launch {
            try {
                repository.awardTokens(user, amount).onSuccess {
                    tokens = it
                    pendingTokens -= amount
                    if (pendingTokens > 0) flushTokens()
                }.onFailure {
                    // Nothing was paid: keep the rest queued.
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Nothing was paid: keep the rest queued.
            }
        }
    }

    fun load() {
        loading = true
        error = null
        scope.launch {
            try {
                repository.dateBingo().onSuccess {
                    card = it.card
                    claimed = it.claimed
                    cardsPlayed = it.cardsPlayed
                }.onFailure { error = it.message ?: "The bingo card could not load right now" }
                repository.playfulTokens(user).onSuccess { tokens = it }
                flushTokens()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "The bingo card could not load right now"
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    // Silent refresh: the partner may have ticked squares or dealt
    // a fresh card while this screen sat in the background.
    // Failures are ignored — the last good card stays on screen.
    fun refresh() {
        if (busy) return
        scope.launch {
            try {
                repository.dateBingo().onSuccess {
                    card = it.card
                    claimed = it.claimed
                    cardsPlayed = it.cardsPlayed
                }
                repository.playfulTokens(user).onSuccess { tokens = it }
                flushTokens()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Silent: keep the last good card.
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, user) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun runAction(action: suspend () -> Result<DateBingoActionResponse>, onOk: (DateBingoActionResponse) -> String) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                action().onSuccess { res ->
                    card = res.card
                    claimed = res.claimed
                    cardsPlayed = res.cardsPlayed
                    if (res.newLines.isNotEmpty()) {
                        pendingTokens += res.newLines.size * LINE_TOKENS
                        flushTokens()
                    }
                    status = onOk(res)
                }.onFailure {
                    status = it.message ?: "Could not save — please try again"
                    // The screen may be showing an old card — reload
                    // it, so the squares match what the server has.
                    repository.dateBingo().onSuccess {
                        card = it.card
                        claimed = it.claimed
                        cardsPlayed = it.cardsPlayed
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = e.message ?: "Could not save — please try again"
            } finally {
                busy = false
            }
        }
    }

    fun onCell(index: Int) {
        val square = card.getOrNull(index) ?: return
        if (square.doneBy.isNotBlank()) {
            if (!bingoCanUntick(square, user)) {
                status = if (square.free) {
                    "The free square stays ticked — a hug is always done."
                } else {
                    "Only ${square.doneBy} can untick that one."
                }
                return
            }
            runAction(
                action = { repository.bingoUntick(index, user, cardsPlayed) },
                onOk = { "Unticked — no harm done." },
            )
        } else {
            runAction(
                action = { repository.bingoTick(index, user, cardsPlayed) },
                onOk = { res ->
                    if (res.newLines.isNotEmpty()) {
                        val earned = res.newLines.size * LINE_TOKENS
                        "Bingo! ${res.newLines.joinToString(" and ") { bingoLineLabel(it) }} complete — +$earned tokens! 🎉"
                    } else {
                        "Ticked! ${25 - bingoCountDone(res.card)} squares to go."
                    }
                },
            )
        }
    }

    fun dealCard() {
        runAction(
            action = { repository.bingoNewCard(user, cardsPlayed) },
            onOk = { "Fresh card dealt — 25 new things to do together!" },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Date bingo 🎱", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
                Text(
                    "Tick off 25 cute dates — finish a row, column or diagonal for 5 tokens.",
                    color = SiteMuted,
                    fontSize = 13.sp,
                )
            }
        }
        item {
            Text("🪙 $tokens tokens", color = SiteNavyHeading, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        item {
            Text(
                if (card.isEmpty()) "Card not loaded" else "${bingoCountDone(card)} of 25 done",
                color = SiteNavyHeading,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
            )
            Text(
                if (claimed.isEmpty()) {
                    "No lines claimed yet — finish a row, column or diagonal for 5 tokens."
                } else {
                    "Lines claimed: ${claimed.joinToString(", ") { bingoLineLabel(it) }} — ${claimed.size * LINE_TOKENS} tokens earned"
                },
                color = SiteMuted,
                fontSize = 13.sp,
            )
        }
        if (loading) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(color = SiteBlue)
                }
            }
        }
        if (error != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                    Button(onClick = ::load, colors = ButtonDefaults.buttonColors(containerColor = SiteBlue)) {
                        Text("Try again")
                    }
                }
            }
        }
        if (!loading && error == null && card.isEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("No card yet — deal your first one below.", color = SiteMuted, fontSize = 14.sp)
                    Button(
                        onClick = ::dealCard,
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Deal our first card") }
                }
            }
        }
        if (card.isNotEmpty()) {
            item {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().height(420.dp),
                ) {
                    itemsIndexed(card) { index, square ->
                        val done = square.doneBy.isNotBlank()
                        Button(
                            onClick = { onCell(index) },
                            enabled = !busy,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (done) Color(0xFFD6EAF8) else Color.White,
                                contentColor = SiteNavyHeading,
                                disabledContainerColor = if (done) Color(0xFFD6EAF8) else Color.White,
                                disabledContentColor = SiteNavyHeading,
                            ),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(2.dp),
                            modifier = Modifier.height(78.dp),
                        ) {
                            Column(
                                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(square.emoji.ifBlank { "🎱" }, fontSize = 18.sp, textAlign = TextAlign.Center)
                                Text(
                                    square.text,
                                    fontSize = 9.sp,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    lineHeight = 11.sp,
                                )
                                if (done && square.doneBy != "Free") {
                                    Text(square.doneBy, fontSize = 9.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                                }
                            }
                        }
                    }
                }
            }
            item {
                Button(
                    onClick = { confirmDeal = true },
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Deal a fresh card") }
            }
        }
        if (status.isNotBlank()) {
            item {
                Text(status, color = SiteMuted, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    if (confirmDeal) {
        AlertDialog(
            onDismissRequest = { confirmDeal = false },
            title = { Text("Start a fresh card?", color = SiteNavyHeading) },
            text = { Text("Dealing a fresh card clears this one — every tick on it goes with it.", color = SiteMuted) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeal = false
                    dealCard()
                }) { Text("Deal a new card", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeal = false }) { Text("Keep this card") }
            },
        )
    }
}
