package com.charlotte.luke.nativeapp.logic

import com.charlotte.luke.nativeapp.data.CalendarEvent
import com.charlotte.luke.nativeapp.data.GalleryPhoto
import com.charlotte.luke.nativeapp.data.MoodEntry
import com.charlotte.luke.nativeapp.data.TimelineMoment
import java.time.LocalDate

/**
 * Port of assets/js/story.js: Our Story is a timeline built live from
 * real data — timeline moments, calendar events, one mood marker per
 * month, gallery photos, and fixed milestones. Nothing is invented: a
 * source with no data simply contributes no entries.
 */

data class StoryEntry(
    val id: String,
    val kind: String, // milestone | moment | event | photo | mood
    val date: LocalDate,
    val dateKey: String,
    val time: String?,
    val title: String,
    val body: String,
    val photo: String?,
    val emoji: String,
    val author: String,
    val comingUp: Boolean,
)

data class StoryMonth(val key: String, val label: String, val entries: List<StoryEntry>)

val MOOD_LABELS = mapOf(
    "🥰" to "Loved", "😊" to "Happy", "💛" to "Calm", "🌙" to "Tired",
    "🤔" to "Unsure", "😤" to "Stressed", "😔" to "Low", "😢" to "Sad",
    "😰" to "Anxious", "😠" to "Angry", "😞" to "Depressed", "😶" to "Numb",
    "😭" to "Overwhelmed",
)

// The story shows moments we shared — not calls, quiet days, work
// shifts, test events, chores or admin (story.js SKIP_TITLE_PATTERNS).
private val skipTitlePatterns = listOf(
    Regex("job", RegexOption.IGNORE_CASE),
    Regex("^test", RegexOption.IGNORE_CASE),
    Regex("wash hair", RegexOption.IGNORE_CASE),
    Regex("eu\\.org", RegexOption.IGNORE_CASE),
)

fun isStoryCalendarEvent(event: CalendarEvent): Boolean {
    val title = event.title.trim()
    if (title.isEmpty()) return false
    if (event.kind == "whatsapp-call") return false
    if (event.quietDay) return false
    if (event.specialDate) return false
    return skipTitlePatterns.none { it.containsMatchIn(title) }
}

private fun validTime(value: String): String? {
    val match = Regex("^(\\d{1,2}):(\\d{2})").find(value.trim()) ?: return null
    val hours = match.groupValues[1].toIntOrNull() ?: return null
    val minutes = match.groupValues[2].toIntOrNull() ?: return null
    if (hours > 23 || minutes > 59) return null
    return "%02d:%02d".format(hours, minutes)
}

/** Next occurrence of a yearly "MM-DD" date. If it is today, that is the occurrence. */
fun nextOccurrence(monthDay: String, now: LocalDate): LocalDate {
    val parts = monthDay.split("-")
    val month = parts[0].toInt()
    val day = parts[1].toInt()
    var at = LocalDate.of(now.year, month, day)
    if (at < now) at = LocalDate.of(now.year + 1, month, day)
    return at
}

data class MoodMarker(val dateKey: String, val date: LocalDate, val person: String, val entry: MoodEntry)

/** One marker per month: the earliest mood entry that month, from either person. */
fun firstMoodPerMonth(moodsByPerson: Map<String, Map<String, List<MoodEntry>>>): List<MoodMarker> {
    val byMonth = mutableMapOf<String, MoodMarker>()
    for ((person, byDate) in moodsByPerson) {
        for ((dateKey, list) in byDate) {
            val date = parseDateKey(dateKey) ?: continue
            if (list.isEmpty()) continue
            val monthKey = dateKey.take(7)
            val candidate = MoodMarker(dateKey, date, person, list.first())
            val current = byMonth[monthKey]
            if (current == null || date < current.date) byMonth[monthKey] = candidate
        }
    }
    return byMonth.keys.sorted().map { byMonth.getValue(it) }
}

data class StoryInput(
    val moments: List<TimelineMoment> = emptyList(),
    val calendarEvents: Map<String, List<CalendarEvent>> = emptyMap(),
    val moodsByPerson: Map<String, Map<String, List<MoodEntry>>> = emptyMap(),
    val photos: List<GalleryPhoto> = emptyList(),
    val now: LocalDate = perthToday(),
)

