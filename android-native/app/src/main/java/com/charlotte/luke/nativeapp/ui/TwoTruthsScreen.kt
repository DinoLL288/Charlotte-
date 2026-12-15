package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.LocalGameStore
import com.charlotte.luke.nativeapp.data.QuestionRoomSocket
import com.charlotte.luke.nativeapp.data.SessionStore
import com.charlotte.luke.nativeapp.data.TWO_TRUTHS_SESSION_DATE
import com.charlotte.luke.nativeapp.data.TwoTruthsState
import com.charlotte.luke.nativeapp.data.siteJson
import com.charlotte.luke.nativeapp.logic.TWO_TRUTHS_CORRECT_GUESS_TOKENS
import com.charlotte.luke.nativeapp.logic.TWO_TRUTHS_MAX_STATEMENT_LENGTH
import com.charlotte.luke.nativeapp.logic.applyLocalTwoTruthsGuess
import com.charlotte.luke.nativeapp.logic.applyLocalTwoTruthsSet
import com.charlotte.luke.nativeapp.logic.displayTwoTruthsStatements
import com.charlotte.luke.nativeapp.logic.normalizeTwoTruthsState
import com.charlotte.luke.nativeapp.logic.twoTruthsOtherUser
import com.charlotte.luke.nativeapp.logic.validateTwoTruthsStatements
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.decodeFromJsonElement

/**
 * Two truths & a lie (two-truths.html + question-room-worker
 * two-truths-*). Write two true things and one fib about yourself,
 * and spot the fib in the other person's three. A right guess earns
 * 3 tokens, awarded through /api/question-room like the other games
 * — live mode only, never in demo mode.
 *
 * Live first: the saved game paints immediately, then the live state
 * is fetched and the socket (room 2000-01-05) refreshes on
 * {type: "two-truths", state}. The Worker deploy is still pending on
 * Luke's side, so until then the live fetch fails and the screen
 * falls back to a per-device game on this phone — write a set, hand
 * the phone over, and the other person guesses on the same device —
 * and says so plainly. It never crashes or hangs when the Worker is
 * unreachable.
 */
