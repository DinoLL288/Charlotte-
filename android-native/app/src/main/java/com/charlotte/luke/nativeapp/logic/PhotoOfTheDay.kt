package com.charlotte.luke.nativeapp.logic

import com.charlotte.luke.nativeapp.data.ResolvedPhoto
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// Port of assets/js/photo-of-the-day.js.
// One gallery photo per day, picked deterministically from the date so
// both devices see the SAME photo on the same day. The pick hashes the
// local date key ("YYYY-MM-DD") — never random, so it cannot drift.

private fun hashDateKey(key: String): Int {
    // FNV-1a, 32-bit.
    var hash = 0x811c9dc5.toInt()
    for (ch in key) {
        hash = hash xor ch.code
        hash = hash * 0x01000193
    }
    return hash ushr 0
}

fun pickPhotoOfTheDay(photos: List<ResolvedPhoto>, dateKey: String): ResolvedPhoto? {
    val seen = mutableSetOf<String>()
    val list = photos
        .filter { it.fullUrl.isNotBlank() && it.photo.id.isNotBlank() && seen.add(it.photo.id) }
        .sortedBy { it.photo.id }
    if (list.isEmpty()) return null
    return list[Math.floorMod(hashDateKey(dateKey), list.size)]
}

/** When a photo was taken/uploaded: uploadedAt, else the 13-digit stamp in its name. */
fun photoOfTheDayDate(photo: ResolvedPhoto): LocalDate? {
    val uploadedAt = photo.photo.uploadedAt
    if (uploadedAt.isNotBlank()) {
        runCatching { LocalDate.parse(uploadedAt.take(10)) }.getOrNull()?.let { return it }
    }
    val stamp = Regex("""^(\d{13})-""").find(photo.photo.name)?.groupValues?.get(1)?.toLongOrNull()
    if (stamp != null) {
        return runCatching {
            java.time.Instant.ofEpochMilli(stamp).atZone(PERTH).toLocalDate()
        }.getOrNull()
    }
    return null
}

private val photoDayFormat = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

fun formatPhotoDayDate(date: LocalDate?): String = date?.format(photoDayFormat) ?: ""

fun photoDayAlbumLabel(album: String): String = when (album) {
    "Old Photos" -> "Older photos"
    "General" -> "Our memories"
    else -> album
}

/** Caption the site shows under the photo of the day. */
fun photoDayCaption(photo: ResolvedPhoto): String {
    if (photo.photo.caption.isNotBlank()) return photo.photo.caption
    val album = photo.photo.album
    return if (album.isNotBlank()) "From ${photoDayAlbumLabel(album)}" else "Our photo of the day"
}
