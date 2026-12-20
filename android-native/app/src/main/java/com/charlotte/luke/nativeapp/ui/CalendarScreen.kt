package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CalendarEvent
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.calendarCallBody
import com.charlotte.luke.nativeapp.data.calendarEventBody
import com.charlotte.luke.nativeapp.data.calendarRepeatBody
import com.charlotte.luke.nativeapp.data.dragMoveAllowed
import com.charlotte.luke.nativeapp.logic.decideCalendarLoad
import com.charlotte.luke.nativeapp.logic.formatEventTime
import com.charlotte.luke.nativeapp.logic.monthGrid
import com.charlotte.luke.nativeapp.logic.perthDateKey
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import com.charlotte.luke.nativeapp.ui.theme.SiteSectionGold
import com.charlotte.luke.nativeapp.ui.theme.SiteWash
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val dayFormat = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ENGLISH)
private val monthFormat = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

@Composable
fun CalendarScreen(repository: CharlotteRepository, user: String, onNavigate: (String) -> Unit = {}) {
    var events by remember { mutableStateOf<Map<String, List<CalendarEvent>>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var staleCalendar by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<EditingEvent?>(null) }
    var confirmDelete by remember { mutableStateOf<EditingEvent?>(null) }
    var view by remember { mutableStateOf("month") }
    var monthCursor by remember { mutableStateOf(perthToday().withDayOfMonth(1)) }
    var selectedDay by remember { mutableStateOf(perthToday()) }
    val scope = rememberCoroutineScope()

    // --- Batch F2: drag-to-move (calendar.html dragstart/drop) ---
    // The event being dragged, where the finger is (root coordinates),
    // and which grid day it is over. Grid cell bounds are recorded by
    // MonthGridView so a drop can be hit-tested against them.
    var dragged by remember { mutableStateOf<DraggedEvent?>(null) }
    var dragPos by remember { mutableStateOf(Offset.Zero) }
    var dragTarget by remember { mutableStateOf<LocalDate?>(null) }
    var boxOrigin by remember { mutableStateOf(Offset.Zero) }
    val cellBounds = remember { mutableStateMapOf<LocalDate, Rect>() }
    // Stale bounds after a month change would hit-test the wrong days.
    LaunchedEffect(monthCursor) { cellBounds.clear() }

    fun finishDrag() {
        val moving = dragged
        val target = dragTarget
        dragged = null
        dragTarget = null
        if (moving == null || target == null) return
        if (target.toString() == moving.dateKey) return // dropped back home: no-op, like the site
        scope.launch {
            repository.moveCalendarEvent(moving.dateKey, moving.index, moving.event, target.toString(), user)
                .onSuccess {
                    events = it.events
                    selectedDay = target
                    status = "Moved “${moving.event.title}” to ${target.format(dayFormat)}."
                }
                .onFailure { status = it.message ?: "Could not move that event." }
        }
    }

    fun load() {
        loading = true
        scope.launch {
            // A failed first fetch must not leave the calendar empty:
            // fall back to the last-saved events when there are any.
            val outcome = decideCalendarLoad(repository.calendar(), repository.cachedCalendar())
            if (outcome.events.isNotEmpty() || !outcome.failed) events = outcome.events
            staleCalendar = outcome.stale
            error = if (outcome.failed) "Could not load the calendar." else null
            loading = false
        }
    }

    // Refresh when the app comes back to the foreground, like the
    // notification bell's ON_START refresh (and the wishes screen's).
    // A roster scan saves its shifts from another screen, so the
    // calendar must reload when it is shown again — the website does
    // the same with loadEvents() after a scan save. This also covers
    // the first load: adding an observer to an already-STARTED owner
    // replays ON_START immediately, so there is no separate
    // LaunchedEffect(Unit) load (that loaded the calendar twice).
    // load() only refreshes the events — it never touches `editing`
    // or the selected day, so an open add-event dialog is safe while
    // the refresh fires on resume.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, user) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) load()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        Modifier.fillMaxSize().onGloballyPositioned { boxOrigin = it.positionInRoot() },
    ) {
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onNavigate("roster-scan") },
                        shape = RoundedCornerShape(999.dp),
                    ) { Text("Scan roster", color = SiteBlue) }
                    Button(
                        onClick = { editing = EditingEvent(perthDateKey(selectedDay), -1, null) },
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                    ) { Text("+ Add event") }
                }
            }
            if (status != null) Text(status!!, color = SiteMuted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = view == "month",
                    onClick = { view = "month" },
                    label = { Text("Month") },
                    colors = monthChipColors(),
                )
                FilterChip(
                    selected = view == "list",
                    onClick = { view = "list" },
                    label = { Text("List") },
                    colors = monthChipColors(),
                )
            }
        }
        if (!loading && error != null) {
            item {
                Text(error!!, color = Color(0xFFA1443A))
                Button(onClick = ::load, shape = RoundedCornerShape(999.dp), colors = ButtonDefaults.buttonColors(containerColor = SiteBlue)) { Text("Try again") }
            }
        }
        if (!loading && staleCalendar) {
            item { Text("Showing last saved calendar — couldn't reach the site.", color = SiteMuted) }
        }
        if (loading) {
            item { CircularProgressIndicator(color = SiteBlue) }
        } else if (error != null && events.isEmpty()) {
            // Nothing more to show here — the error and Try again are above.
        } else if (view == "month") {
            item {
                MonthGridView(
                    events = events,
                    monthCursor = monthCursor,
                    selectedDay = selectedDay,
                    dragTargetDay = dragTarget,
                    onCellBounds = { date, rect -> cellBounds[date] = rect },
                    onPrevMonth = { monthCursor = monthCursor.minusMonths(1) },
                    onNextMonth = { monthCursor = monthCursor.plusMonths(1) },
                    onSelectDay = { day ->
                        selectedDay = day
                        if (day.monthValue != monthCursor.monthValue || day.year != monthCursor.year) {
                            monthCursor = day.withDayOfMonth(1)
                        }
                    },
                )
            }
            val selectedList = events[selectedDay.toString()].orEmpty()
            item {
                DayEventsCard(
                    day = selectedDay,
                    list = selectedList,
                    onEdit = { index, ev -> editing = EditingEvent(selectedDay.toString(), index, ev) },
                    onAdd = { editing = EditingEvent(perthDateKey(selectedDay), -1, null) },
                    onDragStart = { anchor, day, index, ev ->
                        dragged = DraggedEvent(day.toString(), index, ev)
                        dragPos = anchor
                        dragTarget = null
                    },
                    onDragMove = { amount ->
                        dragPos += amount
                        dragTarget = cellBounds.entries.firstOrNull { it.value.contains(dragPos) }?.key
                    },
                    onDragEnd = ::finishDrag,
                )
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
                DayEventsCard(
                    day = day,
                    list = list,
                    onEdit = { index, ev -> editing = EditingEvent(day.toString(), index, ev) },
                    onAdd = null,
                )
            }
        }
        if (!loading && error == null) {
            item {
                CalendarSyncCard(repository = repository, events = events)
            }
            item {
                WhatsAppCallCard(
                    repository = repository,
                    events = events,
                    user = user,
                    onSaved = { newEvents ->
                        events = newEvents
                        status = "Call saved to our shared calendar."
                    },
                    onError = { status = it },
                )
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }

        // The dragged event follows the finger (calendar.html has no
        // floating chip — desktop drag uses the ghost image; on a phone
        // the chip is the feedback that something is being carried).
        dragged?.let { moving ->
            val chipPos = dragPos - boxOrigin
            Box(
                Modifier
                    .offset {
                        IntOffset(
                            (chipPos.x - 60).roundToInt(),
                            (chipPos.y - 24).roundToInt(),
                        )
                    }
                    .shadow(8.dp, RoundedCornerShape(999.dp))
                    .background(SiteBlue, RoundedCornerShape(999.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    moving.event.title.ifBlank { "Something" },
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                )
            }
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
            text = { Text("“${edit.event?.title ?: "this event"}” will be removed from the calendar.") },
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

@Composable
private fun monthChipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = SiteBlue,
    selectedLabelColor = Color.White,
    containerColor = Color.White,
    labelColor = SiteNavyHeading,
)

/**
 * The month grid (calendar.html render): weeks start Sunday, days
 * before the 1st are the previous month's, today is marked, and each
 * day shows dots for its events — the website shows full event blocks
 * in each cell, which cannot fit a phone-width cell, so dots plus the
 * day detail below carry the same information.
 */
@Composable
private fun MonthGridView(
    events: Map<String, List<CalendarEvent>>,
    monthCursor: LocalDate,
    selectedDay: LocalDate,
    dragTargetDay: LocalDate?,
    onCellBounds: (LocalDate, Rect) -> Unit,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSelectDay: (LocalDate) -> Unit,
) {
    val today = perthToday()
    val weeks = monthGrid(monthCursor.year, monthCursor.monthValue)
    SiteCard {
        SiteCardInner {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onPrevMonth) { Text("←", color = SiteBlue, fontSize = 18.sp) }
                Text(monthCursor.format(monthFormat), fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp, fontFamily = FontFamily.Serif)
                TextButton(onClick = onNextMonth) { Text("→", color = SiteBlue, fontSize = 18.sp) }
            }
            Row(Modifier.fillMaxWidth()) {
                for (dow in listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")) {
                    Text(
                        dow,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        color = SiteSectionGold,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            for (week in weeks) {
                Row(Modifier.fillMaxWidth()) {
                    for (cell in week) {
                        val dayEvents = events[cell.date.toString()].orEmpty()
                        val isToday = cell.date == today
                        val isSelected = cell.date == selectedDay
                        // The site's .day.drag-over: pale blue fill + blue outline.
                        val isDropTarget = cell.date == dragTargetDay
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .padding(2.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    when {
                                        isDropTarget -> SiteBlue.copy(alpha = 0.18f)
                                        isSelected -> SiteBlue
                                        isToday -> SiteWash
                                        else -> Color.Transparent
                                    },
                                )
                                .then(
                                    when {
                                        isDropTarget -> Modifier.border(2.dp, SiteBlue, RoundedCornerShape(10.dp))
                                        isToday && !isSelected -> Modifier.border(1.dp, SiteSectionGold, RoundedCornerShape(10.dp))
                                        else -> Modifier
                                    },
                                )
                                .onGloballyPositioned { coords ->
                                    // Only in-month days are drop targets,
                                    // like the site's pad cells (no listener).
                                    if (cell.inMonth) onCellBounds(cell.date, coords.boundsInRoot())
                                }
                                .clickable { onSelectDay(cell.date) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    cell.date.dayOfMonth.toString(),
                                    color = when {
                                        isSelected -> Color.White
                                        !cell.inMonth -> Color(0xFFB9CBD6)
                                        else -> SiteNavyHeading
                                    },
                                    fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 14.sp,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    // Up to 3 dots: WhatsApp calls gold, the rest blue.
                                    dayEvents.take(3).forEach { ev ->
                                        Box(
                                            Modifier.size(5.dp).background(
                                                if (ev.kind == "whatsapp-call") SiteSectionGold else SiteBlue,
                                                CircleShape,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (selectedDay == today) {
                Text("Today", color = SiteMuted, fontSize = 13.sp)
            }
        }
    }
}

/** One day's events, sorted by start time (stored index kept for edits). */
@Composable
private fun DayEventsCard(
    day: LocalDate,
    list: List<CalendarEvent>,
    onEdit: (Int, CalendarEvent) -> Unit,
    onAdd: (() -> Unit)?,
    onDragStart: ((Offset, LocalDate, Int, CalendarEvent) -> Unit)? = null,
    onDragMove: ((Offset) -> Unit)? = null,
    onDragEnd: (() -> Unit)? = null,
) {
    SiteCard {
        SiteCardInner {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(day.format(dayFormat), fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 16.sp)
                if (onAdd != null) {
                    TextButton(onClick = onAdd) { Text("+ Add", color = SiteBlue) }
                }
            }
            if (list.isEmpty()) {
                Text("Nothing on this day.", color = SiteMuted)
            } else {
                if (onDragStart != null && list.any { dragMoveAllowed(it) }) {
                    Text(
                        "Long-press an event, then drag it onto another day to move it.",
                        color = SiteMuted,
                        fontSize = 13.sp,
                    )
                }
                // Displayed by start time, but the index passed to the
                // server is the position in the stored list.
                for ((index, ev) in list.withIndex().sortedBy { it.value.startTime }) {
                    EventRow(
                        day = day,
                        index = index,
                        ev = ev,
                        onEdit = onEdit,
                        onDragStart = onDragStart,
                        onDragMove = onDragMove,
                        onDragEnd = onDragEnd,
                    )
                }
            }
        }
    }
}

/**
 * One event row. A tap edits (as before); a long-press picks the event
 * up for a drag-to-move, exactly like the site's draggable event
 * blocks. Only real stored events drag — yearly specials and quiet
 * days never appear here as draggable rows (dragMoveAllowed), and
 * neither do events without a server id.
 */
@Composable
private fun EventRow(
    day: LocalDate,
    index: Int,
    ev: CalendarEvent,
    onEdit: (Int, CalendarEvent) -> Unit,
    onDragStart: ((Offset, LocalDate, Int, CalendarEvent) -> Unit)?,
    onDragMove: ((Offset) -> Unit)?,
    onDragEnd: (() -> Unit)?,
) {
    var rowRect by remember { mutableStateOf(Rect.Zero) }
    val draggable = onDragStart != null && dragMoveAllowed(ev)
    val who = when (ev.forPerson) {
        "Luke", "Charlotte" -> " · ${ev.forPerson} only"
        else -> ""
    }
    val editable = ev.id != null && !ev.specialDate && !ev.quietDay
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
            .onGloballyPositioned { rowRect = it.boundsInRoot() }
            .then(
                if (draggable) {
                    Modifier.pointerInput(ev.id) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { press ->
                                onDragStart(rowRect.topLeft + press, day, index, ev)
                            },
                            onDrag = { _, amount -> onDragMove?.invoke(amount) },
                            onDragEnd = { onDragEnd?.invoke() },
                            onDragCancel = { onDragEnd?.invoke() },
                        )
                    }
                } else Modifier,
            )
            .then(
                if (editable) Modifier.clickable { onEdit(index, ev) } else Modifier,
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        if (draggable) {
            Text("⋮⋮", color = SiteMuted, fontSize = 14.sp, modifier = Modifier.padding(end = 6.dp, top = 2.dp))
        }
        Column(Modifier.weight(1f)) {
            val title = if (ev.kind == "whatsapp-call") "📞 ${ev.title.ifBlank { "WhatsApp call" }}" else ev.title.ifBlank { "Something" }
            Text(title, color = SiteNavyHeading, fontWeight = FontWeight.Medium)
            val meta = buildString {
                append(formatEventTime(ev, day))
                append(who)
                if (ev.quietDay) append(" · Quiet day 🤍")
            }
            Text(meta, color = SiteMuted, fontSize = 13.sp)
        }
    }
}

/** The event currently being dragged to another day. */
private data class DraggedEvent(
    val dateKey: String,
    val index: Int, // position in the source day's stored list
    val event: CalendarEvent,
)

/**
 * Log a WhatsApp call (calendar.html tool card). The website cannot read
 * WhatsApp call history automatically — a call is logged by hand after
 * it happens, as a normal calendar event with kind "whatsapp-call".
 */
@Composable
private fun WhatsAppCallCard(
    repository: CharlotteRepository,
    events: Map<String, List<CalendarEvent>>,
    user: String,
    onSaved: (Map<String, List<CalendarEvent>>) -> Unit,
    onError: (String) -> Unit,
) {
    var date by remember { mutableStateOf(perthDateKey(perthToday())) }
    var time by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("voice") }
    var duration by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // Recent calls, newest first — the website shows the last 8.
    val calls = events.entries.flatMap { (dateKey, list) ->
        list.filter { it.kind == "whatsapp-call" }.map { dateKey to it }
    }.sortedByDescending { (dateKey, ev) -> dateKey + ev.startTime }.take(8)

    SiteCard {
        SiteCardInner {
            Text("Log a WhatsApp call", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp)
            Text("Add a call here after it happens. Our website can't automatically read personal WhatsApp call history.", color = SiteMuted, fontSize = 14.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = date,
                    onValueChange = { date = it },
                    label = { Text("Day (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = time,
                    onValueChange = { time = it },
                    label = { Text("Time (HH:MM)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = type == "voice",
                    onClick = { type = "voice" },
                    label = { Text("Voice call") },
                    colors = monthChipColors(),
                )
                FilterChip(
                    selected = type == "video",
                    onClick = { type = "video" },
                    label = { Text("Video call") },
                    colors = monthChipColors(),
                )
                OutlinedTextField(
                    value = duration,
                    onValueChange = { duration = it },
                    label = { Text("Minutes (optional)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Button(
                onClick = {
                    val dateKey = runCatching { LocalDate.parse(date.trim()).toString() }.getOrNull()
                    val minutes = duration.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
                    if (dateKey == null || (duration.isNotBlank() && (minutes == null || minutes < 1 || minutes > 1440))) {
                        formError = "Choose a valid day and call duration."
                        return@Button
                    }
                    formError = null
                    busy = true
                    scope.launch {
                        repository.addCalendarEvent(dateKey, calendarCallBody(type, time, minutes, user))
                            .onSuccess {
                                onSaved(it.events)
                                duration = ""
                                time = ""
                            }
                            .onFailure { onError(it.message ?: "Could not save that call.") }
                        busy = false
                    }
                },
                enabled = !busy,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
            ) { Text(if (busy) "Saving…" else "Save call") }
            if (formError != null) Text(formError!!, color = MaterialTheme.colorScheme.error)
            if (calls.isEmpty()) {
                Text("No calls logged yet.", color = SiteMuted, fontSize = 13.sp)
            } else {
                calls.forEach { (dateKey, ev) ->
                    val day = runCatching { LocalDate.parse(dateKey) }.getOrNull() ?: perthToday()
                    Text(
                        buildString {
                            append(dateKey)
                            append(" · ${ev.callType ?: "voice"}")
                            if (ev.startTime.isNotBlank()) append(" · ${formatEventTime(ev, day)}")
                            if (ev.durationMinutes != null) append(" · ${ev.durationMinutes} min")
                            append(" · ${ev.author.ifBlank { "Us" }}")
                        },
                        color = SiteMuted, fontSize = 13.sp,
                    )
                }
            }
        }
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
@OptIn(ExperimentalLayoutApi::class)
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
