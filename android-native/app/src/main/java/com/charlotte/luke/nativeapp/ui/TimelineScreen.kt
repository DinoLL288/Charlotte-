package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.ResolvedPhoto
import com.charlotte.luke.nativeapp.data.TimelineMoment
import com.charlotte.luke.nativeapp.data.TimelinePhotoRef
import com.charlotte.luke.nativeapp.logic.PERTH
import com.charlotte.luke.nativeapp.logic.formatLongDate
import com.charlotte.luke.nativeapp.logic.perthDateKey
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.launch

/**
 * Timeline (timeline.html + functions/api/timeline.js): hand-written
 * moments, newest first by date then createdAt. Add a moment with a
 * date, title and a few words, optionally with a photo picked from
 * our gallery. A moment only stores a gallery reference
 * ({id, provider, mediaItemId?}) — the URL is resolved fresh on
 * every load, because Google and signed B2 URLs expire. Only the
 * author (or Unknown) may delete a moment.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimelineScreen(repository: CharlotteRepository, user: String) {
    var moments by remember { mutableStateOf<List<TimelineMoment>>(emptyList()) }
    var sha by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var dateKey by remember { mutableStateOf(perthDateKey(perthToday())) }
    var body by remember { mutableStateOf("") }
    var selectedPhoto by remember { mutableStateOf<ResolvedPhoto?>(null) }
    var showPicker by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<TimelineMoment?>(null) }
    var galleryPhotos by remember { mutableStateOf<List<ResolvedPhoto>>(emptyList()) }
    var avatars by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val scope = rememberCoroutineScope()

    fun load() {
        loading = true
        scope.launch {
            repository.timeline()
                .onSuccess {
                    moments = it.moments.sortedWith(
                        compareByDescending<TimelineMoment> { m -> m.date }
                            .thenByDescending { m -> m.createdAt },
                    )
                    sha = it.sha
                    status = null
                }
                .onFailure { status = "Could not load the timeline." }
            repository.resolveGalleryPhotos().onSuccess { galleryPhotos = it }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    // Author avatars, like timeline.html's loadProfilePic.
    LaunchedEffect(moments) {
        val authors = moments.map { it.author.ifBlank { "Unknown" } }.distinct()
        for (author in authors) {
            if (author == "Unknown" || avatars.containsKey(author)) continue
            repository.profileAvatarUrl(author).onSuccess { url ->
                if (url != null) avatars = avatars + (author to url)
            }
        }
    }

    fun momentPhotoUrl(moment: TimelineMoment): String? {
        if (moment.photo.isNotBlank()) return moment.photo
        val ref = moment.photoRef ?: return null
        val photo = galleryPhotos.firstOrNull { it.photo.id == ref.id } ?: return null
        return photo.fullUrl.ifBlank { photo.thumbUrl }
    }

    fun fallbackAvatar(name: String): String =
        "https://ui-avatars.com/api/?name=${name}&background=e8f3fb&color=143f5f&size=96"

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Timeline", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text(
                if (moments.isEmpty()) "No moments yet"
                else if (moments.size == 1) "1 moment" else "${moments.size} moments",
                color = SiteMuted,
            )
        }
        item {
            SiteCard {
                SiteCardInner {
                    Text("Add a moment", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                    OutlinedTextField(
                        value = title, onValueChange = { title = it },
                        label = { Text("Title (e.g. First walk together)") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SiteBlue, unfocusedBorderColor = Color(0xFFC3D1DA), focusedContainerColor = Color.White, unfocusedContainerColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Box(
                        modifier = Modifier.fillMaxWidth().clickable { showDatePicker = true },
                    ) {
                        OutlinedTextField(
                            value = formatLongDate(dateKey), onValueChange = {},
                            label = { Text("Date") }, singleLine = true, enabled = false,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                disabledBorderColor = Color(0xFFC3D1DA),
                                disabledContainerColor = Color.White,
                                disabledTextColor = SiteNavyHeading,
                                disabledLabelColor = SiteMuted,
                            ),
                            shape = RoundedCornerShape(12.dp),
                        )
                    }
                    OutlinedTextField(
                        value = body, onValueChange = { body = it },
                        label = { Text("What happened?") },
                        modifier = Modifier.fillMaxWidth().height(110.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SiteBlue, unfocusedBorderColor = Color(0xFFC3D1DA), focusedContainerColor = Color.White, unfocusedContainerColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (selectedPhoto != null) {
                            AsyncImage(
                                model = selectedPhoto!!.thumbUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)),
                            )
                        }
                        Button(
                            onClick = { showPicker = true },
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = SiteBlue),
                        ) { Text(if (selectedPhoto == null) "📷 Choose from gallery" else "Change photo") }
                        if (selectedPhoto != null) {
                            TextButton(onClick = { selectedPhoto = null }) { Text("Remove photo") }
                        }
                    }
                    Button(
                        onClick = {
                            if (dateKey.isBlank()) { status = "Pick a date for this moment."; return@Button }
                            if (title.isBlank() && body.isBlank() && selectedPhoto == null) {
                                status = "Add a photo, a title, or a few words."; return@Button
                            }
                            busy = true
                            scope.launch {
                                val ref = selectedPhoto?.let {
                                    TimelinePhotoRef(
                                        id = it.photo.id,
                                        provider = it.photo.provider.ifBlank { "b2" },
                                        mediaItemId = it.photo.mediaItemId,
                                    )
                                }
                                repository.addTimelineMoment(dateKey, title.trim(), body.trim(), ref)
                                    .onSuccess { moment ->
                                        moments = (listOf(moment) + moments).sortedWith(
                                            compareByDescending<TimelineMoment> { m -> m.date }
                                                .thenByDescending { m -> m.createdAt },
                                        )
                                        title = ""; body = ""; selectedPhoto = null
                                        dateKey = perthDateKey(perthToday())
                                        status = "Moment added."
                                    }
                                    .onFailure { status = it.message ?: "Could not add that moment." }
                                busy = false
                            }
                        },
                        enabled = !busy,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                    ) { Text(if (busy) "Adding…" else "Add to timeline") }
                    if (status != null) Text(status!!, color = SiteMuted)
                }
            }
        }
        if (loading) {
            item { CircularProgressIndicator(color = SiteBlue) }
        } else if (moments.isEmpty()) {
            item {
                SiteCard {
                    SiteCardInner {
                        Text("Add our first one above — a date and a few words is all it takes.", color = SiteMuted)
                    }
                }
            }
        } else {
            items(moments, key = { it.id }) { moment ->
                val photoUrl = momentPhotoUrl(moment)
                val author = moment.author.ifBlank { "Unknown" }
                val canDelete = author == "Unknown" || author == user
                SiteCard {
                    Column {
                        if (photoUrl != null) {
                            AsyncImage(
                                model = photoUrl,
                                contentDescription = moment.title.ifBlank { "A moment together" },
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)),
                            )
                        }
                        SiteCardInner {
                            Text(
                                formatLongDate(moment.date).uppercase(),
                                color = Color(0xFF8A6D2B), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            )
                            if (moment.title.isNotBlank()) {
                                Text(moment.title, fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                            }
                            if (moment.body.isNotBlank()) {
                                Text(moment.body, color = SiteMuted, fontSize = 15.sp, lineHeight = 22.sp)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AsyncImage(
                                    model = avatars[author] ?: fallbackAvatar(author),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(32.dp).clip(CircleShape),
                                )
                                Text("Added by $author", color = SiteMuted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                if (canDelete) {
                                    TextButton(onClick = { confirmDelete = moment }) {
                                        Text("Delete", color = Color(0xFF8A5238))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }

    if (showDatePicker) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = runCatching {
                LocalDate.parse(dateKey).atStartOfDay(PERTH).toInstant().toEpochMilli()
            }.getOrNull(),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { millis ->
                        dateKey = Instant.ofEpochMilli(millis).atZone(PERTH).toLocalDate().toString()
                    }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            },
        ) {
            DatePicker(state = state)
        }
    }

    if (showPicker) {
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text("Choose from gallery", color = SiteNavyHeading) },
            text = {
                if (galleryPhotos.isEmpty()) {
                    Text("No photos in our gallery yet — add one there first.", color = SiteMuted)
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxWidth().height(320.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(galleryPhotos.take(60), key = { it.photo.id }) { resolved ->
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        selectedPhoto = resolved
                                        showPicker = false
                                    },
                            ) {
                                AsyncImage(
                                    model = resolved.thumbUrl,
                                    contentDescription = resolved.photo.name.ifBlank { "A photo" },
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.matchParentSize(),
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text("Close") }
            },
        )
    }

    confirmDelete?.let { moment ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete this moment?", color = SiteNavyHeading) },
            text = { Text("“${moment.title.ifBlank { moment.date }}” will be gone for both of us.", color = SiteMuted) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    scope.launch {
                        repository.deleteTimelineMoment(moment.id, sha)
                            .onSuccess { moments = moments.filter { it.id != moment.id }; status = "Moment deleted." }
                            .onFailure { status = it.message ?: "Could not delete that moment." }
                    }
                }) { Text("Delete", color = Color(0xFF8A5238)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("Keep it") }
            },
        )
    }
}
