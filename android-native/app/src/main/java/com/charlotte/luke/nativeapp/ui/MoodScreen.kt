package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.CustomMood
import com.charlotte.luke.nativeapp.data.MOOD_ROOM_SESSION_DATE
import com.charlotte.luke.nativeapp.data.MoodEntry
import com.charlotte.luke.nativeapp.data.QuestionRoomSocket
import com.charlotte.luke.nativeapp.data.SessionStore
import com.charlotte.luke.nativeapp.logic.monthGrid
import com.charlotte.luke.nativeapp.logic.moodStats
import com.charlotte.luke.nativeapp.logic.moodTrend
import com.charlotte.luke.nativeapp.logic.perthDateKey
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import com.charlotte.luke.nativeapp.ui.theme.SiteSectionGold
import com.charlotte.luke.nativeapp.ui.theme.SiteWash
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val BUILT_IN_MOODS = listOf(
    "🥰" to "Loved", "😊" to "Happy", "😌" to "Calm", "😴" to "Tired",
    "🤔" to "Unsure", "😰" to "Stressed", "😔" to "Low", "😢" to "Sad",
    "😟" to "Anxious", "😡" to "Angry", "😞" to "Depressed",
    "😐" to "Numb", "😵" to "Overwhelmed",
)

@Composable
fun MoodScreen(repository: CharlotteRepository, user: String) {
    val context = LocalContext.current
    val other = if (user == "Luke") "Charlotte" else "Luke"
    var viewing by remember { mutableStateOf(user) }
    var date by remember { mutableStateOf(perthToday()) }
    var calMonth by remember { mutableStateOf(perthToday().withDayOfMonth(1)) }
    var entries by remember { mutableStateOf<Map<String, Map<String, List<MoodEntry>>>>(emptyMap()) }
    var customs by remember { mutableStateOf<List<CustomMood>>(emptyList()) }
    var selected by remember { mutableStateOf<String?>(null) }
    var intensity by remember { mutableStateOf(3f) }
    var note by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var newEmoji by remember { mutableStateOf("") }
    var newName by remember { mutableStateOf("") }
    var liveStatus by remember { mutableStateOf("Connecting to live moods…") }
    var connectKey by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val dateKey = perthDateKey(date)
    // Writes waiting in the offline outbox (MoodWriteResult.queued).
    val pendingCount by repository.offlinePendingCount.collectAsState()

    fun load() {
        loading = true
        scope.launch {
            // Flush anything queued while offline first, then fetch.
            repository.syncOfflineQueue()
            repository.moodEntries(viewing).onSuccess { entries = it }.onFailure {
                // Offline: show the last saved moods instead of an empty screen.
                repository.cachedMoodEntries()?.let { cached ->
                    entries = cached
                    status = "You're offline — showing the last saved moods."
                } ?: run { status = "Could not load moods." }
            }
            repository.customMoods().onSuccess { customs = it }
            loading = false
        }
    }

    // A live update from the other person's phone: reload both
    // people's entries (moodEntries answers with the whole household)
    // and the custom moods, without flashing the loading spinner or
    // touching the half-filled log form below.
    fun refreshLive() {
        scope.launch {
            repository.moodEntries(user).onSuccess { entries = it }
            repository.customMoods().onSuccess { customs = it }
        }
    }

    // Live sync (mood.html): the site opens a socket to room
    // 2000-01-07, pings every 20s, and reloads on {type: "refresh"} —
    // the worker broadcasts that to every socket when a mood is saved
    // or deleted, so the other person's mood shows up on its own.
    // The room's presence state is ignored; only question night uses it.
    val socket = remember {
        QuestionRoomSocket(
            sessionStore = SessionStore(context),
            onState = { _, _, _ -> },
            onRefresh = { refreshLive() },
            onStatus = { value -> scope.launch { liveStatus = value } },
        )
    }
    LaunchedEffect(connectKey) {
        socket.close()
        // connect() never throws (it guards itself), but a failure
        // here must still never crash the screen.
        try {
            socket.connect(user, MOOD_ROOM_SESSION_DATE, fresh = connectKey == 0)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            liveStatus = "Couldn't reach the live room."
        }
        while (true) {
            delay(20_000)
            socket.sendPing()
        }
    }
    DisposableEffect(Unit) {
        onDispose { socket.close() }
    }
    LaunchedEffect(liveStatus) {
        if (liveStatus.contains("Reconnecting")) {
            delay(3_000)
            connectKey += 1
        }
    }

    LaunchedEffect(viewing, date) { load() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Mood tracker", fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text("How are we feeling today?", color = SiteMuted)
            Text(liveStatus, color = SiteMuted, fontSize = 13.sp)
            if (pendingCount > 0) Text(
                "$pendingCount change${if (pendingCount == 1) "" else "s"} waiting to sync",
                color = SiteSectionGold, fontSize = 13.sp,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = viewing == user, onClick = { viewing = user }, label = { Text(user) }, colors = chipColors())
                FilterChip(selected = viewing == other, onClick = { viewing = other }, label = { Text(other) }, colors = chipColors())
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { date = date.minusDays(1) }) { Text("← Prev", color = SiteBlue) }
                Text(dateKey, fontWeight = FontWeight.SemiBold, color = SiteNavyHeading)
                TextButton(onClick = { date = date.plusDays(1) }) { Text("Next →", color = SiteBlue) }
            }
            TextButton(onClick = { date = perthToday() }) { Text("Back to today", color = SiteMuted) }
        }

        if (loading) {
            item { CircularProgressIndicator(color = SiteBlue) }
        } else {
            val todays = entries[viewing]?.get(dateKey).orEmpty()
            item {
                SiteSectionTitle(
                    if (date == perthToday()) "Today's entries"
                    else "Entries for ${date.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH))}",
                )
            }
            if (todays.isEmpty()) {
                item { SiteCard { SiteCardInner { Text("No moods logged this day.", color = SiteMuted) } } }
            } else {
                items(todays) { entry ->
                    SiteCard {
                        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${entry.mood} ${moodLabel(entry.mood, customs)} · intensity ${entry.intensity}",
                                    fontSize = 18.sp, color = SiteNavyHeading,
                                )
                                if (entry.note.isNotBlank()) Text(entry.note, color = SiteMuted, fontSize = 13.sp)
                            }
                            if (viewing == user && entry.id.isNotBlank()) {
                                TextButton(onClick = {
                                    scope.launch {
                                        repository.deleteMood(user, dateKey, entry.id)
                                            .onSuccess { result ->
                                                entries = result.entries
                                                if (result.queued) status = "Deleted — will sync when you're back online."
                                            }
                                            .onFailure { status = "Could not delete that mood." }
                                    }
                                }) { Text("Delete", color = Color(0xFFA1443A)) }
                            }
                        }
                    }
                }
            }
        }

        if (viewing == user) {
            item {
                SiteSectionTitle("Log a mood")
                SiteCard {
                    SiteCardInner {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 72.dp),
                            modifier = Modifier.height(260.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(BUILT_IN_MOODS) { (emoji, label) ->
                                val isSelected = selected == emoji
                                OutlinedButton(
                                    onClick = { selected = emoji },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = if (isSelected) SiteWash else Color.White,
                                    ),
                                    border = androidx.compose.foundation.BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) SiteBlue else Color(0xFFD8E3EA)),
                                ) { Text("$emoji\n$label", fontSize = 12.sp, lineHeight = 14.sp, color = SiteNavyHeading) }
                            }
                            items(customs) { custom ->
                                val isSelected = selected == custom.emoji
                                OutlinedButton(onClick = { selected = custom.emoji }, shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = if (isSelected) SiteWash else Color.White)) {
                                    Text("${custom.emoji}\n${custom.name}", fontSize = 12.sp, lineHeight = 14.sp, color = SiteNavyHeading)
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("Intensity: ${intensity.toInt()}", color = SiteNavyHeading, fontWeight = FontWeight.SemiBold)
                        Slider(value = intensity, onValueChange = { intensity = it }, valueRange = 1f..5f, steps = 3,
                            colors = SliderDefaults.colors(thumbColor = SiteBlue, activeTrackColor = SiteBlue))
                        OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note (optional)") }, modifier = Modifier.fillMaxWidth(),
                            colors = moodFieldColors(), shape = RoundedCornerShape(12.dp))
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                val mood = selected ?: return@Button
                                scope.launch {
                                    repository.saveMood(user, dateKey, mood, intensity.toInt(), note.trim())
                                        .onSuccess { result ->
                                            entries = result.entries
                                            status = if (result.queued) "Saved — will sync when you're back online." else "Mood added."
                                            selected = null; note = ""
                                        }
                                        .onFailure { status = "Could not save that mood." }
                                }
                            },
                            enabled = selected != null,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                        ) { Text("Save mood") }
                        if (status != null) Text(status!!, color = SiteMuted)
                    }
                }
            }

            item {
                SiteSectionTitle("Add a custom mood")
                SiteCard {
                    SiteCardInner {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = newEmoji, onValueChange = { newEmoji = it }, label = { Text("Emoji") }, singleLine = true, modifier = Modifier.weight(1f), colors = moodFieldColors(), shape = RoundedCornerShape(12.dp))
                            OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.weight(2f), colors = moodFieldColors(), shape = RoundedCornerShape(12.dp))
                        }
                        Button(
                            onClick = {
                                scope.launch {
                                    repository.addCustomMood(newEmoji.trim(), newName.trim())
                                        .onSuccess { customs = it; newEmoji = ""; newName = "" }
                                        .onFailure { status = "Could not add that mood." }
                                }
                            },
                            enabled = newEmoji.isNotBlank() && newName.isNotBlank(),
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                        ) { Text("Add it") }
                        customs.filter { it.author == user }.forEach { custom ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("${custom.emoji} ${custom.name}", color = SiteNavyHeading)
                                TextButton(onClick = { scope.launch { repository.deleteCustomMood(custom.id).onSuccess { customs = it } } }) { Text("Remove", color = Color(0xFFA1443A)) }
                            }
                        }
                    }
                }
            }
        }

        // Mood calendar, stats, partner check-in and 30-day trend
        // (mood.html). These read both people's entries, whatever the
        // viewing toggle above is set to.
        if (!loading) {
            val mine = entries[user].orEmpty()
            val theirs = entries[other].orEmpty()
            item {
                SiteSectionTitle("Mood calendar")
                MoodCalendarCard(
                    entriesMine = mine,
                    entriesTheirs = theirs,
                    month = calMonth,
                    onPrevMonth = { calMonth = calMonth.minusMonths(1) },
                    onNextMonth = { calMonth = calMonth.plusMonths(1) },
                    onOpenDay = { dayKey ->
                        // Like mood.html's openDay: jump the log form to
                        // that day and prefill the latest entry.
                        date = runCatching { LocalDate.parse(dayKey) }.getOrNull() ?: date
                        val latest = mine[dayKey]?.lastOrNull()
                        if (latest != null) {
                            selected = latest.mood
                            intensity = latest.intensity.toFloat()
                            note = latest.note
                        } else {
                            selected = null
                            intensity = 3f
                            note = ""
                        }
                    },
                )
            }
            item {
                SiteSectionTitle("This month")
                MoodStatsCard(myEntries = mine)
            }
            item {
                SiteSectionTitle("Partner check-in")
                PartnerCheckCard(
                    user = user,
                    other = other,
                    myToday = mine[perthDateKey(perthToday())].orEmpty(),
                    theirEntries = theirs,
                    labelFor = { emoji -> moodLabel(emoji, customs) },
                )
            }
            item {
                SiteSectionTitle("30-day trend")
                MoodTrendCard(myEntries = mine, customs = customs)
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

/** Label for a mood emoji: built-ins first, then custom moods. */
private fun moodLabel(emoji: String, customs: List<CustomMood>): String {
    BUILT_IN_MOODS.firstOrNull { it.first == emoji }?.let { return it.second }
    customs.firstOrNull { it.emoji == emoji }?.let { return it.name }
    return ""
}

@Composable
private fun chipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = SiteBlue,
    selectedLabelColor = Color.White,
    containerColor = Color.White,
    labelColor = SiteNavyHeading,
)

@Composable
private fun moodFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = SiteBlue,
    unfocusedBorderColor = Color(0xFFC3D1DA),
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White,
)

