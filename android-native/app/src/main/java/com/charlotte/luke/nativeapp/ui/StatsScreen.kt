package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.logic.HeatmapCell
import com.charlotte.luke.nativeapp.logic.StatMilestone
import com.charlotte.luke.nativeapp.logic.achievementDaysTogether
import com.charlotte.luke.nativeapp.logic.buildHeatmapCells
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.logic.recentNoteMilestones
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import com.charlotte.luke.nativeapp.ui.theme.SiteSectionGold
import kotlinx.coroutines.launch

/**
 * Stats (stats.html): our numbers. Seven cards from the same live
 * sources as the site — notes left, photos saved, tokens earned,
 * discoveries found, bathroom check-ins, days together, safe entries —
 * plus the activity heatmap for this month (built from bathroom
 * check-ins, darker = more) and recent milestones from the last
 * three notes.
 */
@Composable
fun StatsScreen(repository: CharlotteRepository, user: String) {
    var cards by remember { mutableStateOf<List<Triple<String, String, String>>>(emptyList()) }
    var heatmap by remember { mutableStateOf<List<HeatmapCell>>(emptyList()) }
    var milestones by remember { mutableStateOf<List<StatMilestone>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    fun load() {
        loading = true
        scope.launch {
            val nextCards = mutableListOf<Triple<String, String, String>>()
            repository.notes().onSuccess { res ->
                nextCards.add(Triple("✉️", "${res.notes.size}", "Notes left"))
                milestones = recentNoteMilestones(res.notes)
            }.onFailure { nextCards.add(Triple("✉️", "?", "Notes left")) }
            repository.galleryMeta().onSuccess {
                nextCards.add(Triple("📷", "${it.photos.size}", "Photos saved"))
            }.onFailure { nextCards.add(Triple("📷", "?", "Photos saved")) }
            repository.playfulState().onSuccess {
                nextCards.add(Triple("🪙", "${it.tokens[user] ?: 0}", "Tokens earned"))
                nextCards.add(Triple("🎮", "${it.finds.size}", "Discoveries found"))
            }.onFailure {
                nextCards.add(Triple("🪙", "?", "Tokens earned"))
                nextCards.add(Triple("🎮", "?", "Discoveries found"))
            }
            repository.bathroom().onSuccess { res ->
                nextCards.add(Triple("🚻", "${res.events.size}", "Bathroom check-ins"))
                val today = perthToday()
                heatmap = buildHeatmapCells(today.year, today.monthValue, res.events.map { it.at })
            }.onFailure { nextCards.add(Triple("🚻", "?", "Bathroom check-ins")) }
            nextCards.add(Triple("💛", "${achievementDaysTogether()}", "Days together"))
            repository.vaultBlob().onSuccess {
                nextCards.add(Triple("🔐", if (it != null) "✓" else "0", "Safe entries"))
            }.onFailure { nextCards.add(Triple("🔐", "?", "Safe entries")) }
            cards = nextCards
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Stats dashboard", fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text("Every moment we've shared, counted and celebrated.", color = SiteMuted, fontSize = 15.sp, lineHeight = 22.sp)
        }

        if (loading) {
            item { CircularProgressIndicator(color = SiteBlue) }
        }

        if (cards.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    cards.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { (icon, num, label) ->
                                SiteCard(modifier = Modifier.weight(1f)) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp, horizontal = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(icon, fontSize = 26.sp)
                                        Text(num, fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontSize = 30.sp, color = SiteNavyHeading)
                                        Text(label, color = SiteMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
                                    }
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }

        if (heatmap.isNotEmpty()) {
            item {
                SiteCard {
                    SiteCardInner {
                        Text("Activity this month", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp)
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            heatmap.chunked(7).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    row.forEach { cell ->
                                        val color = when (cell.level) {
                                            1 -> Color(0xFFB8D4E8)
                                            2 -> Color(0xFF7EB4D4)
                                            3 -> Color(0xFF4A94B8)
                                            4 -> Color(0xFF143F5F)
                                            else -> Color(0xFFE4EDF2)
                                        }
                                        Spacer(
                                            modifier = Modifier
                                                .weight(1f)
                                                .aspectRatio(1f)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(if (cell.day == 0) Color.Transparent else color),
                                        )
                                    }
                                    repeat(7 - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                        Text("Less  ▨ ▨ ▨ ▨ ▨  More", color = SiteMuted, fontSize = 12.sp)
                    }
                }
            }
        }

        if (milestones.isNotEmpty()) {
            item {
                SiteCard {
                    SiteCardInner {
                        Text("Recent milestones", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp)
                        milestones.forEach { milestone ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(milestone.icon, fontSize = 18.sp)
                                Text(milestone.text, color = SiteMuted, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                Text(milestone.date, color = SiteSectionGold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }
}
