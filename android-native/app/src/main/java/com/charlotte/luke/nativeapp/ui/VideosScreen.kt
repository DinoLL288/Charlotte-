package com.charlotte.luke.nativeapp.ui

import android.content.Intent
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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import coil.compose.AsyncImage
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.TikTokPlan
import com.charlotte.luke.nativeapp.data.YoutubeVideo
import com.charlotte.luke.nativeapp.logic.displayTikTokUrl
import com.charlotte.luke.nativeapp.logic.formatPlanDate
import com.charlotte.luke.nativeapp.logic.formatPlanTime
import com.charlotte.luke.nativeapp.logic.formatShortDate
import com.charlotte.luke.nativeapp.logic.groupTikTokPlans
import com.charlotte.luke.nativeapp.logic.perthToday
import com.charlotte.luke.nativeapp.logic.watchThumbnailUrl
import com.charlotte.luke.nativeapp.logic.watchUrl
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import com.charlotte.luke.nativeapp.ui.theme.SiteSectionGold
import kotlinx.coroutines.launch

/**
 * Videos (videos.html redirects to the gallery's videos tab, and
 * tiktok.html + functions/api/tiktok.js + functions/api/youtube-videos.js):
 * two tabs. "Our videos" is the shared YouTube shelf — unlisted videos
 * we uploaded together, newest first; tapping one opens it in the
 * YouTube app (no WebView, same as the gallery and Watch together).
 * Uploading a video still happens on the website (Batch F3
 * investigated it properly): the site has no upload endpoint of its
 * own — the browser gets a per-upload Google token through a
 * sign-in popup (assets/js/gallery-videos.js) and uploads straight
 * to Google, and /api/youtube-videos only verifies the finished
 * upload and saves it to our shelf. The token the app can mint from
 * /api/google-auth carries only the Google Photos scopes, so Google
 * would refuse a YouTube upload with it; and an Android sign-in
 * would fail too, because the server exchanges codes with a
 * hardcoded redirect_uri of 'postmessage' while Android codes need
 * an empty one. What would unblock it: a small site change asking
 * for the youtube.upload + youtube.readonly scopes when the shared
 * Google account is connected (functions/api/google-auth.js +
 * assets/js/gallery.js), and Luke re-connecting that account once in
 * the browser so the stored connection gains those scopes — then the
 * app could mint a YouTube token the same way it already mints a
 * Photos token and do the same resumable upload. Until then, no
 * half-working upload is shipped here. "TikTok plans" are
 * the TikTok links we want to dance to — save one with an optional
 * date and time, and the site adds it to the calendar automatically;
 * tapping a link opens it in the TikTok app.
 */
