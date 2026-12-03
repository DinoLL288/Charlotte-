package com.charlotte.luke.nativeapp.ui

import android.Manifest
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.charlotte.luke.nativeapp.data.CalendarEvent
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.DeviceCalendarSync
import com.charlotte.luke.nativeapp.data.buildSyncItems
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.launch

/**
 * Batch F2 — calendar sync settings (calendar.html "Sync our calendar").
 *
 * What the site does: no Google/Apple API sync at all — it hands out a
 * private tokenised .ics feed link (POST /api/calendar-sync) that Google
 * Calendar subscribes to by URL and Apple Calendar opens via webcal:.
 * One-way, read-only, ~15 minute refresh.
 *
 * The native card mirrors that, two ways:
 *  1. "Copy our events to this phone" — one-way site→device through the
 *     Calendar Provider into a dedicated "Us · Charlotte & Luke"
 *     calendar, so the events appear in the phone's own calendar app.
 *     Needs the Calendar permission, asked for when the toggle is
 *     switched on; turning it off deletes the copied events again.
 *     Whenever the calendar reloads while this is on, it re-syncs
 *     quietly in the background.
 *  2. The same private .ics link: "Set up Google Calendar" copies it
 *     and opens Google Calendar's add-by-URL page; "Copy Apple link"
 *     copies the webcal: link to paste into Apple Calendar on an
 *     iPhone or Mac. Apple Calendar does not exist on Android, so
 *     there is no Apple subscribe button here — the link is the
 *     equivalent, and the card says so plainly.
 */
