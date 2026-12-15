package com.charlotte.luke.nativeapp.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.WishActionResponse
import com.charlotte.luke.nativeapp.data.WishItem
import com.charlotte.luke.nativeapp.logic.formatShortDate
import com.charlotte.luke.nativeapp.logic.sortWishes
import com.charlotte.luke.nativeapp.logic.wishPosition
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteGold
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val nightTop = Color(0xFF0A1930)
private val nightBottom = Color(0xFF1E4066)

/**
 * Wish upon a star (wishes.html + assets/js/wishes.js). Every wish
 * becomes a twinkling star in a shared night sky: tap a star to read
 * the wish, and the other person can grant it — the star turns gold.
 * Wishes do NOT send notifications; the website doesn't either.
 */
@Composable
fun WishesScreen(repository: CharlotteRepository, user: String) {
    val scope = rememberCoroutineScope()

    var items by remember { mutableStateOf<List<WishItem>>(emptyList()) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var addText by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var confirmRemove by remember { mutableStateOf<WishItem?>(null) }

    fun load() {
        loading = true
        error = null
        scope.launch {
            try {
                repository.wishes().onSuccess { items = it.items }
                    .onFailure { error = it.message ?: "Could not load wishes." }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Could not load wishes."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    // Silent refresh: updates the sky without the loading spinner, so
    // a grant from the other phone shows up while the screen is open.
    // Failures are ignored — the last good list stays on screen.
    fun refresh() {
        if (busy) return
        scope.launch {
            try {
                repository.wishes().onSuccess { items = it.items }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Silent: keep the last good list.
            }
        }
    }

    // Poll like the notification bell, so the sky stays fresh while
    // the screen is open.
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            refresh()
        }
    }

    // Refresh when the app comes back to the foreground, like the
    // notification bell's ON_START refresh.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, user) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun runAction(action: suspend () -> Result<WishActionResponse>, successStatus: String) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                action().onSuccess {
                    items = it.items
                    status = successStatus
                }.onFailure {
                    status = it.message ?: "Could not save that wish."
                    // The list may be stale (e.g. the other person
                    // removed this wish) — refresh it so the screen
                    // matches the site.
                    repository.wishes().onSuccess { items = it.items }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = e.message ?: "Could not save that wish."
            } finally {
                busy = false
            }
        }
    }

    fun addWish() {
        val text = addText.trim()
        if (text.isEmpty()) {
            status = "Write your wish first."
            return
        }
        if (busy) return
        busy = true
        status = "Sending your wish to the sky…"
        scope.launch {
            try {
                repository.addWish(text, user).onSuccess {
                    items = it.items
                    addText = ""
                    status = "Your wish is twinkling in the sky."
                }.onFailure {
                    status = it.message ?: "Could not add it"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = e.message ?: "Could not add it"
            } finally {
                busy = false
            }
        }
    }

    val sorted = sortWishes(items)
    val selected = items.find { it.id == selectedId }
    val total = items.size
    val grantedCount = items.count { it.granted }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Wish upon a star ⭐", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
                Text(
                    "Every wish becomes a twinkling star in our sky. Tap a star to read the wish — and grant the ones your love makes.",
                    color = SiteMuted,
                    fontSize = 13.sp,
                )
            }
        }
        item {
            Text(
                if (total == 0) "No wishes in our sky yet"
                else "$total ${if (total == 1) "wish" else "wishes"} in our sky · $grantedCount granted",
                color = SiteNavyHeading,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
            )
        }
        item {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.verticalGradient(0f to nightTop, 1f to nightBottom)),
            ) {
                if (loading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Loading our sky…", color = Color.White, fontSize = 14.sp)
                    }
                } else if (sorted.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(
                            "No wishes yet — make the first one and watch it twinkle.",
                            color = Color.White,
                            fontSize = 15.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    // One shared twinkle clock; each star's twinkle is
                    // staggered once by (index % 7) * 0.45s, like the
                    // site's animation-delay. (A delayMillis in the
                    // tween would re-apply on every repeat instead.)
                    val twinkle = rememberInfiniteTransition(label = "wish-twinkle")
                    sorted.forEachIndexed { index, item ->
                        val alpha by twinkle.animateFloat(
                            initialValue = 0.45f,
                            targetValue = 1f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(
                                    durationMillis = 1400,
                                    easing = FastOutSlowInEasing,
                                ),
                                repeatMode = RepeatMode.Reverse,
                                initialStartOffset = StartOffset((index % 7) * 450),
                            ),
                            label = "wish-star-$index",
                        )
                        val pos = wishPosition(item)
                        val x = (maxWidth * (pos.x / 100.0).toFloat()).coerceIn(16.dp, maxWidth - 16.dp)
                        val y = (maxHeight * (pos.y / 100.0).toFloat()).coerceIn(16.dp, maxHeight - 16.dp)
                        Box(
                            modifier = Modifier
                                .offset(x = x - 16.dp, y = y - 16.dp)
                                .size(32.dp)
                                // Read the animated alpha in the draw
                                // phase, not during composition, so the
                                // sky is not recomposed every frame.
                                .graphicsLayer { this.alpha = alpha }
                                .clickable { selectedId = item.id },
                            contentAlignment = Alignment.Center,
                        ) {
                            // A granted star glows gold, so "turns gold"
                            // is more than an emoji swap.
                            if (item.granted) {
                                Box(
                                    Modifier.size(30.dp)
                                        .background(SiteGold.copy(alpha = 0.30f), CircleShape),
                                )
                            }
                            Text(
                                if (item.granted) "🌟" else "✨",
                                fontSize = if (item.id == selectedId) 28.sp else 22.sp,
                            )
                        }
                    }
                }
            }
        }
        item {
            SiteCard {
                SiteCardInner {
                    if (selected == null) {
                        Text("Tap a star to read the wish behind it.", color = SiteMuted, fontSize = 14.sp)
                    } else {
                        val mine = selected.addedBy == user
                        val addedBy = if (selected.addedBy.isBlank() || selected.addedBy == "Unknown") "Someone" else selected.addedBy
                        val addedOn = formatShortDate(selected.addedAt).takeIf { it.isNotBlank() }
                        Text(selected.text, color = SiteNavyHeading, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(
                            buildString {
                                append("Wished by $addedBy")
                                if (addedOn != null) append(" · wished $addedOn")
                            },
                            color = SiteMuted,
                            fontSize = 13.sp,
                        )
                        if (selected.granted) {
                            val grantedBy = selected.grantedBy.takeIf { it.isNotBlank() && it != "Unknown" }
                            val grantedOn = formatShortDate(selected.grantedAt ?: "").takeIf { it.isNotBlank() }
                            Text(
                                buildString {
                                    append("🌟 Granted")
                                    if (grantedBy != null) append(" by $grantedBy")
                                    if (grantedOn != null) append(" · $grantedOn")
                                },
                                color = SiteNavyHeading,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (!mine && !selected.granted) {
                                Button(
                                    onClick = {
                                        runAction(
                                            action = {
                                                // The list loads once when the screen opens, so
                                                // the other person may have granted this wish
                                                // since. Re-fetch first: if it is already
                                                // granted, fail with a plain message — the
                                                // failure path shows it and refreshes the list,
                                                // so the star shows as granted instead of
                                                // overwriting grantedAt/grantedBy.
                                                val latest = repository.wishes().getOrNull()
                                                if (latest != null && latest.items.any { it.id == selected.id && it.granted }) {
                                                    Result.failure(IllegalStateException("That wish was already granted."))
                                                } else {
                                                    repository.grantWish(selected.id, user)
                                                }
                                            },
                                            successStatus = "Wish granted — its star turned gold.",
                                        )
                                    },
                                    enabled = !busy,
                                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                                ) { Text("Grant this wish ✨") }
                            }
                            if (!mine && selected.granted) {
                                Button(
                                    onClick = {
                                        runAction(
                                            action = { repository.ungrantWish(selected.id) },
                                            successStatus = "Wish is waiting again.",
                                        )
                                    },
                                    enabled = !busy,
                                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                                ) { Text("Undo granted") }
                            }
                            if (mine) {
                                Button(
                                    onClick = { confirmRemove = selected },
                                    enabled = !busy,
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                ) { Text("Remove my wish") }
                            }
                        }
                    }
                }
            }
        }
        item {
            SiteCard {
                SiteCardInner {
                    Text("Make a wish", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                    OutlinedTextField(
                        value = addText,
                        // Truncate a long paste to 200 chars instead of
                        // rejecting it whole; the server truncates too.
                        onValueChange = { addText = it.take(200) },
                        label = { Text("Your wish") },
                        placeholder = { Text("e.g. One day we dance in the rain together") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { addWish() }),
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SiteBlue,
                            unfocusedBorderColor = Color(0xFFC3D1DA),
                            focusedContainerColor = Color.White,
                            unfocusedContainerColor = Color.White,
                        ),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Button(
                        onClick = ::addWish,
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Wish upon a star") }
                    if (status.isNotBlank()) {
                        Text(status, color = SiteMuted, fontSize = 14.sp, textAlign = TextAlign.Center)
                    }
                }
            }
        }
        if (loading) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(color = SiteBlue)
                }
            }
        }
        if (error != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                    Button(onClick = ::load, colors = ButtonDefaults.buttonColors(containerColor = SiteBlue)) {
                        Text("Try again")
                    }
                }
            }
        }
    }

    val toRemove = confirmRemove
    if (toRemove != null) {
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove this wish?", color = SiteNavyHeading) },
            text = { Text("Remove your wish “${toRemove.text}” from the sky?", color = SiteMuted) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = null
                    if (selectedId == toRemove.id) selectedId = null
                    runAction(
                        action = { repository.removeWish(toRemove.id) },
                        successStatus = "Wish removed from the sky.",
                    )
                }) { Text("Remove it", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = null }) { Text("Keep it") }
            },
        )
    }
}
