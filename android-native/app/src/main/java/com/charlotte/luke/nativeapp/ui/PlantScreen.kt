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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.PlantResponse
import com.charlotte.luke.nativeapp.logic.formatWaterLogTime
import com.charlotte.luke.nativeapp.logic.perthDateKey
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.logic.plantStage
import com.charlotte.luke.nativeapp.logic.watersToNextStage
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.launch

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
            repository.plant().onSuccess { plant = it; status = null }.onFailure { status = "Could not load the plant." }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Our plant", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text("Water it together and watch it grow.", color = SiteMuted)
        }
        if (loading) {
            item { CircularProgressIndicator(color = SiteBlue) }
        } else {
            val p = plant
            if (p == null) {
                item {
                    Text(status ?: "Could not load the plant.", color = Color(0xFFA1443A))
                    Button(onClick = ::load, shape = RoundedCornerShape(999.dp), colors = ButtonDefaults.buttonColors(containerColor = SiteBlue)) { Text("Try again") }
                }
            } else {
                val stage = plantStage(p.totalWaters)
                val toNext = watersToNextStage(p.totalWaters)
                val progress = (p.totalWaters.coerceAtMost(25) / 25f)
                item {
                    SiteCard {
                        SiteCardInner {
                            Text(stage.emoji, fontSize = 56.sp)
                            if (p.name.isNotBlank()) Text(p.name, fontFamily = FontFamily.Serif, fontSize = 28.sp, color = SiteNavyHeading)
                            Text(stage.label, fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp)
                            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)), color = Color(0xFF7FB069), trackColor = Color(0xFFDBE8EF))
                            Text(toNext?.let { " more water to the next stage" } ?: "Fully grown — tall and sunny! 🌻", color = SiteMuted)
                            Text("${p.totalWaters} waters so far · Planted ${p.plantedAt}", color = SiteMuted, fontSize = 13.sp)
                        }
                    }
                }
                val wateredToday = p.lastWatered[user] == todayKey
                item {
                    SiteCard {
                        SiteCardInner {
                            Text(if (wateredToday) "Watered today ✓" else "Ready for water", fontWeight = FontWeight.Bold, color = SiteNavyHeading)
                            if (wateredToday) Text("$user watered today — ${if (user == "Luke") "Charlotte" else "Luke"}, your turn!", color = SiteMuted)
                            Button(
                                onClick = {
                                    busy = true
                                    scope.launch {
                                        repository.waterPlant().onSuccess { plant = it; status = "Watered! 💧" }.onFailure { status = it.message ?: "Could not water the plant." }
                                        busy = false
                                    }
                                },
                                enabled = !busy && !wateredToday,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                            ) { Text(if (wateredToday) "Watered today ✓" else if (busy) "Watering…" else "💧 Water the plant") }
                            if (status != null) Text(status!!, color = SiteMuted)
                        }
                    }
                }
                item {
                    SiteSectionTitle("Water log")
                    SiteCard {
                        SiteCardInner {
                            // The website's plant page does not show the
                            // log, but /api/plant returns it (functions/api/plant.js,
                            // up to 200 entries, newest last) — who watered
                            // and when, newest first.
                            val log = p.log.asReversed()
                            if (log.isEmpty()) {
                                Text("No waterings yet — be the first!", color = SiteMuted)
                            } else {
                                Text("${p.totalWaters} waterings so far", color = SiteMuted, fontSize = 13.sp)
                                log.take(30).forEach { entry ->
                                    Row(
                                        Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text("💧 ${entry.by.ifBlank { "Someone" }}", color = SiteNavyHeading, fontWeight = FontWeight.Medium)
                                        Text(formatWaterLogTime(entry.at), color = SiteMuted, fontSize = 13.sp)
                                    }
                                }
                                if (log.size > 30) {
                                    Text("…and ${log.size - 30} more", color = SiteMuted, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
                item {
                    SiteSectionTitle("Rename the plant")
                    SiteCard {
                        SiteCardInner {
                            OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text("New name (up to 30 characters)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SiteBlue, unfocusedBorderColor = Color(0xFFC3D1DA), focusedContainerColor = Color.White, unfocusedContainerColor = Color.White), shape = RoundedCornerShape(12.dp))
                            Button(onClick = { scope.launch { repository.renamePlant(newName.trim()).onSuccess { plant = it; status = "Renamed!"; newName = "" }.onFailure { status = "Could not rename the plant." } } }, enabled = newName.isNotBlank(), shape = RoundedCornerShape(999.dp), colors = ButtonDefaults.buttonColors(containerColor = SiteBlue)) { Text("Rename") }
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }
        }
    }
}
