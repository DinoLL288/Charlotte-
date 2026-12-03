package com.charlotte.luke.nativeapp.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.WishlistItem
import com.charlotte.luke.nativeapp.logic.formatShortDate
import com.charlotte.luke.nativeapp.logic.formatWishlistPrice
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.launch

/**
 * Wishlist (wishlist.html + assets/js/wishlist.js +
 * functions/api/wishlist.js): things we want, or want to buy each
 * other. Items carry a name, an optional link and price, who added
 * them, and a bought state (who bought it, when). Open items first,
 * bought items after.
 */
@Composable
fun WishlistScreen(repository: CharlotteRepository, user: String) {
    var items by remember { mutableStateOf<List<WishlistItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var confirmRemove by remember { mutableStateOf<WishlistItem?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun load() {
        loading = true
        scope.launch {
            repository.wishlist()
                .onSuccess { items = it; status = null }
                .onFailure { status = "Could not load the wishlist." }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    val open = items.filter { !it.bought }
    val done = items.filter { it.bought }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Wishlist", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text(
                if (items.isEmpty()) "Nothing on the list yet — add something you want, or something for each other."
                else "${done.size} of ${items.size} bought",
                color = SiteMuted,
            )
            Text("Wishing as $user.", color = SiteMuted, fontSize = 13.sp)
        }
        item {
            SiteCard {
                SiteCardInner {
                    Text("Add a wish", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = SiteNavyHeading)
                    OutlinedTextField(
                        value = name, onValueChange = { name = it },
                        label = { Text("What do you want?") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SiteBlue, unfocusedBorderColor = Color(0xFFC3D1DA), focusedContainerColor = Color.White, unfocusedContainerColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                    )
                    OutlinedTextField(
                        value = link, onValueChange = { link = it },
                        label = { Text("Link (optional)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SiteBlue, unfocusedBorderColor = Color(0xFFC3D1DA), focusedContainerColor = Color.White, unfocusedContainerColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                    )
                    OutlinedTextField(
                        value = price, onValueChange = { price = it },
                        label = { Text("Price (optional, e.g. \$25)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SiteBlue, unfocusedBorderColor = Color(0xFFC3D1DA), focusedContainerColor = Color.White, unfocusedContainerColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Button(
                        onClick = {
                            if (name.isBlank()) { status = "Give it a name first."; return@Button }
                            busy = true
                            scope.launch {
                                repository.addWishlistItem(name.trim(), link.trim(), price.trim())
                                    .onSuccess { items = it; name = ""; link = ""; price = ""; status = null }
                                    .onFailure { status = it.message ?: "Could not add that wish." }
                                busy = false
                            }
                        },
                        enabled = !busy,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                    ) { Text(if (busy) "Adding…" else "Add to wishlist") }
                    if (status != null) Text(status!!, color = SiteMuted)
                }
            }
        }
        if (loading) {
            item { CircularProgressIndicator(color = SiteBlue) }
        } else {
            if (open.isEmpty() && done.isEmpty()) {
                item {
                    SiteCard {
                        SiteCardInner { Text("Nothing waiting — add the first wish above.", color = SiteMuted) }
                    }
                }
            } else {
                items(open, key = { it.id }) { item ->
                    WishRow(item, context, onToggle = {
                        scope.launch {
                            repository.setWishlistBought(item.id, !item.bought)
                                .onSuccess { items = it }
                                .onFailure { status = it.message ?: "Could not update that wish." }
                        }
                    }, onRemove = { confirmRemove = item })
                }
                if (done.isNotEmpty()) {
                    item {
                        SiteSectionTitle("Bought")
                    }
                    items(done, key = { it.id }) { item ->
                        WishRow(item, context, onToggle = {
                            scope.launch {
                                repository.setWishlistBought(item.id, !item.bought)
                                    .onSuccess { items = it }
                                    .onFailure { status = it.message ?: "Could not update that wish." }
                            }
                        }, onRemove = { confirmRemove = item })
                    }
                }
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }

    confirmRemove?.let { item ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove from the wishlist?", color = SiteNavyHeading) },
            text = { Text("Remove “${item.name}”?", color = SiteMuted) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = null
                    scope.launch {
                        repository.removeWishlistItem(item.id)
                            .onSuccess { items = it }
                            .onFailure { status = it.message ?: "Could not remove that wish." }
                    }
                }) { Text("Remove it", color = Color(0xFF8A5238)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = null }) { Text("Keep it") }
            },
        )
    }
}

@Composable
private fun WishRow(
    item: WishlistItem,
    context: android.content.Context,
    onToggle: () -> Unit,
    onRemove: () -> Unit,
) {
    SiteCard {
        SiteCardInner {
            val price = formatWishlistPrice(item.price)
            Text(
                item.name,
                fontWeight = FontWeight.Bold,
                color = SiteNavyHeading,
                fontSize = 16.sp,
                textDecoration = if (item.bought) TextDecoration.LineThrough else null,
            )
            val meta = buildList {
                add("Added by ${item.addedBy.ifBlank { "Unknown" }}")
                if (item.addedAt.isNotBlank()) add(formatShortDate(item.addedAt))
                if (price != null) add(price)
            }.joinToString(" · ")
            Text(meta, color = SiteMuted, fontSize = 13.sp)
            if (item.bought && item.boughtAt.isNotBlank()) {
                Text(
                    "Bought ${if (item.boughtBy.isNotBlank()) "by ${item.boughtBy} · " else ""}${formatShortDate(item.boughtAt)}",
                    color = SiteMuted, fontSize = 13.sp,
                )
            }
            if (item.link.isNotBlank()) {
                Text(
                    "Open link ↗",
                    color = SiteBlue, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable {
                        context.startActivity(Intent(Intent.ACTION_VIEW, item.link.toUri()))
                    },
                )
            }
            Row {
                Button(
                    onClick = onToggle,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                ) { Text(if (item.bought) "Not bought" else "Bought it") }
                TextButton(onClick = onRemove) { Text("✕ Remove", color = Color(0xFF8A5238)) }
            }
        }
    }
}