private val moodMonthFormat = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

/**
 * The month calendar (mood.html renderCalendar): one cell per day, with
 * my moods and my partner's moods side by side (mine first, then
 * theirs — a '·' when only they logged). Tapping a day with moods
 * opens it in the log form above.
 */
@Composable
private fun MoodCalendarCard(
    entriesMine: Map<String, List<MoodEntry>>,
    entriesTheirs: Map<String, List<MoodEntry>>,
    month: LocalDate,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onOpenDay: (String) -> Unit,
) {
    val todayKey = perthDateKey(perthToday())
    val weeks = monthGrid(month.year, month.monthValue)
    SiteCard {
        SiteCardInner {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onPrevMonth) { Text("←", color = SiteBlue, fontSize = 18.sp) }
                Text(
                    month.format(moodMonthFormat),
                    fontWeight = FontWeight.Bold,
                    color = SiteNavyHeading,
                    fontSize = 18.sp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                )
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
                        val dateKey = cell.date.toString()
                        val mine = entriesMine[dateKey].orEmpty()
                        val theirs = entriesTheirs[dateKey].orEmpty()
                        val hasMoods = mine.isNotEmpty() || theirs.isNotEmpty()
                        val mineStr = mine.joinToString("") { it.mood }
                        val theirsStr = theirs.joinToString("") { it.mood }
                        val moodsText = (mineStr.ifBlank { "·" }) + if (theirsStr.isNotBlank()) " $theirsStr" else ""
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(62.dp)
                                .padding(2.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFFEFF5F8))
                                .then(
                                    if (dateKey == todayKey) Modifier.border(1.dp, SiteSectionGold, RoundedCornerShape(12.dp))
                                    else Modifier,
                                )
                                .then(if (hasMoods) Modifier.clickable { onOpenDay(dateKey) } else Modifier),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(cell.date.dayOfMonth.toString(), color = Color(0xFF7891A1), fontSize = 11.sp)
                                if (hasMoods) {
                                    Text(moodsText, fontSize = 16.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** "This month" stats (mood.html renderStats). */
@Composable
private fun MoodStatsCard(myEntries: Map<String, List<MoodEntry>>) {
    val stats = moodStats(myEntries, perthToday())
    SiteCard {
        SiteCardInner {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MoodStatBox("${stats.loggedDays}", "logged this month", Modifier.weight(1f))
                    MoodStatBox("${stats.streak}", "day streak", Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MoodStatBox(stats.topMood ?: "—", "most common", Modifier.weight(1f))
                    MoodStatBox(stats.avgIntensity, "avg. intensity", Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun MoodStatBox(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFFEDF6FB))
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = SiteNavyHeading)
        Text(label, color = SiteMuted, fontSize = 12.sp)
    }
}

/** Partner check-in (mood.html renderPartner). */
@Composable
private fun PartnerCheckCard(
    user: String,
    other: String,
    myToday: List<MoodEntry>,
    theirEntries: Map<String, List<MoodEntry>>,
    labelFor: (String) -> String,
) {
    val latest = theirEntries.entries.sortedByDescending { it.key }.firstOrNull()
    SiteCard {
        SiteCardInner {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color(0xFFEFF7FB)).padding(12.dp),
                ) {
                    Text("You today", fontWeight = FontWeight.Bold, color = SiteNavyHeading)
                    val last = myToday.lastOrNull()
                    Text(
                        if (last != null) "${last.mood} · ${labelFor(last.mood)} · intensity ${last.intensity} (${myToday.size})"
                        else "Not logged yet",
                        color = SiteMuted, fontSize = 14.sp,
                    )
                }
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color(0xFFEFF7FB)).padding(12.dp),
                ) {
                    Text(other, fontWeight = FontWeight.Bold, color = SiteNavyHeading)
                    val lastEntry = latest?.value?.lastOrNull()
                    Text(
                        if (lastEntry != null && latest != null) {
                            "${lastEntry.mood} · ${labelFor(lastEntry.mood)} · ${latest.key} (${latest.value.size})"
                        } else "Not logged yet",
                        color = SiteMuted, fontSize = 14.sp,
                    )
                }
            }
        }
    }
}

/** 30-day trend (mood.html renderTrend): top 6 moods with bars. */
@Composable
private fun MoodTrendCard(myEntries: Map<String, List<MoodEntry>>, customs: List<CustomMood>) {
    val trend = moodTrend(myEntries, perthToday())
    val max = trend.maxOfOrNull { it.count } ?: 1
    SiteCard {
        SiteCardInner {
            if (trend.isEmpty()) {
                Text("Your 30-day trend will appear after a few check-ins.", color = SiteMuted)
            } else {
                trend.forEach { row ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("${row.mood} ${moodLabel(row.mood, customs)}", fontSize = 13.sp, color = SiteNavyHeading, modifier = Modifier.width(90.dp))
                        LinearProgressIndicator(
                            progress = { row.count.toFloat() / max.toFloat() },
                            modifier = Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(999.dp)),
                            color = Color(0xFF73ADD2),
                            trackColor = Color(0xFFDFEDF5),
                        )
                        Text("${row.count}", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
