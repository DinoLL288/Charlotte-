package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.LocalGameStore
import com.charlotte.luke.nativeapp.data.OpenWhenLetterApi
import com.charlotte.luke.nativeapp.logic.OPEN_WHEN_LETTERS_BUILTIN
import com.charlotte.luke.nativeapp.logic.OpenWhenLetter
import com.charlotte.luke.nativeapp.logic.formatShortDate
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import java.time.Instant
import kotlinx.coroutines.launch

/**
 * Open when… (open-when.html + assets/js/open-when-letters.js +
 * functions/api/open-when.js). Eight sealed letters, written by Luke
 * in his own words on 29 November 2026. The letter text comes live
 * from GET /api/open-when, with the built-in letters as the same
 * fallback the website itself uses.
 *
 * Seal rules, read carefully from open-when-letters.js: opened state
 * is per user on this device. Luke only ever opens his own words to
 * read or edit them, so his opens never mark a letter opened — only
 * Charlotte's opens break the seal. A letter can be sealed back up
 * again, which removes the opened mark.
 */
@Composable
fun OpenWhenScreen(repository: CharlotteRepository, user: String) {
    val context = LocalContext.current
    val gameStore = remember { LocalGameStore(context) }
    var letters by remember { mutableStateOf<List<OpenWhenLetter>>(emptyList()) }
    var opened by remember { mutableStateOf(gameStore.loadOpenWhenOpened(user)) }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf<OpenWhenLetter?>(null) }
    var editing by remember { mutableStateOf<OpenWhenLetter?>(null) }
    var editText by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun toLogic(api: OpenWhenLetterApi) = OpenWhenLetter(api.id, api.emoji, api.title, api.body, api.written)

    fun load() {
        loading = true
        scope.launch {
            repository.openWhenLetters()
                .onSuccess { letters = it.map(::toLogic); status = null }
                .onFailure {
                    // Same fallback as the website: the built-in letters.
                    letters = OPEN_WHEN_LETTERS_BUILTIN
                    status = "Showing the letters saved on this phone — the live copy could not load."
                }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    // Who breaks the seal by opening a letter? Luke only ever opens his
    // own words to read or edit them, so his opens never mark a letter
    // opened (open-when-letters.js shouldMarkOpened).
    fun shouldMarkOpened(): Boolean = user != "Luke"

    fun openLetter(letter: OpenWhenLetter) {
        reading = letter
        if (shouldMarkOpened() && !opened.containsKey(letter.id)) {
            val next = opened + (letter.id to Instant.now().toString())
            opened = next
            gameStore.saveOpenWhenOpened(user, next)
        }
    }

    fun reseal(letter: OpenWhenLetter) {
        val next = opened - letter.id
        opened = next
        gameStore.saveOpenWhenOpened(user, next)
        reading = null
        status = "Sealed back up again."
    }

    fun saveEdit() {
        val letter = editing ?: return
        // The API splits paragraphs on blank lines (open-when.js
        // normalizeBody), so split the same way here.
        val paras = editText.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }
        if (paras.isEmpty()) {
            status = "Write something first."
            return
        }
        busy = true
        scope.launch {
            repository.editOpenWhenLetter(letter.id, paras)
                .onSuccess {
                    letters = it.map(::toLogic)
                    editing = null
                    status = "Letter updated."
                }
                .onFailure { status = it.message ?: "Could not save that letter." }
            busy = false
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Open when…", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text("Sealed letters for the moments Luke can't be right there.", color = SiteMuted)
            Text("${opened.size} of ${letters.size} opened", color = SiteMuted, fontSize = 13.sp)
            if (status != null) Text(status!!, color = SiteNavyHeading)
        }
        if (loading) {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = SiteBlue)
                }
            }
        } else {
            for (letter in letters) {
                val isOpened = opened.containsKey(letter.id)
                item {
                    Column(Modifier.clickable { openLetter(letter) }) {
                        SiteRowCard(
                            title = letter.title,
                            subtitle = if (isOpened) {
                                val whenText = formatShortDate(opened[letter.id] ?: "")
                                "Opened ${whenText.ifBlank { opened[letter.id] ?: "" }}"
                            } else "Still sealed — tap to open",
                            icon = if (isOpened) letter.emoji else "✉️",
                        )
                    }
                }
            }
            item {
                Text("Written 29 November 2026, in Luke's own words.", color = SiteMuted, fontSize = 13.sp)
            }
        }
    }

    reading?.let { letter ->
        val isOpened = opened.containsKey(letter.id)
        AlertDialog(
            onDismissRequest = { reading = null },
            title = { Text(letter.title, fontFamily = FontFamily.Serif, color = SiteNavyHeading) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(letter.emoji, fontSize = 28.sp)
                    for (para in letter.body) {
                        Text(para, color = SiteNavyHeading, fontSize = 15.sp)
                    }
                    Text("Written ${letter.written}", color = SiteMuted, fontSize = 13.sp)
                    if (isOpened) Text("Opened ${formatShortDate(opened[letter.id] ?: "")}", color = SiteMuted, fontSize = 13.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = { reading = null }) { Text("Close", color = SiteBlue) }
            },
            dismissButton = {
                Column {
                    if (isOpened) {
                        TextButton(onClick = { reseal(letter) }) { Text("Seal it back up", color = SiteBlue) }
                    }
                    if (user == "Luke") {
                        TextButton(onClick = {
                            editing = letter
                            editText = letter.body.joinToString("\n\n")
                            reading = null
                        }) { Text("Edit", color = SiteBlue) }
                    }
                }
            },
        )
    }

    editing?.let { letter ->
        AlertDialog(
            onDismissRequest = { if (!busy) editing = null },
            title = { Text("Edit: ${letter.title}", fontFamily = FontFamily.Serif, color = SiteNavyHeading) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("One paragraph per block, separated by a blank line. Only Luke can rewrite these letters.", color = SiteMuted, fontSize = 13.sp)
                    OutlinedTextField(
                        value = editText, onValueChange = { editText = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 6,
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SiteBlue, unfocusedBorderColor = Color(0xFFC3D1DA), focusedContainerColor = Color.White, unfocusedContainerColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = ::saveEdit, enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                    shape = RoundedCornerShape(999.dp),
                ) { Text("Save changes") }
            },
            dismissButton = {
                TextButton(onClick = { if (!busy) editing = null }) { Text("Cancel", color = SiteMuted) }
            },
        )
    }
}
