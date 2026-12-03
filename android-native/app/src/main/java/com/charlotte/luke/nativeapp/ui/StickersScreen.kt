package com.charlotte.luke.nativeapp.ui

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.charlotte.luke.nativeapp.data.CharlotteRepository
import com.charlotte.luke.nativeapp.data.ImportedSticker
import com.charlotte.luke.nativeapp.data.ResolvedPhoto
import com.charlotte.luke.nativeapp.data.StickerPlacement
import com.charlotte.luke.nativeapp.data.SubjectCutout
import com.charlotte.luke.nativeapp.logic.STICKER_DEFS
import com.charlotte.luke.nativeapp.logic.findStickerDef
import com.charlotte.luke.nativeapp.ui.theme.SiteBlue
import com.charlotte.luke.nativeapp.ui.theme.SiteMuted
import com.charlotte.luke.nativeapp.ui.theme.SiteNavyHeading
import com.charlotte.luke.nativeapp.ui.theme.SiteSectionGold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.random.Random

// The site canvas is 900px wide with a 600px minimum height; placements
// are stored in that space, so the app scales them onto its own canvas.
private const val CANVAS_REF_WIDTH = 900.0
private const val CANVAS_REF_HEIGHT = 600.0

private fun decodeDataUrlBitmap(dataUrl: String): androidx.compose.ui.graphics.ImageBitmap? {
    val base64 = dataUrl.substringAfter("base64,", "")
    if (base64.isBlank()) return null
    val bytes = runCatching { Base64.decode(base64, Base64.DEFAULT) }.getOrNull() ?: return null
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    return bitmap.asImageBitmap()
}

/**
 * Stickers (stickers.html + assets/js/photo-stickers.js): our
 * collection — twelve emoji stickers earned by playing games and
 * exploring (four hidden until found), plus imported WhatsApp sticker
 * images — and the shared canvas they live on. Tap an owned sticker
 * to place it, drag a placed sticker to move it, tap one to resize or
 * remove it. Placements auto-save and sync between us.
 *
 * Making a sticker from a gallery photo offers the same choice as the
 * site — the whole photo, or the background cut out. The cut-out runs
 * on-device through ML Kit Subject Segmentation (see
 * logic/Cutout.kt): the first cut-out downloads Google's model via
 * Play services, so it can take a moment, and a failed cut-out falls
 * back to the whole photo, exactly like the website.
 */
