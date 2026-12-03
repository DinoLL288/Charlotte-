package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.logic.TOGETHER_SINCE
import com.charlotte.luke.nativeapp.logic.daysTogether
import com.charlotte.luke.nativeapp.logic.formatLongDate
import com.charlotte.luke.nativeapp.logic.moodStreaks
import com.charlotte.luke.nativeapp.logic.nextMilestone
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.logic.totalEvents
import com.charlotte.luke.nativeapp.logic.totalMoods
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.launch

/**
 * Milestones (milestones.html + assets/js/milestones.js): our big
 * numbers, counted live from what we've actually shared — days
 * together since 26 October 2026 at 5:46 pm, the next round-number
 * milestone, mood streaks, moods logged, photos saved and calendar
 * events. Nothing is added here: the site has no add-milestone
 * action, every number is computed.
 */
@Composable
fun MilestonesScreen(repository: CharlotteRepository, user: String) {
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var streakCurrent by remember { mutableStateOf(0) }
    var streakLongest by remember { mutableStateOf(0) }
    var moodsTotal by remember { mutableStateOf<Int?>(null) }
    var photosTotal by remember { mutableStateOf<Int?>(null) }
    var eventsTotal by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()

    fun load() {
        loading = true
        scope.launch {
            // Moods: streaks + total, from the shared mood store. A day
            // counts towards the shared streak when either of us logged.
            repository.moodEntries(user)
                .onSuccess { moods ->
                    val keys = moods.values.flatMap { it.keys }.toSet()
                    val streak = moodStreaks(keys, perthToday())
                    streakCurrent = streak.current
                    streakLongest = streak.longest
                    moodsTotal = totalMoods(moods)
                }
                .onFailure { moodsTotal = null }
            repository.galleryMeta()
                .onSuccess { photosTotal = it.photos.size }
                .onFailure { photosTotal = null }
            repository.calendar()
                .onSuccess { eventsTotal = totalEvents(it.events) }
                .onFailure { eventsTotal = null }
            if (moodsTotal == null && photosTotal == null && eventsTotal == null) {
                status = "Our numbers could not load just now — try again in a moment."
            } else status = null
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    val days = daysTogether(TOGETHER_SINCE, perthToday())
    val next = nextMilestone(days, TOGETHER_SINCE)

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Milestones", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text("Our big numbers, celebrated — every one counted live from what we've actually shared.", color = SiteMuted)
        }
        item {
            SiteCard {
                SiteCardInner {
                    Text(
                        "$days",
                        fontFamily = FontFamily.Serif, fontSize = 56.sp, color = SiteNavyHeading,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("days together", color = SiteMuted)
                    Text("since 26 October 2026 · 5:46 pm", color = Color(0xFF8A6D2B), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            SiteCard {
                SiteCardInner {
                    Text("Next up", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                    if (next != null) {
                        Text(
                            "${next.target} days together in ${next.inDays} day${if (next.inDays == 1L) "" else "s"} · ${formatLongDate(next.date.toString())}",
                            color = SiteMuted,
                        )
                        LinearProgressIndicator(
                            progress = { (days / next.target.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                            color = SiteBlue, trackColor = Color(0xFFDBE8EF),
                        )
                    } else {
                        Text("No next milestone worked out yet.", color = SiteMuted)
                    }
                }
            }
        }
        if (loading) {
            item { CircularProgressIndicator(color = SiteBlue) }
        } else if (status != null) {
            item {
                Text(status!!, color = Color(0xFFA1443A))
                Button(onClick = ::load, shape = RoundedCornerShape(999.dp), colors = ButtonDefaults.buttonColors(containerColor = SiteBlue)) { Text("Try again") }
            }
        } else {
            item {
                // 2-column stat grid, like the site's stats-grid.
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxWidth().height(480.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                ) {
                    items(
                        listOf(
                            Triple("🔥", "$streakCurrent", "day mood streak"),
                            Triple("🏅", "$streakLongest", "longest mood streak"),
                            Triple("💛", moodsTotal?.toString() ?: "—", "moods logged"),
                            Triple("📷", photosTotal?.toString() ?: "—", "photos saved"),
                            Triple("📅", eventsTotal?.toString() ?: "—", "calendar events"),
                        ),
                    ) { (icon, num, label) ->
                        SiteCard {
                            SiteCardInner {
                                Text(icon, fontSize = 28.sp)
                                Text(num, fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
                                Text(label, color = SiteMuted, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
            item {
                Text(
                    "Every number here is counted from our real moods, photos and plans — nothing is made up. A “—” means that bit couldn't be loaded right now, not that it's zero.",
                    color = SiteMuted, fontSize = 13.sp,
                )
            }
        }
    }
}
