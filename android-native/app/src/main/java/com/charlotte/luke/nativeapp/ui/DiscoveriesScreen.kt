package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.PlayfulFind
import com.charlotte.luke.nativeapp.logic.JOURNEY_STOPS
import com.charlotte.luke.nativeapp.logic.formatEntryDateTime
import com.charlotte.luke.nativeapp.logic.journeySolvedCount
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import com.charlotte.luke.nativeapp.ui.theme.SiteSectionGold
import kotlinx.coroutines.launch

/**
 * Discoveries (discoveries.html + question-room-worker ?view=discoveries
 * and ?view=playful-state): every little thing we find adds tokens.
 * The top board is both token balances; below it, every found thing
 * as an emoji tile, newest first — tap one to see who found it, whether
 * it was rare, and when. Under that, the Grand Journey: the five key
 * words hidden around the site, with the ones already found revealed
 * (the riddles themselves live on the Secrets page).
 */
@Composable
fun DiscoveriesScreen(
    repository: CharlotteRepository,
    user: String,
    onNavigate: (String) -> Unit = {},
) {
    var charlotteTokens by remember { mutableStateOf(0) }
    var lukeTokens by remember { mutableStateOf(0) }
    var finds by remember { mutableStateOf<List<PlayfulFind>>(emptyList()) }
    var journeyFound by remember { mutableStateOf<List<String>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var selected by remember { mutableStateOf<PlayfulFind?>(null) }
    val scope = rememberCoroutineScope()

    fun load() {
        loading = true
        scope.launch {
            repository.playfulState().onSuccess { state ->
                charlotteTokens = state.tokens["Charlotte"] ?: 0
                lukeTokens = state.tokens["Luke"] ?: 0
                finds = state.finds
            }
            repository.discoveries(user).onSuccess { journeyFound = it }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    val newestFirst = finds.reversed()

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Discoveries", fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text(
                "Every little thing we find adds tokens. Spend them in the bubble popping game.",
                color = SiteMuted,
                fontSize = 15.sp,
                lineHeight = 22.sp,
            )
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SiteCard(modifier = Modifier.weight(1f)) {
                    SiteCardInner {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            Text("$charlotteTokens", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = SiteSectionGold)
                            Text("Charlotte tokens", color = SiteMuted, fontSize = 13.sp)
                        }
                    }
                }
                SiteCard(modifier = Modifier.weight(1f)) {
                    SiteCardInner {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            Text("$lukeTokens", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = SiteSectionGold)
                            Text("Luke tokens", color = SiteMuted, fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { onNavigate("bubble-pop") },
                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                    shape = RoundedCornerShape(999.dp),
                ) { Text("Play bubble popping") }
                Button(
                    onClick = { onNavigate("hub") },
                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue.copy(alpha = 0.15f), contentColor = SiteNavyHeading),
                    shape = RoundedCornerShape(999.dp),
                ) { Text("Find more") }
            }
        }

        item {
            Text("All found", fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontSize = 22.sp, color = SiteNavyHeading)
        }
        if (loading) {
            item { CircularProgressIndicator(color = SiteBlue) }
        } else if (newestFirst.isEmpty()) {
            item { Text("No discoveries yet. Tap the hidden things around the pages.", color = SiteMuted) }
        } else {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    newestFirst.chunked(6).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { find ->
                                SiteCard(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { selected = find },
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text(find.emoji.ifBlank { "✨" }, fontSize = 24.sp)
                                    }
                                }
                            }
                            repeat(6 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            selected?.let { find ->
                item {
                    SiteCard {
                        SiteCardInner {
                            Text(
                                "${find.emoji.ifBlank { "✨" }} ${if (find.rare) "Rare find!" else "Found"}",
                                fontWeight = FontWeight.Bold,
                                color = SiteNavyHeading,
                                fontSize = 17.sp,
                            )
                            Text(
                                "Found by ${find.user.ifBlank { "one of us" }}${if (find.at.isNotBlank()) " · ${formatEntryDateTime(find.at)}" else ""}",
                                color = SiteMuted,
                                fontSize = 14.sp,
                            )
                        }
                    }
                }
            }
        }

        item {
            Text("The Grand Journey", fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontSize = 22.sp, color = SiteNavyHeading)
            Text(
                "Five key words hide around the site — one on the Hub, Games, Our Story, Calendar and Milestones. Solve each riddle and they spell a message.",
                color = SiteMuted,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
        }
        item {
            SiteCard {
                SiteCardInner {
                    Text(
                        "${journeySolvedCount(journeyFound.toSet())} of 5 key words found",
                        fontWeight = FontWeight.Bold,
                        color = SiteNavyHeading,
                    )
                    JOURNEY_STOPS.forEach { stop ->
                        val found = journeyFound.contains(stop.id)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(stop.title, color = SiteNavyHeading)
                            Text(
                                if (found) "🗝️ ${stop.word}" else "🔒 ???",
                                color = if (found) SiteSectionGold else SiteMuted,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    Button(
                        onClick = { onNavigate("secrets") },
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Open the Secrets page to solve them") }
                }
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }
}
