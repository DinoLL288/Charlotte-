package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.LocalGameStore
import com.charlotte.luke.nativeapp.logic.JOURNEY_FINAL_MESSAGE
import com.charlotte.luke.nativeapp.logic.JOURNEY_REWARD_ID
import com.charlotte.luke.nativeapp.logic.JOURNEY_STOPS
import com.charlotte.luke.nativeapp.logic.SECRETS_RIDDLE_LINES
import com.charlotte.luke.nativeapp.logic.SECRETS_STARS
import com.charlotte.luke.nativeapp.logic.SECRETS_WHISPERS
import com.charlotte.luke.nativeapp.logic.isJourneyComplete
import com.charlotte.luke.nativeapp.logic.isJourneyCorrectAnswer
import com.charlotte.luke.nativeapp.logic.isSecretsRiddleAnswer
import com.charlotte.luke.nativeapp.logic.journeyCollectedWords
import com.charlotte.luke.nativeapp.logic.journeyNextUnsolvedStop
import com.charlotte.luke.nativeapp.logic.journeySolvedCount
import com.charlotte.luke.nativeapp.logic.secretsMergeFound
import com.charlotte.luke.nativeapp.logic.secretsProgress
import com.charlotte.luke.nativeapp.logic.secretsStageLabel
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.launch

/**
 * Secrets & the Grand Journey (secrets.html + assets/js/secrets.js +
 * assets/js/journey.js).
 *
 * Secrets: three stages, one secret. First find the three hidden
 * whispers — each reveals a line of a riddle. Solve the riddle to wake
 * the starlight, then catch all five glimmers to unlock the secret.
 * On the website the whispers and glimmers are faint shimmering spots
 * over a picture; here they are tiles in a grid instead — same three
 * whispers, same riddle, same five glimmers, same stages.
 *
 * Grand Journey: five key words hide on five pages (Hub, Games, Our
 * Story, Calendar, Milestones). The website shows one clue at a time
 * as a little gold key on each of those pages; the native app has no
 * floating key on other screens, so this screen carries all five
 * clues in one place — same riddles, same answers, same words, same
 * final message. Progress is saved on this device and mirrored to the
 * server best-effort via the question-room 'discover' action, so it
 * stays shared between both phones when online.
 */
