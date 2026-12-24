package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.DreamItem
import com.charlotte.luke.nativeapp.data.SweetDreamActionResponse
import com.charlotte.luke.nativeapp.logic.DREAM_FEELINGS
import com.charlotte.luke.nativeapp.logic.DREAM_FEELING_LABELS
import com.charlotte.luke.nativeapp.logic.MAX_DREAMS
import com.charlotte.luke.nativeapp.logic.MAX_DREAM_TEXT
import com.charlotte.luke.nativeapp.logic.formatDreamDate
import com.charlotte.luke.nativeapp.logic.isDreamBookFull
import com.charlotte.luke.nativeapp.logic.isValidDream
import com.charlotte.luke.nativeapp.logic.sortDreamsNewest
import com.charlotte.luke.nativeapp.logic.truncateCodePoints
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Sweet dreams (sweet-dreams.html + assets/js/sweet-dreams.js).
 * The dreams we had last night, written down in the morning before
 * they fade: what happened, and how it felt. Newest first; only the
 * person who dreamt it can remove it.
 */
@Composable
fun SweetDreamsScreen(repository: CharlotteRepository, user: String) {
    val scope = rememberCoroutineScope()

    var dreams by remember { mutableStateOf<List<DreamItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var addText by rememberSaveable { mutableStateOf("") }
    var feeling by rememberSaveable { mutableStateOf("sweet") }
    var status by remember { mutableStateOf("") }
    var confirmRemove by remember { mutableStateOf<DreamItem?>(null) }
    // How many writes have landed since this screen opened. A GET
    // that started before a write finished must not overwrite the
    // newer list, so every fetch captures the generation it started
    // in and only applies its result while it is still current.
    var writes by remember { mutableStateOf(0) }

    // One GET path for the initial load, the silent refresh and the
    // reload after a failed save. A successful fetch also clears an
    // earlier load error.
    fun fetchDreams(showError: Boolean) {
        val seen = writes
        if (showError) {
            loading = true
            error = null
        }
        scope.launch {
            try {
                repository.sweetDreams().onSuccess {
                    if (seen == writes) {
                        dreams = it.dreams
                        error = null
                    }
                }.onFailure {
                    if (showError && seen == writes) error = it.message ?: "Could not load dreams."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (showError && seen == writes) error = e.message ?: "Could not load dreams."
            } finally {
                if (showError && seen == writes) loading = false
            }
        }
    }

    fun load() = fetchDreams(showError = true)

    LaunchedEffect(Unit) { load() }

    // Silent refresh: the other person may write down a dream while
    // this screen is open — pick it up when the app comes back.
    // Failures are ignored — the last good list stays on screen.
    fun refresh() {
        if (busy) return
        fetchDreams(showError = false)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, user) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun runAction(action: suspend () -> Result<SweetDreamActionResponse>, successStatus: String) {
        if (busy) return
        busy = true
        status = "Removing…"
        scope.launch {
            try {
                action().onSuccess {
                    writes++
                    dreams = it.dreams
                    status = successStatus
                }.onFailure {
                    status = it.message ?: "Could not save that dream."
                    // The list may be stale (e.g. the other person
                    // removed this dream) — refresh it so the screen
                    // matches the site.
                    fetchDreams(showError = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = e.message ?: "Could not save that dream."
                fetchDreams(showError = false)
            } finally {
                busy = false
            }
        }
    }

    fun addDream() {
        if (isDreamBookFull(dreams.size)) {
            status = "The book is full — $MAX_DREAMS dreams is the limit for now."
            return
        }
        val text = addText.trim()
        if (!isValidDream(text, feeling, user)) {
            status = if (user != "Luke" && user != "Charlotte") {
                "Sign in first, then write down a dream."
            } else {
                "A dream needs some words and a feeling first."
            }
            return
        }
        if (busy) return
        busy = true
        status = "Writing it down…"
        scope.launch {
            try {
                repository.addDream(text, feeling, user).onSuccess {
                    writes++
                    dreams = it.dreams
                    addText = ""
                    status = "Written down — it is on the list now."
                }.onFailure {
                    status = it.message ?: "Could not write it down"
                    // The server may have saved it and the reply
                    // was lost — reload instead of leaving the new
                    // dream off the list, so tapping again can't
                    // create a duplicate.
                    fetchDreams(showError = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = e.message ?: "Could not write it down"
                fetchDreams(showError = false)
            } finally {
                busy = false
            }
        }
    }

    val ordered = sortDreamsNewest(dreams)
    val bookFull = isDreamBookFull(dreams.size)

    // The status sits pinned below the list, not at the end of it,
    // so a message about a dream far down the list is visible
    // without scrolling back to the form.
    Column(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Sweet dreams 🌙", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
                Text(
                    "The dreams we had last night — write them down in the morning before they fade.",
                    color = SiteMuted,
                    fontSize = 13.sp,
                )
            }
        }
        item {
            Text(
                if (ordered.isEmpty()) "No dreams yet" else "${ordered.size} ${if (ordered.size == 1) "dream" else "dreams"}",
                color = SiteNavyHeading,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
            )
        }
        item {
            SiteCard {
                SiteCardInner {
                    Text("Write down a dream", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                    OutlinedTextField(
                        value = addText,
                        // Truncate a long paste to 500 code points
                        // instead of rejecting it whole; the server
                        // rejects over 500, so the field must never
                        // send more — and the cut must not split an
                        // emoji in half.
                        onValueChange = { addText = truncateCodePoints(it, MAX_DREAM_TEXT) },
                        label = { Text("What happened in your dream?") },
                        placeholder = { Text("e.g. We were flying over the beach on a giant turtle…") },
                        minLines = 3,
                        maxLines = 6,
                        enabled = !busy && !bookFull,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SiteBlue,
                            unfocusedBorderColor = Color(0xFFC3D1DA),
                            focusedContainerColor = Color.White,
                            unfocusedContainerColor = Color.White,
                        ),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Text("How did it feel?", color = SiteNavyHeading, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    // Two rows of two — four feeling chips fit a
                    // phone width without shrinking the labels.
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DREAM_FEELINGS.chunked(2).forEach { row ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                row.forEach { option ->
                                    val selected = feeling == option
                                    Button(
                                        onClick = { feeling = option },
                                        enabled = !busy,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (selected) SiteBlue else Color(0xFFE8F0F5),
                                            contentColor = if (selected) Color.White else SiteNavyHeading,
                                        ),
                                        modifier = Modifier.weight(1f)
                                            .semantics { this.selected = selected },
                                    ) { Text(DREAM_FEELING_LABELS[option] ?: option) }
                                }
                            }
                        }
                    }
                    Button(
                        onClick = ::addDream,
                        enabled = !busy && !bookFull,
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Write it down") }
                    if (bookFull) {
                        Text(
                            "The book is full — $MAX_DREAMS dreams is the limit for now.",
                            color = SiteMuted,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
        if (loading) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(color = SiteBlue)
                }
            }
        }
        if (error != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                    Button(onClick = ::load, colors = ButtonDefaults.buttonColors(containerColor = SiteBlue)) {
                        Text("Try again")
                    }
                }
            }
        }
        if (!loading && error == null && ordered.isEmpty()) {
            item {
                Text("No dreams yet — write down the first one above.", color = SiteMuted, fontSize = 14.sp)
            }
        }
        items(ordered, key = { it.id }) { dream ->
            SiteCard {
                SiteCardInner {
                    Text(
                        DREAM_FEELING_LABELS[dream.feeling] ?: dream.feeling,
                        color = SiteNavyHeading,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                    )
                    Text("“${dream.text}”", color = SiteNavyHeading, fontSize = 16.sp)
                    val date = formatDreamDate(dream.at)
                    Text(
                        buildString {
                            append("Dreamt by ${dream.from}")
                            if (dream.from == user) append(" (you)")
                            if (date.isNotBlank()) append(" · $date")
                        },
                        color = SiteMuted,
                        fontSize = 13.sp,
                    )
                    if (dream.from == user) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Button(
                                onClick = { confirmRemove = dream },
                                enabled = !busy,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            ) { Text("Remove") }
                        }
                    }
                }
            }
        }
    }
    if (status.isNotBlank()) {
        Text(
            status,
            color = SiteMuted,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
    }

    val toRemove = confirmRemove
    if (toRemove != null) {
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove this dream?", color = SiteNavyHeading) },
            text = { Text("Remove this dream from our sweet dreams?\n\n“${toRemove.text}”", color = SiteMuted) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = null
                    runAction(
                        action = { repository.removeDream(toRemove.id, user) },
                        successStatus = "Removed.",
                    )
                }) { Text("Remove it", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = null }) { Text("Keep it") }
            },
        )
    }
}
