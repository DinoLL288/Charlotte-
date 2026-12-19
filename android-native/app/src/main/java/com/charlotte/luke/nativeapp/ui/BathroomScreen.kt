package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.charlotte.luke.nativeapp.data.BATHROOM_ROOM_SESSION_DATE
import com.charlotte.luke.nativeapp.data.BathroomResponse
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.QuestionRoomSocket
import com.charlotte.luke.nativeapp.data.SessionStore
import com.charlotte.luke.nativeapp.logic.PERTH
import com.charlotte.luke.nativeapp.logic.bathroomDayKey
import com.charlotte.luke.nativeapp.logic.bathroomDayLabel
import com.charlotte.luke.nativeapp.logic.bathroomLeaderboardCounts
import com.charlotte.luke.nativeapp.logic.bathroomLeaderboardLabel
import com.charlotte.luke.nativeapp.logic.buildBathroomBreaks
import com.charlotte.luke.nativeapp.logic.formatEntryDateTime
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Bathroom tracker (bathroom.html + assets/js/bathroom.js +
 * question-room-worker getBathroomData).
 *
 * Each of us flips our own check-in — "I'm going now" / "I'm back" —
 * and the other person's card only ever says they update their own.
 * Breaks pair a start with the next return, the leaderboard counts
 * starts per day / month / year / all time, and the history groups
 * breaks by day. Past breaks can be added later with both times.
 * Live updates run over the question-room WebSocket, like the site
 * (bathroom.js): the screen joins room 2000-01-01, pings every 25s,
 * and reloads whenever a {type: "bathroom"} message arrives — the
 * worker broadcasts one to every socket when either of us flips a
 * check-in or adds a break from earlier. The manual Refresh button
 * stays as a fallback.
 */
