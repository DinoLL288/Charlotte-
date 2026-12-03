package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.LocalGameStore
import com.charlotte.luke.nativeapp.logic.WOULD_YOU_RATHER_MATCH_TOKENS
import com.charlotte.luke.nativeapp.logic.WyrState
import com.charlotte.luke.nativeapp.logic.formatWyrDateKey
import com.charlotte.luke.nativeapp.logic.perthDateKey
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.logic.pickWouldYouRatherForDate
import com.charlotte.luke.nativeapp.logic.wyrBothPicked
import com.charlotte.luke.nativeapp.logic.wyrDayEntry
import com.charlotte.luke.nativeapp.logic.wyrHasPicked
import com.charlotte.luke.nativeapp.logic.wyrHistoryEntries
import com.charlotte.luke.nativeapp.logic.wyrIsMatch
import com.charlotte.luke.nativeapp.logic.wyrMatchStreak
import com.charlotte.luke.nativeapp.logic.wyrPickedLine
import com.charlotte.luke.nativeapp.logic.wyrTotalMatches
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.launch

/**
 * Would you rather (would-you-rather.html + assets/js/would-you-rather.js
 * + functions/api/would-you-rather.js + data/would-you-rather.json).
 * One shared question a day for Luke & Charlotte — the same question
 * for both, picked from the date, so they can compare answers. Each
 * picks A or B once a day; when both have picked, the page reveals
 * whether they matched. A match earns each of them 2 tokens. Full
 * year of questions (365), in the same order as the site.
 */
@Composable
fun WouldYouRatherScreen(repository: CharlotteRepository, user: String) {
    val context = LocalContext.current
    val gameStore = remember { LocalGameStore(context) }
    val today = perthDateKey(perthToday())
    var state by remember { mutableStateOf<WyrState>(emptyMap()) }
    var tokens by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun load() {
        loading = true
        scope.launch {
            repository.wouldYouRather(today)
                .onSuccess { state = it; status = null }
                .onFailure { status = "Could not load today’s question." }
            repository.playfulTokens(user).onSuccess { tokens = it }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    val question = pickWouldYouRatherForDate(today)
    val entry = wyrDayEntry(state, today)
    val mine = entry?.get(user)
    val other = if (user == "Luke") "Charlotte" else "Luke"

    fun awardIfMatched() {
        val dayEntry = wyrDayEntry(state, today) ?: return
        if (!wyrIsMatch(dayEntry)) return
        if (gameStore.isWyrAwarded(today)) return
        scope.launch {
            repository.awardTokens(user, WOULD_YOU_RATHER_MATCH_TOKENS)
                .onSuccess {
                    tokens = it
                    gameStore.markWyrAwarded(today)
                }
        }
    }

    fun pick(choice: String) {
        if (wyrHasPicked(entry, user) || busy) return
        busy = true
        status = "Saving your pick…"
        scope.launch {
            repository.pickWouldYouRather(user, choice, today)
                .onSuccess {
                    state = it
                    status = wyrPickedLine(wyrDayEntry(it, today), user)
                    awardIfMatched()
                }
                .onFailure { status = it.message ?: "Could not save your pick — try again." }
            busy = false
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Would you rather…", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text(formatWyrDateKey(today), color = SiteMuted)
            Text(
                "${wyrTotalMatches(state)} matches · ${wyrMatchStreak(state, today)}-day streak · 🪙 $tokens tokens",
                color = SiteMuted, fontSize = 13.sp,
            )
            if (status != null) Text(status!!, color = SiteNavyHeading, fontWeight = FontWeight.Bold)
        }
        if (loading) {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = SiteBlue)
                }
            }
        } else {
            item {
                SiteCard {
                    SiteCardInner {
                        Text("Would you rather…", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                        for ((choice, text) in listOf("a" to question.a, "b" to question.b)) {
                            val picked = mine == choice
                            val matched = picked && wyrBothPicked(entry) && wyrIsMatch(entry)
                            Button(
                                onClick = { pick(choice) },
                                enabled = mine == null && !busy,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = when {
                                        matched -> Color(0xFFEAF6E3)
                                        picked -> Color(0xFFFFF3CF)
                                        else -> Color.White
                                    },
                                    contentColor = SiteNavyHeading,
                                    disabledContainerColor = when {
                                        matched -> Color(0xFFEAF6E3)
                                        picked -> Color(0xFFFFF3CF)
                                        else -> Color.White
                                    },
                                    disabledContentColor = SiteNavyHeading,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text + if (picked) " ✓" else "",
                                    fontSize = 16.sp, fontWeight = if (picked) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                )
                            }
                        }
                        if (wyrBothPicked(entry)) {
                            val matched = wyrIsMatch(entry)
                            Text(
                                if (matched) "You matched! 💛" else "Opposites today!",
                                fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading,
                            )
                            Text(
                                if (matched) {
                                    val pickText = if (entry?.get("Luke") == "a") question.a else question.b
                                    "You both picked “$pickText” — great minds! +2 tokens each 🪙"
                                } else {
                                    val lukePick = if (entry?.get("Luke") == "a") question.a else question.b
                                    val charPick = if (entry?.get("Charlotte") == "a") question.a else question.b
                                    "Luke picked “$lukePick” · Charlotte picked “$charPick”"
                                },
                                color = SiteMuted,
                            )
                        } else {
                            Text(wyrPickedLine(entry, user), color = SiteMuted)
                        }
                    }
                }
            }
            val history = wyrHistoryEntries(state, today)
            if (history.isNotEmpty()) {
                item {
                    SiteSectionTitle("Past questions")
                }
                for ((date, past) in history) {
                    val q = pickWouldYouRatherForDate(date)
                    item {
                        SiteCard {
                            SiteCardInner {
                                Text(
                                    "${formatWyrDateKey(date)} · ${if (wyrIsMatch(past)) "matched!" else "opposites"}",
                                    fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 14.sp,
                                )
                                Text("${q.a}  OR  ${q.b}", color = SiteMuted, fontSize = 14.sp)
                                Text(
                                    "Luke: ${past["Luke"]?.let { if (it == "a") q.a else q.b } ?: "—"} · " +
                                        "Charlotte: ${past["Charlotte"]?.let { if (it == "a") q.a else q.b } ?: "—"}",
                                    color = SiteMuted, fontSize = 13.sp,
                                )
                            }
                        }
                    }
                }
            } else {
                item {
                    Text("No past questions yet — come back tomorrow to see how you did.", color = SiteMuted)
                }
            }
        }
    }
}
