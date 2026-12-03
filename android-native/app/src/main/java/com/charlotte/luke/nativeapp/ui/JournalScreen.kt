package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.JournalEntry
import com.charlotte.luke.nativeapp.logic.formatEntryDateTime
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.launch

/**
 * Memory journal (journal.html + functions/api/journal.js): a shared
 * diary, newest first. Entries carry a title (optional), body, author
 * and createdAt. Only the person who wrote an entry may delete it.
 */
@Composable
fun JournalScreen(repository: CharlotteRepository, user: String) {
    var entries by remember { mutableStateOf<List<JournalEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf<JournalEntry?>(null) }
    val scope = rememberCoroutineScope()

    fun load() {
        loading = true
        scope.launch {
            repository.journal()
                .onSuccess { entries = it; status = null }
                .onFailure { status = "Could not load the journal." }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Memory journal", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text("A diary of us. Every feeling, every moment, every little thing.", color = SiteMuted)
        }
        item {
            SiteCard {
                SiteCardInner {
                    Text("Write a new entry", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                    OutlinedTextField(
                        value = title, onValueChange = { title = it },
                        label = { Text("Title (optional)") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SiteBlue, unfocusedBorderColor = Color(0xFFC3D1DA), focusedContainerColor = Color.White, unfocusedContainerColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                    )
                    OutlinedTextField(
                        value = body, onValueChange = { body = it },
                        label = { Text("What's on your mind today?") },
                        modifier = Modifier.fillMaxWidth().height(120.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SiteBlue, unfocusedBorderColor = Color(0xFFC3D1DA), focusedContainerColor = Color.White, unfocusedContainerColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Button(
                        onClick = {
                            if (body.isBlank()) { status = "Write something first."; return@Button }
                            busy = true
                            scope.launch {
                                repository.addJournalEntry(title.trim(), body.trim())
                                    .onSuccess { entries = it; title = ""; body = ""; status = "Entry saved." }
                                    .onFailure { status = it.message ?: "Could not save that entry." }
                                busy = false
                            }
                        },
                        enabled = !busy,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                    ) { Text(if (busy) "Saving…" else "Save entry") }
                    if (status != null) Text(status!!, color = SiteMuted)
                }
            }
        }
        if (loading) {
            item { CircularProgressIndicator(color = SiteBlue) }
        } else if (entries.isEmpty()) {
            item {
                SiteCard {
                    SiteCardInner {
                        Text("No entries yet. Write your first memory above.", color = SiteMuted)
                    }
                }
            }
        } else {
            items(entries, key = { it.id }) { entry ->
                SiteCard {
                    SiteCardInner {
                        Text(
                            "${formatEntryDateTime(entry.createdAt)} · ${entry.author.ifBlank { "Unknown" }}".uppercase(),
                            color = Color(0xFF8A6D2B), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        )
                        if (entry.title.isNotBlank()) {
                            Text(entry.title, fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                        }
                        Text(entry.body, color = SiteMuted, fontSize = 15.sp, lineHeight = 22.sp)
                        if (entry.author == user) {
                            TextButton(onClick = { confirmDelete = entry }) {
                                Text("Delete", color = Color(0xFF8A5238))
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }

    confirmDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete this journal entry?", color = SiteNavyHeading) },
            text = { Text(entry.title.ifBlank { "This entry" } + " will be gone for both of us.", color = SiteMuted) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    scope.launch {
                        repository.deleteJournalEntry(entry.id)
                            .onSuccess { entries = it; status = "Entry deleted." }
                            .onFailure { status = it.message ?: "Could not delete that entry." }
                    }
                }) { Text("Delete", color = Color(0xFF8A5238)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("Keep it") }
            },
        )
    }
}
