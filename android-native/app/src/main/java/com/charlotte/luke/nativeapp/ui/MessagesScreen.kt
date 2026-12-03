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
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.Note
import com.charlotte.luke.nativeapp.data.NotesResponse
import com.charlotte.luke.nativeapp.logic.formatEntryDateTime
import com.charlotte.luke.nativeapp.logic.formatShortDate
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.launch

/**
 * Notes — our messages (messages.html + functions/api/notes.js).
 * A shared list of notes with a title, body, author and date. Only
 * the writer can delete a note — unless the other person protects it.
 * The writer can edit their own notes; the other person can protect
 * a note so its author cannot delete it, and the protector can unlock
 * it again. Newest first, with profile pictures like the site.
 */
@Composable
fun MessagesScreen(repository: CharlotteRepository, user: String) {
    var data by remember { mutableStateOf(NotesResponse()) }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var author by remember { mutableStateOf(if (user == "Charlotte" || user == "Luke") user else "Charlotte") }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Note?>(null) }
    var editTitle by remember { mutableStateOf("") }
    var editBody by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf<Note?>(null) }
    var confirmLock by remember { mutableStateOf<Pair<Note, Boolean>?>(null) }
    var avatars by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val scope = rememberCoroutineScope()

    fun fallbackAvatar(name: String) =
        "https://ui-avatars.com/api/?name=$name&background=e8f6ff&color=2873a6&size=64"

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
            repository.notes()
                .onSuccess {
                    data = it
                    status = null
                    loadAvatars(it.notes.map { n -> n.author })
                }
                .onFailure { status = "Could not load our notes." }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    fun refreshAfter(action: suspend () -> Result<NotesResponse>) {
        busy = true
        scope.launch {
            action()
                .onSuccess {
                    data = it
                    status = null
                    loadAvatars(it.notes.map { n -> n.author })
                }
                .onFailure { status = it.message ?: "Could not save that note." }
            busy = false
        }
    }

    fun addNote() {
        if (body.isBlank()) return
        val t = title.trim()
        val b = body.trim()
        refreshAfter { repository.addNote(t, b, author, data.sha) }
        title = ""
        body = ""
    }

    fun noteDate(note: Note): String {
        val fromIso = formatEntryDateTime(note.date)
        if (fromIso.isNotBlank()) return fromIso
        val short = formatShortDate(note.date)
        if (short.isNotBlank()) return short
        return note.date
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Notes", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text("Our messages", color = SiteMuted)
            Text("Only the writer can delete a note — unless the other person protects it.", color = SiteMuted, fontSize = 13.sp)
            if (status != null) Text(status!!, color = SiteNavyHeading)
        }
        item {
            SiteCard {
                SiteCardInner {
                    Text("Write a note", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                    Text("Who wrote this note?", color = SiteMuted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (name in listOf("Charlotte", "Luke")) {
                            Button(
                                onClick = { author = name },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (author == name) SiteBlue else Color(0xFFEAF4FB),
                                    contentColor = if (author == name) Color.White else SiteNavyHeading,
                                ),
                                shape = RoundedCornerShape(999.dp),
                            ) { Text(name) }
                        }
                    }
                    OutlinedTextField(
                        value = title, onValueChange = { title = it },
                        label = { Text("Title") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = noteFieldColors(), shape = RoundedCornerShape(12.dp),
                    )
                    OutlinedTextField(
                        value = body, onValueChange = { body = it },
                        label = { Text("Write a note…") }, minLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                        colors = noteFieldColors(), shape = RoundedCornerShape(12.dp),
                    )
                    Button(
                        onClick = ::addNote, enabled = body.isNotBlank() && !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                        shape = RoundedCornerShape(999.dp),
                    ) { Text("Add note") }
                }
            }
        }
        if (loading) {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = SiteBlue)
                }
            }
        } else if (data.notes.isEmpty()) {
            item { Text("No notes yet — write the first one above.", color = SiteMuted) }
        } else {
            items(data.notes.asReversed(), key = { it.id.ifBlank { it.title + it.date } }) { note ->
                SiteCard {
                    SiteCardInner {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(note.title.ifBlank { "Untitled" }, fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 17.sp)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(top = 4.dp),
                                ) {
                                    AsyncImage(
                                        model = avatars[note.author] ?: fallbackAvatar(note.author.ifBlank { "Unknown" }),
                                        contentDescription = "${note.author}'s profile picture",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(28.dp).clip(CircleShape),
                                    )
                                    Text(
                                        "By ${note.author.ifBlank { "Unknown" }} • ${noteDate(note)}" +
                                            (note.editedAt?.takeIf { it.isNotBlank() }?.let { " • edited $it" } ?: ""),
                                        color = SiteMuted, fontSize = 13.sp,
                                    )
                                }
                                if (note.locked) {
                                    Text(
                                        "🔒 ${if (note.lockedBy == user) "Protected by me" else "Protected by ${note.lockedBy ?: "the other person"}"}",
                                        color = SiteNavyHeading, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                }
                            }
                        }
                        if (editing?.id == note.id) {
                            OutlinedTextField(
                                value = editTitle, onValueChange = { editTitle = it },
                                label = { Text("Title") }, singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = noteFieldColors(), shape = RoundedCornerShape(12.dp),
                            )
                            OutlinedTextField(
                                value = editBody, onValueChange = { editBody = it },
                                label = { Text("Write a note…") }, minLines = 4,
                                modifier = Modifier.fillMaxWidth(),
                                colors = noteFieldColors(), shape = RoundedCornerShape(12.dp),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        if (editBody.isBlank()) { status = "Write something first"; return@Button }
                                        val n = note
                                        editing = null
                                        refreshAfter { repository.editNote(n.id, editTitle.trim(), editBody.trim(), data.sha) }
                                    },
                                    enabled = !busy,
                                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                                    shape = RoundedCornerShape(999.dp),
                                ) { Text("Save changes") }
                                TextButton(onClick = { editing = null }) { Text("Cancel", color = SiteMuted) }
                            }
                        } else {
                            Text(note.body, color = SiteNavyHeading, fontSize = 15.sp)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                if (note.canEdit(user)) {
                                    TextButton(onClick = {
                                        editing = note
                                        editTitle = note.title
                                        editBody = note.body
                                    }) { Text("Edit", color = SiteBlue) }
                                }
                                if (note.canDelete(user)) {
                                    TextButton(onClick = { confirmDelete = note }) { Text("Delete", color = Color(0xFF8A4B2D)) }
                                }
                                if (note.canLock(user)) {
                                    TextButton(onClick = { confirmLock = note to true }) { Text("🔒 Protect", color = SiteBlue) }
                                }
                                if (note.canUnlock(user)) {
                                    TextButton(onClick = { confirmLock = note to false }) { Text("🔓 Unlock", color = SiteBlue) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    confirmDelete?.let { note ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete this note?", fontFamily = FontFamily.Serif, color = SiteNavyHeading) },
            text = { Text("“${note.title.ifBlank { "Untitled" }}” will be gone for both of us.", color = SiteNavyHeading) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    refreshAfter { repository.deleteNote(note, data.sha) }
                }) { Text("Delete", color = Color(0xFF8A4B2D)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("Keep it", color = SiteMuted) }
            },
        )
    }

    confirmLock?.let { (note, lock) ->
        AlertDialog(
            onDismissRequest = { confirmLock = null },
            title = { Text(if (lock) "Protect this note?" else "Unlock this note?", fontFamily = FontFamily.Serif, color = SiteNavyHeading) },
            text = {
                Text(
                    if (lock) "Protect this note so the author cannot delete it?"
                    else "Unlock this note and let the author delete it again?",
                    color = SiteNavyHeading,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmLock = null
                    refreshAfter { repository.setNoteLock(note, lock, data.sha) }
                }) { Text(if (lock) "Protect" else "Unlock", color = SiteBlue) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLock = null }) { Text("Cancel", color = SiteMuted) }
            },
        )
    }
}

@Composable
private fun noteFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = SiteBlue,
    unfocusedBorderColor = Color(0xFFC3D1DA),
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White,
)
