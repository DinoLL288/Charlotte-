package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.QuestionAnswer
import com.charlotte.luke.nativeapp.data.QuestionNightHistoryResponse
import com.charlotte.luke.nativeapp.data.QuestionNightMeta
import com.charlotte.luke.nativeapp.data.QuestionNightQuestion
import com.charlotte.luke.nativeapp.data.QuestionRoomSocket
import com.charlotte.luke.nativeapp.data.SessionStore
import com.charlotte.luke.nativeapp.data.siteJson
import com.charlotte.luke.nativeapp.logic.formatEntryDateTime
import com.charlotte.luke.nativeapp.logic.formatLongDate
import com.charlotte.luke.nativeapp.logic.perthDateKey
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

/**
 * Question night (question-night.html + question-room-worker).
 * We write questions for the other person; each stays private to its
 * author until we are both online and ready. We start with three
 * questions each and can add more afterward; the other person answers,
 * and the night is saved by date in the history below.
 *
 * Presence and "I'm ready" run over the same WebSocket the website
 * uses (OkHttp, no WebView): the room sends {type: "state", online,
 * ready, open} and the questions only open when both are online and
 * ready. The bank, the draw, the answers and the history are plain
 * REST calls to /api/question-room.
 */
@Composable
fun QuestionNightScreen(repository: CharlotteRepository, user: String) {
    val context = LocalContext.current
    val sessionDate = perthDateKey(perthToday())
    var meta by remember { mutableStateOf<QuestionNightMeta?>(null) }
    var history by remember { mutableStateOf<QuestionNightHistoryResponse?>(null) }
    var questions by remember { mutableStateOf<List<QuestionNightQuestion>>(emptyList()) }
    var sessionQuestionIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var responses by remember { mutableStateOf<Map<String, Map<String, QuestionAnswer>>>(emptyMap()) }
    var online by remember { mutableStateOf<List<String>>(emptyList()) }
    var ready by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var roomOpen by remember { mutableStateOf(false) }
    var connectionStatus by remember { mutableStateOf("Connecting to our shared room…") }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var newQuestion by remember { mutableStateOf("") }
    var answers by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var confirmRemove by remember { mutableStateOf<String?>(null) }
    var connectKey by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    fun loadQuestions() {
        scope.launch {
            repository.questionNightQuestions(sessionDate)
                .onSuccess {
                    questions = it.questions
                    val session = it.questionSessions[sessionDate]
                    sessionQuestionIds = session?.get("questionIds")?.let { ids ->
                        runCatching {
                            siteJson.decodeFromJsonElement(ListSerializer(String.serializer()), ids)
                        }.getOrDefault(emptyList())
                    } ?: emptyList()
                    responses = it.questionResponses[sessionDate] ?: emptyMap()
                }
                .onFailure { status = it.message ?: "Our questions are still locked" }
        }
    }

    val socket = remember {
        QuestionRoomSocket(
            sessionStore = SessionStore(context),
            onState = { onlineList, readyMap, open ->
                // onMessage runs on the OkHttp thread; hop onto the
                // screen's scope like the other screens do — writing
                // Compose state from a background thread is not safe.
                scope.launch {
                    online = onlineList
                    ready = readyMap
                    roomOpen = open
                }
            },
            onRefresh = {
                scope.launch {
                    repository.questionNightMeta(user).onSuccess { meta = it }
                    repository.questionNightHistory().onSuccess { history = it }
                    if (roomOpen) loadQuestions()
                }
            },
            onStatus = { value -> scope.launch { connectionStatus = value } },
        )
    }

    fun loadAll() {
        loading = true
        scope.launch {
            repository.questionNightMeta(user)
                .onSuccess { meta = it }
                .onFailure { status = it.message ?: "Could not load question settings" }
            repository.questionNightHistory()
                .onSuccess { history = it }
                .onFailure { status = it.message ?: "Could not load saved answers" }
            loading = false
        }
    }

    // Live room: connect, ping every 20s, reconnect when it drops.
    LaunchedEffect(connectKey) {
        socket.close()
        // connect() never throws (it guards itself), but a failure
        // here must still never crash the screen.
        try {
            socket.connect(user, sessionDate, fresh = connectKey == 0)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            connectionStatus = "Couldn't reach the live room."
        }
        while (true) {
            delay(20_000)
            socket.sendPing()
        }
    }
    DisposableEffect(Unit) {
        onDispose { socket.close() }
    }
    LaunchedEffect(connectionStatus) {
        if (connectionStatus.contains("Reconnecting")) {
            delay(2_500)
            connectKey += 1
        }
    }
    // When the room opens, pull tonight's questions; when it closes,
    // lock them away again, like the site.
    LaunchedEffect(roomOpen) {
        if (roomOpen) loadQuestions()
        else {
            questions = emptyList()
            sessionQuestionIds = emptyList()
            responses = emptyMap()
        }
    }

    LaunchedEffect(Unit) { loadAll() }

    val other = if (user == "Luke") "Charlotte" else "Luke"
    val myReady = ready[user] == true
    val socketOpen = connectionStatus == "Live room connected."
    val counts = meta?.questionCounts ?: emptyMap()
    val hasThreeEach = (counts["Charlotte"] ?: 0) >= 3 && (counts["Luke"] ?: 0) >= 3
    val used = mutableMapOf("Charlotte" to 0, "Luke" to 0)
    for (q in questions) {
        if (used.containsKey(q.author)) used[q.author] = (used[q.author] ?: 0) + 1
    }
    val hasMore = (counts["Charlotte"] ?: 0) - (used["Charlotte"] ?: 0) > 0 &&
        (counts["Luke"] ?: 0) - (used["Luke"] ?: 0) > 0

    fun refreshAfterMutation() {
        scope.launch {
            repository.questionNightMeta(user).onSuccess { meta = it }
            repository.questionNightHistory().onSuccess { history = it }
            if (roomOpen) loadQuestions()
            socket.sendRefresh()
        }
    }

    fun answerDateLabel(answer: QuestionAnswer?, session: String): String {
        if (answer == null) return ""
        val exact = answer.answeredAt?.let { formatEntryDateTime(it) }.orEmpty()
        if (exact.isNotBlank()) return "Answered $exact"
        if (answer.text.isBlank()) return ""
        return "Answered during the question night on ${formatLongDate(session)} (exact date not recorded)"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Question night", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text("Our questions stay tucked away until we’re both here and ready.", color = SiteMuted)
            if (status != null) Text(status!!, color = SiteNavyHeading)
            Text(connectionStatus, color = SiteMuted, fontSize = 13.sp)
        }
        if (loading) {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = SiteBlue)
                }
            }
        } else {
            item {
                SiteCard {
                    SiteCardInner {
                        Text("We open these together", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                        Text("We both need this page open at the same time, then we each tap ready. Our questions appear only when we’re both online and ready.", color = SiteMuted)
                        for (name in listOf("Charlotte", "Luke")) {
                            val isOnline = online.contains(name)
                            Text(
                                "$name — ${if (isOnline) "Online" else "Offline"}",
                                fontWeight = FontWeight.Bold,
                                color = if (isOnline) Color(0xFF3F6A30) else SiteMuted,
                            )
                        }
                        Text(
                            when {
                                roomOpen -> "We’re both here and ready. Our questions are open together."
                                online.size < 2 -> "Waiting for both of us to be online in this room."
                                else -> "We’re both here. ${if (ready["Charlotte"] == true) "Charlotte is ready. " else "Charlotte still needs to tap ready. "}${if (ready["Luke"] == true) "Luke is ready." else "Luke still needs to tap ready."}"
                            },
                            color = SiteNavyHeading,
                        )
                        Button(
                            onClick = { socket.sendReady(!myReady) },
                            enabled = online.contains(user) && socketOpen,
                            colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                            shape = RoundedCornerShape(999.dp),
                        ) { Text(if (myReady) "I’m ready ✓" else "I’m ready to begin") }
                    }
                }
            }

            item {
                SiteCard {
                    SiteCardInner {
                        Text("Our questions for each other", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                        Text("We write questions for the other person. Each question stays private to its author until we’re both online and ready. We can see each other’s counts, but not the saved question text.", color = SiteMuted)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            for (name in listOf("Charlotte", "Luke")) {
                                val count = counts[name] ?: 0
                                SiteCard(modifier = Modifier.weight(1f)) {
                                    Column(Modifier.padding(12.dp)) {
                                        Text(
                                            "$name → ${if (name == "Charlotte") "Luke" else "Charlotte"}",
                                            fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 13.sp,
                                        )
                                        Text("$count question${if (count == 1) "" else "s"} saved for our next night", color = SiteMuted, fontSize = 13.sp)
                                    }
                                }
                            }
                        }
                        OutlinedTextField(
                            value = newQuestion, onValueChange = { newQuestion = it },
                            label = { Text("What’s one thing we could do together more often?") },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth(),
                            colors = questionFieldColors(), shape = RoundedCornerShape(12.dp),
                        )
                        Button(
                            onClick = {
                                val text = newQuestion.trim()
                                if (text.isBlank()) return@Button
                                busy = true
                                scope.launch {
                                    repository.addQuestionNightQuestion(text)
                                        .onSuccess { newQuestion = ""; status = "My question is saved privately until we’re both ready."; refreshAfterMutation() }
                                        .onFailure { status = it.message ?: "Could not save" }
                                    busy = false
                                }
                            },
                            enabled = !busy,
                            colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                            shape = RoundedCornerShape(999.dp),
                        ) { Text("Save to our question night") }
                        Text(
                            "We have ${counts[user] ?: 0} question${if ((counts[user] ?: 0) == 1) "" else "s"} saved for me to ask $other.",
                            color = SiteMuted, fontSize = 13.sp,
                        )
                        val myBank = meta?.questionItems ?: emptyList()
                        if (myBank.isEmpty()) {
                            Text("I haven’t saved any questions for our next night yet.", color = SiteMuted)
                        } else {
                            Text("My saved questions", fontWeight = FontWeight.Bold, color = SiteNavyHeading)
                            for (item in myBank) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(item.body, color = SiteNavyHeading, modifier = Modifier.weight(1f))
                                    TextButton(onClick = { confirmRemove = item.id }) { Text("Remove", color = Color(0xFF8A4B2D)) }
                                }
                            }
                        }
                    }
                }
            }

            if (roomOpen) {
                item {
                    SiteCard {
                        SiteCardInner {
                            Text("This question night", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                            Text("We each ask the questions we wrote, and the other person answers. We start with three questions each and can add more afterward.", color = SiteMuted)
                            if (sessionQuestionIds.isEmpty()) {
                                Button(
                                    onClick = {
                                        busy = true
                                        scope.launch {
                                            repository.drawQuestionNight(sessionDate)
                                                .onSuccess { loadQuestions(); socket.sendRefresh() }
                                                .onFailure { status = it.message ?: "Could not draw" }
                                            busy = false
                                        }
                                    },
                                    enabled = hasThreeEach && !busy,
                                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                                    shape = RoundedCornerShape(999.dp),
                                ) { Text("Start with three each") }
                                if (!hasThreeEach) {
                                    Text("We each need at least three saved questions before we start.", color = SiteMuted, fontSize = 13.sp)
                                }
                            } else if (hasMore) {
                                TextButton(onClick = {
                                    busy = true
                                    scope.launch {
                                        repository.drawQuestionNight(sessionDate)
                                            .onSuccess { loadQuestions(); socket.sendRefresh() }
                                            .onFailure { status = it.message ?: "Could not draw" }
                                        busy = false
                                    }
                                }) { Text("Ask one more each", color = SiteBlue) }
                            }
                        }
                    }
                }
                for ((index, q) in questions.withIndex()) {
                    val asker = q.author.ifBlank { "one of us" }
                    val recipient = if (asker == "Charlotte") "Luke" else "Charlotte"
                    val saved = responses[q.id]?.get(recipient)
                    item {
                        SiteCard {
                            SiteCardInner {
                                Text("$asker asks $recipient", color = Color(0xFF8A6D2B), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text("${index + 1}. ${q.body}", fontFamily = FontFamily.Serif, fontSize = 19.sp, color = SiteNavyHeading)
                                if (saved != null && saved.text.isNotBlank()) {
                                    Text("$recipient’s answer: ${saved.text}", color = SiteNavyHeading)
                                    val label = answerDateLabel(saved, sessionDate)
                                    if (label.isNotBlank()) Text(label, color = SiteMuted, fontSize = 13.sp)
                                }
                                if (user == recipient) {
                                    OutlinedTextField(
                                        value = answers[q.id] ?: saved?.text.orEmpty(),
                                        onValueChange = { answers = answers + (q.id to it) },
                                        label = { Text("My answer…") }, minLines = 3,
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = questionFieldColors(), shape = RoundedCornerShape(12.dp),
                                    )
                                    Button(
                                        onClick = {
                                            val text = (answers[q.id] ?: saved?.text.orEmpty()).trim()
                                            if (text.isBlank()) return@Button
                                            busy = true
                                            scope.launch {
                                                repository.answerQuestionNight(sessionDate, q.id, text)
                                                    .onSuccess { loadQuestions(); socket.sendRefresh() }
                                                    .onFailure { status = it.message ?: "Could not save" }
                                                busy = false
                                            }
                                        },
                                        enabled = !busy,
                                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                                        shape = RoundedCornerShape(999.dp),
                                    ) { Text("Save my answer") }
                                } else {
                                    Text("$recipient will answer this one.", color = SiteMuted)
                                }
                            }
                        }
                    }
                }
                if (questions.isEmpty() && sessionQuestionIds.isNotEmpty()) {
                    item { Text("We’re both ready. Start with three questions from each of us.", color = SiteMuted) }
                }
            }

            item {
                SiteCard {
                    SiteCardInner {
                        Text("Our saved questions & answers", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                        Text("Our question nights stay here by the night they happened, with the date each answer was saved.", color = SiteMuted)
                        val sessions = history?.questionSessions?.keys?.sortedDescending() ?: emptyList()
                        if (sessions.isEmpty()) {
                            Text("No question nights have been saved yet.", color = SiteMuted)
                        }
                        for (key in sessions) {
                            val archive = history!!.questionSessions[key]!!
                            val sessionResponses = history!!.questionResponses[key] ?: emptyMap()
                            Text(formatLongDate(key), fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 16.sp)
                            if (archive.questionIds.isEmpty()) {
                                Text("No saved questions for this night.", color = SiteMuted)
                            }
                            for ((qIndex, id) in archive.questionIds.withIndex()) {
                                val q = archive.questions[id]
                                if (q == null || q.body.isBlank()) continue
                                val asker = q.author.ifBlank { "one of us" }
                                val recipient = if (asker == "Charlotte") "Luke" else "Charlotte"
                                val pair = sessionResponses[id] ?: emptyMap()
                                val answer = pair[recipient]
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("${qIndex + 1}. $asker asks $recipient: ${q.body}", color = SiteNavyHeading)
                                    Text(
                                        "$recipient’s answer: ${answer?.text?.ifBlank { "Not answered yet" } ?: "Not answered yet"}",
                                        color = SiteMuted,
                                    )
                                    val label = answerDateLabel(answer, key)
                                    if (label.isNotBlank()) Text(label, color = SiteMuted, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    confirmRemove?.let { id ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove question", fontFamily = FontFamily.Serif, color = SiteNavyHeading) },
            text = { Text("Remove this question from my saved list?", color = SiteNavyHeading) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = null
                    scope.launch {
                        repository.deleteQuestionNightQuestion(id)
                            .onSuccess { refreshAfterMutation() }
                            .onFailure { status = it.message ?: "Could not save" }
                    }
                }) { Text("Remove", color = Color(0xFF8A4B2D)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = null }) { Text("Keep it", color = SiteMuted) }
            },
        )
    }
}

@Composable
private fun questionFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = SiteBlue,
    unfocusedBorderColor = Color(0xFFC3D1DA),
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White,
)