@Composable
fun StickersScreen(repository: CharlotteRepository, user: String) {
    val context = LocalContext.current
    var owned by remember { mutableStateOf<Set<String>>(emptySet()) }
    var imported by remember { mutableStateOf<List<ImportedSticker>>(emptyList()) }
    var placements by remember { mutableStateOf<List<StickerPlacement>>(emptyList()) }
    var photos by remember { mutableStateOf<List<ResolvedPhoto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var selectedPlacement by remember { mutableStateOf<String?>(null) }
    var makingPhoto by remember { mutableStateOf(false) }
    // The gallery photo waiting on the whole-vs-cut-out choice.
    var stickerChoicePhoto by remember { mutableStateOf<ResolvedPhoto?>(null) }
    // Drag offsets in site-canvas coords, keyed by placement id.
    val dragOffsets = remember { mutableStateMapOf<String, Pair<Double, Double>>() }
    val scope = rememberCoroutineScope()

    // Decoded imported-sticker bitmaps, keyed by sticker id — decoded
    // once per library change, never inside a loop (remember calls
    // must not shift when the placement list changes).
    val importedBitmaps = remember(imported) {
        imported.associate { it.id to decodeDataUrlBitmap(it.dataUrl) }
    }

    fun load() {
        scope.launch {
            repository.stickerState(user)
                .onSuccess {
                    owned = it.owned.toSet()
                    imported = it.stickers
                    placements = it.placements.filter { placement -> placement.page == "stickers" }
                }
                .onFailure { status = it.message }
            repository.resolveGalleryPhotos().onSuccess { photos = it }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            status = "Reading that image…"
            val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            if (bytes == null) {
                status = "Could not read that image."
                return@launch
            }
            repository.makeStickerFromImageBytes(user, "Phone sticker", bytes)
                .onSuccess { sticker ->
                    imported = imported + sticker
                    status = "Imported ${sticker.name}!"
                }
                .onFailure { status = it.message }
        }
    }

    fun place(kind: String, stickerId: String) {
        // Place near the middle of the canvas, like dropping it there.
        val x = 300.0 + Random.nextDouble(-140.0, 140.0)
        val y = 200.0 + Random.nextDouble(-80.0, 80.0)
        scope.launch {
            repository.placeSticker(user, kind, stickerId, x, y)
                .onSuccess { placementId ->
                    placements = placements + StickerPlacement(
                        id = placementId, user = user, stickerId = stickerId,
                        kind = kind, page = "stickers", size = 1.0, x = x, y = y,
                    )
                    status = "Sticker placed!"
                }
                .onFailure { status = it.message }
        }
    }

    fun tryHiddenUnlock() {
        // The site hides four stickers; tapping the empty canvas
        // sometimes finds one (30% chance per tap there).
        val hidden = STICKER_DEFS.filter { it.hidden && !owned.contains(it.id) }
        if (hidden.isEmpty() || Random.nextDouble() >= 0.3) return
        val found = hidden.random()
        owned = owned + found.id
        status = "You found a hidden sticker: ${found.icon} ${found.name}!"
        scope.launch { repository.unlockSticker(user, found.id) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Stickers", fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, fontSize = 32.sp, color = SiteNavyHeading)
            Text(
                "Import WhatsApp stickers, drag them anywhere on the canvas. They stay where you put them, sync between us, and survive relogs.",
                color = SiteMuted,
                fontSize = 15.sp,
                lineHeight = 22.sp,
            )
        }

        if (loading) {
            item { CircularProgressIndicator(color = SiteBlue) }
        }

        item {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFFEFF6FB))
                    .border(1.dp, Color(0xFFC8DCEB), RoundedCornerShape(20.dp))
                    .pointerInput(Unit) {
                        detectTapGestures { tryHiddenUnlock() }
                    },
            ) {
                val density = LocalDensity.current
                val canvasWidthPx = with(density) { maxWidth.toPx() }
                val canvasHeightPx = with(density) { 420.dp.toPx() }
                val scaleX = canvasWidthPx / CANVAS_REF_WIDTH
                val scaleY = canvasHeightPx / CANVAS_REF_HEIGHT

                placements.forEach { placement ->
                    val drag = dragOffsets[placement.id] ?: (0.0 to 0.0)
                    val px = ((placement.x + drag.first) * scaleX).roundToInt()
                    val py = ((placement.y + drag.second) * scaleY).roundToInt()
                    // Centre the sticker on its (x, y): half its rendered
                    // size, in screen px (the Box below is 48*size dp).
                    val half = with(density) { (24 * placement.size).dp.toPx() }.roundToInt()
                    val isSelected = selectedPlacement == placement.id
                    val def = if (placement.kind == "image") null else findStickerDef(placement.stickerId)
                    val imageSticker = if (placement.kind == "image") imported.find { it.id == placement.stickerId } else null
                    val bitmap = importedBitmaps[placement.stickerId]
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(px - half, py - half) }
                            .size((48 * placement.size).dp)
                            .pointerInput(placement.id, scaleX, scaleY) {
                                detectDragGestures(
                                    onDragEnd = {
                                        val offset = dragOffsets[placement.id] ?: return@detectDragGestures
                                        val newX = placement.x + offset.first
                                        val newY = placement.y + offset.second
                                        dragOffsets.remove(placement.id)
                                        scope.launch {
                                            repository.moveSticker(user, placement.id, newX, newY)
                                            placements = placements.map {
                                                if (it.id == placement.id) it.copy(x = newX, y = newY) else it
                                            }
                                        }
                                    },
                                    onDragCancel = { dragOffsets.remove(placement.id) },
                                ) { change, dragAmount ->
                                    change.consume()
                                    val current = dragOffsets[placement.id] ?: (0.0 to 0.0)
                                    dragOffsets[placement.id] = current.first + dragAmount.x / scaleX to
                                        current.second + dragAmount.y / scaleY
                                }
                            }
                            .pointerInput(placement.id) {
                                detectTapGestures { selectedPlacement = placement.id }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (bitmap != null) {
                            Image(bitmap = bitmap, contentDescription = imageSticker?.name ?: "sticker", modifier = Modifier.fillMaxSize())
                        } else {
                            Text(def?.icon ?: "✨", fontSize = (32 * placement.size).sp)
                        }
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .border(2.dp, SiteBlue, RoundedCornerShape(8.dp)),
                            )
                        }
                    }
                }
                if (placements.isEmpty()) {
                    Text(
                        "Drag stickers from your collection onto this canvas · tap the empty canvas — sometimes a hidden sticker is hiding here",
                        color = SiteMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
                    )
                }
            }
        }

        selectedPlacement?.let { placementId ->
            val placement = placements.find { it.id == placementId }
            item {
                SiteCard {
                    SiteCardInner {
                        val name = if (placement?.kind == "image") {
                            imported.find { it.id == placement?.stickerId }?.name ?: "Sticker"
                        } else {
                            findStickerDef(placement?.stickerId ?: "")?.name ?: "Sticker"
                        }
                        Text("Selected: $name", fontWeight = FontWeight.Bold, color = SiteNavyHeading)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    val current = placement ?: return@Button
                                    val newSize = (current.size + 0.25).coerceAtMost(4.0)
                                    scope.launch {
                                        repository.moveSticker(user, current.id, current.x, current.y, newSize)
                                        placements = placements.map { if (it.id == current.id) it.copy(size = newSize) else it }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                                shape = RoundedCornerShape(999.dp),
                            ) { Text("Bigger") }
                            Button(
                                onClick = {
                                    val current = placement ?: return@Button
                                    val newSize = (current.size - 0.25).coerceAtLeast(0.4)
                                    scope.launch {
                                        repository.moveSticker(user, current.id, current.x, current.y, newSize)
                                        placements = placements.map { if (it.id == current.id) it.copy(size = newSize) else it }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                                shape = RoundedCornerShape(999.dp),
                            ) { Text("Smaller") }
                            TextButton(onClick = {
                                val current = placement ?: return@TextButton
                                scope.launch {
                                    repository.removeStickerPlacement(user, current.id)
                                        .onSuccess {
                                            placements = placements.filter { it.id != current.id }
                                            selectedPlacement = null
                                            status = "Sticker removed."
                                        }
                                        .onFailure { status = it.message }
                                }
                            }) { Text("Remove", color = Color(0xFFB53B3B)) }
                        }
                    }
                }
            }
        }

        item {
            Text(
                "Your collection (${owned.size} earned · ${imported.size} imported)",
                fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                fontSize = 22.sp,
                color = SiteNavyHeading,
            )
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                STICKER_DEFS.chunked(6).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { def ->
                            val isOwned = owned.contains(def.id)
                            val isHidden = def.hidden && !isOwned
                            SiteCard(
                                modifier = Modifier.weight(1f),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp)
                                        .then(
                                            if (isOwned) Modifier.pointerInput(def.id) {
                                                detectTapGestures { place("emoji", def.id) }
                                            } else Modifier,
                                        ),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        if (isOwned) def.icon else if (isHidden) "?" else "🔒",
                                        fontSize = 26.sp,
                                        color = if (isOwned) Color.Unspecified else Color(0xFF9DB4C4),
                                    )
                                }
                            }
                        }
                        repeat(6 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            Text(
                "Tap an owned sticker to place it on the canvas. Locked ones show how to earn them — tap a locked sticker to see.",
                color = SiteMuted,
                fontSize = 13.sp,
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { photoPicker.launch("image/*") },
                    colors = ButtonDefaults.buttonColors(containerColor = SiteBlue),
                    shape = RoundedCornerShape(999.dp),
                ) { Text("Import from this phone") }
            }
            Text("Pick a .webp/.png sticker file. They're shared with each other.", color = SiteMuted, fontSize = 13.sp)
        }
        if (imported.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    imported.chunked(4).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { sticker ->
                                val bitmap = importedBitmaps[sticker.id]
                                SiteCard(modifier = Modifier.weight(1f)) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(8.dp)
                                            .pointerInput(sticker.id) {
                                                detectTapGestures { place("image", sticker.id) }
                                            },
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        if (bitmap != null) {
                                            Image(bitmap = bitmap, contentDescription = sticker.name, modifier = Modifier.size(48.dp))
                                        } else {
                                            Text("🖼️", fontSize = 26.sp)
                                        }
                                        Text(sticker.name, color = SiteMuted, fontSize = 11.sp, maxLines = 1)
                                    }
                                }
                            }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    Text("Tap an imported sticker to place it. Long-press to delete is on the website — here, delete from the website for now.", color = SiteMuted, fontSize = 13.sp)
                }
            }
        }

        item {
            SiteCard {
                SiteCardInner {
                    Text("Make a sticker from a gallery photo", fontWeight = FontWeight.Bold, color = SiteNavyHeading, fontSize = 18.sp)
                    Text(
                        "Tap a photo and choose: the whole photo, or the background cut out on this phone. The first cut-out downloads Google's cut-out model, so it can take a moment — after that it is quick. If a cut-out does not work, the whole photo is saved instead.",
                        color = SiteMuted,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    )
                    if (makingPhoto) CircularProgressIndicator(color = SiteBlue)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(photos) { photo ->
                            AsyncImage(
                                model = photo.thumbUrl,
                                contentDescription = photo.photo.name.ifBlank { "A photo from our gallery" },
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(84.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .pointerInput(photo.fullUrl) {
                                        detectTapGestures {
                                            if (makingPhoto) return@detectTapGestures
                                            // Warm the cut-out model while the
                                            // user is still choosing, like the
                                            // website does — fire and forget.
                                            scope.launch(Dispatchers.Default) { SubjectCutout.warmUp() }
                                            stickerChoicePhoto = photo
                                        }
                                    },
                            )
                        }
                    }
                    if (photos.isEmpty() && !loading) {
                        Text("No photos in the gallery yet.", color = SiteMuted)
                    }
                }
            }
        }

        item {
            SiteCard {
                SiteCardInner {
                    Text(
                        "How stickers work: Earn stickers by playing games and exploring. Import WhatsApp sticker image files to add your own. Tap any owned/imported sticker to place it on the canvas above. Drag a placed sticker to move it. Tap a placed sticker, then Remove, to take it off. Placements auto-save and sync between us.",
                        color = SiteMuted,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    )
                }
            }
        }
        status?.let { item { Text(it, color = SiteSectionGold, fontWeight = FontWeight.Bold) } }
        item { Spacer(Modifier.height(20.dp)) }
    }

    // Whole photo vs background cut-out, like the website's
    // askStickerStyle choice. A failed cut-out falls back to the
    // whole photo instead of failing the sticker outright.
    stickerChoicePhoto?.let { photo ->
        AlertDialog(
            onDismissRequest = { stickerChoicePhoto = null },
            title = { Text("Make a sticker") },
            text = { Text("How should this sticker look?") },
            confirmButton = {
                TextButton(onClick = {
                    val target = photo
                    stickerChoicePhoto = null
                    makingPhoto = true
                    status = "Cutting out the background…"
                    scope.launch {
                        repository.makePhotoStickerCutout(user, target.photo)
                            .onSuccess { sticker ->
                                imported = imported + sticker
                                status = "Saved “${sticker.name}” — background cut out!"
                            }
                            .onFailure {
                                status = "The cut-out did not work, so saving the whole photo instead…"
                                repository.makePhotoSticker(user, target.photo)
                                    .onSuccess { sticker ->
                                        imported = imported + sticker
                                        status = "Saved “${sticker.name}” to your collection!"
                                    }
                                    .onFailure { error -> status = error.message }
                            }
                        makingPhoto = false
                    }
                }) { Text("✂️ Cut out background") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        val target = photo
                        stickerChoicePhoto = null
                        makingPhoto = true
                        status = "Getting your photo ready…"
                        scope.launch {
                            repository.makePhotoSticker(user, target.photo)
                                .onSuccess { sticker ->
                                    imported = imported + sticker
                                    status = "Saved “${sticker.name}” to your collection!"
                                }
                                .onFailure { error -> status = error.message }
                            makingPhoto = false
                        }
                    }) { Text("Whole photo") }
                    TextButton(onClick = { stickerChoicePhoto = null }) { Text("Not now", color = SiteMuted) }
                }
            },
        )
    }
}
