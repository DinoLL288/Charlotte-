package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CalendarEvent
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.PlantResponse
import com.charlotte.luke.nativeapp.data.TrackersResponse
import com.charlotte.luke.nativeapp.logic.describeCountdown
import com.charlotte.luke.nativeapp.logic.findNextUp
import com.charlotte.luke.nativeapp.logic.perthNow
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.logic.plantStage
import com.charlotte.luke.nativeapp.logic.watersToNextStage
import com.charlotte.luke.nativeapp.logic.weekDays
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import com.charlotte.luke.nativeapp.ui.theme.SiteSectionGold
import com.charlotte.luke.nativeapp.ui.theme.SiteWash
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun HubScreen(
    repository: CharlotteRepository,
    user: String,
    onSignOut: () -> Unit,
    onNavigate: (String) -> Unit = {},
) {
    var events by remember { mutableStateOf<Map<String, List<CalendarEvent>>>(emptyMap()) }
    var plant by remember { mutableStateOf<PlantResponse?>(null) }
    var trackers by remember { mutableStateOf<TrackersResponse?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableStateOf(perthNow()) }
    val scope = rememberCoroutineScope()

    fun load() {
        loading = true
        error = null
        scope.launch {
            val cal = repository.calendar()
            val pl = repository.plant()
            val tr = repository.trackers()
            cal.onSuccess { events = it.events }
            pl.onSuccess { plant = it }
            tr.onSuccess { trackers = it }
            if (cal.isFailure) error = "Could not load the calendar."
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    // Tick the countdown like the website does (assets/js/next-up.js);
    // refetch every 10th tick so a plan added elsewhere shows up
    // without a reload.
    LaunchedEffect(Unit) {
        var ticks = 0
        while (true) {
            delay(30_000)
            ticks += 1
            now = perthNow()
            if (ticks % 10 == 0) load()
        }
    }

    val daysTogether = ChronoUnit.DAYS.between(LocalDate.of(2026, 10, 26), perthToday())

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SiteHeroHeader(user = user, togetherText = "$daysTogether days together \uD83D\uDC9B")
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onSignOut) { Text("Sign out", color = SiteMuted) }
            }
        }

        if (loading) {
            item { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { CircularProgressIndicator(color = SiteBlue) } }
        }
        if (error != null) {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                    Button(onClick = ::load, colors = ButtonDefaults.buttonColors(containerColor = SiteBlue)) { Text("Try again") }
                }
            }
        }

        if (!loading) {
            val nextUp = findNextUp(events, now = now)
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SiteSectionTitle("Next up together")
                    SiteCard {
                        SiteCardInner {
                            if (nextUp != null) {
                                val words = describeCountdown(nextUp, now)
                                Text("NEXT UP TOGETHER", color = SiteSectionGold, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                                Text(
                                    "${nextUp.icon} ${words.headline}",
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SiteNavyHeading,
                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                                )
                                Text(words.detail, color = SiteMuted, fontSize = 15.sp)
                            } else {
                                Text("Nothing planned yet", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontFamily = androidx.compose.ui.text.font.FontFamily.Serif)
                                Text("Add a date on the calendar.", color = SiteMuted)
                            }
                        }
                    }
                }
            }

            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SiteSectionTitle("This week")
                    SiteCard {
                        SiteCardInner {
                            val days = weekDays(events, now)
                            if (days.isEmpty()) {
                                Text("Nothing on this week.", color = SiteMuted)
                            } else {
                                days.forEach { day ->
                                    Text(day.label, fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 14.sp)
                                    day.items.forEach { item ->
                                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(item.title, color = SiteNavyHeading, modifier = Modifier.weight(1f))
                                            Spacer(Modifier.width(8.dp))
                                            Text(item.time, color = SiteMuted, fontSize = 13.sp)
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                }
                            }
                        }
                    }
                }
            }

            plant?.let { p ->
                val stage = plantStage(p.totalWaters)
                val toNext = watersToNextStage(p.totalWaters)
                val progress = when {
                    p.totalWaters >= 25 -> 1f
                    p.totalWaters >= 15 -> 15f / 25f
                    p.totalWaters >= 10 -> 10f / 25f
                    p.totalWaters >= 6 -> 6f / 25f
                    p.totalWaters >= 3 -> 3f / 25f
                    p.totalWaters >= 1 -> 1f / 25f
                    else -> 0f
                }
                item {
                    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SiteSectionTitle("Our plant")
                        SiteCard {
                            SiteCardInner {
                                Text(stage.emoji, fontSize = 40.sp)
                                if (p.name.isNotBlank()) Text(p.name, fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontSize = 24.sp, color = SiteNavyHeading)
                                Text(stage.label, fontWeight = FontWeight.Bold, color = SiteNavyHeading)
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                                    color = Color(0xFF7FB069),
                                    trackColor = Color(0xFFDBE8EF),
                                )
                                Text(
                                    toNext?.let { "$it more water to the next stage" } ?: "Fully grown — tall and sunny!",
                                    color = SiteMuted, fontSize = 13.sp
                                )
                                Text("${p.totalWaters} waters so far", color = SiteMuted, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            trackers?.let { t ->
                item {
                    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SiteSectionTitle("Latest moods")
                        SiteCard {
                            SiteCardInner {
                                val moodEntries = t.mood.entries.filter { it.value != null && it.value!!.emoji.isNotBlank() }
                                if (moodEntries.isEmpty()) {
                                    Text("No moods logged yet.", color = SiteMuted)
                                } else {
                                    moodEntries.forEach { (person, mood) ->
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Text(mood!!.emoji, fontSize = 28.sp)
                                            Column {
                                                Text(person, fontWeight = FontWeight.Bold, color = SiteNavyHeading)
                                                Text(mood.label.ifBlank { "Feeling" }, color = SiteMuted, fontSize = 13.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // Date spinner + Watch together: hub rows like the website's
            // calm rows (index.html), tapping through to full screens.
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SiteSectionTitle("Plans & dates")
                    Box(Modifier.clickable { onNavigate("spinner") }) {
                        SiteRowCard(
                            title = "Date spinner",
                            subtitle = "Can't decide what to do? Spin the wheel",
                            icon = "🎡",
                        )
                    }
                    Box(Modifier.clickable { onNavigate("watch") }) {
                        SiteRowCard(
                            title = "Watch together",
                            subtitle = "YouTube videos we queue up and watch together",
                            icon = "🎬",
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}
