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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CalendarEvent
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.logic.formatEventTime
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import com.charlotte.luke.nativeapp.ui.theme.SiteSectionGold
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

private val dayFormat = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ENGLISH)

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

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Calendar", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text("Dates, plans and countdowns", color = SiteMuted)
        }
        if (loading) {
            item { CircularProgressIndicator(color = SiteBlue) }
        } else if (error != null) {
            item {
                Text(error!!, color = Color(0xFFA1443A))
                Button(onClick = ::load, shape = RoundedCornerShape(999.dp), colors = ButtonDefaults.buttonColors(containerColor = SiteBlue)) { Text("Try again") }
            }
        } else {
            val today = perthToday()
            val days = events.keys
                .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
                .filter { !it.isBefore(today.minusDays(1)) }
                .sorted()
                .take(60)
            items(days) { day ->
                val list = events[day.toString()] ?: emptyList()
                if (list.isEmpty()) return@items
                SiteCard {
                    SiteCardInner {
                        Text(day.format(dayFormat), fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 16.sp)
                        Spacer(Modifier.height(4.dp))
                        for (ev in list.sortedBy { it.startTime }) {
                            val who = when (ev.forPerson) {
                                "Luke", "Charlotte" -> " ·  only"
                                else -> ""
                            }
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text(ev.title.ifBlank { "Something" }, color = SiteNavyHeading, fontWeight = FontWeight.Medium)
                                    val meta = buildString {
                                        append(formatEventTime(ev, day))
                                        append(who)
                                        if (ev.quietDay) append(" · Quiet day 🤍")
                                    }
                                    Text(meta, color = SiteMuted, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}
