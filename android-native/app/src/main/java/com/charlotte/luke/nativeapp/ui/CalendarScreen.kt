package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CalendarEvent
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.calendarEventBody
import com.charlotte.luke.nativeapp.data.calendarRepeatBody
import com.charlotte.luke.nativeapp.logic.formatEventTime
import com.charlotte.luke.nativeapp.logic.perthDateKey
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
fun CalendarScreen(repository: CharlotteRepository, user: String) {
    var events by remember { mutableStateOf<Map<String, List<CalendarEvent>>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<EditingEvent?>(null) }
    var confirmDelete by remember { mutableStateOf<EditingEvent?>(null) }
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Calendar", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
                    Text("Dates, plans and countdowns", color = SiteMuted)
                }
                Button(
                    onClick = { editing = EditingEvent(perthDateKey(perthToday()), -1, null) },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                ) { Text("+ Add event") }
            }
            if (status != null) Text(status!!, color = SiteMuted)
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
                        // Displayed by start time, but the index passed to the
                        // server is the position in the stored list.
                        for ((index, ev) in list.withIndex().sortedBy { it.value.startTime }) {
                            val who = when (ev.forPerson) {
                                "Luke", "Charlotte" -> " · ${ev.forPerson} only"
                                else -> ""
                            }
                            val editable = ev.id != null && !ev.specialDate && !ev.quietDay
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                                    .then(
                                        if (editable) Modifier.clickable {
                                            editing = EditingEvent(day.toString(), index, ev)
                                        } else Modifier,
                                    ),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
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

    editing?.let { edit ->
        EventFormDialog(
            editing = edit,
            user = user,
            onDismiss = { editing = null },
            onDelete = { confirmDelete = edit },
            onSave = { dateKey, eventBody ->
                scope.launch {
                    val result = if (edit.isNew) {
                        repository.addCalendarEvent(dateKey, eventBody)
                    } else {
                        repository.updateCalendarEvent(
                            edit.dateKey, edit.index, edit.event?.id,
                            dateKey, eventBody,
                        )
                    }
                    result
                        .onSuccess {
                            events = it.events
                            status = if (edit.isNew) "Event added." else "Event saved."
                            editing = null
                        }
                        .onFailure { status = it.message ?: "Could not save that event." }
                }
            },
        )
    }

    confirmDelete?.let { edit ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete this event?") },
            text = { Text("\u201c${edit.event?.title ?: "this event"}\u201d will be removed from the calendar.") },
            confirmButton = {
                TextButton(onClick = {
                    val target = edit
                    confirmDelete = null
                    editing = null
                    scope.launch {
                        repository.deleteCalendarEvent(target.dateKey, target.index, target.event?.id)
                            .onSuccess {
                                events = it.events
                                status = "Event deleted."
                            }
                            .onFailure { status = it.message ?: "Could not delete that event." }
                    }
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("Cancel") }
            },
        )
    }
}

/** One event being added or edited, with its day and position in that day. */
private data class EditingEvent(
    val dateKey: String,
    val index: Int, // position in that day's stored list (-1 when adding)
    val event: CalendarEvent?,
) {
    val isNew: Boolean get() = event == null
}

private val REPEAT_OPTIONS = listOf(
    "none" to "No repeat",
    "daily" to "Daily",
    "weekly" to "Weekly",
    "weekdays" to "Weekdays (Mon–Fri)",
    "monthly" to "Monthly",
    "every-n-days" to "Every few days…",
)

/** The website's calendar add/edit form (calendar.html eventModal). */
@Composable
private fun EventFormDialog(
    editing: EditingEvent,
    user: String,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onSave: (String, kotlinx.serialization.json.JsonObject) -> Unit,
) {
    val ev = editing.event
    var title by remember { mutableStateOf(ev?.title ?: "") }
    var date by remember { mutableStateOf(editing.dateKey) }
    var start by remember { mutableStateOf(ev?.startTime ?: "") }
    var end by remember { mutableStateOf(ev?.endTime ?: "") }
    var forPerson by remember { mutableStateOf(ev?.forPerson ?: "both") }
    var repeat by remember { mutableStateOf("none") }
    var interval by remember { mutableStateOf("2") }
    var until by remember { mutableStateOf("") }
    var details by remember { mutableStateOf(ev?.time ?: "") }
    var formError by remember { mutableStateOf<String?>(null) }

    fun save() {
        if (title.isBlank()) {
            formError = "Give it a title first."
            return
        }
        val dateKey = runCatching { LocalDate.parse(date.trim()).toString() }.getOrNull()
        if (dateKey == null) {
            formError = "Date needs to look like 2026-12-25."
            return
        }
        var repeatBody: kotlinx.serialization.json.JsonObject? = null
        // A repeat only applies when adding a new event; the server
        // expands it into one instance per occurrence.
        if (editing.isNew && repeat != "none") {
            if (until.isBlank()) {
                formError = "Choose an \"until\" date for the repeat."
                return
            }
            val untilKey = runCatching { LocalDate.parse(until.trim()).toString() }.getOrNull()
            if (untilKey == null) {
                formError = "\"Until\" needs to look like 2026-12-25."
                return
            }
            if (untilKey < dateKey) {
                formError = "The \"until\" date is before the event date."
                return
            }
            var intervalValue: Int? = null
            if (repeat == "every-n-days") {
                intervalValue = interval.toIntOrNull()
                if (intervalValue == null || intervalValue < 2 || intervalValue > 30) {
                    formError = "Repeat every 2 to 30 days — pick a whole number in that range."
                    return
                }
            }
            repeatBody = calendarRepeatBody(repeat, untilKey, intervalValue)
        }
        val forValue = if (forPerson == "Luke" || forPerson == "Charlotte") forPerson else "both"
        onSave(
            dateKey,
            calendarEventBody(title, start, end, details, forValue, user, repeatBody),
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing.isNew) "Add event" else "Edit event") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = date,
                    onValueChange = { date = it },
                    label = { Text("Date (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = start,
                        onValueChange = { start = it },
                        label = { Text("Start (HH:MM)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = end,
                        onValueChange = { end = it },
                        label = { Text("End (HH:MM)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text("For")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((value, label) in listOf("both" to "Both of us", "Luke" to "Just Luke", "Charlotte" to "Just Charlotte")) {
                        OutlinedButton(
                            onClick = { forPerson = value },
                            enabled = forPerson != value,
                        ) { Text(label) }
                    }
                }
                if (editing.isNew) {
                    Text("Repeat")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((value, label) in REPEAT_OPTIONS) {
                            OutlinedButton(
                                onClick = { repeat = value },
                                enabled = repeat != value,
                            ) { Text(label) }
                        }
                    }
                    if (repeat == "every-n-days") {
                        OutlinedTextField(
                            value = interval,
                            onValueChange = { interval = it },
                            label = { Text("Repeat every (days, 2–30)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (repeat != "none") {
                        OutlinedTextField(
                            value = until,
                            onValueChange = { until = it },
                            label = { Text("Repeat until (YYYY-MM-DD)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it },
                    label = { Text("Details (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (formError != null) {
                    Text(formError!!, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(onClick = ::save) { Text("Save") }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!editing.isNew) {
                    TextButton(onClick = onDelete) { Text("Delete") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
