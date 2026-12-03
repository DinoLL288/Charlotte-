package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.charlotte.luke.nativeapp.data.CalendarEvent
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.PlantResponse
import com.charlotte.luke.nativeapp.data.TrackersResponse
import com.charlotte.luke.nativeapp.logic.describeCountdown
import com.charlotte.luke.nativeapp.logic.findNextUp
import com.charlotte.luke.nativeapp.logic.perthNow
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.logic.plantStage
import com.charlotte.luke.nativeapp.logic.weekDays
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// The hub hero photo from the website (index.html .hub-hero-photo):
// holding-hands-mobile.webp on phones, shown at 35% from the top under
// the same dark navy wash as the site, with the same words on top.
private const val HERO_PHOTO_URL =
    "https://charlotte-3ts.pages.dev/assets/images/holding-hands-mobile.webp"

/**
 * Hub: hero photo, Next-up countdown, This week, plant status and latest
 * moods — all live from /api/calendar, /api/plant and /api/trackers.
 * The countdown ticks every 30s and the calendar refetches every
 * 10th tick (5 minutes), like assets/js/next-up.js does on the site.
 */
@Composable
fun HubScreen(repository: CharlotteRepository, user: String, onSignOut: () -> Unit) {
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

    // Tick the countdown like the website does; refetch every 10th tick
    // so a plan added elsewhere shows up without a reload.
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
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Box(modifier = Modifier.fillMaxWidth().height(280.dp)) {
                AsyncImage(
                    model = HERO_PHOTO_URL,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = BiasAlignment(0f, -0.3f),
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0x8C12283A),
                                    Color(0x9E12283A),
                                    Color(0xD112283A),
                                ),
                            ),
                        ),
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "Charlotte & Luke",
                        color = Color(0xFFECD7A0),
                        fontStyle = FontStyle.Italic,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        "Our little universe",
                        color = Color.White,
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    Text(
                        "Every note, photo, plan and promise — kept in one quiet corner of the internet.",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Together since 26 October 2026 · 5:46 pm",
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "$daysTogether days together 💛",
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Hi, $user 💛", style = MaterialTheme.typography.headlineSmall)
                TextButton(onClick = onSignOut) { Text("Sign out") }
            }
        }
        if (loading) {
            item {
                Box(Modifier.fillMaxWidth().padding(16.dp)) { CircularProgressIndicator() }
            }
        }
        if (error != null) {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                    Button(onClick = ::load) { Text("Try again") }
                }
            }
        }
        if (!loading) {
            val nextUp = findNextUp(events, now = now)
            item {
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Next up together", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        if (nextUp != null) {
                            val words = describeCountdown(nextUp, now)
                            Text(
                                "${nextUp.icon} ${words.headline}",
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Text(words.detail)
                        } else {
                            Text("Nothing planned yet", style = MaterialTheme.typography.titleLarge)
                            Text("Add a date on the calendar.")
                        }
                    }
                }
            }
            item {
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("This week", style = MaterialTheme.typography.titleMedium)
                        val days = weekDays(events, now)
                        if (days.isEmpty()) {
                            Text("Nothing on this week.")
                        } else {
                            for (day in days) {
                                Text(day.label, style = MaterialTheme.typography.titleSmall)
                                for (item in day.items) {
                                    Text("• ${item.title} — ${item.time}")
                                }
                            }
                        }
                    }
                }
            }
            plant?.let { p ->
                val stage = plantStage(p.totalWaters)
                item {
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Our plant", style = MaterialTheme.typography.titleMedium)
                            Text("${stage.emoji} ${stage.label} · ${p.totalWaters} waters")
                            if (p.name.isNotBlank()) Text("“${p.name}”")
                        }
                    }
                }
            }
            trackers?.let { t ->
                item {
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Latest moods", style = MaterialTheme.typography.titleMedium)
                            for ((person, mood) in t.mood) {
                                if (mood != null && mood.emoji.isNotBlank()) {
                                    Text("$person: ${mood.emoji} ${mood.label}")
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(4.dp)) }
        }
    }
}