@Composable
fun BathroomScreen(repository: CharlotteRepository, user: String) {
    val context = LocalContext.current
    val today = perthToday()
    var data by remember { mutableStateOf<BathroomResponse?>(null) }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var liveStatus by remember { mutableStateOf("Connecting to live check-ins…") }
    var connectKey by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var period by remember { mutableStateOf("month") }
    var avatars by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var laterStart by remember { mutableStateOf("") }
    var laterReturn by remember { mutableStateOf("") }
    var laterStatus by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    // Writes waiting in the offline outbox (BathroomWriteResult.queued).
    val pendingCount by repository.offlinePendingCount.collectAsState()

    fun fallbackAvatar(name: String) =
        "https://ui-avatars.com/api/?name=$name&background=e8f6ff&color=2873a6&size=128"

    fun loadAvatars() {
        scope.launch {
            try {
                val found = mutableMapOf<String, String>()
                for (name in listOf("Charlotte", "Luke")) {
                    repository.profileAvatarUrl(name).onSuccess { url ->
                        if (!url.isNullOrBlank()) found[name] = url
                    }
                }
                if (found.isNotEmpty()) avatars = avatars + found
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Avatars are decoration; a failure leaves the
                // initials fallback in place.
            }
        }
    }

    fun load() {
        loading = true
        scope.launch {
            try {
                // Flush anything queued while offline first, then fetch.
                repository.syncOfflineQueue()
                repository.bathroom()
                    .onSuccess { data = it; status = null }
                    .onFailure {
                        // Offline: show the last saved check-ins instead of an empty screen.
                        repository.cachedBathroom()?.let { cached ->
                            data = cached
                            status = "You're offline — showing the last saved check-ins."
                        } ?: run { status = "Could not load our check-ins" }
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // An unexpected throw (e.g. the flush failing oddly)
                // must not leave the spinner up forever: fall back
                // to the last saved check-ins like the offline path.
                repository.cachedBathroom()?.let { cached ->
                    data = cached
                    status = "You're offline — showing the last saved check-ins."
                } ?: run { status = "Could not load our check-ins" }
            } finally {
                loading = false
            }
        }
    }

    // A live update from the other person's phone. The message itself
    // carries the new status, stats and event, but refetching keeps one
    // code path with the REST shape — the server's record is the truth,
    // and the reload is one small GET with no loading spinner.
    fun reloadLive() {
        scope.launch {
            try {
                repository.bathroom()
                    .onSuccess { data = it }
                    .onFailure { /* keep the last good check-ins; the next live event retries */ }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep the last good check-ins; the next live event retries.
            }
        }
    }

    // Live sync (bathroom.js): the site opens a socket to room
    // 2000-01-01, pings every 25s, and merges every {type:
    // "bathroom"} message — the worker broadcasts one to every socket
    // when a check-in flips or a break is added from earlier. The
    // room's presence state and generic "refresh" messages are ignored
    // here, like on the site.
    val socket = remember {
        QuestionRoomSocket(
            sessionStore = SessionStore(context),
            onState = { _, _, _ -> },
            onRefresh = { },
            onStatus = { value -> scope.launch { liveStatus = value } },
            onBathroom = { reloadLive() },
        )
    }
    LaunchedEffect(connectKey) {
        socket.close()
        // connect() never throws (it guards itself), but a failure
        // here must still never crash the screen: say the room is
        // unreachable and let the ping loop carry on.
        try {
            socket.connect(user, BATHROOM_ROOM_SESSION_DATE, fresh = connectKey == 0)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            liveStatus = "Couldn't reach the live room."
        }
        while (true) {
            delay(25_000)
            socket.sendPing()
        }
    }
    DisposableEffect(Unit) {
        onDispose { socket.close() }
    }
    LaunchedEffect(liveStatus) {
        if (liveStatus.contains("Reconnecting")) {
            delay(2_500)
            connectKey += 1
        }
    }

    LaunchedEffect(Unit) {
        loadAvatars()
        load()
    }

    fun saveCheckIn(active: Boolean) {
        busy = true
        status = null
        scope.launch {
            try {
                repository.saveBathroomCheckIn(active)
                    .onSuccess { result ->
                        data = result.data
                        status = when {
                            result.queued -> "Saved — will sync when you're back online."
                            active -> "Our bathroom check-in is saved."
                            else -> "We’re back together. Return recorded."
                        }
                    }
                    .onFailure { status = it.message ?: "Could not save our check-in" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = e.message ?: "Could not save our check-in"
            } finally {
                busy = false
            }
        }
    }

    fun saveLater() {
        if (!listOf("Charlotte", "Luke").contains(user)) {
            laterStatus = "Choose your own profile before saving a check-in."
            return
        }
        val leftAt = parseLocalDateTime(laterStart)
        if (leftAt == null) { laterStatus = "Choose when we stepped away."; return }
        val returnedAt = if (laterReturn.isBlank()) null else parseLocalDateTime(laterReturn)
        if (laterReturn.isNotBlank() && returnedAt == null) { laterStatus = "The return time doesn't look right — use a time like 2026-12-03T14:45."; return }
        if (returnedAt != null && !returnedAt.isAfter(leftAt)) {
            laterStatus = "The return time needs to be after the leaving time."
            return
        }
        busy = true
        laterStatus = "Saving our earlier check-in…"
        scope.launch {
            try {
                repository.addBathroomHistorySession(leftAt.toString(), returnedAt?.toString())
                    .onSuccess {
                        data = it
                        laterStatus = if (returnedAt != null) "Both times were added to our break history."
                        else "Leaving time added. We can record the return later."
                        laterStart = ""
                        laterReturn = ""
                    }
                    .onFailure { laterStatus = it.message ?: "Could not save our check-in." }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                laterStatus = e.message ?: "Could not save our check-in."
            } finally {
                busy = false
            }
        }
    }

    // Breaks, counts and day groups are pure work over the fetched
    // data: remember them so a recomposition (a ticking clock, a
    // status line) doesn't rebuild the whole history each time.
    val breaks = remember(data) {
        data?.let {
            buildBathroomBreaks(it.events.map { e ->
                com.charlotte.luke.nativeapp.logic.BathroomEvent(e.id, e.user, e.action, e.at, e.addedLater)
            })
        } ?: emptyList()
    }
    val counts = remember(data, period, today) {
        data?.let { bathroomLeaderboardCounts(it.stats.daily, it.stats.allTime, period, today) }
            ?: mapOf("Charlotte" to 0, "Luke" to 0)
    }
    val max = counts.values.maxOrNull() ?: 0
    val tied = counts["Charlotte"] == counts["Luke"]
    val ranking = listOf("Charlotte", "Luke").sortedWith(
        compareByDescending<String> { counts[it] ?: 0 }.thenBy { listOf("Charlotte", "Luke").indexOf(it) }
    )
    val groups = remember(breaks) { breaks.groupBy { bathroomDayKey(it.startAt ?: it.endAt ?: "") } }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Bathroom tracker", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text("One tap when we step away, one tap when we’re back.", color = SiteMuted)
            Text(liveStatus, color = SiteMuted, fontSize = 13.sp)
            if (pendingCount > 0) Text(
                "$pendingCount change${if (pendingCount == 1) "" else "s"} waiting to sync",
                color = SiteMuted, fontSize = 13.sp,
            )
            if (status != null) Text(status!!, color = SiteNavyHeading)
            TextButton(onClick = ::load) { Text("Refresh", color = SiteBlue) }
        }
        if (loading) {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = SiteBlue)
                }
            }
        } else if (data != null) {
            val d = data!!
            for (name in listOf("Charlotte", "Luke")) {
                val current = d.status[name]
                val active = current?.active == true
                val openBreak = breaks.firstOrNull { it.user == name && it.startAt != null && it.endAt == null && it.returnMissing }
                val detail = when {
                    active -> "Away since ${formatEntryDateTime(current?.startedAt ?: "")}."
                    openBreak != null -> "We haven’t recorded when $name got back from the ${formatEntryDateTime(openBreak.startAt ?: "")} break."
                    current?.returnedAt != null -> "Back since ${formatEntryDateTime(current.returnedAt)}."
                    else -> "Here with us. No break in progress."
                }
                item {
                    SiteCard {
                        SiteCardInner {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                AsyncImage(
                                    model = avatars[name] ?: fallbackAvatar(name),
                                    contentDescription = "$name’s profile photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(56.dp).clip(CircleShape),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(name, fontFamily = FontFamily.Serif, fontSize = 22.sp, color = SiteNavyHeading)
                                    Text(detail, color = SiteMuted, fontSize = 14.sp)
                                }
                            }
                            if (name != user) {
                                Text("$name updates this check-in", color = SiteMuted, fontSize = 13.sp)
                            } else if (active) {
                                Button(
                                    onClick = { saveCheckIn(false) }, enabled = !busy,
                                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                                    shape = RoundedCornerShape(999.dp),
                                ) { Text("I’m back") }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (openBreak != null) {
                                        Button(
                                            onClick = { saveCheckIn(false) }, enabled = !busy,
                                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEAF4FB), contentColor = SiteNavyHeading),
                                            shape = RoundedCornerShape(999.dp),
                                        ) { Text("I’m back now") }
                                    }
                                    Button(
                                        onClick = { saveCheckIn(true) }, enabled = !busy,
                                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                                        shape = RoundedCornerShape(999.dp),
                                    ) { Text("I’m going now") }
                                }
                            }
                        }
                    }
                }
            }

            item {
                SiteCard {
                    SiteCardInner {
                        Text("Leaderboard", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (p in listOf("day", "month", "year", "all")) {
                                Button(
                                    onClick = { period = p },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (period == p) SiteBlue else Color(0xFFEAF4FB),
                                        contentColor = if (period == p) Color.White else SiteNavyHeading,
                                    ),
                                    shape = RoundedCornerShape(999.dp),
                                ) { Text(bathroomLeaderboardLabel(p), fontSize = 13.sp) }
                            }
                        }
                        for ((index, name) in ranking.withIndex()) {
                            val count = counts[name] ?: 0
                            val pct = if (max > 0) count.toFloat() / max else 0f
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(if (tied) "↔" else "${index + 1}", fontWeight = FontWeight.Bold, color = SiteNavyHeading)
                                AsyncImage(
                                    model = avatars[name] ?: fallbackAvatar(name),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(32.dp).clip(CircleShape),
                                )
                                Column(Modifier.weight(1f)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(name, fontWeight = FontWeight.Bold, color = SiteNavyHeading)
                                        Text("$count ${if (count == 1) "break" else "breaks"}", color = SiteMuted, fontSize = 13.sp)
                                    }
                                    LinearProgressIndicator(
                                        progress = { pct },
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp)),
                                        color = if (!tied && index == 0 && count > 0) Color(0xFF7FB069) else SiteBlue,
                                        trackColor = Color(0xFFDBE8EF),
                                    )
                                }
                            }
                        }
                        val leadName = ranking[0]
                        val leadBy = kotlin.math.abs((counts["Charlotte"] ?: 0) - (counts["Luke"] ?: 0))
                        Text(
                            if (tied) "We’re tied${if (max > 0) "" else " so far"} · ${bathroomLeaderboardLabel(period)}"
                            else "$leadName is ahead by $leadBy ${if (leadBy == 1) "break" else "breaks"} · ${bathroomLeaderboardLabel(period)}",
                            color = SiteMuted, fontSize = 13.sp,
                        )
                        if (period == "all" && d.stats.baselineLimited) {
                            Text("All-time counts start from the last 250 breaks.", color = SiteMuted, fontSize = 13.sp)
                        }
                    }
                }
            }

            item {
                SiteCard {
                    SiteCardInner {
                        Text("Add a break from earlier", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                        Text("Times are in Perth time, like 2026-12-03T14:30.", color = SiteMuted, fontSize = 13.sp)
                        OutlinedTextField(
                            value = laterStart, onValueChange = { laterStart = it },
                            label = { Text("Stepped away at") }, singleLine = true,
                            placeholder = { Text("2026-12-03T14:30") },
                            modifier = Modifier.fillMaxWidth(),
                            colors = bathroomFieldColors(), shape = RoundedCornerShape(12.dp),
                        )
                        OutlinedTextField(
                            value = laterReturn, onValueChange = { laterReturn = it },
                            label = { Text("Back at (optional)") }, singleLine = true,
                            placeholder = { Text("2026-12-03T14:45") },
                            modifier = Modifier.fillMaxWidth(),
                            colors = bathroomFieldColors(), shape = RoundedCornerShape(12.dp),
                        )
                        Button(
                            onClick = ::saveLater, enabled = !busy,
                            colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                            shape = RoundedCornerShape(999.dp),
                        ) { Text("Save earlier check-in") }
                        if (laterStatus != null) Text(laterStatus!!, color = SiteMuted, fontSize = 13.sp)
                    }
                }
            }

            if (breaks.isEmpty()) {
                item { Text("Our check-in log is ready whenever we need it.", color = SiteMuted) }
            }
            for ((day, dayBreaks) in groups) {
                item {
                    Text(
                        "${bathroomDayLabel(day, today)} · ${dayBreaks.size} ${if (dayBreaks.size == 1) "break" else "breaks"}",
                        fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 16.sp,
                    )
                }
                for (item in dayBreaks) {
                    val name = item.user
                    val starting = item.startAt?.let { formatBathroomTime(it) } ?: ""
                    val ending = item.endAt?.let { formatBathroomTime(it) } ?: ""
                    val summary = if (item.startAt != null) "Stepped away at $starting" else "Return at $ending · start wasn’t logged"
                    val isCurrentOpen = d.status[name]?.active == true &&
                        item.startAt != null && item.endAt == null
                    val result = when {
                        item.endAt != null -> "Back at $ending"
                        isCurrentOpen -> "Break in progress"
                        item.returnMissing -> "Return not recorded"
                        else -> ""
                    }
                    val later = item.startAddedLater || item.endAddedLater
                    item {
                        SiteCard {
                            SiteCardInner {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    AsyncImage(
                                        model = avatars[name] ?: fallbackAvatar(name),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(40.dp).clip(CircleShape),
                                    )
                                    Column {
                                        Text("$name · $summary", color = SiteNavyHeading, fontWeight = FontWeight.Bold)
                                        Text(
                                            result + if (later) " · added later" else "",
                                            color = SiteMuted, fontSize = 13.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// "10:41 PM" in Perth time, like bathroom.js formatDate short style.
private fun formatBathroomTime(iso: String): String {
    val instant = runCatching { Instant.parse(iso) }.getOrNull() ?: return ""
    return instant.atZone(PERTH).format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))
}

// "2026-12-03T14:30" typed in Perth time -> Instant, or null.
private fun parseLocalDateTime(value: String): Instant? {
    val parsed = runCatching {
        LocalDateTime.parse(value.trim(), DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"))
    }.getOrNull() ?: return null
    return parsed.atZone(PERTH).toInstant()
}

@Composable
private fun bathroomFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = SiteBlue,
    unfocusedBorderColor = Color(0xFFC3D1DA),
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White,
)
