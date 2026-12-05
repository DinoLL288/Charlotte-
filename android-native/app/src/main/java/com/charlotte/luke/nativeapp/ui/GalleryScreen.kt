package com.charlotte.luke.nativeapp.ui

import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.window.Dialog
import androidx.core.net.toUri
import coil.compose.AsyncImage
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.ResolvedPhoto
import com.charlotte.luke.nativeapp.data.YoutubeVideo
import com.charlotte.luke.nativeapp.logic.watchThumbnailUrl
import com.charlotte.luke.nativeapp.logic.watchUrl
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val UPLOAD_TYPES = setOf("image/jpeg", "image/png", "image/webp", "image/gif", "image/avif")
private const val MAX_UPLOAD_BYTES = 200L * 1024 * 1024

/** One grid tile: a photo or a video, newest first. */
private data class GridEntry(
    val photo: ResolvedPhoto?,
    val video: YoutubeVideo?,
    val sortDate: String,
)

@Composable
fun GalleryScreen(repository: CharlotteRepository) {
    val context = LocalContext.current
    var photos by remember { mutableStateOf<List<ResolvedPhoto>>(emptyList()) }
    var folders by remember { mutableStateOf<List<String>>(emptyList()) }
    var videos by remember { mutableStateOf<List<YoutubeVideo>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var viewMode by remember { mutableStateOf("all") }
    var activeAlbum by remember { mutableStateOf("all") }
    var showUpload by remember { mutableStateOf(false) }
    var selectedPhoto by remember { mutableStateOf<ResolvedPhoto?>(null) }
    var selectedVideo by remember { mutableStateOf<YoutubeVideo?>(null) }
    val scope = rememberCoroutineScope()

    fun load() {
        loading = true
        scope.launch {
            val meta = repository.galleryMeta()
            val resolved = repository.resolveGalleryPhotos()
            val vids = repository.youtubeVideos()
            resolved.onSuccess { photos = it }
            vids.onSuccess { videos = it }
            val metaFolders = meta.getOrNull()?.folders.orEmpty()
            val allFolders = (listOf("General") + metaFolders + vids.getOrNull().orEmpty().flatMap { it.albumList })
                .distinct()
            folders = listOf("General") + (allFolders - "General").sorted()
            if (resolved.isFailure) error = "Could not load the gallery. (It needs the site sign-in.)"
            else error = null
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    // Photos in the active album (or all), one tile per photo.
    val albumPhotos = photos
        .filter { activeAlbum == "all" || it.photo.album == activeAlbum }
        .distinctBy { it.photo.id }
    val albumVideos = videos.filter { activeAlbum == "all" || activeAlbum in it.albumList }
    val gridEntries: List<GridEntry> = when (viewMode) {
        "photos" -> albumPhotos.map { GridEntry(it, null, it.photo.uploadedAt) }
        "videos" -> albumVideos.map { GridEntry(null, it, it.uploadedAt) }
        else -> (albumPhotos.map { GridEntry(it, null, it.photo.uploadedAt) } +
            albumVideos.map { GridEntry(null, it, it.uploadedAt) })
            .sortedByDescending { it.sortDate }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("Gallery", fontFamily = FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
        Text("${photos.distinctBy { it.photo.id }.size} memories", color = SiteMuted, fontSize = 14.sp, modifier = Modifier.padding(bottom = 12.dp))

        // View tabs (gallery.html toolbar): All / Photos / Videos / Albums.
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
            items(listOf("all" to "All", "photos" to "Photos", "videos" to "Videos", "albums" to "Albums")) { (mode, label) ->
                FilterChip(
                    selected = viewMode == mode,
                    onClick = { viewMode = mode },
                    label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SiteBlue,
                        selectedLabelColor = Color.White,
                        containerColor = Color.White,
                        labelColor = SiteNavyHeading,
                    ),
                )
            }
            item {
                OutlinedButton(
                    onClick = { showUpload = !showUpload },
                    shape = RoundedCornerShape(999.dp),
                ) { Text(if (showUpload) "Close" else "?? Add / take a photo") }
            }
        }

        // Album filter chips, like the website's album-filters row.
        if (viewMode != "albums" && folders.size > 1) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                item {
                    FilterChip(
                        selected = activeAlbum == "all",
                        onClick = { activeAlbum = "all" },
                        label = { Text("All albums") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SiteBlue,
                            selectedLabelColor = Color.White,
                            containerColor = Color.White,
                            labelColor = SiteNavyHeading,
                        ),
                    )
                }
                items(folders) { folder ->
                    FilterChip(
                        selected = activeAlbum == folder,
                        onClick = { activeAlbum = folder },
                        label = { Text(folder) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SiteBlue,
                            selectedLabelColor = Color.White,
                            containerColor = Color.White,
                            labelColor = SiteNavyHeading,
                        ),
                    )
                }
            }
        }

        if (showUpload) {
            UploadCard(
                folders = folders,
                onFoldersChanged = { folders = it },
                onUploaded = {
                    showUpload = false
                    load()
                },
                repository = repository,
            )
        }

        if (loading) {
            CircularProgressIndicator(color = SiteBlue)
        } else if (error != null) {
            Text(error!!, color = Color(0xFFA1443A))
            Button(onClick = ::load, shape = RoundedCornerShape(999.dp), colors = ButtonDefaults.buttonColors(containerColor = SiteBlue)) { Text("Try again") }
        } else if (viewMode == "albums") {
            AlbumsGrid(
                folders = folders,
                photos = photos,
                videos = videos,
                onOpenAlbum = { album ->
                    activeAlbum = album
                    viewMode = "all"
                },
            )
        } else if (gridEntries.isEmpty()) {
            SiteCard { SiteCardInner { Text(if (viewMode == "videos") "No videos yet." else "No photos yet.", color = SiteMuted) } }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 110.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(gridEntries, key = { it.photo?.photo?.path ?: "video:${it.video?.videoId}" }) { entry ->
                    if (entry.photo != null) {
                        val resolved = entry.photo
                        Column {
                            AsyncImage(
                                model = resolved.thumbUrl,
                                contentDescription = resolved.photo.caption.ifBlank { resolved.photo.name },
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFFE8EFF2))
                                    .clickable { selectedPhoto = resolved },
                            )
                            Text(
                                "by ${resolved.photo.uploadedByName}",
                                color = SiteMuted,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    } else if (entry.video != null) {
                        val video = entry.video
                        Column {
                            Box {
                                AsyncImage(
                                    model = watchThumbnailUrl(video.videoId),
                                    contentDescription = video.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0xFFE8EFF2))
                                        .clickable { selectedVideo = video },
                                )
                                Text(
                                    "▶",
                                    color = Color.White,
                                    fontSize = 22.sp,
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .background(Color(0x80000000), RoundedCornerShape(999.dp))
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                            Text(
                                video.title.ifBlank { "Our video" },
                                color = SiteNavyHeading,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                            Text("Video · by ${video.uploader.ifBlank { "One of us" }}", color = SiteMuted, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }

    selectedPhoto?.let { resolved ->
        Dialog(onDismissRequest = { selectedPhoto = null }) {
            SiteCard {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AsyncImage(
                        model = resolved.fullUrl,
                        contentDescription = resolved.photo.caption.ifBlank { resolved.photo.name },
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
                    )
                    if (resolved.photo.caption.isNotBlank()) Text(resolved.photo.caption, color = SiteNavyHeading)
                    // Same line as the website lightbox: "by · album · date".
                    val byLine = buildString {
                        append("by ${resolved.photo.uploadedByName}")
                        if (resolved.photo.album.isNotBlank()) append(" · ${resolved.photo.album}")
                        uploadedDate(resolved.photo.uploadedAt)?.let { append(" · $it") }
                    }
                    Text(byLine, color = SiteMuted, fontSize = 13.sp)
                    Button(onClick = { selectedPhoto = null }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(999.dp), colors = ButtonDefaults.buttonColors(containerColor = SiteBlue)) { Text("Close") }
                }
            }
        }
    }

    selectedVideo?.let { video ->
        val context = LocalContext.current
        Dialog(onDismissRequest = { selectedVideo = null }) {
            SiteCard {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AsyncImage(
                        model = watchThumbnailUrl(video.videoId),
                        contentDescription = video.title,
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
                    )
                    Text(video.title.ifBlank { "Our video" }, color = SiteNavyHeading, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    if (video.description.isNotBlank()) Text(video.description, color = SiteMuted, fontSize = 14.sp)
                    val byLine = buildString {
                        append("by ${video.uploader.ifBlank { "One of us" }}")
                        val album = video.albumList.firstOrNull()
                        if (!album.isNullOrBlank()) append(" · $album")
                        uploadedDate(video.uploadedAt)?.let { append(" · $it") }
                    }
                    Text(byLine, color = SiteMuted, fontSize = 13.sp)
                    Button(
                        onClick = {
                            context.startActivity(Intent(Intent.ACTION_VIEW, watchUrl(video.videoId).toUri()))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                    ) { Text("▶️ Watch on YouTube") }
                    TextButton(onClick = { selectedVideo = null }, modifier = Modifier.fillMaxWidth()) { Text("Close", color = SiteMuted) }
                }
            }
        }
    }
}

/**
 * Photo upload (gallery.html upload card + gallery.js submit flow).
 * Picks a photo from the phone, saves it to our shared Google Photos
 * account and registers it in the gallery, with album checkboxes.
 * Video upload is not here: the website uploads videos to YouTube
 * through a Google sign-in popup, and the native route is blocked
 * until the site asks for the YouTube scopes when the shared Google
 * account is connected and Luke re-connects it once in the browser
 * (see VideosScreen) — videos are uploaded from the website until
 * then.
 */
@Composable
private fun UploadCard(
    folders: List<String>,
    onFoldersChanged: (List<String>) -> Unit,
    onUploaded: () -> Unit,
    repository: CharlotteRepository,
) {
    val context = LocalContext.current
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var pickedName by remember { mutableStateOf("") }
    var pickedType by remember { mutableStateOf("") }
    var pickedSize by remember { mutableStateOf(0L) }
    var selectedAlbums by remember { mutableStateOf(setOf("General")) }
    var newFolder by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun usePickedUri(uri: Uri, fallbackName: String = "memory.jpg") {
        pickedUri = uri
        pickedType = context.contentResolver.getType(uri) ?: "image/jpeg"
        var name = ""
        var size = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: ""
                if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
            }
        }
        if (size <= 0L) {
            size = runCatching { context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L }.getOrDefault(0L)
        }
        pickedName = name.ifBlank { fallbackName }
        pickedSize = size
        status = null
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        usePickedUri(uri)
    }

    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = cameraUri
        if (ok && uri != null) {
            usePickedUri(uri, "camera-${System.currentTimeMillis()}.jpg")
        }
    }

    SiteCard {
        Column(
            Modifier.fillMaxWidth().padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Add a little memory 💌", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp)
            Text("New photos save to our shared Google Photos account. Videos are uploaded to YouTube as Unlisted from the website.", color = SiteMuted, fontSize = 14.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        runCatching {
                            val dir = File(context.cacheDir, "camera").apply { mkdirs() }
                            val file = File(dir, "photo-${System.currentTimeMillis()}.jpg")
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                            cameraUri = uri
                            camera.launch(uri)
                        }.onFailure { status = "Couldn't open the camera on this phone." }
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                    modifier = Modifier.weight(1f).height(48.dp),
                ) { Text("?? Take photo") }
                OutlinedButton(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.weight(1f).height(48.dp),
                ) { Text(if (pickedUri == null) "Choose photo" else "Change photo") }
            }
            if (pickedUri != null) {
                Text(
                    "$pickedName · ${(pickedSize / 1024.0 / 1024.0).let { "%.1f".format(it) }} MB",
                    color = SiteNavyHeading, fontSize = 14.sp,
                )
            }
            Text("Albums", fontWeight = FontWeight.Bold, color = SiteNavyHeading)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                folders.filter { it != "Old Photos" }.forEach { folder ->
                    FilterChip(
                        selected = folder in selectedAlbums,
                        onClick = {
                            selectedAlbums = if (folder in selectedAlbums) selectedAlbums - folder else selectedAlbums + folder
                        },
                        label = { Text(folder) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SiteBlue,
                            selectedLabelColor = Color.White,
                            containerColor = Color.White,
                            labelColor = SiteNavyHeading,
                        ),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newFolder,
                    onValueChange = { newFolder = it },
                    label = { Text("New album name") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SiteBlue,
                        unfocusedBorderColor = Color(0xFFC3D1DA),
                        focusedContainerColor = Color.White,
                        unfocusedContainerColor = Color.White,
                    ),
                    shape = RoundedCornerShape(12.dp),
                )
                Button(
                    onClick = {
                        val name = newFolder.trim()
                        if (name.isEmpty()) return@Button
                        if (name.equals("General", ignoreCase = true) || name.equals("Old Photos", ignoreCase = true)) {
                            status = "That album name is already reserved."
                            return@Button
                        }
                        if (folders.none { it.equals(name, ignoreCase = true) }) {
                            onFoldersChanged(folders + name)
                        }
                        selectedAlbums = selectedAlbums + name
                        newFolder = ""
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                ) { Text("Create") }
            }
            Button(
                onClick = {
                    val uri = pickedUri
                    if (uri == null) {
                        status = "Choose a photo first."
                        return@Button
                    }
                    if (selectedAlbums.isEmpty()) {
                        status = "Choose an album first (or make one above)."
                        return@Button
                    }
                    if (pickedType.lowercase() !in UPLOAD_TYPES || pickedSize > MAX_UPLOAD_BYTES) {
                        status = "Choose a JPEG, PNG, WebP, GIF, or AVIF photo under 200 MB."
                        return@Button
                    }
                    val cleanName = java.text.Normalizer.normalize(pickedName, java.text.Normalizer.Form.NFKD)
                        .replace(Regex("[^A-Za-z0-9._-]"), "_").take(200).ifBlank { "memory" }
                    busy = true
                    status = "Adding our memory…"
                    scope.launch {
                        status = "Saving our photo to Google Photos…"
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                    ?: throw IllegalStateException("Could not read that photo.")
                                bytes
                            }.fold(
                                onSuccess = { bytes ->
                                    repository.uploadPhotoToGooglePhotos(bytes, pickedType.lowercase(), cleanName, selectedAlbums.toList())
                                },
                                onFailure = { Result.failure(it) },
                            )
                        }
                        result
                            .onSuccess {
                                status = "Memory saved to Google Photos and our gallery ✨"
                                pickedUri = null
                                pickedName = ""
                                onUploaded()
                            }
                            .onFailure { status = it.message ?: "Could not save that photo." }
                        busy = false
                    }
                },
                enabled = !busy && pickedUri != null,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
            ) { Text(if (busy) "Saving…" else "Save our memory ✨") }
            if (status != null) Text(status!!, color = SiteMuted, fontSize = 14.sp)
        }
    }
}

/** Albums view (gallery.html folder view): cover photo + count per album. */
@Composable
private fun AlbumsGrid(
    folders: List<String>,
    photos: List<ResolvedPhoto>,
    videos: List<YoutubeVideo>,
    onOpenAlbum: (String) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 150.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(folders, key = { it }) { folder ->
            val folderPhotos = photos.filter { it.photo.album == folder }.distinctBy { it.photo.id }
            val folderVideos = videos.filter { folder in it.albumList }
            val coverPhoto = folderPhotos.firstOrNull()
            val coverVideo = folderVideos.firstOrNull()
            Column(
                Modifier.clip(RoundedCornerShape(19.dp)).background(Color.White).clickable { onOpenAlbum(folder) },
            ) {
                if (coverPhoto != null) {
                    AsyncImage(
                        model = coverPhoto.thumbUrl,
                        contentDescription = folder,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().aspectRatio(1.25f).clip(RoundedCornerShape(13.dp)),
                    )
                } else if (coverVideo != null) {
                    AsyncImage(
                        model = watchThumbnailUrl(coverVideo.videoId),
                        contentDescription = folder,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().aspectRatio(1.25f).clip(RoundedCornerShape(13.dp)),
                    )
                } else {
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(1.25f).background(Color(0xFFE8F4F9)),
                        contentAlignment = Alignment.Center,
                    ) { Text("📷", fontSize = 32.sp) }
                }
                Text(folder, fontWeight = FontWeight.Bold, color = SiteNavyHeading, modifier = Modifier.padding(start = 8.dp, top = 6.dp))
                Text(
                    "${folderPhotos.size + folderVideos.size} ${if (folderPhotos.size + folderVideos.size == 1) "memory" else "memories"}",
                    color = SiteMuted, fontSize = 13.sp,
                    modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
                )
            }
        }
    }
}

private val uploadedDateFormat = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

/** "5 Dec 2026" from an ISO timestamp, like the website lightbox date. */
private fun uploadedDate(uploadedAt: String): String? {
    if (uploadedAt.isBlank()) return null
    return runCatching {
        LocalDate.parse(uploadedAt.take(10)).format(uploadedDateFormat)
    }.getOrNull() ?: uploadedAt.take(10).ifBlank { null }
}
