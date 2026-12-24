package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.HuntMission
import com.charlotte.luke.nativeapp.logic.HUNT_MISSION_COUNT
import com.charlotte.luke.nativeapp.logic.huntAllDone
import com.charlotte.luke.nativeapp.logic.huntCanUntick
import com.charlotte.luke.nativeapp.logic.huntCountDone
import com.charlotte.luke.nativeapp.logic.huntDoneLabel
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Photo hunt (photo-hunt.html + assets/js/photo-hunt.js). Twelve
 * photo missions — snap each one, then tap it when it's done. Only
 * the person who ticked a mission can untick it; a mission the
 * other person ticked shows disabled. All 12 done shows a finished
 * banner.
 */
@Composable
fun PhotoHuntScreen(repository: CharlotteRepository, user: String) {
    val scope = rememberCoroutineScope()

    var missions by remember { mutableStateOf<List<HuntMission>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    // How many writes have landed since this screen opened. A GET
    // that started before a tap finished must not overwrite the
    // newer list, so every fetch captures the generation it started
    // in and only applies its result while it is still current.
    var writes by remember { mutableStateOf(0) }

    // One GET path for the initial load, the silent refresh and the
    // reload after a failed save. A successful fetch also clears an
    // earlier load error.
    fun fetchMissions(showError: Boolean) {
        val seen = writes
        if (showError) {
            loading = true
            error = null
        }
        scope.launch {
            try {
                repository.photoHunt().onSuccess {
                    if (seen == writes) {
                        missions = it.missions
                        error = null
                    }
                }.onFailure {
                    if (showError && seen == writes) error = it.message ?: "The photo hunt could not load right now"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (showError && seen == writes) error = e.message ?: "The photo hunt could not load right now"
            } finally {
                if (showError && seen == writes) loading = false
            }
        }
    }

    fun load() = fetchMissions(showError = true)

    LaunchedEffect(Unit) { load() }

    // Silent refresh: the partner may have ticked a mission while
    // this screen sat in the background. Failures are ignored — the
    // last good list stays on screen.
    fun refresh() {
        if (busy) return
        fetchMissions(showError = false)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, user) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun onMission(mission: HuntMission) {
        if (busy) return
        if (mission.doneBy.isNotBlank() && !huntCanUntick(mission, user)) {
            status = "Only ${mission.doneBy} can untick that one."
            return
        }
        val unticking = mission.doneBy.isNotBlank()
        busy = true
        status = "Saving…"
        scope.launch {
            try {
                val result = if (unticking) {
                    repository.huntUntick(mission.id, user)
                } else {
                    repository.huntTick(mission.id, user)
                }
                result.onSuccess {
                    writes++
                    missions = it.missions
                    status = if (unticking) {
                        "Unticked — the hunt continues."
                    } else if (it.allDone) {
                        "That's all twelve! 🎉"
                    } else {
                        "Nice one! ${HUNT_MISSION_COUNT - huntCountDone(it.missions)} to go."
                    }
                }.onFailure {
                    status = it.message ?: "Could not save — please try again"
                    // The other person may have ticked this mission
                    // first — reload so the row matches the server
                    // instead of staying stale.
                    fetchMissions(showError = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = e.message ?: "Could not save — please try again"
                fetchMissions(showError = false)
            } finally {
                busy = false
            }
        }
    }

    // The status sits pinned below the list, not at the end of it,
    // so a message about a tap is visible without scrolling past
    // all twelve missions.
    Column(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Photo hunt 📸", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
                Text(
                    "Twelve little photo missions — snap each one, then tap it when it's done.",
                    color = SiteMuted,
                    fontSize = 13.sp,
                )
            }
        }
        item {
            Text(
                "${huntCountDone(missions)} of $HUNT_MISSION_COUNT done",
                color = SiteNavyHeading,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
            )
        }
        if (huntAllDone(missions)) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3CD)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "🎉 That's all twelve! You've hunted every one — go look back at them together.",
                        modifier = Modifier.padding(14.dp),
                        fontSize = 14.sp,
                        color = SiteNavyHeading,
                    )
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
        items(missions, key = { it.id }) { mission ->
            val done = mission.doneBy.isNotBlank()
            val theirs = done && mission.doneBy != user
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (done) Color(0xFFE8F5E9) else Color.White,
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
                    .clickable(enabled = !busy) { onMission(mission) },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(if (done) "✅" else "⬜", fontSize = 20.sp)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                        Text(
                            "${mission.emoji} ${mission.text}",
                            fontSize = 15.sp,
                            color = SiteNavyHeading,
                            fontWeight = if (done) FontWeight.Normal else FontWeight.Medium,
                        )
                        Text(
                            if (done) huntDoneLabel(mission) else "Tap when it's done",
                            color = SiteMuted,
                            fontSize = 12.sp,
                        )
                    }
                    if (theirs) {
                        Text("🔒", fontSize = 14.sp)
                    }
                }
            }
        }
    }
    if (status.isNotBlank()) {
        Text(
            status,
            color = SiteMuted,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
    }
}