@Composable
fun VideosScreen(repository: CharlotteRepository, user: String) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(0) } // 0 = our videos, 1 = TikTok plans
    var videos by remember { mutableStateOf<List<YoutubeVideo>>(emptyList()) }
    var plans by remember { mutableStateOf<List<TikTokPlan>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var newUrl by remember { mutableStateOf("") }
    var newTitle by remember { mutableStateOf("") }
    var newDate by remember { mutableStateOf("") }
    var newTime by remember { mutableStateOf("") }
    var newNote by remember { mutableStateOf("") }
    var planToDelete by remember { mutableStateOf<TikTokPlan?>(null) }
    val scope = rememberCoroutineScope()

    fun load() {
        loading = true
        scope.launch {
            repository.youtubeVideos().onSuccess { videos = it }
            repository.tiktokPlans().onSuccess { plans = it }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Videos", fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { tab = 0 },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (tab == 0) SiteBlue else SiteBlue.copy(alpha = 0.15f),
                        contentColor = if (tab == 0) androidx.compose.ui.graphics.Color.White else SiteNavyHeading,
                    ),
                    shape = RoundedCornerShape(999.dp),
                ) { Text("Our videos") }
                Button(
                    onClick = { tab = 1 },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (tab == 1) SiteBlue else SiteBlue.copy(alpha = 0.15f),
                        contentColor = if (tab == 1) androidx.compose.ui.graphics.Color.White else SiteNavyHeading,
                    ),
                    shape = RoundedCornerShape(999.dp),
                ) { Text("TikTok plans") }
            }
        }

        if (loading) {
            item { CircularProgressIndicator(color = SiteBlue) }
        } else if (tab == 0) {
            item {
                Text(
                    "Our video shelf — videos we uploaded to YouTube as Unlisted so we can watch them together here. Uploading still happens on the website.",
                    color = SiteMuted,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
            }
            if (videos.isEmpty()) {
                item { Text("No videos yet. Upload one from the website and it will show up here.", color = SiteMuted) }
            } else {
                items(videos.size) { index ->
                    val video = videos[index]
                    SiteCard {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AsyncImage(
                                model = watchThumbnailUrl(video.videoId),
                                contentDescription = video.title,
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
                            )
                            Text(video.title.ifBlank { "Our video" }, fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 17.sp)
                            if (video.description.isNotBlank()) Text(video.description, color = SiteMuted, fontSize = 14.sp)
                            val byLine = buildString {
                                append("by ${video.uploader.ifBlank { "One of us" }}")
                                val album = video.albumList.firstOrNull()
                                if (!album.isNullOrBlank()) append(" · $album")
                                val uploaded = formatShortDate(video.uploadedAt)
                                if (uploaded.isNotBlank()) append(" · $uploaded")
                            }
                            Text(byLine, color = SiteMuted, fontSize = 13.sp)
                            Button(
                                onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, watchUrl(video.videoId).toUri())) },
                                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("▶️ Watch on YouTube") }
                        }
                    }
                }
            }
        } else {
            item {
                SiteCard {
                    SiteCardInner {
                        Text("Save a TikTok", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp)
                        OutlinedTextField(
                            value = newUrl,
                            onValueChange = { newUrl = it },
                            label = { Text("Paste a TikTok link") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                        OutlinedTextField(
                            value = newTitle,
                            onValueChange = { newTitle = it },
                            label = { Text("Name this dance (optional)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = newDate,
                                onValueChange = { newDate = it },
                                label = { Text("Date") },
                                placeholder = { Text("YYYY-MM-DD") },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                            )
                            OutlinedTextField(
                                value = newTime,
                                onValueChange = { newTime = it },
                                label = { Text("Time") },
                                placeholder = { Text("HH:MM") },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                            )
                        }
                        OutlinedTextField(
                            value = newNote,
                            onValueChange = { newNote = it },
                            label = { Text("Moves, outfit, who's filming…") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text("Picking a date adds it to the calendar automatically.", color = SiteMuted, fontSize = 13.sp)
                        Button(
                            onClick = {
                                if (newUrl.isBlank()) {
                                    status = "Paste a TikTok link first."
                                    return@Button
                                }
                                scope.launch {
                                    status = "Saving…"
                                    repository.saveTikTokPlan(
                                        TikTokPlan(
                                            url = newUrl.trim(),
                                            title = newTitle.trim(),
                                            date = newDate.trim(),
                                            time = newTime.trim(),
                                            note = newNote.trim(),
                                            author = user,
                                        ),
                                    ).onSuccess { res ->
                                        plans = res.plans
                                        newUrl = ""; newTitle = ""; newDate = ""; newTime = ""; newNote = ""
                                        val saved = res.plan
                                        status = if (!res.calendarSynced) {
                                            "Saved, but the calendar did not update: ${res.calendarWarning}"
                                        } else if (saved?.date?.isNotBlank() == true) {
                                            "Saved and added to the calendar for ${formatPlanDate(saved.date)}"
                                        } else {
                                            "Saved as an idea — add a date to put it on the calendar"
                                        }
                                    }.onFailure { status = it.message }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Save plan") }
                        status?.let { Text(it, color = SiteSectionGold, fontWeight = FontWeight.Bold) }
                    }
                }
            }
            val groups = groupTikTokPlans(plans, perthToday())
            if (groups.isEmpty()) {
                item { Text("No TikTok plans saved yet. Paste a link above to start one.", color = SiteMuted) }
            } else {
                groups.forEach { group ->
                    item {
                        Text("${group.title} (${group.plans.size})", fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontSize = 22.sp, color = SiteNavyHeading)
                    }
                    items(group.plans.size) { index ->
                        TikTokPlanCard(
                            plan = group.plans[index],
                            onOpen = { context.startActivity(Intent(Intent.ACTION_VIEW, group.plans[index].url.toUri())) },
                            onSaveDate = { date, time ->
                                scope.launch {
                                    repository.saveTikTokPlan(group.plans[index].copy(date = date, time = time))
                                        .onSuccess { res ->
                                            plans = res.plans
                                            status = if (date.isNotBlank()) "Saved and added to the calendar for ${formatPlanDate(date)}" else "Saved — not on the calendar yet"
                                        }
                                        .onFailure { status = it.message }
                                }
                            },
                            onDelete = { planToDelete = group.plans[index] },
                        )
                    }
                }
            }
            status?.let { item { Text(it, color = SiteSectionGold, fontWeight = FontWeight.Bold) } }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }

    planToDelete?.let { plan ->
        AlertDialog(
            onDismissRequest = { planToDelete = null },
            title = { Text("Delete this plan?") },
            text = { Text("Delete \"${plan.title.ifBlank { "this plan" }}\" and its calendar entry?") },
            confirmButton = {
                TextButton(onClick = {
                    val target = plan
                    planToDelete = null
                    scope.launch {
                        repository.deleteTikTokPlan(target.id)
                            .onSuccess { res -> plans = res.plans; status = "Deleted" }
                            .onFailure { status = it.message }
                    }
                }) { Text("Delete", color = SiteBlue) }
            },
            dismissButton = {
                TextButton(onClick = { planToDelete = null }) { Text("Keep it", color = SiteMuted) }
            },
        )
    }
}

@Composable
private fun TikTokPlanCard(
    plan: TikTokPlan,
    onOpen: () -> Unit,
    onSaveDate: (String, String) -> Unit,
    onDelete: () -> Unit,
) {
    var date by remember(plan.id, plan.date) { mutableStateOf(plan.date) }
    var time by remember(plan.id, plan.time) { mutableStateOf(plan.time) }
    SiteCard {
        SiteCardInner {
            Text("🎵 ${plan.title.ifBlank { "TikTok dance" }}", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 17.sp)
            if (plan.date.isNotBlank()) {
                Text(
                    "📅 ${formatPlanDate(plan.date)}${if (plan.time.isNotBlank()) " · ${formatPlanTime(plan.time)}" else ""}",
                    color = SiteBlue,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    modifier = Modifier.clickable { /* date opens the calendar on the site; the app has its own calendar tab */ },
                )
            } else {
                Text("📅 Not planned yet", color = SiteMuted, fontSize = 14.sp)
            }
            Text(
                "${displayTikTokUrl(plan.url)} ↗",
                color = SiteBlue,
                fontSize = 14.sp,
                modifier = Modifier.clickable { onOpen() },
            )
            if (plan.note.isNotBlank()) Text(plan.note, color = SiteMuted, fontSize = 14.sp)
            Text("Added by ${plan.author.ifBlank { "Unknown" }}", color = SiteMuted, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = date,
                    onValueChange = { date = it },
                    label = { Text("Date") },
                    placeholder = { Text("YYYY-MM-DD") },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = time,
                    onValueChange = { time = it },
                    label = { Text("Time") },
                    placeholder = { Text("HH:MM") },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { onSaveDate(date.trim(), time.trim()) },
                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                    shape = RoundedCornerShape(999.dp),
                ) { Text("Save date") }
                TextButton(onClick = onDelete) { Text("Delete", color = androidx.compose.ui.graphics.Color(0xFFB53B3B)) }
            }
        }
    }
}
