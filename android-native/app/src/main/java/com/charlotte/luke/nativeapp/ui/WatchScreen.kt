package com.charlotte.luke.nativeapp.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import coil.compose.AsyncImage
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.WatchNowPlaying
import com.charlotte.luke.nativeapp.data.WatchQueueResponse
import com.charlotte.luke.nativeapp.data.WatchVideo
import com.charlotte.luke.nativeapp.logic.NowPlayingState
import com.charlotte.luke.nativeapp.logic.parseYouTubeId
import com.charlotte.luke.nativeapp.logic.syncPosition
import com.charlotte.luke.nativeapp.logic.watchPollDelayMs
import com.charlotte.luke.nativeapp.logic.watchThumbnailUrl
import com.charlotte.luke.nativeapp.logic.watchUrl
import com.charlotte.luke.nativeapp.logic.watchUrlAt
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Watch together (watch.html + assets/js/watch-together.js).
 * The shared queue and now-playing state come live from
 * /api/watch-together. The website embeds the YouTube player with
 * the IFrame API (no key needed); the native app has no WebView, so
 * playback opens in the YouTube app — tapping Play still broadcasts
 * the shared "playing" state first, so the other side sees what
 * started, like the website does, and opening a video we are already
 * part-way through starts it at the shared position (watchUrlAt).
 *
 * Embedded playback inside the app was investigated in Batch F3 and
 * cannot be built: Google's official YouTube Android Player API was
 * discontinued (May 2023, docs and JAR removed), and Google's only
 * supported replacement is the IFrame API inside a WebView, which
 * this app never uses. No YouTube API key exists in the repo or the
 * site config — the only YouTube credential is a Google OAuth *web*
 * client ID (served by /api/youtube-config, for browser sign-in when
 * uploading), which is not a playback key and cannot substitute for
 * one. The remaining compliant routes are the YouTube app (used
 * here) and the IFrame WebView (forbidden here), so there is nothing
 * to build until Google ships a new native player.
 */
