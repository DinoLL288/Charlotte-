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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.CustomMood
import com.charlotte.luke.nativeapp.data.MoodEntry
import com.charlotte.luke.nativeapp.logic.perthDateKey
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import com.charlotte.luke.nativeapp.ui.theme.SiteSectionGold
import com.charlotte.luke.nativeapp.ui.theme.SiteWash
import kotlinx.coroutines.launch

val BUILT_IN_MOODS = listOf(
    "🥰" to "Loved", "😊" to "Happy", "😌" to "Calm", "😴" to "Tired",
    "🤔" to "Unsure", "😰" to "Stressed", "😔" to "Low", "😢" to "Sad",
    "😟" to "Anxious", "😡" to "Angry", "😞" to "Depressed",
    "😐" to "Numb", "😵" to "Overwhelmed",
)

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
            repository.moodEntries(viewing).onSuccess { entries = it }.onFailure { status = "Could not load moods." }
            repository.customMoods().onSuccess { customs = it }
            loading = false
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
            item { SiteSectionTitle("Today's entries") }
            if (todays.isEmpty()) {
                item { SiteCard { SiteCardInner { Text("No moods logged this day.", color = SiteMuted) } } }
            } else {
                items(todays) { entry ->
                    SiteCard {
                        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("  intensity ", fontSize = 18.sp, color = SiteNavyHeading)
                                if (entry.note.isNotBlank()) Text(entry.note, color = SiteMuted, fontSize = 13.sp)
                            }
                            if (viewing == user && entry.id.isNotBlank()) {
                                TextButton(onClick = {
                                    scope.launch {
                                        repository.deleteMood(user, dateKey, entry.id).onSuccess { entries = it }.onFailure { status = "Could not delete that mood." }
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
                                ) { Text("\n", fontSize = 12.sp, lineHeight = 14.sp, color = SiteNavyHeading) }
                            }
                            items(customs) { custom ->
                                val isSelected = selected == custom.emoji
                                OutlinedButton(onClick = { selected = custom.emoji }, shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = if (isSelected) SiteWash else Color.White)) {
                                    Text("\n", fontSize = 12.sp, lineHeight = 14.sp, color = SiteNavyHeading)
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("Intensity: ", color = SiteNavyHeading, fontWeight = FontWeight.SemiBold)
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
                                        .onSuccess { entries = it; status = "Mood added."; selected = null; note = "" }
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
                                Text(" ", color = SiteNavyHeading)
                                TextButton(onClick = { scope.launch { repository.deleteCustomMood(custom.id).onSuccess { customs = it } } }) { Text("Remove", color = Color(0xFFA1443A)) }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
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
