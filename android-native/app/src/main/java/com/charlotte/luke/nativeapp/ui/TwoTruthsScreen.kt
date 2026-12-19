package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.BorderStroke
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    // True once the first live fetch has settled either way; inputs
    // stay disabled until then, so a tap can never take the live
    // branch before we know whether live exists.
    var loaded by remember { mutableStateOf(false) }
    // In demo mode the phone gets handed over, so the acting player
    // can switch without signing out; live mode always plays as the
    // signed-in user.
    var demoUser by remember { mutableStateOf<String?>(null) }
    val actingUser = if (demoMode) demoUser ?: user else user
    val other = twoTruthsOtherUser(actingUser)

    fun saveState(next: TwoTruthsState, demo: Boolean = false) {
        state = normalizeTwoTruthsState(next)
        if (demo) gameStore.saveTwoTruthsDemoState(state) else gameStore.saveTwoTruthsState(state)
    }

    // The Worker answers two-truths calls with this until the deploy
    // lands; a 503 from the Pages function says the room is "not
    // configured". Either one means the live game is not there yet,
    // not that the tap was wrong — fall back to the per-device game.
    fun isRoomNotDeployed(message: String?): Boolean =
        message != null &&
            (message.contains("Unknown question-room action") || message.contains("not configured"))

    fun enterDemoMode(message: String) {
        live = false
        demoMode = true
        liveStatus = "Playing on this device only."
        status = message
        // The live last-known state may hide the other person's lie;
        // demo play uses its own saved game, never the live one.
        state = normalizeTwoTruthsState(gameStore.loadTwoTruthsDemoState())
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
                // onMessage runs on the OkHttp thread; hop onto the
                // screen's scope like onStatus does.
                scope.launch {
                    val incoming = runCatching {
                        val element = json["state"] ?: throw IllegalStateException("No state in two-truths message")
                        siteJson.decodeFromJsonElement(TwoTruthsState.serializer(), element)
                    }.getOrNull()
                    if (incoming != null) saveState(incoming)
                }
            },
        )
    }
    LaunchedEffect(live, connectKey) {
        socket.close()
        if (!live) return@LaunchedEffect
        // connect() never throws (it guards itself), but a failure
        // here must still never crash the screen.
        try {
            socket.connect(user, TWO_TRUTHS_SESSION_DATE, fresh = connectKey == 0)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            liveStatus = "Couldn't reach the live room."
        }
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
        // Tokens load on their own so a slow call can't delay the
        // game fetch (and the fallback below) behind it.
        launch { repository.playfulTokens(user).onSuccess { tokens = it } }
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
                enterDemoMode("Playing on this device only for now — live play switches on once the room is updated.")
            }
        loaded = true
    }

    val mine = state.sets[actingUser]
    val theirs = other?.let { state.sets[it] }
    val scoreLuke = state.score["Luke"] ?: 0
    val scoreCharlotte = state.score["Charlotte"] ?: 0
    val rounds = state.guesses.size

    fun guess(pick: Int) {
        if (!loaded || busy || other == null) return
        busy = true
        guessResult = null
        status = "Checking…"
        if (demoMode) {
            val local = applyLocalTwoTruthsGuess(state, actingUser, pick)
            busy = false
            if (!local.ok || local.state == null) {
                status = local.error ?: "Could not guess — try again."
                return
            }
            saveState(local.state, demo = true)
            if (local.correct) {
                guessResult = "You spotted the lie! 🎉"
                status = "You got it! 🎉 The lie was: “${local.lieStatement}” (no tokens in demo — they're earned in live play)"
            } else {
                guessResult = "So close — that one was true!"
                status = "Not quite! The lie was: “${local.lieStatement}” — nice try 😄"
            }
            return
        }
        scope.launch {
            val result = repository.guessTwoTruthsLie(actingUser, pick)
            val res = result.getOrNull()
            if (res != null) {
                // TwoTruthsGuessResponse has no online list; carry
                // the one we have instead of resetting it to empty.
                saveState(
                    TwoTruthsState(sets = res.sets, guesses = res.guesses, score = res.score, online = state.online),
                )
                if (res.correct) {
                    guessResult = "You spotted the lie! 🎉"
                    // The guess is already recorded server-side, so
                    // the award must survive leaving the screen.
                    val awarded = withContext(NonCancellable) {
                        repository.awardTokens(actingUser, TWO_TRUTHS_CORRECT_GUESS_TOKENS)
                    }
                    awarded.onSuccess { tokens = it }
                    status = if (awarded.isSuccess) {
                        "You got it! 🎉 The lie was: “${res.lieStatement}” (+$TWO_TRUTHS_CORRECT_GUESS_TOKENS tokens)"
                    } else {
                        "You got it! 🎉 The lie was: “${res.lieStatement}” — but the $TWO_TRUTHS_CORRECT_GUESS_TOKENS tokens couldn't be added. Check your connection."
                    }
                } else {
                    guessResult = "So close — that one was true!"
                    status = "Not quite! The lie was: “${res.lieStatement}” — nice try 😄"
                }
            } else {
                val message = result.exceptionOrNull()?.message ?: "Could not guess — try again."
                if (isRoomNotDeployed(message)) {
                    enterDemoMode("Playing on this device only for now — live play switches on once the room is updated.")
                } else {
                    status = message
                }
            }
            busy = false
        }
    }

    fun saveSet() {
        if (!loaded || busy || other == null) return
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
            val local = applyLocalTwoTruthsSet(state, actingUser, checked.statements, lie)
            busy = false
            if (!local.ok || local.state == null) {
                status = local.error ?: "Could not save — try again."
                return
            }
            saveState(local.state, demo = true)
            statement1 = ""
            statement2 = ""
            statement3 = ""
            liePick = null
            status = "Saved! Hand the phone to $other and let them guess. (Saved on this device only.)"
            return
        }
        scope.launch {
            val result = repository.submitTwoTruthsSet(actingUser, checked.statements, lie)
            val fresh = result.getOrNull()
            if (fresh != null) {
                saveState(fresh.copy(online = state.online))
                statement1 = ""
                statement2 = ""
                statement3 = ""
                liePick = null
                status = "Saved! $other can guess now. 🤥"
            } else {
                val message = result.exceptionOrNull()?.message ?: "Could not save — try again."
                if (isRoomNotDeployed(message)) {
                    // The typed statements stay in the form, so the
                    // set can be saved again as a demo round.
                    enterDemoMode("Playing on this device only for now — live play switches on once the room is updated.")
                } else {
                    status = message
                }
            }
            busy = false
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            // One Column, not bare siblings: several composables in
            // a LazyColumn item{} without a layout draw on top of
            // each other (the v14/v15 header bug, same class).
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                if (demoMode && other != null) {
                    // Demo play is one phone handed back and forth:
                    // switch who is acting without signing out. The
                    // typed set is cleared so one player's half-typed
                    // three can't be saved as the other's.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "Playing as $actingUser on this device",
                            color = SiteMuted, fontSize = 13.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = {
                                demoUser = other
                                statement1 = ""
                                statement2 = ""
                                statement3 = ""
                                liePick = null
                                guessResult = null
                                status = ""
                            },
                            enabled = loaded && !busy,
                            colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                        ) {
                            Text("Switch to $other")
                        }
                    }
                }
                if (status.isNotBlank()) Text(status, color = SiteMuted, fontSize = 13.sp)
            }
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
                            // The bold result line used to sit in the
                            // unguessed branch, so it never painted
                            // once the card switched — show it here.
                            val result = guessResult
                            if (result != null) {
                                Text(result, fontWeight = FontWeight.Bold, color = SiteNavyHeading)
                            }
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
                                        enabled = loaded && !busy,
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
                        mine == null || mine.guessed != null -> {
                            // A guessed round is finished: say so,
                            // then offer the next round. Before this
                            // the form only showed with no set at all,
                            // so each person got one round total.
                            val finished = mine?.guessed
                            if (finished != null) {
                                Text(
                                    if (finished.correct) "$other spotted your lie! 🎉"
                                    else "$other guessed wrong — your lie fooled them! 😄",
                                    color = SiteMuted, fontSize = 13.sp,
                                )
                            }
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
                                        enabled = loaded && !busy,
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
                                        enabled = loaded && !busy,
                                    )
                                    Text("🤥", fontSize = 18.sp)
                                }
                            }
                            Button(
                                onClick = { saveSet() },
                                enabled = loaded && !busy,
                                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Save my three")
                            }
                        }
                        else -> {
                            // Only reached while a set is waiting to
                            // be guessed; a guessed set shows the
                            // form again (branch above).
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
                            Text(
                                "Waiting for $other to guess…",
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
    // Colours match the website's guess buttons (two-truths.html):
    // a light tint with a coloured border, dark text.
    val container = when (kind) {
        "right" -> Color(0xFFE6F7EC)
        "wrong" -> Color(0xFFFDEEEE)
        "lie" -> Color(0xFFFFF7DF)
        else -> Color.White
    }
    val border = when (kind) {
        "right" -> Color(0xFF2E9E5B)
        "wrong" -> Color(0xFFDD6666)
        "lie" -> Color(0xFFE6A817)
        else -> null
    }
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = SiteNavyHeading,
            disabledContainerColor = container,
            disabledContentColor = SiteNavyHeading,
        ),
        border = border?.let { BorderStroke(2.dp, it) },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(text, modifier = Modifier.fillMaxWidth())
    }
}
