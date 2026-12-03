package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.unit.dp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.CustomMood
import com.charlotte.luke.nativeapp.data.MoodEntry
import com.charlotte.luke.nativeapp.logic.perthDateKey
import com.charlotte.luke.nativeapp.logic.perthToday
import kotlinx.coroutines.launch
import java.time.LocalDate

// The 13 built-in moods from the website.
val BUILT_IN_MOODS = listOf(
    "🥰" to "Loved", "😊" to "Happy", "💛" to "Calm", "🌙" to "Tired",
    "🤔" to "Unsure", "😤" to "Stressed", "😔" to "Low", "😢" to "Sad",
    "😰" to "Anxious", "😠" to "Angry", "😞" to "Depressed",
    "😶" to "Numb", "😭" to "Overwhelmed",
)

/**
 * Mood tracker: today's entries, log a mood (emoji + intensity + note),
 * delete one, and add/remove custom moods — all through /api/question-room
 * and /api/custom-moods, the same endpoints the website uses.
 */
@Composable
fun MoodScreen(repository: CharlotteRepository, user: String) {
    val other = if (user == "Luke") "Charlotte" else "Luke"
    var viewing by remember { mutableStateOf(user) }
    var date by remember { mutableStateOf(perthToday()) }
    var entries by remember { mutableStateOf<Map<String, Map<String, List<MoodEntry>>>>(emptyMap()) }
    var customs by remember { mutableStateOf<List<CustomMood>>(emptyList()) }
    var selected by remember { mutableStateOf<String?>(null) }
    var intensity by remember { mutableStateOf(3f) }
    var note by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var newEmoji by remember { mutableStateOf("") }
    var newName by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val dateKey = perthDateKey(date)

    fun load() {
        loading = true
        scope.launch {
            repository.moodEntries(viewing)
                .onSuccess { entries = it }
                .onFailure { status = "Could not load moods." }
            repository.customMoods().onSuccess { customs = it }
            loading = false
        }
    }

    LaunchedEffect(viewing, date) { load() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Mood", style = MaterialTheme.typography.headlineSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { viewing = user }) { Text(user) }
                OutlinedButton(onClick = { viewing = other }) { Text(other) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { date = date.minusDays(1) }) { Text("‹ Prev day") }
                Text(dateKey)
                TextButton(onClick = { date = date.plusDays(1) }) { Text("Next day ›") }
            }
            TextButton(onClick = { date = perthToday() }) { Text("Back to today") }
        }
        if (loading) {
            item { CircularProgressIndicator() }
        } else {
            val todays = entries[viewing]?.get(dateKey).orEmpty()
            if (todays.isEmpty()) {
                item { Text("No moods logged this day.") }
            } else {
                items(todays) { entry ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text("${entry.mood}  intensity ${entry.intensity}")
                                if (entry.note.isNotBlank()) Text(entry.note)
                            }
                            if (viewing == user && entry.id.isNotBlank()) {
                                TextButton(onClick = {
                                    scope.launch {
                                        repository.deleteMood(user, dateKey, entry.id)
                                            .onSuccess { entries = it }
                                            .onFailure { status = "Could not delete that mood." }
                                    }
                                }) { Text("Delete") }
                            }
                        }
                    }
                }
            }
        }
        if (viewing == user) {
            item {
                Text("Log a mood", style = MaterialTheme.typography.titleMedium)
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 64.dp),
                    modifier = Modifier.height(220.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(BUILT_IN_MOODS) { (emoji, label) ->
                        OutlinedButton(
                            onClick = { selected = emoji },
                        ) { Text("$emoji $label") }
                    }
                    items(customs) { custom ->
                        OutlinedButton(onClick = { selected = custom.emoji }) {
                            Text("${custom.emoji} ${custom.name}")
                        }
                    }
                }
                Text("Intensity: ${intensity.toInt()}")
                Slider(
                    value = intensity,
                    onValueChange = { intensity = it },
                    valueRange = 1f..5f,
                    steps = 3,
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        val mood = selected ?: return@Button
                        scope.launch {
                            repository.saveMood(user, dateKey, mood, intensity.toInt(), note.trim())
                                .onSuccess {
                                    entries = it
                                    status = "Mood added."
                                    selected = null
                                    note = ""
                                }
                                .onFailure { status = "Could not save that mood." }
                        }
                    },
                    enabled = selected != null,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Save mood") }
                if (status != null) Text(status!!)
                Spacer(Modifier.height(16.dp))
                Text("Add a custom mood", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newEmoji,
                        onValueChange = { newEmoji = it },
                        label = { Text("Emoji") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.weight(2f),
                    )
                }
                Button(
                    onClick = {
                        scope.launch {
                            repository.addCustomMood(newEmoji.trim(), newName.trim())
                                .onSuccess { customs = it; newEmoji = ""; newName = "" }
                                .onFailure { status = "Could not add that mood (one emoji, name 1–30 chars, no built-in emoji twice)." }
                        }
                    },
                    enabled = newEmoji.isNotBlank() && newName.isNotBlank(),
                ) { Text("Add it") }
                for (custom in customs.filter { it.author == user }) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("${custom.emoji} ${custom.name}")
                        TextButton(onClick = {
                            scope.launch {
                                repository.deleteCustomMood(custom.id)
                                    .onSuccess { customs = it }
                            }
                        }) { Text("Remove") }
                    }
                }
            }
        }
    }
}