@Composable
fun SecretsScreen(repository: CharlotteRepository, user: String) {
    val context = LocalContext.current
    val gameStore = remember { LocalGameStore(context) }
    var found by remember { mutableStateOf(gameStore.loadSecretsFound()) }
    var journeySolved by remember { mutableStateOf(gameStore.loadJourneySolved()) }
    var status by remember { mutableStateOf<String?>(null) }
    var riddleAnswer by remember { mutableStateOf("") }
    var riddleHintShown by remember { mutableStateOf(false) }
    val stopAnswers = remember { mutableStateMapOf<String, String>() }
    val stopHints = remember { mutableStateMapOf<String, Int>() }
    val scope = rememberCoroutineScope()

    // Merge the shared record, like secrets.js does on load.
    LaunchedEffect(Unit) {
        repository.discoveries(user).onSuccess { shared ->
            val merged = secretsMergeFound(found, shared)
            if (merged != found) {
                found = merged
                gameStore.saveSecretsFound(merged)
            }
            val journeyMerged = journeySolved + shared.filter { id -> JOURNEY_STOPS.any { it.id == id } }
            if (journeyMerged != journeySolved) {
                journeySolved = journeyMerged
                gameStore.saveJourneySolved(journeyMerged)
            }
        }
    }

    val progress = secretsProgress(found)
    val journeyComplete = isJourneyComplete(journeySolved)

    fun report(id: String) {
        scope.launch { repository.reportDiscovery(user, id) }
    }

    fun find(id: String) {
        if (found.contains(id)) return
        found = secretsMergeFound(found, listOf(id))
        gameStore.saveSecretsFound(found)
        report(id)
        val p = secretsProgress(found)
        status = when {
            p.complete -> "All secrets found! 🎉"
            id in SECRETS_WHISPERS -> if (p.whispers >= 3) "All three whispers found. The riddle is waiting…"
            else "A whisper found — ${3 - p.whispers} more hiding in the shimmer."
            id in SECRETS_STARS -> if (p.stars >= 5) "All secrets found! 🎉"
            else "Starlight caught — ${5 - p.stars} more glimmers."
            else -> null
        }
    }

    fun tryRiddle() {
        if (riddleAnswer.isBlank()) return
        if (isSecretsRiddleAnswer(riddleAnswer)) {
            found = secretsMergeFound(found, listOf("riddle"))
            gameStore.saveSecretsFound(found)
            report("riddle")
            status = "The riddle opens… the starlight wakes. ✨"
        } else {
            status = "Not quite — listen to the whispers again."
        }
    }

    fun tryJourney(stopId: String) {
        val stop = JOURNEY_STOPS.firstOrNull { it.id == stopId } ?: return
        val guess = stopAnswers[stopId].orEmpty()
        if (guess.isBlank()) return
        if (isJourneyCorrectAnswer(stop, guess)) {
            val next = journeySolved + stopId
            val wasComplete = isJourneyComplete(next)
            journeySolved = next
            gameStore.saveJourneySolved(next)
            report(stopId)
            if (wasComplete && !isJourneyComplete(journeySolved - stopId)) {
                report(JOURNEY_REWARD_ID)
                scope.launch { repository.reportRareFind(user, "🗝️") }
                status = "That was the last one — the final secret is waiting below! ✨"
            } else {
                status = "Key word found: ${stop.word} 🎉 — ${journeySolvedCount(next)} of 5 found."
            }
        } else {
            status = "Not quite — read the riddle once more."
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Secrets & surprises", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text("Some things are barely there. Listen close, look closer — every whisper leads somewhere.", color = SiteMuted)
            Text(secretsStageLabel(progress), color = SiteNavyHeading, fontWeight = FontWeight.Bold)
            Text(
                if (!progress.riddleSolved) "Whispers: ${progress.whispers}/3" else "Starlight: ${progress.stars}/5",
                color = SiteMuted,
            )
            if (status != null) Text(status!!, color = SiteNavyHeading)
        }

        item {
            SiteSectionTitle("Hidden whispers")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                for (id in SECRETS_WHISPERS) {
                    val isFound = found.contains(id)
                    Button(
                        onClick = { find(id) },
                        enabled = !isFound,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isFound) Color(0xFFFFF3CF) else Color(0xFFF1F8FC),
                            contentColor = SiteNavyHeading,
                            disabledContainerColor = Color(0xFFFFF3CF),
                            disabledContentColor = SiteNavyHeading,
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(if (isFound) "🖼️" else "✦", fontSize = 22.sp)
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                for ((index, id) in SECRETS_WHISPERS.withIndex()) {
                    val line = if (found.contains(id)) SECRETS_RIDDLE_LINES[id] else "??? — a whisper is hiding somewhere above."
                    Text("${index + 1}. $line", color = SiteMuted, fontSize = 14.sp)
                }
            }
        }

        if (progress.whispers >= 3 && !progress.riddleSolved) {
            item {
                SiteCard {
                    SiteCardInner {
                        Text("🔮 The riddle", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                        Text("Three whispers, one answer. What am I?", color = SiteNavyHeading)
                        OutlinedTextField(
                            value = riddleAnswer, onValueChange = { riddleAnswer = it },
                            label = { Text("One word…") }, singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SiteBlue, unfocusedBorderColor = Color(0xFFC3D1DA), focusedContainerColor = Color.White, unfocusedContainerColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = ::tryRiddle,
                                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                                shape = RoundedCornerShape(999.dp),
                            ) { Text("Unlock the starlight") }
                            TextButton(onClick = { riddleHintShown = true }) { Text("Need a nudge?", color = SiteBlue) }
                        }
                        if (riddleHintShown) {
                            Text("It lives in photos, journals and letters — six letters, or eight if you count them all.", color = SiteMuted, fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        if (progress.riddleSolved) {
            item {
                SiteSectionTitle("Glimmers of starlight")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    for (id in SECRETS_STARS) {
                        val isFound = found.contains(id)
                        Button(
                            onClick = { find(id) },
                            enabled = !isFound,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isFound) Color(0xFFFFF3CF) else Color(0xFFF1F8FC),
                                contentColor = SiteNavyHeading,
                                disabledContainerColor = Color(0xFFFFF3CF),
                                disabledContentColor = SiteNavyHeading,
                            ),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(if (isFound) "✨" else "✦", fontSize = 22.sp)
                        }
                    }
                }
            }
        }

        if (progress.complete) {
            item {
                SiteCard {
                    SiteCardInner {
                        Text("🎉 You found all the secrets!", fontFamily = FontFamily.Serif, fontSize = 22.sp, color = SiteNavyHeading)
                        Text("The starlight was yours all along.", color = SiteMuted)
                        Text("Now take the Grand Journey below — five more key words are hiding across the whole site.", color = SiteMuted)
                    }
                }
            }
        }

        item {
            SiteSectionTitle("The Grand Journey")
            Text(
                "Five key words are hidden across the whole site — one on each page below. Find the little gold key, solve its riddle, and collect the word. Gather all five to unlock the final secret.",
                color = SiteMuted,
            )
            val next = journeyNextUnsolvedStop(journeySolved)
            Text(
                if (journeyComplete) "The trail is complete — every key word found. ✨"
                else if (journeySolved.isEmpty()) "First clue: look for the little gold key on the Hub."
                else "Next clue: look for the little gold key on the ${next?.pageName}.",
                color = SiteNavyHeading, fontWeight = FontWeight.Bold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                for (word in journeyCollectedWords(journeySolved)) {
                    SiteCard(modifier = Modifier.weight(1f)) {
                        Column(Modifier.padding(vertical = 10.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                            Text(word ?: "?", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        for (stop in JOURNEY_STOPS) {
            val solved = journeySolved.contains(stop.id)
            item {
                SiteCard {
                    SiteCardInner {
                        Text(stop.title, fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                        Text(stop.riddle, color = SiteNavyHeading, fontSize = 15.sp)
                        if (solved) {
                            Text("Key word found: ${stop.word} ✓", color = SiteNavyHeading, fontWeight = FontWeight.Bold)
                            Text(stop.next, color = SiteMuted, fontSize = 13.sp)
                        } else {
                            OutlinedTextField(
                                value = stopAnswers[stop.id].orEmpty(),
                                onValueChange = { stopAnswers[stop.id] = it },
                                label = { Text("One word…") }, singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SiteBlue, unfocusedBorderColor = Color(0xFFC3D1DA), focusedContainerColor = Color.White, unfocusedContainerColor = Color.White),
                                shape = RoundedCornerShape(12.dp),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { tryJourney(stop.id) },
                                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                                    shape = RoundedCornerShape(999.dp),
                                ) { Text("Unlock the key word") }
                                TextButton(onClick = {
                                    val shown = stopHints[stop.id] ?: 0
                                    if (shown < stop.hints.size) stopHints[stop.id] = shown + 1
                                }) {
                                    Text(
                                        if ((stopHints[stop.id] ?: 0) >= stop.hints.size) "That's all the nudges — you've got this!"
                                        else "Need a nudge?",
                                        color = SiteBlue,
                                    )
                                }
                            }
                            val shown = stopHints[stop.id] ?: 0
                            if (shown > 0) {
                                Text(stop.hints[shown - 1], color = SiteMuted, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }

        if (journeyComplete) {
            item {
                SiteCard {
                    SiteCardInner {
                        Text("✨ $JOURNEY_FINAL_MESSAGE", fontFamily = FontFamily.Serif, fontSize = 22.sp, color = SiteNavyHeading)
                        Text(
                            "You did it — every key word, every page, all the way home. Every day with you is the adventure: the games, the revision, the quiet days, all of it. You are my favourite adventure. 💛",
                            color = SiteNavyHeading,
                        )
                    }
                }
            }
        }
    }
}
