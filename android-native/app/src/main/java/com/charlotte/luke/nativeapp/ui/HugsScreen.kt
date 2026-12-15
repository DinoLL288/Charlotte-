package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.HugLogEntry
import com.charlotte.luke.nativeapp.data.HugsResponse
import com.charlotte.luke.nativeapp.data.LocalGameStore
import com.charlotte.luke.nativeapp.logic.friendlyAgo
import com.charlotte.luke.nativeapp.logic.hugStreak
import com.charlotte.luke.nativeapp.logic.hugsFromOnDay
import com.charlotte.luke.nativeapp.logic.hugsOnDay
import com.charlotte.luke.nativeapp.logic.lastHug
import com.charlotte.luke.nativeapp.logic.otherPerson
import com.charlotte.luke.nativeapp.logic.perthTodayKey
import com.charlotte.luke.nativeapp.logic.waitingHugs
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Send a hug (hugs.html + assets/js/hugs.js). Tap the button and the
 * other person sees a hug waiting for them when they open this page.
 * Hugs are unlimited and always free — never tokens, no daily limit.
 * On API failure this shows an error + Try again: no silent per-device
 * demo mode (the website's preview fallback does not apply here).
 * After a successful hug the repository also sends the other person a
 * site-wide notification, best-effort — a sent hug stays sent even if
 * its notification is lost.
 */
@Composable
fun HugsScreen(repository: CharlotteRepository, user: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gameStore = remember { LocalGameStore(context) }
    val other = otherPerson(user)
    val today = perthTodayKey()

    var state by remember { mutableStateOf<HugsResponse?>(null) }
    var waiting by remember { mutableStateOf<List<HugLogEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var showBurst by remember { mutableStateOf(false) }
    // The last-seen time from the previous visit, remembered so a
    // Try again after a failed first load still computes waiting
    // against it (below) instead of losing the banner.
    var previousSeen by remember { mutableStateOf(gameStore.loadHugsLastSeen()) }

    // Waiting hugs are computed against the PREVIOUS last-seen, then
    // this visit is recorded — exactly like the site's localStorage
    // 'our-hugs-last-seen' (hugs.js loadState). The visit is only
    // recorded when the fetch succeeds: on a failed load the saved
    // last-seen stays put, so the next Try again can still show the
    // waiting banner.
    fun load() {
        loading = true
        error = null
        scope.launch {
            try {
                repository.hugs().onSuccess {
                    state = it
                    waiting = waitingHugs(it.log, user, previousSeen)
                    val nowIso = Instant.now().toString()
                    gameStore.saveHugsLastSeen(nowIso)
                    previousSeen = nowIso
                }.onFailure { error = it.message ?: "Could not load hugs." }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Could not load hugs."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    // The heart burst only lives for a moment, then clears itself.
    LaunchedEffect(showBurst) {
        if (showBurst) {
            delay(1600)
            showBurst = false
        }
    }

    fun sendHug() {
        if (sending) return
        sending = true
        status = "Sending your hug… 🤗"
        showBurst = true
        scope.launch {
            try {
                repository.sendHug(user).onSuccess {
                    state = it
                    waiting = emptyList()
                    status = "Hug sent! $other will see it waiting for them. 🤗"
                }.onFailure {
                    status = "That hug got lost on the way — try again? (${it.message ?: "network error"})"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = "That hug got lost on the way — try again? (${e.message ?: "network error"})"
            } finally {
                sending = false
            }
        }
    }

    val log = state?.log.orEmpty()
    val last = lastHug(log)
    val streak = hugStreak(log, today)
    val mineToday = hugsFromOnDay(log, user, today)
    val theirsToday = hugsFromOnDay(log, other, today)
    val total = state?.totalHugs ?: 0

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Send a hug 🤗", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text(
                "A hug is a hello, not a chore — send as many as you like, whenever you like. $other will see it waiting for them.",
                color = SiteMuted,
                fontSize = 13.sp,
            )
        }
        if (waiting.isNotEmpty()) {
            item {
                val latest = waiting.last()
                SiteCard {
                    SiteCardInner {
                        Text(
                            if (waiting.size == 1) {
                                "💌 $other sent you a hug ${friendlyAgo(latest.at)} — tap the button to hug them back!"
                            } else {
                                "💌 $other sent you ${waiting.size} hugs since you last looked — the latest was ${friendlyAgo(latest.at)}! Tap the button to hug them back!"
                            },
                            fontWeight = FontWeight.Bold,
                            color = SiteNavyHeading,
                        )
                    }
                }
            }
        }
        item {
            SiteCard {
                SiteCardInner {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("🤗", fontSize = 64.sp)
                        if (showBurst) {
                            Text("💗 💖 🤗 💕 💗 🤗", fontSize = 28.sp, textAlign = TextAlign.Center)
                        }
                        Text(
                            when {
                                last == null -> "No hugs yet — send the first one! 🤗"
                                last.by == user -> "You hugged $other ${friendlyAgo(last.at)} 🤗"
                                else -> "Last hug: $other hugged you ${friendlyAgo(last.at)} 🤗"
                            },
                            color = SiteNavyHeading,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            buildString {
                                append("$total ${if (total == 1) "hug" else "hugs"} in total")
                                append(" · ${hugsOnDay(log, today)} today (you $mineToday · $other $theirsToday)")
                                if (streak > 0) append(" · 🔥 $streak-day hug streak")
                            },
                            color = SiteMuted,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                        )
                        Button(
                            onClick = ::sendHug,
                            enabled = !sending,
                            colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("🤗 Send a hug", fontSize = 18.sp) }
                        if (status.isNotBlank()) {
                            Text(status, color = SiteMuted, fontSize = 14.sp, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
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
    }
}
