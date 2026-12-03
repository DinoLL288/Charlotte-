package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.logic.MEMORY_MATCH_EMOJIS
import com.charlotte.luke.nativeapp.logic.MEMORY_MATCH_MISMATCH_MS
import com.charlotte.luke.nativeapp.logic.MEMORY_MATCH_PAIR_TOKENS
import com.charlotte.luke.nativeapp.logic.MEMORY_MATCH_WIN_BONUS_TOKENS
import com.charlotte.luke.nativeapp.logic.buildMemoryDeck
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavy
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Memory Match (games.html, Memory match tab). 6 emoji pairs, 12
 * cards. Flip two; a match scores +1 token and the pair stays face
 * up, a miss flips back after 800ms. Finding all 6 pairs scores a
 * +5 bonus — 11 tokens for a perfect round, awarded through
 * /api/question-room like the site (the site awards each match as
 * it happens; the native game banks them and pays out when the
 * round ends, so a half-finished round costs nothing).
 */
@Composable
fun MemoryMatchScreen(repository: CharlotteRepository, user: String) {
    val scope = rememberCoroutineScope()
    var deck by remember { mutableStateOf(buildMemoryDeck()) }
    var flipped by remember { mutableStateOf<List<Int>>(emptyList()) }
    var matched by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var lock by remember { mutableStateOf(false) }
    var pairs by remember { mutableStateOf(0) }
    var tokens by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf("Find all the pairs!") }
    var bankedTokens by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        repository.playfulTokens(user).onSuccess { tokens = it }
    }

    fun payOut(amount: Int) {
        if (amount <= 0) return
        scope.launch {
            repository.awardTokens(user, amount).onSuccess { tokens = it }
        }
    }

    fun newGame() {
        // Cash in any matches banked so far before shuffling.
        payOut(bankedTokens)
        deck = buildMemoryDeck()
        flipped = emptyList()
        matched = emptySet()
        lock = false
        pairs = 0
        bankedTokens = 0
        status = "Find all the pairs!"
    }

    fun flip(index: Int) {
        if (lock || flipped.contains(index) || matched.contains(index)) return
        val next = flipped + index
        flipped = next
        if (next.size == 2) {
            val (a, b) = next
            if (deck[a] == deck[b]) {
                matched = matched + a + b
                pairs += 1
                bankedTokens += MEMORY_MATCH_PAIR_TOKENS
                status = "Match! $pairs/${MEMORY_MATCH_EMOJIS.size} pairs. +$MEMORY_MATCH_PAIR_TOKENS token"
                flipped = emptyList()
                if (pairs == MEMORY_MATCH_EMOJIS.size) {
                    val total = bankedTokens + MEMORY_MATCH_WIN_BONUS_TOKENS
                    status = "You won! +$MEMORY_MATCH_WIN_BONUS_TOKENS bonus tokens. Total earned this round: $total."
                    payOut(total)
                    bankedTokens = 0
                }
            } else {
                lock = true
                scope.launch {
                    delay(MEMORY_MATCH_MISMATCH_MS)
                    flipped = emptyList()
                    lock = false
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Memory Match", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text("Find all the pairs! A match is +1 token, finishing the board is +5 more.", color = SiteMuted, fontSize = 13.sp)
            Text("Pairs: $pairs/${MEMORY_MATCH_EMOJIS.size} · 🪙 $tokens tokens", color = SiteMuted, fontSize = 13.sp)
            Text(status, color = SiteNavyHeading, fontWeight = FontWeight.Bold)
        }
        item {
            SiteCard {
                SiteCardInner {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (row in 0 until 3) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (col in 0 until 4) {
                                    val index = row * 4 + col
                                    val isFlipped = flipped.contains(index)
                                    val isMatched = matched.contains(index)
                                    Box(
                                        Modifier.weight(1f).height(70.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                when {
                                                    isMatched -> Color(0xFFD4EDDA)
                                                    isFlipped -> Color.White
                                                    else -> SiteNavy
                                                },
                                            )
                                            .clickable { flip(index) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            when {
                                                isMatched || isFlipped -> deck[index]
                                                else -> "?"
                                            },
                                            fontSize = 26.sp,
                                            color = if (isMatched) Color(0xFF155724) else SiteNavyHeading,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Button(
                        onClick = { newGame() },
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Shuffle & play again") }
                }
            }
        }
    }
}