@Composable
fun CalendarSyncCard(
    repository: CharlotteRepository,
    events: Map<String, List<CalendarEvent>>,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val sync = remember { DeviceCalendarSync(context) }
    var enabled by remember { mutableStateOf(sync.isEnabled) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var feedUrl by remember { mutableStateOf<String?>(null) }
    var feedWebcal by remember { mutableStateOf<String?>(null) }
    var confirmRotate by remember { mutableStateOf(false) }
    var showPermissionWhy by remember { mutableStateOf(false) }

    fun runDeviceSync() {
        if (!enabled || !sync.hasPermission()) return
        scope.launch {
            runCatching {
                val apart = repository.apart().getOrNull()?.entries.orEmpty()
                val items = buildSyncItems(events, apart, perthToday().year)
                sync.sync(items)
            }.onSuccess { result ->
                status = "Phone calendar up to date — ${result.added} added, ${result.updated} updated" +
                    if (result.removed > 0) ", ${result.removed} removed." else "."
            }.onFailure {
                status = "Could not update the phone calendar: ${it.message}"
            }
        }
    }

    // Keep the device copy fresh whenever the site calendar reloads.
    LaunchedEffect(events, enabled) {
        if (enabled && sync.hasPermission() && events.isNotEmpty()) runDeviceSync()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted ->
        if (granted[Manifest.permission.WRITE_CALENDAR] == true &&
            granted[Manifest.permission.READ_CALENDAR] == true
        ) {
            sync.isEnabled = true
            enabled = true
            status = "Syncing our events to this phone…"
            runDeviceSync()
        } else {
            status = "Calendar permission denied — our events stay on the website only. " +
                "You can turn sync on again any time; the phone will ask again."
        }
    }

    fun setDeviceSync(on: Boolean) {
        if (!on) {
            sync.isEnabled = false
            enabled = false
            scope.launch {
                runCatching { sync.removeAllSynced() }
                status = "Phone calendar sync off — the copied events were removed."
            }
            return
        }
        if (sync.hasPermission()) {
            sync.isEnabled = true
            enabled = true
            status = "Syncing our events to this phone…"
            runDeviceSync()
        } else {
            // Explain first, then ask — the permission prompt alone
            // does not say what the calendar access is for.
            showPermissionWhy = true
        }
    }

    fun fetchFeedLink(rotate: Boolean, after: (() -> Unit)? = null) {
        busy = true
        scope.launch {
            repository.calendarFeedLink(rotate)
                .onSuccess {
                    feedUrl = it.url
                    feedWebcal = it.webcalUrl
                    status = if (rotate) {
                        "New private link made — the old one stopped working. " +
                            "Re-subscribe anywhere you used the old link."
                    } else {
                        "Private calendar link ready. Keep it between us — " +
                            "anyone who has it can view our calendar."
                    }
                    after?.invoke()
                }
                .onFailure { status = it.message ?: "Could not get the calendar link." }
            busy = false
        }
    }

    SiteCard {
        SiteCardInner {
            Text("Sync our calendar", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Copy our events to this phone", color = SiteNavyHeading)
                    Text(
                        "Adds them to this phone's calendar app, in a calendar called “Us · Charlotte & Luke”. One-way, from the website to the phone.",
                        color = SiteMuted,
                        fontSize = 13.sp,
                    )
                }
                Switch(checked = enabled, onCheckedChange = ::setDeviceSync)
            }
            if (enabled) {
                OutlinedButton(
                    onClick = { runDeviceSync() },
                    enabled = !busy,
                ) { Text("Sync now") }
            }
            Text(
                "Subscribe from Google Calendar or Apple Calendar instead — same events, birthdays, anniversary and quiet days, through our private link:",
                color = SiteMuted,
                fontSize = 13.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        fetchFeedLink(rotate = false) {
                            val url = feedUrl ?: return@fetchFeedLink
                            clipboard.setText(AnnotatedString(url))
                            status = "Link copied. In Google Calendar, choose “From URL” and paste it. " +
                                "Google subscriptions can take a while to appear."
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Intent.ACTION_VIEW,
                                        "https://calendar.google.com/calendar/u/0/r/settings/addbyurl".toUri(),
                                    ),
                                )
                            }
                        }
                    },
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                ) { Text(if (busy) "Getting link…" else "Set up Google Calendar") }
                OutlinedButton(
                    onClick = {
                        fetchFeedLink(rotate = false) {
                            val webcal = feedWebcal ?: return@fetchFeedLink
                            clipboard.setText(AnnotatedString(webcal))
                            status = "Apple link copied. Apple Calendar isn't on Android — " +
                                "paste it into Apple Calendar on an iPhone or Mac to subscribe there."
                        }
                    },
                    enabled = !busy,
                ) { Text("Copy Apple link") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = { confirmRotate = true },
                    enabled = !busy,
                ) { Text("Make a new private link", color = SiteBlue) }
                if (feedUrl != null) {
                    TextButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(feedUrl!!))
                            status = "Link copied."
                        },
                    ) { Text("Copy link", color = SiteBlue) }
                }
            }
            if (feedUrl != null) {
                Text(feedUrl!!, color = SiteMuted, fontSize = 12.sp)
            }
            if (status != null) {
                Text(status!!, color = SiteMuted, fontSize = 13.sp)
            }
        }
    }

    if (showPermissionWhy) {
        AlertDialog(
            onDismissRequest = { showPermissionWhy = false },
            title = { Text("Let the app write to your calendar?") },
            text = {
                Text(
                    "This copies our shared events — dates, shifts, birthdays, quiet days — " +
                        "into a calendar called “Us · Charlotte & Luke” on this phone, so they " +
                        "show up in your calendar app. Nothing is read from your other calendars, " +
                        "and turning sync off removes the copies again.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showPermissionWhy = false
                    permissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.READ_CALENDAR,
                            Manifest.permission.WRITE_CALENDAR,
                        ),
                    )
                }) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = { showPermissionWhy = false }) { Text("Not now") }
            },
        )
    }

    if (confirmRotate) {
        AlertDialog(
            onDismissRequest = { confirmRotate = false },
            title = { Text("Make a new calendar link?") },
            text = { Text("The old link will stop working — re-subscribe anywhere you used it.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRotate = false
                    fetchFeedLink(rotate = true)
                }) { Text("Make a new link") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRotate = false }) { Text("Cancel") }
            },
        )
    }
}
