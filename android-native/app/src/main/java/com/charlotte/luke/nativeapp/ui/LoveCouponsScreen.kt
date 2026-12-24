package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.CouponItem
import com.charlotte.luke.nativeapp.logic.COUPON_EMOJI_OPTIONS
import com.charlotte.luke.nativeapp.logic.MAX_COUPON_NOTE
import com.charlotte.luke.nativeapp.logic.MAX_COUPON_TITLE
import com.charlotte.luke.nativeapp.logic.couponCanRedeem
import com.charlotte.luke.nativeapp.logic.couponCanRemove
import com.charlotte.luke.nativeapp.logic.couponCountActive
import com.charlotte.luke.nativeapp.logic.couponCountRedeemed
import com.charlotte.luke.nativeapp.logic.couponGivenLabel
import com.charlotte.luke.nativeapp.logic.couponRedeemedLabel
import com.charlotte.luke.nativeapp.logic.truncateCodePoints
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Love coupons (love-coupons.html + assets/js/love-coupons.js). A
 * book of promises: either person can add a coupon for the other,
 * only the other person can cash one in, and only the giver can
 * take it back while it is still unused. Cashed-in ones stay in
 * the book as a memory.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoveCouponsScreen(repository: CharlotteRepository, user: String) {
    val scope = rememberCoroutineScope()

    var coupons by remember { mutableStateOf<List<CouponItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }

    var title by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var emoji by rememberSaveable { mutableStateOf(COUPON_EMOJI_OPTIONS.first().first) }
    var confirmRedeem by remember { mutableStateOf<CouponItem?>(null) }
    var confirmRemove by remember { mutableStateOf<CouponItem?>(null) }
    // How many writes have landed since this screen opened. A GET
    // that started before an add, redeem or take-back finished must
    // not overwrite the newer book, so every fetch captures the
    // generation it started in and only applies its result while it
    // is still current.
    var writes by remember { mutableStateOf(0) }

    // One GET path for the initial load, the silent refresh and the
    // reload after a failed action. A successful fetch also clears
    // an earlier load error.
    fun fetchBook(showError: Boolean) {
        val seen = writes
        if (showError) {
            loading = true
            error = null
        }
        scope.launch {
            try {
                repository.loveCoupons().onSuccess {
                    if (seen == writes) {
                        coupons = it.coupons
                        error = null
                    }
                }.onFailure {
                    if (showError && seen == writes) error = it.message ?: "The coupon book could not load right now"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (showError && seen == writes) error = e.message ?: "The coupon book could not load right now"
            } finally {
                if (showError && seen == writes) loading = false
            }
        }
    }

    fun load() = fetchBook(showError = true)

    LaunchedEffect(Unit) { load() }

    // Silent refresh: the partner may have added or cashed in a
    // coupon while this screen sat in the background. Failures are
    // ignored — the last good book stays on screen.
    fun refresh() {
        if (busy) return
        fetchBook(showError = false)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, user) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun addCoupon() {
        val trimmedTitle = title.trim()
        if (trimmedTitle.isBlank()) {
            status = "Give the coupon a name first."
            return
        }
        if (busy) return
        busy = true
        scope.launch {
            try {
                repository.addCoupon(user, trimmedTitle, note.trim(), emoji).onSuccess {
                    writes++
                    coupons = it.coupons
                    error = null
                    title = ""
                    note = ""
                    emoji = COUPON_EMOJI_OPTIONS.first().first
                    status = "Added to the book — they'll love this one."
                }.onFailure {
                    status = it.message ?: "Could not add that coupon — please try again"
                    // The server may have saved it and the reply
                    // was lost — reload instead of leaving the new
                    // coupon off the book, so tapping again can't
                    // create a duplicate.
                    fetchBook(showError = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = e.message ?: "Could not add that coupon — please try again"
                fetchBook(showError = false)
            } finally {
                busy = false
            }
        }
    }

    fun redeemCoupon(coupon: CouponItem) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                repository.redeemCoupon(coupon.id, user).onSuccess {
                    writes++
                    coupons = it.coupons
                    error = null
                    status = "Cashed in — enjoy it!"
                }.onFailure {
                    status = it.message ?: "Could not cash that in — please try again"
                    // The other person may have cashed it in or
                    // taken it back already — reload so the buttons
                    // match the server instead of staying stale.
                    fetchBook(showError = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = e.message ?: "Could not cash that in — please try again"
                fetchBook(showError = false)
            } finally {
                busy = false
            }
        }
    }

    fun removeCoupon(coupon: CouponItem) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                repository.removeCoupon(coupon.id, user).onSuccess {
                    writes++
                    coupons = it.coupons
                    error = null
                    status = "Taken back — it's out of the book."
                }.onFailure {
                    status = it.message ?: "Could not take that back — please try again"
                    // The other person may have cashed it in
                    // already — reload so the buttons match the
                    // server instead of staying stale.
                    fetchBook(showError = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = e.message ?: "Could not take that back — please try again"
                fetchBook(showError = false)
            } finally {
                busy = false
            }
        }
    }

    val active = coupons.filter { it.redeemedBy.isBlank() }
    val redeemed = coupons.filter { it.redeemedBy.isNotBlank() }

    // The status sits pinned below the book, not at the end of it,
    // so a message about a tap is visible without scrolling past
    // every coupon.
    Column(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Love coupons 🎟️", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
                Text(
                    "A book of promises — add one for them, and they can cash it in any time.",
                    color = SiteMuted,
                    fontSize = 13.sp,
                )
            }
        }
        item {
            Text(
                "${couponCountActive(coupons)} to cash in · ${couponCountRedeemed(coupons)} cashed in",
                color = SiteNavyHeading,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
            )
        }
        item {
            SiteCardInner {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Add a coupon", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = SiteNavyHeading)
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = truncateCodePoints(it, MAX_COUPON_TITLE) },
                        label = { Text("What is it? (e.g. Pick the movie tonight)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = truncateCodePoints(it, MAX_COUPON_NOTE) },
                        label = { Text("A little note (optional)") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    // All ten options on show, wrapping onto a
                    // second row — a scrolling row only ever showed
                    // about half of them at phone width.
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for ((option, label) in COUPON_EMOJI_OPTIONS) {
                            val selected = option == emoji
                            Button(
                                onClick = { emoji = option },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (selected) Color(0xFFD6EAF8) else Color.White,
                                    contentColor = SiteNavyHeading,
                                ),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(6.dp, 4.dp),
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(option, fontSize = 20.sp)
                                    Text(label, fontSize = 9.sp)
                                }
                            }
                        }
                    }
                    Button(
                        onClick = ::addCoupon,
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Add it to the book") }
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
        if (!loading && error == null && coupons.isEmpty()) {
            item {
                Text("No coupons yet — add the first one above.", color = SiteMuted, fontSize = 14.sp)
            }
        }
        items(active, key = { it.id }) { coupon ->
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(coupon.emoji.ifBlank { "🎟️" }, fontSize = 22.sp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(coupon.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = SiteNavyHeading)
                            if (coupon.note.isNotBlank()) {
                                Text(coupon.note, fontSize = 13.sp, color = SiteMuted)
                            }
                        }
                    }
                    Text(couponGivenLabel(coupon), color = SiteMuted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (couponCanRedeem(coupon, user)) {
                            Button(
                                onClick = { confirmRedeem = coupon },
                                enabled = !busy,
                                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                            ) { Text("Cash it in") }
                        }
                        if (couponCanRemove(coupon, user)) {
                            Text(
                                "Waiting for them to cash it in",
                                color = SiteMuted,
                                fontSize = 13.sp,
                                modifier = Modifier.align(Alignment.CenterVertically).weight(1f),
                            )
                            TextButton(
                                onClick = { confirmRemove = coupon },
                                enabled = !busy,
                            ) { Text("Take it back", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }
        if (redeemed.isNotEmpty()) {
            item {
                SiteSectionTitle("Cashed in — sweet memories")
            }
            items(redeemed, key = { it.id }) { coupon ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF5F5F5)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(coupon.emoji.ifBlank { "🎟️" }, fontSize = 22.sp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(coupon.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = SiteNavyHeading)
                                if (coupon.note.isNotBlank()) {
                                    Text(coupon.note, fontSize = 13.sp, color = SiteMuted)
                                }
                            }
                        }
                        Text(couponRedeemedLabel(coupon), color = SiteMuted, fontSize = 12.sp)
                    }
                }
            }
        }
    }
    if (status.isNotBlank()) {
        Text(
            status,
            color = SiteMuted,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
    }

    confirmRedeem?.let { coupon ->
        AlertDialog(
            onDismissRequest = { confirmRedeem = null },
            title = { Text("Cash in “${coupon.title}”?", color = SiteNavyHeading) },
            text = { Text("It stays in the book as a sweet memory.", color = SiteMuted) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRedeem = null
                    redeemCoupon(coupon)
                }) { Text("Cash it in", color = SiteBlue) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRedeem = null }) { Text("Not yet") }
            },
        )
    }

    confirmRemove?.let { coupon ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Take back “${coupon.title}”?", color = SiteNavyHeading) },
            text = { Text("It leaves the book for good.", color = SiteMuted) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = null
                    removeCoupon(coupon)
                }) { Text("Take it back", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = null }) { Text("Keep it") }
            },
        )
    }
}