/** Merge every source into one dated list, oldest first. */
fun buildStoryEntries(input: StoryInput): List<StoryEntry> {
    val now = input.now
    val entries = mutableListOf<StoryEntry>()
    val photosById = input.photos.associateBy { it.id }

    for (moment in input.moments) {
        val date = parseDateKey(moment.date) ?: continue
        if (moment.title.trim().isEmpty()) continue
        var photoUrl = moment.photo.trim()
        if (photoUrl.isEmpty() && moment.photoRef != null) {
            val galleryPhoto = photosById[moment.photoRef.id]
            if (galleryPhoto != null) photoUrl = galleryPhoto.fullUrl.ifBlank { galleryPhoto.url }
        }
        entries += StoryEntry(
            id = "moment-${moment.id.ifBlank { moment.title }}",
            kind = "moment", date = date, dateKey = date.toString(), time = null,
            title = moment.title.trim(), body = moment.body.trim(),
            photo = photoUrl.ifBlank { null }, emoji = "🌅",
            author = moment.author, comingUp = false,
        )
    }

    for ((dateKey, events) in input.calendarEvents) {
        val date = parseDateKey(dateKey) ?: continue
        for (event in events) {
            if (!isStoryCalendarEvent(event)) continue
            entries += StoryEntry(
                id = "event-${event.id ?: "$dateKey-${event.title}"}",
                kind = "event", date = date, dateKey = dateKey,
                time = validTime(event.startTime.ifBlank { event.time }),
                title = event.title.trim(), body = "", photo = null, emoji = "📅",
                author = event.author, comingUp = date > now,
            )
        }
    }

    for (marker in firstMoodPerMonth(input.moodsByPerson)) {
        val label = MOOD_LABELS[marker.entry.mood] ?: ""
        entries += StoryEntry(
            id = "mood-${marker.dateKey}",
            kind = "mood", date = marker.date, dateKey = marker.dateKey, time = null,
            title = marker.person + " felt " + marker.entry.mood + (if (label.isNotEmpty()) " · $label" else ""),
            body = marker.entry.note.trim(), photo = null, emoji = marker.entry.mood,
            author = marker.person, comingUp = false,
        )
    }

    for (photo in input.photos) {
        val date = runCatching { java.time.Instant.parse(photo.uploadedAt) }.getOrNull()
            ?.atZone(PERTH)?.toLocalDate() ?: continue
        val url = photo.url.ifBlank { photo.fullUrl }
        entries += StoryEntry(
            id = "photo-${photo.id.ifBlank { photo.name.ifBlank { date.toString() } }}",
            kind = "photo", date = date, dateKey = date.toString(), time = null,
            title = (photo.caption.ifBlank { photo.name }).trim().ifBlank { "A photo" },
            body = "", photo = url.ifBlank { null }, emoji = "📷",
            author = photo.uploadedByName, comingUp = false,
        )
    }

    // Fixed milestones. "Together since" is only added when no entry
    // already marks that day (the "We started Dating" moment does).
    if (entries.none { it.dateKey == TOGETHER_SINCE_KEY }) {
        entries += StoryEntry(
            id = "milestone-together", kind = "milestone",
            date = TOGETHER_SINCE, dateKey = TOGETHER_SINCE_KEY, time = null,
            title = "We started dating", body = "Together since 26 October 2026.",
            photo = null, emoji = "💛", author = "", comingUp = false,
        )
    }
    for (milestone in listOf(
        arrayOf("milestone-birthday", "03-09", "Charlotte’s birthday", "🎂"),
        arrayOf("milestone-anniversary", "10-26", "Our anniversary", "💛"),
    )) {
        val (id, monthDay, title, emoji) = milestone
        val at = nextOccurrence(monthDay, now)
        entries += StoryEntry(
            id = id, kind = "milestone", date = at, dateKey = at.toString(), time = null,
            title = title, body = "", photo = null, emoji = emoji,
            author = "", comingUp = at > now,
        )
    }

    val kindRank = mapOf("milestone" to 0, "moment" to 1, "event" to 2, "photo" to 3, "mood" to 4)
    return entries.sortedWith(
        compareBy<StoryEntry> { it.date }
            .thenBy { it.time ?: "" }
            .thenBy { kindRank[it.kind] ?: 9 }
            .thenBy { it.title },
    )
}

/** Group entries under month headings, oldest month first. */
fun groupEntriesByMonth(entries: List<StoryEntry>): List<StoryMonth> {
    val groups = linkedMapOf<String, MutableList<StoryEntry>>()
    for (entry in entries) {
        groups.getOrPut(entry.dateKey.take(7)) { mutableListOf() } += entry
    }
    return groups.map { (key, list) -> StoryMonth(key, formatMonthYear(key), list) }
}

/** "Luke & Charlotte — together since 26 Oct 2026, 32 days and counting 💛" */
fun buildShareText(now: LocalDate = perthToday(), momentCount: Int = 0): String {
    val days = daysTogether(TOGETHER_SINCE, now)
    var text = "Luke & Charlotte — together since 26 Oct 2026, $days day${if (days == 1L) "" else "s"} and counting 💛"
    if (momentCount > 0) text += " · $momentCount moment${if (momentCount == 1) "" else "s"} in our story"
    return text
}
