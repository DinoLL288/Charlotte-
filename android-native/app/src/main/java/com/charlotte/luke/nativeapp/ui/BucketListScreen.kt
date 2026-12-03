package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.BucketItem
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.logic.formatShortDate
import com.charlotte.luke.nativeapp.logic.sortBucketItems
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.launch

/**
 * Bucket list (bucket-list.html + assets/js/bucket-list.js +
 * functions/api/bucket-list.js): things we want to do together.
 * Undone first in added order, done after (most recently ticked
 * first), struck through. Each item records who added it and, when
 * done, when and by whom.
 */
@Composable
fun BucketListScreen(repository: CharlotteRepository, user: String) {
    var items by remember { mutableStateOf<List<BucketItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var confirmRemove by remember { mutableStateOf<BucketItem?>(null) }
    val scope = rememberCoroutineScope()

    fun load() {
        loading = true
        scope.launch {
            repository.bucketList()
                .onSuccess { items = it; status = null }
                .onFailure { status = "Could not load the bucket list." }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    val done = items.count { it.done }
    val sorted = sortBucketItems(items)

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Bucket list", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text(
                if (items.isEmpty()) "Nothing on the list yet"
                else "$done of ${items.size} done",
                color = SiteMuted,
            )
            if (items.isNotEmpty()) {
                LinearProgressIndicator(
                    progress = { done / items.size.toFloat() },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                    color = Color(0xFF7FB069), trackColor = Color(0xFFDBE8EF),
                )
            }
        }
        item {
            SiteCard {
                SiteCardInner {
                    OutlinedTextField(
                        value = text, onValueChange = { text = it },
                        label = { Text("Something we want to do together…") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SiteBlue, unfocusedBorderColor = Color(0xFFC3D1DA), focusedContainerColor = Color.White, unfocusedContainerColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Button(
                        onClick = {
                            if (text.isBlank()) { status = "Write something for the bucket list first."; return@Button }
                            busy = true
                            scope.launch {
                                repository.addBucketItem(text.trim())
                                    .onSuccess { items = it; text = ""; status = "Added to the list." }
                                    .onFailure { status = it.message ?: "Could not add it." }
                                busy = false
                            }
                        },
                        enabled = !busy,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                    ) { Text(if (busy) "Adding…" else "Add to the list") }
                    if (status != null) Text(status!!, color = SiteMuted)
                }
            }
        }
        if (loading) {
            item { CircularProgressIndicator(color = SiteBlue) }
        } else if (items.isEmpty()) {
            item {
                SiteCard {
                    SiteCardInner {
                        Text("Add the first thing you want to do together — a place, a trip, a silly little dream.", color = SiteMuted)
                    }
                }
            }
        } else {
            items(sorted, key = { it.id }) { item ->
                SiteCard {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = item.done,
                            onCheckedChange = {
                                scope.launch {
                                    repository.toggleBucketItem(item.id, it)
                                        .onSuccess { items = it }
                                        .onFailure { status = it.message ?: "Could not update it." }
                                }
                            },
                            colors = CheckboxDefaults.colors(checkedColor = SiteBlue),
                        )
                        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                            Text(
                                item.text,
                                fontWeight = FontWeight.Bold, color = SiteNavyHeading,
                                textDecoration = if (item.done) TextDecoration.LineThrough else null,
                            )
                            val meta = if (item.done) {
                                buildList {
                                    if (item.doneAt != null) add("done on ${formatShortDate(item.doneAt)}")
                                    if (item.doneBy.isNotBlank() && item.doneBy != "Unknown") add("by ${item.doneBy}")
                                }.joinToString(" · ")
                            } else {
                                "added" + if (item.addedBy.isNotBlank() && item.addedBy != "Unknown") " by ${item.addedBy}" else ""
                            }
                            if (meta.isNotBlank()) Text(meta, color = SiteMuted, fontSize = 13.sp)
                        }
                        TextButton(onClick = { confirmRemove = item }) {
                            Text("Remove", color = Color(0xFF8A5238))
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }

    confirmRemove?.let { item ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove from the bucket list?", color = SiteNavyHeading) },
            text = { Text("Remove “${item.text}”?", color = SiteMuted) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = null
                    scope.launch {
                        repository.removeBucketItem(item.id)
                            .onSuccess { items = it }
                            .onFailure { status = it.message ?: "Could not remove it." }
                    }
                }) { Text("Remove it", color = Color(0xFF8A5238)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = null }) { Text("Keep it") }
            },
        )
    }
}