@Composable
fun TwoTruthsScreen(repository: CharlotteRepository, user: String) {
    val context = LocalContext.current
    val gameStore = remember { LocalGameStore(context) }
    val scope = rememberCoroutineScope()
    val other = twoTruthsOtherUser(user)

    // Last-known first: the saved game paints immediately, then the
    // live fetch refreshes it.
    var state by remember { mutableStateOf(normalizeTwoTruthsState(gameStore.loadTwoTruthsState())) }
    var live by remember { mutableStateOf(false) }
    var demoMode by remember { mutableStateOf(false) }
    var liveStatus by remember { mutableStateOf("Connecting to our shared room…") }
    var connectKey by remember { mutableStateOf(0) }
    var tokens by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf("") }
    var guessResult by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var statement1 by remember { mutableStateOf("") }
    var statement2 by remember { mutableStateOf("") }
    var statement3 by remember { mutableStateOf("") }
    var liePick by remember { mutableStateOf<Int?>(null) }

    fun saveState(next: TwoTruthsState) {
        state = normalizeTwoTruthsState(next)
        gameStore.saveTwoTruthsState(state)
    }

    // Live sync (two-truths.js): the site opens a socket to room
    // 2000-01-05, pings every 25s, and refreshes on {type:
    // "two-truths", state} — each socket gets its own public view,
    // so the lie stays hidden from the guesser. The socket only
    // opens once the live fetch has succeeded; in demo mode there is
    // nothing to listen to.
    val socket = remember {
        QuestionRoomSocket(
            sessionStore = SessionStore(context),
            onState = { _, _, _ -> },
            onRefresh = {},
            onStatus = { value -> scope.launch { liveStatus = value } },
            onTwoTruths = { json ->
                val incoming = runCatching {
                    val element = json["state"] ?: throw IllegalStateException("No state in two-truths message")
                    siteJson.decodeFromJsonElement(TwoTruthsState.serializer(), element)
                }.getOrNull()
                if (incoming != null) saveState(incoming)
            },
        )
    }
    LaunchedEffect(live, connectKey) {
        socket.close()
        if (!live) return@LaunchedEffect
        socket.connect(user, TWO_TRUTHS_SESSION_DATE)
        while (true) {
            delay(25_000)
            socket.sendPing()
        }
    }
    DisposableEffect(Unit) {
        onDispose { socket.close() }
    }
    LaunchedEffect(liveStatus) {
        if (liveStatus.contains("Reconnecting")) {
            delay(2_500)
            connectKey += 1
        }
    }

    LaunchedEffect(Unit) {
        repository.playfulTokens(user).onSuccess { tokens = it }
        repository.twoTruthsState(user)
            .onSuccess { fresh ->
                saveState(fresh)
                demoMode = false
                live = true
                liveStatus = "Live — playing together."
                status = ""
            }
            .onFailure {
                // The room has not been updated with the live game yet
                // (or we are offline): fall back to a per-device game
                // so the screen still works to try out, and say so
                // plainly.
                live = false
                demoMode = true
                liveStatus = "Playing on this device only."
                status = "Playing on this device only for now — live play switches on once the room is updated."
            }
    }

    val mine = state.sets[user]
    val theirs = other?.let { state.sets[it] }
    val scoreLuke = state.score["Luke"] ?: 0
    val scoreCharlotte = state.score["Charlotte"] ?: 0
    val rounds = state.guesses.size

    fun guess(pick: Int) {
        if (busy || other == null) return
        busy = true
        guessResult = null
        status = "Checking…"
        if (demoMode) {
            val local = applyLocalTwoTruthsGuess(state, user, pick)
            busy = false
            if (!local.ok || local.state == null) {
                status = local.error ?: "Could not guess — try again."
                return
            }
            saveState(local.state)
            if (local.correct) {
                guessResult = "You spotted the lie! 🎉"
                status = "You got it! 🎉 The lie was: “${local.lieStatement}” (+$TWO_TRUTHS_CORRECT_GUESS_TOKENS tokens — on the live site)"
            } else {
                guessResult = "So close — that one was true!"
                status = "Not quite! The lie was: “${local.lieStatement}” — nice try 😄"
            }
            return
        }
        scope.launch {
            repository.guessTwoTruthsLie(user, pick)
                .onSuccess { res ->
                    saveState(TwoTruthsState(sets = res.sets, guesses = res.guesses, score = res.score))
                    if (res.correct) {
                        repository.awardTokens(user, TWO_TRUTHS_CORRECT_GUESS_TOKENS).onSuccess { tokens = it }
                        guessResult = "You spotted the lie! 🎉"
                        status = "You got it! 🎉 The lie was: “${res.lieStatement}” (+$TWO_TRUTHS_CORRECT_GUESS_TOKENS tokens)"
                    } else {
                        guessResult = "So close — that one was true!"
                        status = "Not quite! The lie was: “${res.lieStatement}” — nice try 😄"
                    }
                }
                .onFailure { e ->
                    status = e.message ?: "Could not guess — try again."
                }
            busy = false
        }
    }

    fun saveSet() {
        if (busy || other == null) return
        val checked = validateTwoTruthsStatements(listOf(statement1, statement2, statement3))
        if (!checked.ok) {
            status = checked.error ?: "Write three things about yourself."
            return
        }
        val lie = liePick
        if (lie == null) {
            status = "Tap the 🤥 next to the one that is the lie."
            return
        }
        busy = true
        status = "Saving your three…"
        if (demoMode) {
            val local = applyLocalTwoTruthsSet(state, user, checked.statements, lie)
            busy = false
            if (!local.ok || local.state == null) {
                status = local.error ?: "Could not save — try again."
                return
            }
            saveState(local.state)
            statement1 = ""
            statement2 = ""
            statement3 = ""
            liePick = null
            status = "Saved! Hand the phone to $other and let them guess. (Saved on this device only.)"
            return
        }
        scope.launch {
            repository.submitTwoTruthsSet(user, checked.statements, lie)
                .onSuccess { fresh ->
                    saveState(fresh)
                    statement1 = ""
                    statement2 = ""
                    statement3 = ""
                    liePick = null
                    status = "Saved! $other can guess now. 🤥"
                }
                .onFailure { e ->
                    status = e.message ?: "Could not save — try again."
                }
            busy = false
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Two truths & a lie", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text(
                "Write two true things and one fib about yourself — then spot the fib in the other person's three. A right guess is worth $TWO_TRUTHS_CORRECT_GUESS_TOKENS tokens.",
                color = SiteMuted, fontSize = 13.sp,
            )
            Text(
                "Luke $scoreLuke · Charlotte $scoreCharlotte correct guesses · $rounds round${if (rounds == 1) "" else "s"} played",
                color = SiteMuted, fontSize = 13.sp,
            )
            Text("🪙 $tokens tokens", color = SiteMuted, fontSize = 13.sp)
            Text(liveStatus, color = SiteMuted, fontSize = 13.sp)
            if (demoMode) {
                Text(
                    "Playing on this device only for now — live play switches on once the room is updated.",
                    color = SiteMuted, fontSize = 13.sp,
                )
            }
            if (status.isNotBlank()) Text(status, color = SiteMuted, fontSize = 13.sp)
        }
        // --- Guess their three ---
        item {
            SiteCard {
                SiteCardInner {
                    when {
                        other == null -> {
                            Text("Sign in to play", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp)
                            Text("Sign in as Luke or Charlotte to guess.", color = SiteMuted, fontSize = 13.sp)
                        }
                        theirs == null -> {
                            Text("Nothing to guess yet", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp)
                            Text("$other hasn't written their three yet — nudge them!", color = SiteMuted, fontSize = 13.sp)
                        }
                        theirs.guessed != null -> {
                            Text("You guessed $other's three", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp)
                            val guessed = theirs.guessed!!
                            val lieText = theirs.lie?.let { theirs.statements[it] } ?: ""
                            Text(
                                if (guessed.correct) "You got it right! The lie was: “$lieText”"
                                else "Not quite — the lie was: “$lieText”",
                                color = SiteMuted, fontSize = 13.sp,
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                displayTwoTruthsStatements(theirs).forEachIndexed { displayIndex, text ->
                                    val picked = guessed.pick == displayIndex
                                    val isLie = theirs.order[displayIndex] == theirs.lie
                                    GuessButton(
                                        text = text,
                                        kind = when {
                                            picked && guessed.correct -> "right"
                                            picked -> "wrong"
                                            isLie -> "lie"
                                            else -> "normal"
                                        },
                                        enabled = false,
                                        onClick = {},
                                    )
                                }
                            }
                        }
                        else -> {
                            Text("Spot $other's lie 🤥", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp)
                            Text("Two of these are true. One is a fib. Which one?", color = SiteMuted, fontSize = 13.sp)
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                displayTwoTruthsStatements(theirs).forEachIndexed { displayIndex, text ->
                                    GuessButton(
                                        text = text,
                                        kind = "normal",
                                        enabled = !busy,
                                        onClick = { guess(displayIndex) },
                                    )
                                }
                            }
                            val result = guessResult
                            if (result != null) {
                                Text(result, fontWeight = FontWeight.Bold, color = SiteNavyHeading)
                            }
                        }
                    }
                }
            }
        }
        // --- Your three ---
        item {
            SiteCard {
                SiteCardInner {
                    when {
                        other == null -> {
                            Text("Write your three", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp)
                            Text("Sign in as Luke or Charlotte to write your three.", color = SiteMuted, fontSize = 13.sp)
                        }
                        mine == null -> {
                            Text("Write your three ✍️", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp)
                            Text(
                                "Two truths and one lie — tap the 🤥 next to the fib. Each one under $TWO_TRUTHS_MAX_STATEMENT_LENGTH characters.",
                                color = SiteMuted, fontSize = 13.sp,
                            )
                            val values = listOf(statement1, statement2, statement3)
                            val setters: List<(String) -> Unit> = listOf(
                                { statement1 = it },
                                { statement2 = it },
                                { statement3 = it },
                            )
                            for (i in 0..2) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    OutlinedTextField(
                                        value = values[i],
                                        onValueChange = { setters[i](it.take(TWO_TRUTHS_MAX_STATEMENT_LENGTH)) },
                                        placeholder = { Text("Thing ${i + 1} about you…") },
                                        singleLine = true,
                                        enabled = !busy,
                                        keyboardOptions = KeyboardOptions(imeAction = if (i < 2) ImeAction.Next else ImeAction.Done),
                                        keyboardActions = KeyboardActions(onDone = { saveSet() }),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = Color.White,
                                            unfocusedContainerColor = Color.White,
                                            disabledContainerColor = Color.White.copy(alpha = 0.7f),
                                        ),
                                        modifier = Modifier.weight(1f),
                                    )
                                    RadioButton(
                                        selected = liePick == i,
                                        onClick = { liePick = i },
                                        enabled = !busy,
                                    )
                                    Text("🤥", fontSize = 18.sp)
                                }
                            }
                            Button(
                                onClick = { saveSet() },
                                enabled = !busy,
                                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Save my three")
                            }
                        }
                        else -> {
                            Text("Your three", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                mine.statements.forEachIndexed { i, s ->
                                    Text(
                                        s + if (i == mine.lie) "  — your lie 🤥" else "  — true ✓",
                                        color = SiteNavyHeading,
                                        fontWeight = if (i == mine.lie) FontWeight.Bold else FontWeight.Normal,
                                    )
                                }
                            }
                            val guessed = mine.guessed
                            Text(
                                when {
                                    guessed == null -> "Waiting for $other to guess…"
                                    guessed.correct -> "$other spotted your lie! 🎉"
                                    else -> "$other guessed wrong — your lie fooled them! 😄"
                                },
                                color = SiteMuted, fontSize = 13.sp,
                            )
                        }
                    }
                }
            }
        }
        // --- Recent rounds ---
        item {
            SiteCard {
                SiteCardInner {
                    Text("Recent rounds", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp)
                    val recent = state.guesses.takeLast(5).reversed()
                    if (recent.isEmpty()) {
                        Text("No rounds yet — write your three and let the guessing begin.", color = SiteMuted, fontSize = 13.sp)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (g in recent) {
                                Text(
                                    "${g.by} guessed ${g.about}'s lie — ${if (g.correct) "right! 🎉" else "wrong 😄"}",
                                    color = SiteNavyHeading,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GuessButton(text: String, kind: String, enabled: Boolean, onClick: () -> Unit) {
    val container = when (kind) {
        "right" -> Color(0xFF2E7D4F)
        "wrong" -> Color(0xFFA44A5E)
        "lie" -> Color(0xFFD9EDD9)
        else -> Color.White
    }
    val content = when (kind) {
        "right", "wrong" -> Color.White
        else -> SiteNavyHeading
    }
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = content,
            disabledContainerColor = container,
            disabledContentColor = content,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(text, modifier = Modifier.fillMaxWidth())
    }
}
