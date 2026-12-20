package com.charlotte.luke.nativeapp.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.RosterOcr
import com.charlotte.luke.nativeapp.logic.RosterShift
import com.charlotte.luke.nativeapp.logic.formatRosterClock
import com.charlotte.luke.nativeapp.logic.formatRosterDayLabel
import com.charlotte.luke.nativeapp.logic.formatShiftDetails
import com.charlotte.luke.nativeapp.logic.parseRosterText
import com.charlotte.luke.nativeapp.logic.rosterShiftEventBody
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Scan roster (calendar.html "Add shifts from a screenshot").
// The user picks a screenshot of their McDonald's myJob roster; it
// is read on this phone with ML Kit Text Recognition and never
// uploaded, sent or stored — only the shift details they tick and
// confirm are saved, as calendar events through the existing
// addCalendarEvent call, one shift at a time like the website.
// The parser is the website's roster-scan.js ported faithfully
// (see logic/RosterScan.kt); the preview shows the same details the
// website shows (day label, times in 12h, location, role, break,
// hours) with a checkbox per shift, all ticked by default.
@Composable
fun RosterScanScreen(
    repository: CharlotteRepository,
    user: String,
    onNavigate: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var shifts by remember { mutableStateOf<List<RosterShift>>(emptyList()) }
    var checked by remember { mutableStateOf<Set<Int>>(emptySet()) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        status = "Reading your screenshot…"
        shifts = emptyList()
        checked = emptySet()
        scope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
                }
                if (bytes == null) {
                    status = "Could not read that image. Try again."
                    return@launch
                }
                val bitmap = RosterOcr.decodeRosterBitmap(bytes)
                if (bitmap == null) {
                    status = "Could not read that image. Try a screenshot of the roster."
                    return@launch
                }
                val text = RosterOcr.recognizeText(bitmap).getOrNull()
                if (text == null) {
                    // The model downloads the first time the reader
                    // runs, so a first scan needs a connection and can
                    // fail while it is still downloading.
                    status = "Could not read that image. The text reader may still be downloading — check your connection and try again in a moment."
                    return@launch
                }
                val found = parseRosterText(text)
                if (found.isEmpty()) {
                    status = "No shifts found in that image. Try a clearer screenshot of the roster."
                    return@launch
                }
                shifts = found
                checked = found.indices.toSet()
                status = "Found ${found.size} shift${if (found.size == 1) "" else "s"} — tick the ones to add, then tap “Add to calendar”."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                status = "Could not read that image. Check your connection and try again."
            } finally {
                busy = false
            }
        }
    }

    fun saveChecked() {
        val picked = checked.mapNotNull { shifts.getOrNull(it) }
        if (picked.isEmpty()) {
            status = "Tick at least one shift to add."
            return
        }
        saving = true
        status = "Adding ${picked.size} shift${if (picked.size == 1) "" else "s"}…"
        scope.launch {
            var added = 0
            var failure: String? = null
            try {
                // One at a time: each save reads the latest calendar
                // before writing, exactly like the website.
                for (shift in picked) {
                    repository.addCalendarEvent(shift.date, rosterShiftEventBody(shift, user))
                        .onSuccess { added += 1 }
                        .onFailure {
                            failure = it.message ?: "Could not save a shift"
                            break
                        }
                }
                if (failure == null) {
                    status = "Added $added shift${if (added == 1) "" else "s"} to our calendar."
                    shifts = emptyList()
                    checked = emptySet()
                } else {
                    status = "Added $added of ${picked.size} shifts — $failure"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = "Added $added of ${picked.size} shifts — ${e.message ?: "Could not save a shift"}"
            } finally {
                saving = false
            }
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { onNavigate("calendar") }) {
                    Text("← Back to calendar", color = SiteBlue)
                }
                Text("Scan roster", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
                Text(
                    "Pick a screenshot of your myJob roster. It's read on this phone and never uploaded — only the shifts you tick are saved to our calendar.",
                    color = SiteMuted,
                )
                Button(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    enabled = !busy && !saving,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                ) { Text(if (busy) "Reading…" else "Choose a screenshot") }
                if (busy) CircularProgressIndicator(color = SiteBlue)
                if (status != null) Text(status!!, color = SiteMuted)
            }
        }
        items(shifts.size) { index ->
            val shift = shifts[index]
            SiteCard {
                SiteCardInner {
                    Row(verticalAlignment = Alignment.Top) {
                        Checkbox(
                            checked = index in checked,
                            onCheckedChange = { on ->
                                checked = if (on) checked + index else checked - index
                            },
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                formatRosterDayLabel(shift.date),
                                fontWeight = FontWeight.Bold,
                                color = SiteNavyHeading,
                            )
                            Text(
                                listOf(
                                    listOf(formatRosterClock(shift.startTime), formatRosterClock(shift.endTime))
                                        .filter { it.isNotBlank() }
                                        .joinToString(" – "),
                                    shift.location,
                                    shift.role,
                                    formatShiftDetails(shift),
                                    shift.hours,
                                ).filter { it.isNotBlank() }.joinToString(" · "),
                                color = SiteMuted,
                                fontSize = 13.sp,
                            )
                        }
                    }
                }
            }
        }
        if (shifts.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = ::saveChecked,
                        enabled = checked.isNotEmpty() && !saving && !busy,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                    ) { Text(if (saving) "Adding…" else "Add to calendar") }
                }
            }
        }
    }
}
