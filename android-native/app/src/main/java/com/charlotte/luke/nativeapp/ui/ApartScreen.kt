package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.charlotte.luke.nativeapp.data.ApartEntry
import com.charlotte.luke.nativeapp.data.ApartResponse
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.logic.ApartStatus
import com.charlotte.luke.nativeapp.logic.apartActiveDayCount
import com.charlotte.luke.nativeapp.logic.apartStatusLabel
import com.charlotte.luke.nativeapp.logic.apartStatusOf
import com.charlotte.luke.nativeapp.logic.formatLongDate
import com.charlotte.luke.nativeapp.logic.parseDateKey
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.logic.sortApartEntries
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.launch

/**
 * Quiet days (apart.html + functions/api/apart.js).
 * Some days need a little room. Mark them here so we both know, and
 * nobody takes it personally. A set of days has a first and last day
 * (both included), an optional note, and an author — only the person
 * who adds a set can remove it. The status card says whether quiet
 * days are on right now, with the day count, like the site.
 */
@Composable
fun ApartScreen(repository: CharlotteRepository, user: String) {
    val today = perthToday()
    val todayKey = today.toString()
    var data by remember { mutableStateOf(ApartResponse()) }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var from by remember { mutableStateOf(todayKey) }
    var until by remember { mutableStateOf(todayKey) }
    var note by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf<ApartEntry?>(null) }
    var avatars by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val scope = rememberCoroutineScope()

    fun fallbackAvatar(name: String) =
        "https://ui-avatars.com/api/?name=$name&background=e8f3fb&color=143f5f&size=96"

    fun loadAvatars(names: List<String>) {
        scope.launch {
            val found = mutableMapOf<String, String>()
            for (name in names.distinct()) {
                if (name.isBlank() || name == "Unknown") continue
                repository.profileAvatarUrl(name).onSuccess { url ->
                    if (!url.isNullOrBlank()) found[name] = url
                }
            }
            if (found.isNotEmpty()) avatars = avatars + found
        }
    }

    fun load() {
        loading = true
        scope.launch {
            repository.apart()
                .onSuccess {
                    data = it
                    status = null
                    loadAvatars(it.entries.map { e -> e.author })
                }
                .onFailure { status = "Quiet days could not load" }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    val ordered = sortApartEntries(
        data.entries,
        fromOf = { it.from },
        statusOf = { apartStatusOf(it.from, it.until, today) },
    )
    val active = ordered.firstOrNull { apartStatusOf(it.from, it.until, today) == ApartStatus.ACTIVE }
    val upcoming = ordered.firstOrNull { apartStatusOf(it.from, it.until, today) == ApartStatus.UPCOMING }

    fun save() {
        if (from.isBlank() || until.isBlank()) { status = "Pick both days first"; return }
        if (parseDateKey(from) == null || parseDateKey(until) == null) {
            status = "Use dates like 2026-12-03 (year-month-day)."
            return
        }
        if (until < from) { status = "The last day must be on or after the first"; return }
        busy = true
        status = "Saving…"
        scope.launch {
            repository.addApart(from, until, note.trim(), data.sha)
                .onSuccess {
                    data = it
                    note = ""
                    from = todayKey
                    until = todayKey
                    status = "Saved 🤍"
                    loadAvatars(listOf(user))
                }
                .onFailure { status = it.message ?: "Something went wrong" }
            busy = false
        }
    }

    fun longRange(entry: ApartEntry): String =
        if (entry.from == entry.until) formatLongDate(entry.from)
        else "${formatLongDate(entry.from)} – ${formatLongDate(entry.until)}"

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Quiet days", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text("Some days need a little room. Mark them here so we both know, and nobody takes it personally.", color = SiteMuted)
        }
        if (loading) {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = SiteBlue)
                }
            }
        } else {
            item {
                SiteCard {
                    SiteCardInner {
                        when {
                            active != null -> {
                                val (elapsed, total) = apartActiveDayCount(active.from, active.until, today)
                                Text("Quiet days are on", color = SiteSectionGoldText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "${active.author.ifBlank { "Someone" }} is taking a little space",
                                    fontFamily = FontFamily.Serif, fontSize = 24.sp, color = SiteNavyHeading,
                                )
                                Text("We’re taking a few quiet days until ${formatLongDate(active.until)}.", color = SiteMuted)
                                Text("Day $elapsed of $total · a little breathing room", color = SiteNavyHeading, fontWeight = FontWeight.Bold)
                            }
                            upcoming != null -> {
                                Text("Coming up", color = SiteSectionGoldText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text("Quiet days ahead", fontFamily = FontFamily.Serif, fontSize = 24.sp, color = SiteNavyHeading)
                                Text("${upcoming.author.ifBlank { "Someone" }}'s quiet days start ${formatLongDate(upcoming.from)}.", color = SiteMuted)
                            }
                            else -> {
                                Text("Right now", color = SiteSectionGoldText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    if (data.entries.isEmpty()) "No quiet days marked" else "No quiet days coming up",
                                    fontFamily = FontFamily.Serif, fontSize = 24.sp, color = SiteNavyHeading,
                                )
                                Text(
                                    if (data.entries.isEmpty()) "When one of us needs a little space, add the days below."
                                    else "Everything is back to normal.",
                                    color = SiteMuted,
                                )
                            }
                        }
                    }
                }
            }
            item {
                SiteCard {
                    SiteCardInner {
                        Text("Mark quiet days", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                        Text("Pick the first and last day. Both are included. Only the person who adds them can remove them.", color = SiteMuted, fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = from, onValueChange = { from = it },
                                label = { Text("First day") }, singleLine = true,
                                placeholder = { Text("2026-12-03") },
                                modifier = Modifier.weight(1f),
                                colors = apartFieldColors(), shape = RoundedCornerShape(12.dp),
                            )
                            OutlinedTextField(
                                value = until, onValueChange = { until = it },
                                label = { Text("Last day") }, singleLine = true,
                                placeholder = { Text("2026-12-03") },
                                modifier = Modifier.weight(1f),
                                colors = apartFieldColors(), shape = RoundedCornerShape(12.dp),
                            )
                        }
                        OutlinedTextField(
                            value = note, onValueChange = { note = it },
                            label = { Text("A note (optional)") }, singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = apartFieldColors(), shape = RoundedCornerShape(12.dp),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Button(
                                onClick = ::save, enabled = !busy,
                                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                                shape = RoundedCornerShape(999.dp),
                            ) { Text("Save quiet days") }
                            if (status != null) Text(status!!, color = SiteMuted, fontSize = 13.sp)
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Marked days", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                    Text(
                        if (ordered.size == 1) "1 set of days" else "${ordered.size} sets of days",
                        color = SiteMuted, fontSize = 13.sp,
                    )
                }
            }
            if (ordered.isEmpty()) {
                item {
                    SiteCard {
                        SiteCardInner {
                            Text("Nothing marked yet", fontWeight = FontWeight.Bold, color = SiteNavyHeading)
                            Text("Add the first quiet days above.", color = SiteMuted)
                        }
                    }
                }
            }
            items(ordered, key = { it.id.ifBlank { it.from + it.until + it.author } }) { entry ->
                val state = apartStatusOf(entry.from, entry.until, today)
                val author = entry.author.ifBlank { "Unknown" }
                val canDelete = entry.author.isBlank() || entry.author == "Unknown" || entry.author == user
                SiteCard {
                    SiteCardInner {
                        Text(apartStatusLabel(state), color = SiteSectionGoldText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text(longRange(entry), fontFamily = FontFamily.Serif, fontSize = 19.sp, color = SiteNavyHeading)
                        if (entry.note.isNotBlank()) Text(entry.note, color = SiteNavyHeading)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 6.dp),
                        ) {
                            AsyncImage(
                                model = avatars[author] ?: fallbackAvatar(author),
                                contentDescription = "$author profile picture",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(30.dp).clip(CircleShape),
                            )
                            Text("Added by $author", color = SiteMuted, fontSize = 13.sp)
                            if (canDelete) {
                                TextButton(
                                    onClick = { confirmDelete = entry },
                                    modifier = Modifier.padding(start = 8.dp),
                                ) { Text("Remove", color = Color(0xFF8A4B2D)) }
                            }
                        }
                    }
                }
            }
        }
    }

    confirmDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Remove these quiet days?", fontFamily = FontFamily.Serif, color = SiteNavyHeading) },
            text = { Text(longRange(entry), color = SiteNavyHeading) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    busy = true
                    scope.launch {
                        repository.deleteApart(entry.id, data.sha)
                            .onSuccess { data = it }
                            .onFailure { status = it.message ?: "Something went wrong" }
                        busy = false
                    }
                }) { Text("Remove", color = Color(0xFF8A4B2D)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("Keep them", color = SiteMuted) }
            },
        )
    }
}

private val SiteSectionGoldText = Color(0xFF8A6D2B)

@Composable
private fun apartFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = SiteBlue,
    unfocusedBorderColor = Color(0xFFC3D1DA),
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White,
)
