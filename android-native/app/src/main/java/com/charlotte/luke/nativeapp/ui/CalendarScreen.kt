package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.charlotte.luke.nativeapp.data.CalendarEvent
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.logic.formatEventTime
import com.charlotte.luke.nativeapp.logic.perthToday
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

private val dayFormat = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ENGLISH)

/** Calendar, read-only in v1: upcoming days grouped by date, live from /api/calendar. */
@Composable
fun CalendarScreen(repository: CharlotteRepository) {
    var events by remember { mutableStateOf<Map<String, List<CalendarEvent>>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun load() {
        loading = true
        scope.launch {
            repository.calendar()
                .onSuccess { events = it.events; error = null }
                .onFailure { error = "Could not load the calendar." }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Calendar", style = MaterialTheme.typography.headlineSmall)
        if (loading) {
            CircularProgressIndicator()
        } else if (error != null) {
            Text(error!!, color = MaterialTheme.colorScheme.error)
            Button(onClick = ::load) { Text("Try again") }
        } else {
            val today = perthToday()
            val days = events.keys
                .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
                .filter { !it.isBefore(today.minusDays(1)) }
                .sorted()
                .take(60)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(days) { day ->
                    val list = events[day.toString()] ?: emptyList()
                    if (list.isEmpty()) return@items
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(day.format(dayFormat), style = MaterialTheme.typography.titleMedium)
                            for (ev in list.sortedBy { it.startTime }) {
                                val who = when (ev.forPerson) {
                                    "Luke", "Charlotte" -> " · ${ev.forPerson} only"
                                    else -> ""
                                }
                                Text("• ${ev.title} — ${formatEventTime(ev, day)}$who")
                                if (ev.quietDay) Text("  Quiet day 🤫")
                            }
                        }
                    }
                }
            }
        }
    }
}
