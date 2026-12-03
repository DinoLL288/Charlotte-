package com.charlotte.luke.nativeapp.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.ResolvedPhoto
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Gallery: live from /api/gallery. B2 thumbnails load straight from their
 * short-lived signed URLs; Google Photos tiles are resolved first (see
 * Repository.resolveGalleryPhotos) and any photo Google can no longer find
 * is dropped instead of spinning forever. Tap a photo for the full size.
 * Uploads are not in v1 — use the website for that.
 */
@Composable
fun GalleryScreen(repository: CharlotteRepository) {
    var photos by remember { mutableStateOf<List<ResolvedPhoto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<ResolvedPhoto?>(null) }
    val scope = rememberCoroutineScope()

    fun load() {
        loading = true
        scope.launch {
            repository.resolveGalleryPhotos()
                .onSuccess { photos = it; error = null }
                .onFailure { error = "Could not load the gallery. (It needs the site sign-in.)" }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Gallery", style = MaterialTheme.typography.headlineSmall)
        Text("${photos.size} memories", style = MaterialTheme.typography.bodyMedium)
        if (loading) {
            CircularProgressIndicator()
        } else if (error != null) {
            Text(error!!, color = MaterialTheme.colorScheme.error)
            Button(onClick = ::load) { Text("Try again") }
        } else if (photos.isEmpty()) {
            Text("No photos yet.")
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 110.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(photos, key = { it.photo.id }) { resolved ->
                    Column {
                        AsyncImage(
                            model = resolved.thumbUrl,
                            contentDescription = resolved.photo.caption.ifBlank { resolved.photo.name },
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clickable { selected = resolved },
                        )
                        Text(
                            "by ${resolved.photo.uploadedByName}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
    }

    selected?.let { resolved ->
        Dialog(onDismissRequest = { selected = null }) {
            Column(Modifier.fillMaxWidth().padding(8.dp)) {
                AsyncImage(
                    model = resolved.fullUrl,
                    contentDescription = resolved.photo.caption.ifBlank { resolved.photo.name },
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (resolved.photo.caption.isNotBlank()) Text(resolved.photo.caption)
                // Same line as the website lightbox: "by · album · date".
                val byLine = buildString {
                    append("by ${resolved.photo.uploadedByName}")
                    if (resolved.photo.album.isNotBlank()) append(" · ${resolved.photo.album}")
                    uploadedDate(resolved.photo.uploadedAt)?.let { append(" · $it") }
                }
                Text(byLine, style = MaterialTheme.typography.bodySmall)
                Button(onClick = { selected = null }, modifier = Modifier.fillMaxWidth()) {
                    Text("Close")
                }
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
