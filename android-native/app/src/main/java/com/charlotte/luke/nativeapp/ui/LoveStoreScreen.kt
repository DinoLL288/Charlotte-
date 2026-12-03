package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.border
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
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.KissState
import com.charlotte.luke.nativeapp.data.LoveTask
import com.charlotte.luke.nativeapp.logic.LOVE_STORE_ITEMS
import com.charlotte.luke.nativeapp.logic.LoveStoreItem
import com.charlotte.luke.nativeapp.logic.formatEntryDateTime
import com.charlotte.luke.nativeapp.logic.isHiddenKissTask
import com.charlotte.luke.nativeapp.logic.lovePromiseAssignee
import com.charlotte.luke.nativeapp.logic.parseDateKey
import com.charlotte.luke.nativeapp.logic.perthDateKey
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import com.charlotte.luke.nativeapp.ui.theme.SiteSectionGold
import kotlinx.coroutines.launch

/**
 * Love store (love-store.html): spend love tokens on little promises
 * you can do from school or on your nightly call. When you buy one,
 * your partner has to do it — and it lands on the calendar. The ten
 * items and prices are the site's own list; the balance is the live
 * playful-state token count. Above the store, the kiss banner shows
 * whether Charlotte has marked kisses as welcome (only Charlotte can
 * change it — the toggle is hers alone).
 */
@Composable
fun LoveStoreScreen(repository: CharlotteRepository, user: String) {
    var balance by remember { mutableStateOf<Int?>(null) }
    var tasks by remember { mutableStateOf<List<LoveTask>>(emptyList()) }
    var kiss by remember { mutableStateOf<KissState?>(null) }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<LoveStoreItem>(LOVE_STORE_ITEMS[0]) }
    var dueDate by remember { mutableStateOf(perthDateKey(perthToday())) }
    var dueTime by remember { mutableStateOf("18:00") }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val other = lovePromiseAssignee(user)

    fun load() {
        loading = true
        scope.launch {
            repository.playfulTokens(user).onSuccess { balance = it }
            repository.loveTasks().onSuccess { tasks = it }
            repository.kissState(user).onSuccess { kiss = it }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    val visibleTasks = tasks
        .filter { !isHiddenKissTask(it.item) }
        .sortedByDescending { it.createdAt }

    fun buy() {
        if (parseDateKey(dueDate) == null) {
            status = "Choose a date (YYYY-MM-DD)."
            return
        }
        if (!Regex("""^\d{1,2}:\d{2}$""").matches(dueTime)) {
            status = "Choose a time (HH:MM)."
            return
        }
        busy = true
        status = "Buying…"
        scope.launch {
            repository.buyLovePromise(user, selected, dueDate, dueTime, note.trim())
                .onSuccess { newBalance ->
                    balance = newBalance
                    note = ""
                    status = "Bought! ${selected.title} added to calendar."
                    repository.loveTasks().onSuccess { tasks = it }
                }
                .onFailure { status = it.message ?: "Could not buy." }
            busy = false
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Love store", fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text(
                "Spend love tokens on little promises you can do from school or on your nightly call. When you buy one, your partner has to do it — and it lands on the calendar.",
                color = SiteMuted,
                fontSize = 15.sp,
                lineHeight = 22.sp,
            )
        }

        kiss?.let { state ->
            item {
                SiteCard {
                    SiteCardInner {
                        Text(
                            if (state.welcome) "Kisses are welcome again 💛" else "Kisses aren’t currently marked as welcome",
                            fontWeight = FontWeight.Bold,
                            color = SiteNavyHeading,
                            fontSize = 17.sp,
                        )
                        Text(
                            if (state.welcome) {
                                "Charlotte has marked kisses as welcome. This is a general expression of welcome, not pressure or a promise; either person can say no or change their mind at any time."
                            } else {
                                "Charlotte can update this whenever she wants. Please check in with each other and respect a no or a change of mind."
                            },
                            color = SiteMuted,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                        )
                        state.updatedAt?.let { updated ->
                            Text("Updated by Charlotte · ${formatEntryDateTime(updated)}", color = SiteMuted, fontSize = 13.sp)
                        }
                        if (user == "Charlotte") {
                            Button(
                                onClick = {
                                    scope.launch {
                                        repository.setKissWelcome(!state.welcome)
                                            .onSuccess { kiss = it }
                                            .onFailure { status = it.message }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                                shape = RoundedCornerShape(999.dp),
                            ) {
                                Text(if (state.welcome) "Pause this setting" else "Kisses are welcome again")
                            }
                        }
                    }
                }
            }
        }

        item {
            if (loading && balance == null) {
                CircularProgressIndicator(color = SiteBlue)
            } else {
                Text(
                    "Love tokens: ${balance ?: 0}",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = SiteSectionGold,
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LOVE_STORE_ITEMS.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { item ->
                            val isSelected = item.id == selected.id
                            SiteCard(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { selected = item }
                                    .then(
                                        if (isSelected) Modifier.border(2.dp, SiteSectionGold, RoundedCornerShape(18.dp))
                                        else Modifier,
                                    ),
                            ) {
                                SiteCardInner {
                                    Text(item.title, fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 16.sp)
                                    Text("${item.cost} tokens", color = SiteSectionGold, fontWeight = FontWeight.Bold)
                                    Text(item.desc, color = SiteMuted, fontSize = 13.sp, lineHeight = 18.sp)
                                }
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        item {
            SiteCard {
                SiteCardInner {
                    Text("Buy a promise", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp)
                    Text("Buying: ${selected.title} (${selected.cost} tokens) — $other owes this one.", color = SiteMuted, fontSize = 14.sp)
                    OutlinedTextField(
                        value = dueDate,
                        onValueChange = { dueDate = it },
                        label = { Text("Date (YYYY-MM-DD)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = dueTime,
                        onValueChange = { dueTime = it },
                        label = { Text("Time (HH:MM)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Note (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = ::buy,
                        enabled = !busy && (balance ?: 0) >= selected.cost,
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Buy with love tokens") }
                    if ((balance ?: 0) < selected.cost) {
                        Text("Not enough tokens for this one yet.", color = SiteMuted, fontSize = 13.sp)
                    }
                    status?.let { Text(it, color = SiteSectionGold, fontWeight = FontWeight.Bold) }
                }
            }
        }

        item {
            Text("Pending promises", fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontSize = 22.sp, color = SiteNavyHeading)
        }
        if (visibleTasks.isEmpty()) {
            item { Text("No promises yet.", color = SiteMuted) }
        } else {
            items(visibleTasks.size) { index ->
                val task = visibleTasks[index]
                SiteCard {
                    SiteCardInner {
                        Text(
                            buildString {
                                append(task.item)
                                append(" — ")
                                append(if (task.assignee == user) "You owe this" else "They owe this")
                                if (task.isDone) append(" (done)")
                            },
                            fontWeight = FontWeight.Bold,
                            color = SiteNavyHeading,
                        )
                        Text(
                            "From ${task.buyer} · due ${task.dueDate}${if (task.dueTime.isNotBlank()) " ${task.dueTime}" else ""}${if (task.note.isNotBlank()) " · ${task.note}" else ""}",
                            color = SiteMuted,
                            fontSize = 13.sp,
                        )
                        if (task.assignee == user && !task.isDone) {
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        repository.completeLovePromise(user, task.id)
                                            .onSuccess { repository.loveTasks().onSuccess { tasks = it } }
                                            .onFailure { status = it.message }
                                    }
                                },
                            ) { Text("Mark done", color = SiteBlue) }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }
}
