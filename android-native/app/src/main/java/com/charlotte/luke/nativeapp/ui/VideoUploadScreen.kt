package com.charlotte.luke.nativeapp.ui

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.YoutubeChannel
import com.charlotte.luke.nativeapp.logic.isExpectedYoutubeChannel
import com.charlotte.luke.nativeapp.logic.videoTitleFromFileName
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import com.charlotte.luke.nativeapp.ui.theme.SiteSectionGold
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Video upload, done natively (assets/js/gallery-videos.js is the
 * browser flow this mirrors): pick a video from this phone, give it
 * a title, and the app uploads it to our shared YouTube channel as
 * Unlisted with a resumable upload, then adds it to our video shelf.
 * No WebView, no browser, no Google sign-in popup on the phone — the
 * token comes from the server's stored connection, the same way photo
 * uploads already work.
 *
 * That only works once the youtube-upload-scope site change is merged
 * and the shared Google account is connected again on the website, so
 * the stored connection carries the YouTube upload scope. Until then
 * this screen says so plainly instead of failing halfway through.
 */
@Composable
fun VideoUploadScreen(repository: CharlotteRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var connected by remember { mutableStateOf<Boolean?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var album by remember { mutableStateOf("General") }
    var pickedName by remember { mutableStateOf<String?>(null) }
    var pickedSize by remember { mutableStateOf(0L) }
    var pickedType by remember { mutableStateOf("video/mp4") }
    var pickedFile by remember { mutableStateOf<File?>(null) }
    var uploadedBytes by remember { mutableStateOf(0L) }
    var totalBytes by remember { mutableStateOf(0L) }
    var uploading by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    var channel by remember { mutableStateOf<YoutubeChannel?>(null) }
    var pendingToken by remember { mutableStateOf<String?>(null) }
    var showChannelConfirm by remember { mutableStateOf(false) }

    fun checkConnected() {
        connected = null
        scope.launch {
            repository.youtubeUploadConnected()
                .onSuccess { connected = it }
                .onFailure { status = it.message; connected = false }
        }
    }

    LaunchedEffect(Unit) { checkConnected() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            try {
                val type = context.contentResolver.getType(uri) ?: "video/mp4"
                val name = context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (cursor.moveToFirst() && index >= 0) cursor.getString(index) else null
                } ?: uri.lastPathSegment?.substringAfterLast("/")?.takeIf { it.isNotBlank() } ?: "video.mp4"
                val extension = name.substringAfterLast('.', "").takeIf { it.isNotBlank() } ?: "mp4"
                val cacheFile = File(context.cacheDir, "video-upload-${System.currentTimeMillis()}.$extension")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(cacheFile).use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("Could not read that video.")
                val size = cacheFile.length()
                withContext(Dispatchers.Main) {
                    pickedFile = cacheFile
                    pickedName = name
                    pickedSize = size
                    pickedType = type
                    if (title.isBlank()) title = videoTitleFromFileName(name)
                    status = null
                    done = false
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { status = "Could not read that video: ${e.message}" }
            }
        }
    }

    fun runUpload(accessToken: String) {
        val file = pickedFile ?: run { status = "Choose a video file first."; return }
        uploading = true
        done = false
        uploadedBytes = 0
        totalBytes = file.length()
        status = "Starting an Unlisted upload…"
        scope.launch {
            repository.uploadVideoToYoutube(
                accessToken = accessToken,
                file = file,
                contentType = pickedType,
                title = title.trim(),
                description = description.trim(),
                album = album.trim(),
                onProgress = { up, tot -> scope.launch { uploadedBytes = up; totalBytes = tot } },
            ).onSuccess {
                uploading = false
                done = true
                status = "Uploaded as Unlisted and added to our gallery ✨"
                pickedFile = null
                pickedName = null
                title = ""
                description = ""
            }.onFailure {
                uploading = false
                status = it.message
            }
        }
    }

    fun startUpload() {
        val file = pickedFile ?: run { status = "Choose a video file first."; return }
        if (file.length() <= 0) { status = "Choose a video file first."; return }
        if (title.isBlank()) { status = "Give the video a title first."; return }
        uploading = true
        done = false
        status = "Getting our YouTube connection…"
        scope.launch {
            repository.mintYoutubeToken().onSuccess { token ->
                repository.youtubeChannel(token.accessToken).onSuccess { found ->
                    channel = found
                    pendingToken = token.accessToken
                    if (isExpectedYoutubeChannel(found.handle)) {
                        runUpload(token.accessToken)
                    } else {
                        // Not our shared channel: ask first, like the website does.
                        uploading = false
                        showChannelConfirm = true
                    }
                }.onFailure { status = it.message; uploading = false }
            }.onFailure { status = it.message; uploading = false }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Upload a video", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
        }

        when (connected) {
            null -> item { CircularProgressIndicator(color = SiteBlue) }
            false -> {
                item {
                    SiteCard {
                        SiteCardInner {
                            Text(
                                "Video upload isn't connected yet.",
                                fontWeight = FontWeight.Bold,
                                color = SiteNavyHeading,
                                fontSize = 18.sp,
                            )
                            Text(
                                "The website change that asks Google for the YouTube upload permission has to be merged first, and then our shared Google account needs connecting again on the website (Gallery → Connect our shared Google Photos). After that, this screen will let you upload straight from your phone.",
                                color = SiteMuted,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                            )
                            Button(
                                onClick = { checkConnected() },
                                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                                shape = RoundedCornerShape(999.dp),
                            ) { Text("Check again") }
                        }
                    }
                }
            }
            true -> {
                item {
                    SiteCard {
                        SiteCardInner {
                            Text(
                                "Upload to our shared YouTube channel as Unlisted, and it will show up on our video shelf.",
                                color = SiteMuted,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                            )
                            Button(
                                onClick = { picker.launch("video/*") },
                                enabled = !uploading,
                                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(if (pickedName == null) "Choose a video" else "Choose a different video") }
                            pickedName?.let { name ->
                                Text(
                                    "$name · ${"%.1f".format(pickedSize / 1024.0 / 1024.0)} MB",
                                    color = SiteMuted,
                                    fontSize = 14.sp,
                                )
                            }
                            OutlinedTextField(
                                value = title,
                                onValueChange = { title = it },
                                label = { Text("Title") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                enabled = !uploading,
                            )
                            OutlinedTextField(
                                value = description,
                                onValueChange = { description = it },
                                label = { Text("Description (optional)") },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !uploading,
                            )
                            OutlinedTextField(
                                value = album,
                                onValueChange = { album = it },
                                label = { Text("Album") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                enabled = !uploading,
                            )
                            Button(
                                onClick = { startUpload() },
                                enabled = !uploading && pickedFile != null,
                                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(if (uploading) "Uploading…" else "Upload video") }
                            if (uploading && totalBytes > 0) {
                                val percent = (uploadedBytes * 100 / totalBytes).toInt().coerceIn(0, 100)
                                LinearProgressIndicator(
                                    progress = { uploadedBytes.toFloat() / totalBytes.toFloat() },
                                    color = SiteBlue,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Text("Uploading… $percent%", color = SiteMuted, fontSize = 14.sp)
                            }
                            if (done) {
                                Text(
                                    "Uploaded as Unlisted and added to our gallery ✨",
                                    color = SiteSectionGold,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }

        status?.let { item { Text(it, color = SiteSectionGold, fontWeight = FontWeight.Bold) } }
        item { Spacer(Modifier.height(20.dp)) }
    }

    val confirmChannel = channel
    if (showChannelConfirm && confirmChannel != null) {
        AlertDialog(
            onDismissRequest = { showChannelConfirm = false; status = "Upload cancelled." },
            title = { Text("Upload to this channel?") },
            text = {
                Text(
                    "Upload this as an unlisted video to ${confirmChannel.title.ifBlank { "this YouTube channel" }}" +
                        (if (confirmChannel.handle.isNotBlank()) " (${confirmChannel.handle})" else "") +
                        "?\n\nThis may not be the shared @secretdino.ll27 channel."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showChannelConfirm = false
                    pendingToken?.let { runUpload(it) }
                }) { Text("Upload", color = SiteBlue) }
            },
            dismissButton = {
                TextButton(onClick = { showChannelConfirm = false; status = "Upload cancelled." }) { Text("Cancel", color = SiteMuted) }
            },
        )
    }
}
