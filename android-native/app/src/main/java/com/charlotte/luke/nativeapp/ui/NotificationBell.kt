package com.charlotte.luke.nativeapp.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.NotificationItem
import com.charlotte.luke.nativeapp.logic.friendlyAgo
import com.charlotte.luke.nativeapp.logic.kindIcon
import com.charlotte.luke.nativeapp.logic.newNotifications
import com.charlotte.luke.nativeapp.logic.notificationRoute
import com.charlotte.luke.nativeapp.logic.notificationSummary
import com.charlotte.luke.nativeapp.logic.sortNotifications
import com.charlotte.luke.nativeapp.logic.unreadBadgeText
import com.charlotte.luke.nativeapp.logic.unreadCount
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The site-wide notification bell (assets/js/notifications.js): 🔔 with
 * an unread badge (99+ cap) in the top bar on every screen, once signed
 * in. Tapping opens a panel listing notifications newest first, unread
 * highlighted, with a "Mark all read" button. Tapping an item marks it
 * read and follows its link.
 *
 * Polls every 60s + on return to foreground, like the site's
 * visibilitychange refresh. New arrivals after the first load are
 * toasted (max 3). A failed fetch is silent — the bell keeps its last
 * state, stays hidden until the first successful fetch, and never
 * crashes or shows an error toast for this.
 */
@Composable
fun NotificationBell(
    repository: CharlotteRepository,
    user: String,
    onNavigate: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var bellItems by remember { mutableStateOf<List<NotificationItem>>(emptyList()) }
    var unread by remember { mutableStateOf(0) }
    var visible by remember { mutableStateOf(false) }
    var panelOpen by remember { mutableStateOf(false) }
    var firstLoad by remember { mutableStateOf(true) }

    fun refresh() {
        scope.launch {
            try {
                repository.notifications(user).onSuccess { res ->
                    val sorted = sortNotifications(res.items)
                    if (!firstLoad) {
                        newNotifications(bellItems, sorted).take(3).forEach { item ->
                            val summary = notificationSummary(item)
                            Toast.makeText(
                                context,
                                "${summary.icon} ${summary.title}",
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                    bellItems = sorted
                    unread = unreadCount(sorted, user)
                    visible = true
                    firstLoad = false
                }.onFailure {
                    // Silent: keep the last state, never crash, never toast.
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Silent: same as a failed fetch above.
            }
        }
    }

    LaunchedEffect(user) {
        refresh()
        while (true) {
            delay(60_000)
            refresh()
        }
    }

    // Refresh when the app comes back to the foreground, like the
    // site's visibilitychange refresh.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, user) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (!visible) return

    Box(contentAlignment = Alignment.TopEnd) {
        Text(
            "🔔",
            fontSize = 22.sp,
            modifier = Modifier
                .clip(CircleShape)
                .clickable { panelOpen = true }
                .padding(8.dp),
        )
        if (unread > 0) {
            Box(
                modifier = Modifier
                    .offset(x = 2.dp, y = (-2).dp)
                    .clip(CircleShape)
                    .background(Color(0xFFC0392B))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    unreadBadgeText(unread),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }

    if (panelOpen) {
        AlertDialog(
            onDismissRequest = { panelOpen = false },
            title = { Text("Notifications", color = SiteNavyHeading, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (bellItems.isEmpty()) {
                        Text("No notifications yet.", color = SiteMuted)
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(bellItems, key = { it.id }) { item ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (!item.read) Color(0xFFFDF6E3) else Color.White,
                                        )
                                        .clickable {
                                            panelOpen = false
                                            // Already-read items are not
                                            // re-marked: the server 404s
                                            // for them. And the local
                                            // read state only changes when
                                            // the request succeeds, so a
                                            // failed mark doesn't zero the
                                            // badge until the next poll
                                            // puts it back.
                                            if (!item.read) {
                                                scope.launch {
                                                    repository.markNotificationRead(item.id, user)
                                                        .onSuccess {
                                                            bellItems = bellItems.map {
                                                                if (it.id == item.id) it.copy(read = true) else it
                                                            }
                                                            unread = unreadCount(bellItems, user)
                                                        }
                                                }
                                            }
                                            onNavigate(notificationRoute(item.link))
                                        }
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        "${kindIcon(item.kind)} ${item.title}",
                                        fontWeight = FontWeight.Bold,
                                        color = SiteNavyHeading,
                                        fontSize = 14.sp,
                                    )
                                    if (item.body.isNotBlank()) {
                                        Text(item.body, color = SiteMuted, fontSize = 13.sp)
                                    }
                                    val ago = friendlyAgo(item.createdAt)
                                    if (ago.isNotBlank()) {
                                        Text(ago, color = SiteMuted, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (unread > 0) {
                        Button(
                            onClick = {
                                scope.launch {
                                    repository.markAllNotificationsRead(user).onSuccess {
                                        bellItems = bellItems.map { it.copy(read = true) }
                                        unread = 0
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                        ) { Text("Mark all read") }
                    }
                    TextButton(onClick = { panelOpen = false }) { Text("Close", color = SiteMuted) }
                }
            },
        )
    }
}