@Composable
fun WatchScreen(repository: CharlotteRepository, user: String) {
    val context = LocalContext.current
    var queue by remember { mutableStateOf<List<WatchVideo>>(emptyList()) }
    var nowPlaying by remember { mutableStateOf<WatchNowPlaying?>(null) }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var addInput by remember { mutableStateOf("") }
    var confirmRemove by remember { mutableStateOf<WatchVideo?>(null) }
    val scope = rememberCoroutineScope()

    // Open in the YouTube app, starting at the shared position when
    // we know it (joining the other side mid-video lands near their
    // spot instead of at 0:00 — the closest the app gets to the
    // website's embedded seek).
    fun openYouTube(videoId: String, atSeconds: Double? = null) {
        val url = if (atSeconds != null) watchUrlAt(videoId, atSeconds) else watchUrl(videoId)
        val intent = Intent(Intent.ACTION_VIEW, url.toUri())
        context.startActivity(intent)
    }

    // Where the shared now-playing state says playback should be.
    fun sharedPosition(): Double? {
        val current = nowPlaying?.takeIf { it.videoId.isNotBlank() } ?: return null
        return syncPosition(
            NowPlayingState(current.videoId, current.state, current.position, current.updatedAt),
            System.currentTimeMillis(),
        )
    }

    fun apply(response: WatchQueueResponse) {
        queue = response.queue
        nowPlaying = response.nowPlaying
        response.error?.let { status = it }
    }

    fun refresh() {
        scope.launch {
            repository.watchQueue()
                .onSuccess { apply(it) }
                .onFailure { status = "Could not load the queue." }
            loading = false
        }
    }

    LaunchedEffect(Unit) { refresh() }

    // Poll like the website: fast while something is playing, slower
    // when paused, slowest when idle (watch-together.js pollDelayMs).
    LaunchedEffect(nowPlaying?.videoId, nowPlaying?.state) {
        while (true) {
            val isPlaying = nowPlaying?.state == "playing"
            delay(watchPollDelayMs(isPlaying, nowPlaying?.videoId != null))
            repository.watchQueue().onSuccess { apply(it) }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("🎬 Our video queue", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text("Queue up YouTube videos for the two of us, then press play and watch them together.", color = SiteMuted)
            Text("Watching as $user", color = SiteMuted, fontSize = 13.sp)
        }

        item {
            SiteSectionTitle("Now playing")
            SiteCard {
                SiteCardInner {
                    val current = nowPlaying?.takeIf { it.videoId.isNotBlank() }
                    if (current == null) {
                        Text("Nothing playing yet", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp)
                        Text("Pick a video from the queue below.", color = SiteMuted)
                    } else {
                        val video = queue.firstOrNull { it.videoId == current.videoId }
                        Text(
                            video?.title ?: current.videoId,
                            fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp,
                        )
                        Text(
                            "${if (current.state == "playing") "Playing" else "Paused"} · started by ${current.updatedBy.ifBlank { "Unknown" }}",
                            color = SiteMuted,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { openYouTube(current.videoId, sharedPosition()) },
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                            ) { Text("▶️ Open in YouTube") }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        repository.stopWatch().onSuccess { apply(it) }
                                    }
                                },
                                shape = RoundedCornerShape(999.dp),
                            ) { Text("Stop") }
                        }
                        Text(
                            "Playback follows whoever pressed play last, give or take a few seconds — approximate sync, not frame-perfect.",
                            color = SiteMuted, fontSize = 13.sp,
                        )
                    }
                }
            }
        }

        item {
            SiteSectionTitle("Add a video")
            SiteCard {
                SiteCardInner {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = addInput,
                            onValueChange = { addInput = it },
                            label = { Text("Paste a YouTube link") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = SiteBlue,
                                unfocusedBorderColor = Color(0xFFC3D1DA),
                                focusedContainerColor = Color.White,
                                unfocusedContainerColor = Color.White,
                            ),
                            shape = RoundedCornerShape(999.dp),
                        )
                        Button(
                            onClick = {
                                val videoId = parseYouTubeId(addInput)
                                if (videoId == null) {
                                    status = "That does not look like a YouTube link."
                                    return@Button
                                }
                                scope.launch {
                                    repository.addWatchVideo(videoId)
                                        .onSuccess {
                                            apply(it)
                                            addInput = ""
                                            status = if (it.duplicate) "That video is already in the queue." else "Added to the queue."
                                        }
                                        .onFailure { status = it.message ?: "Could not add that video." }
                                }
                            },
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                        ) { Text("Add") }
                    }
                    if (status != null) Text(status!!, color = SiteMuted)
                }
            }
        }

        item { SiteSectionTitle("Our queue") }
        if (loading) {
            item { CircularProgressIndicator(color = SiteBlue) }
        } else if (queue.isEmpty()) {
            item {
                SiteCard {
                    SiteCardInner {
                        Text("Nothing queued yet — paste a YouTube link above to add the first video.", color = SiteMuted)
                    }
                }
            }
        } else {
            items(queue, key = { it.id }) { video ->
                val playing = nowPlaying?.videoId == video.videoId
                SiteCard {
                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AsyncImage(
                            model = watchThumbnailUrl(video.videoId),
                            contentDescription = video.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(width = 96.dp, height = 54.dp).clip(RoundedCornerShape(8.dp)),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(video.title.ifBlank { video.videoId }, fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 14.sp)
                            Text(
                                "Added by ${video.addedBy.ifBlank { "Unknown" }}" +
                                    if (video.watched) " · watched" else "" +
                                    if (playing) " · now playing" else "",
                                color = SiteMuted, fontSize = 13.sp,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        repository.playWatchVideo(video.videoId, "playing", 0.0)
                                            .onSuccess { apply(it) }
                                    }
                                    openYouTube(video.videoId)
                                },
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                            ) { Text(if (playing) "Playing" else "Play") }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = {
                                    scope.launch {
                                        repository.setWatchWatched(video.id, !video.watched)
                                            .onSuccess { apply(it) }
                                            .onFailure { status = "Could not update that video." }
                                    }
                                }) { Text(if (video.watched) "Unwatch" else "Watched", color = SiteMuted, fontSize = 12.sp) }
                                TextButton(onClick = { confirmRemove = video }) {
                                    Text("✕", color = Color(0xFFA1443A), fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }

    confirmRemove?.let { video ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove from the queue?") },
            text = { Text("“${video.title.ifBlank { video.videoId }}” will be removed for both of you.") },
            confirmButton = {
                TextButton(onClick = {
                    val target = video
                    confirmRemove = null
                    scope.launch {
                        repository.removeWatchVideo(target.id)
                            .onSuccess { apply(it) }
                            .onFailure { status = "Could not remove that video." }
                    }
                }) { Text("Remove it") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = null }) { Text("Keep it") }
            },
        )
    }
}
