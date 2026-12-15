package com.charlotte.luke.nativeapp.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.LocalGameStore
import com.charlotte.luke.nativeapp.logic.AskTheHeartRecentEntry
import com.charlotte.luke.nativeapp.logic.HeartAnswer
import com.charlotte.luke.nativeapp.logic.pickAnswer
import com.charlotte.luke.nativeapp.logic.pushRecent
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Saves the shown answer across rotation: text + mood, since
// rememberSaveable cannot hold a custom type without a Saver.
private val heartAnswerSaver = Saver<HeartAnswer?, List<String>>(
    save = { if (it == null) emptyList() else listOf(it.text, it.mood) },
    restore = { if (it.isEmpty()) null else HeartAnswer(it[0], it[1]) },
)

// Cuts a string to `n` UTF-16 units without splitting an emoji: a
// lone high surrogate at the cut would be saved to SharedPreferences
// as a replacement character. The website's .slice(0, 140) has the
// same quirk.
private fun String.safeTake(n: Int): String {
    val t = take(n)
    return if (t.isNotEmpty() && t.last().isHighSurrogate()) t.dropLast(1) else t
}

// Ask the heart (ask-the-heart.html). A Magic 8-ball style fortune
// teller: think of a yes-or-no question — or type it in — tap the big
// heart, and it answers. Fully client-side, like the site: no API,
// no sign-in needed. The asked count and recent list are kept on
// this device, like the site's localStorage keys.
@Composable
fun AskTheHeartScreen() {
    val context = LocalContext.current
    val gameStore = remember { LocalGameStore(context) }
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }

    var question by rememberSaveable { mutableStateOf("") }
    var thinking by remember { mutableStateOf(false) }
    var answer by rememberSaveable(stateSaver = heartAnswerSaver) { mutableStateOf<HeartAnswer?>(null) }
    var status by remember { mutableStateOf("Ask a question, then tap the heart.") }
    var asked by remember { mutableStateOf(gameStore.loadAskTheHeartAsked()) }
    var recent by remember { mutableStateOf(gameStore.loadAskTheHeartRecent()) }
    var previousText by rememberSaveable { mutableStateOf("") }
    var hasAsked by rememberSaveable { mutableStateOf(asked > 0) }

    // The heart shakes while it is thinking, like the site.
    val shake = remember { Animatable(0f) }
    LaunchedEffect(thinking) {
        if (thinking) {
            while (true) {
                shake.animateTo(8f, tween(60))
                shake.animateTo(-8f, tween(120))
                shake.animateTo(8f, tween(120))
                shake.animateTo(0f, tween(60))
            }
        } else {
            shake.snapTo(0f)
        }
    }

    fun ask() {
        if (thinking) return
        thinking = true
        answer = null
        status = "The heart is thinking…"
        val typed = question.trim().safeTake(140)
        scope.launch {
            delay(900)
            val picked = pickAnswer(previousText = previousText.ifEmpty { null }, question = typed)
            if (picked != null) {
                previousText = picked.text
                asked += 1
                hasAsked = true
                recent = pushRecent(
                    recent,
                    AskTheHeartRecentEntry(q = typed, a = picked.text, mood = picked.mood),
                )
                gameStore.saveAskTheHeartAsked(asked)
                gameStore.saveAskTheHeartRecent(recent)
                answer = picked
                status = if (typed.isNotEmpty()) {
                    "The heart has answered your question."
                } else {
                    "The heart has answered. Ask another any time."
                }
            } else {
                status = "The heart is quiet right now — try again."
            }
            question = ""
            thinking = false
            // The site re-focuses the input after answering, so the
            // keyboard stays up for the next question. The field is
            // only focusable once thinking is off, so wait a frame.
            delay(50)
            focusRequester.requestFocus()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            // The children of one item need a layout of their own —
            // without this Column they would draw on top of each other.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Ask the heart 🔮", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
                Text(
                    "Think of a yes-or-no question — will it rain on our next date, should we watch that film tonight, is it snack time? Type it in or just think it, then tap the heart and let it answer.",
                    color = SiteMuted, fontSize = 13.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HeartPill("🔮 Asked: $asked")
                    HeartPill("💗 The heart knows all*")
                }
            }
        }
        item {
            SiteCard {
                SiteCardInner {
                    Text("Ask away", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp)
                    Text(
                        "Type your question in so the heart can understand it — it stays on this device, and the heart never tells.",
                        color = SiteMuted, fontSize = 13.sp,
                    )
                    OutlinedTextField(
                        value = question,
                        onValueChange = { question = it.safeTake(140) },
                        placeholder = { Text("Type your question… or just think it") },
                        singleLine = true,
                        enabled = !thinking,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { ask() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color.White,
                            unfocusedContainerColor = Color.White,
                            disabledContainerColor = Color.White.copy(alpha = 0.7f),
                        ),
                        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    )
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                            .graphicsLayer { translationX = shake.value },
                        contentAlignment = Alignment.Center,
                    ) {
                        Button(
                            onClick = { ask() },
                            enabled = !thinking,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.Transparent,
                                disabledContainerColor = Color.Transparent,
                            ),
                            elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text("💗", fontSize = 72.sp)
                        }
                    }
                    Text(
                        "Tap the heart for your answer",
                        color = SiteMuted, fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        when {
                            thinking -> "…"
                            answer != null -> answer!!.text
                            else -> "The heart is listening…"
                        },
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            thinking || answer == null -> SiteNavyHeading
                            else -> moodColor(answer!!.mood)
                        },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    )
                    Text(status, color = SiteMuted, fontSize = 13.sp)
                    Button(
                        onClick = { ask() },
                        enabled = !thinking,
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (hasAsked) "Ask another ↻" else "Ask the heart")
                    }
                    Text("Recently asked", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 16.sp)
                    if (recent.isEmpty()) {
                        Text("Nothing asked yet — the heart is waiting.", color = SiteMuted, fontSize = 13.sp)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (entry in recent) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Box(
                                        Modifier.width(4.dp).height(48.dp)
                                            .background(moodBarColor(entry.mood), RoundedCornerShape(2.dp)),
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            if (entry.q.isNotEmpty()) "“${entry.q}”" else "A secret question",
                                            fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 14.sp,
                                        )
                                        Text(entry.a, color = moodColor(entry.mood), fontSize = 13.sp)
                                    }
                                }
                            }
                        }
                    }
                    Text(
                        "* Mostly. The heart is wise, but it has been wrong about the weather before.",
                        color = SiteMuted, fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

// Answer colours from ask-the-heart.html (.answer.mood-*).
private fun moodColor(mood: String): Color = when (mood) {
    "yes" -> Color(0xFF2E7D4F)
    "maybe" -> Color(0xFF8A6D2B)
    else -> Color(0xFFA44A5E)
}

// Recent-item left border colours from ask-the-heart.html
// (.recent-item.mood-*).
private fun moodBarColor(mood: String): Color = when (mood) {
    "yes" -> Color(0xFF2E9E5B)
    "maybe" -> Color(0xFFC9A24A)
    else -> Color(0xFFC07890)
}

@Composable
private fun HeartPill(text: String) {
    Text(
        text,
        color = SiteNavyHeading,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        modifier = Modifier.background(Color.White.copy(alpha = 0.9f), RoundedCornerShape(999.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
    )
}
