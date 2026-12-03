package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.charlotte.luke.nativeapp.data.CalendarEvent
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.PlantResponse
import com.charlotte.luke.nativeapp.data.TrackersResponse
import com.charlotte.luke.nativeapp.logic.countdownText
import com.charlotte.luke.nativeapp.logic.findNextUp
import com.charlotte.luke.nativeapp.logic.perthNow
import com.charlotte.luke.nativeapp.logic.plantStage
import com.charlotte.luke.nativeapp.logic.weekDays
import kotlinx.coroutines.launch

/**
 * Hub: Next-up countdown, This week, plant status and latest moods —
 * all live from /api/calendar, /api/plant and /api/trackers.
 */
@Composable
fun HubScreen(repository: CharlotteRepository, user: String, onSignOut: () -> Unit) {
    var events by remember { mutableStateOf<Map<String, List<CalendarEvent>>>(emptyMap()) }
    var plant by remember { mutableStateOf<PlantResponse?>(null) }
    var trackers by remember { mutableStateOf<TrackersResponse?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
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

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Hi, $user 💛", style = MaterialTheme.typography.headlineSmall)
                TextButton(onClick = onSignOut) { Text("Sign out") }
            }
        }
        if (loading) {
            item { CircularProgressIndicator() }
        }
        if (error != null) {
            item {
                Text(error!!, color = MaterialTheme.colorScheme.error)
                Button(onClick = ::load) { Text("Try again") }
            }
        }
        if (!loading) {
            val nextUp = findNextUp(events, now = perthNow())
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Next up together", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        if (nextUp != null) {
                            Text("${nextUp.icon} ${nextUp.title}", style = MaterialTheme.typography.titleLarge)
                            Text(countdownText(nextUp.at))
                        } else {
                            Text("Nothing planned yet — add a date on the calendar.")
                        }
                    }
                }
            }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("This week", style = MaterialTheme.typography.titleMedium)
                        val days = weekDays(events, perthNow())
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
                    Card(modifier = Modifier.fillMaxWidth()) {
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
                    Card(modifier = Modifier.fillMaxWidth()) {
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
        }
    }
}
