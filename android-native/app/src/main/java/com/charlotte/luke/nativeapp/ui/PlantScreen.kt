package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import com.charlotte.luke.nativeapp.data.PlantResponse
import com.charlotte.luke.nativeapp.logic.perthDateKey
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.logic.plantStage
import com.charlotte.luke.nativeapp.logic.watersToNextStage
import kotlinx.coroutines.launch

/**
 * Our plant: live stage from /api/plant, water once a day each, rename.
 * The plant never wilts — it just waits.
 */
@Composable
fun PlantScreen(repository: CharlotteRepository, user: String) {
    var plant by remember { mutableStateOf<PlantResponse?>(null) }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val todayKey = perthDateKey(perthToday())

    fun load() {
        loading = true
        scope.launch {
            repository.plant()
                .onSuccess { plant = it; status = null }
                .onFailure { status = "Could not load the plant." }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Our plant", style = MaterialTheme.typography.headlineSmall)
        if (loading) {
            CircularProgressIndicator()
            return@Column
        }
        val p = plant
        if (p == null) {
            Text(status ?: "Could not load the plant.")
            Button(onClick = ::load) { Text("Try again") }
            return@Column
        }
        val stage = plantStage(p.totalWaters)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(stage.emoji, style = MaterialTheme.typography.displayLarge)
                Text(stage.label, style = MaterialTheme.typography.titleLarge)
                if (p.name.isNotBlank()) Text("“${p.name}”")
                Text("${p.totalWaters} waters so far")
                watersToNextStage(p.totalWaters)?.let { left ->
                    Text("$left more water${if (left == 1) "" else "s"} to the next stage")
                } ?: Text("Fully grown — tall and sunny! 🌻")
                Text("Planted ${p.plantedAt}")
            }
        }
        val wateredToday = p.lastWatered[user] == todayKey
        Button(
            onClick = {
                busy = true
                scope.launch {
                    repository.waterPlant()
                        .onSuccess { plant = it; status = "Watered! 💧" }
                        .onFailure { status = it.message ?: "Could not water the plant." }
                    busy = false
                }
            },
            enabled = !busy && !wateredToday,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (wateredToday) "Watered today ✓" else if (busy) "Watering…" else "💧 Water the plant")
        }
        if (wateredToday) Text("$user watered today — ${if (user == "Luke") "Charlotte" else "Luke"}, your turn!")
        if (status != null) Text(status!!)
        Spacer(Modifier.height(8.dp))
        Text("Rename the plant", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = newName,
            onValueChange = { newName = it },
            label = { Text("New name (up to 30 characters)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = {
                scope.launch {
                    repository.renamePlant(newName.trim())
                        .onSuccess { plant = it; status = "Renamed!"; newName = "" }
                        .onFailure { status = "Could not rename the plant." }
                }
            },
            enabled = newName.isNotBlank(),
        ) { Text("Rename") }
    }
}
