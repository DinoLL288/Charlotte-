package com.charlotte.luke.nativeapp.logic

import com.charlotte.luke.nativeapp.data.GalleryPhoto

// Stickers (stickers.html + assets/js/photo-stickers.js).
//
// Two things live here. The sticker collection: twelve emoji stickers
// earned by playing games and exploring (four hidden until found),
// plus imported WhatsApp sticker images, all placed on a shared
// canvas that syncs between us. And photo stickers: a gallery photo
// turned into a sticker and imported into that same store.
// The site offers whole photo or background cut-out; the cut-out runs
// through a ~40 MB in-browser background-removal model
// (@imgly/background-removal, loaded on demand from jsDelivr). The
// app's cut-out runs on-device instead, through ML Kit Subject
// Segmentation — see logic/Cutout.kt for the comparison and the
// trade-offs — and falls back to the whole photo when it fails,
// exactly like the site.

data class StickerDef(
    val id: String,
    val icon: String,
    val name: String,
    val unlock: String,
    val hidden: Boolean = false,
)

val STICKER_DEFS: List<StickerDef> = listOf(
    StickerDef("heart", "🩷", "Heart", "Play 1 game"),
    StickerDef("star", "⭐", "Star", "Earn 10 tokens"),
    StickerDef("moon", "🌙", "Moon", "Use quiet days"),
    StickerDef("music", "🎵", "Music", "Leave 5 notes"),
    StickerDef("dice", "🎲", "Dice", "Play 3 games"),
    StickerDef("camera", "📷", "Camera", "Save 5 photos"),
    StickerDef("lock", "🔐", "Lock", "Create the safe"),
    StickerDef("trophy", "🏆", "Trophy", "Earn 100 tokens", hidden = true),
    StickerDef("wave", "🌊", "Wave", "Hidden — find it", hidden = true),
    StickerDef("fire", "🔥", "Fire", "Hidden — find it", hidden = true),
    StickerDef("rainbow", "🌈", "Rainbow", "Hidden — find it", hidden = true),
    StickerDef("question", "❓", "Mystery", "Hidden — find it", hidden = true),
)

fun findStickerDef(id: String): StickerDef? = STICKER_DEFS.find { it.id == id }

// --- Photo stickers: pure helpers ported from photo-stickers.js ---

// The sticker-import server limit is a 350,000-character data URL.
const val STICKER_DATA_URL_LIMIT = 350_000

// Longest side, in pixels, tried in order when encoding a sticker.
val STICKER_SIZE_STEPS: List<Int> = listOf(512, 384, 256, 192)

/** Fit width/height inside maxSide (longest side), keeping the aspect
 * ratio. Never upscales a smaller image. */
fun stickerDownscaleSize(width: Int, height: Int, maxSide: Int): Pair<Int, Int> {
    val w = maxOf(1, width)
    val h = maxOf(1, height)
    val limit = maxOf(1, maxSide)
    val longest = maxOf(w, h)
    if (longest <= limit) return w to h
    val scale = limit.toDouble() / longest
    return maxOf(1, (w * scale).toInt()) to maxOf(1, (h * scale).toInt())
}

/** The sticker-import server limit is on the whole data URL string. */
fun stickerDataUrlFits(dataUrl: String, limit: Int = STICKER_DATA_URL_LIMIT): Boolean =
    dataUrl.length <= limit

/** Longest side for an encode attempt, or null when the ladder is spent. */
fun stickerSizeStepForAttempt(attempt: Int): Int? = STICKER_SIZE_STEPS.getOrNull(attempt)

private val STICKER_ALBUM_LABELS = mapOf(
    "General" to "Our memories",
    "Old Photos" to "Older photos",
)

private fun photoDateLabel(photo: GalleryPhoto): String {
    val stamp = Regex("""^(\d{13})-""").find(photo.name)?.groupValues?.get(1)?.toLongOrNull()
    val date = when {
        photo.uploadedAt.isNotBlank() -> parseDateKey(photo.uploadedAt.take(10))
            ?: runCatching { java.time.Instant.parse(photo.uploadedAt) }
                .getOrNull()?.atZone(java.time.ZoneId.systemDefault())?.toLocalDate()
        stamp != null -> java.time.Instant.ofEpochMilli(stamp)
            .atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        else -> null
    }
    return date?.format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH)) ?: ""
}

/** A short name for the sticker library, e.g. "Our memories · 30 Nov 2026". */
fun stickerNameFor(photo: GalleryPhoto): String {
    val album = STICKER_ALBUM_LABELS[photo.album] ?: photo.album.trim()
    val parts = listOf(album, photoDateLabel(photo)).filter { it.isNotBlank() }
    return (parts.joinToString(" · ").ifBlank { "Photo" }).take(40)
}
