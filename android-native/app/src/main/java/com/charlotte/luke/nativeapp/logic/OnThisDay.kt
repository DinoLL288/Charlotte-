package com.charlotte.luke.nativeapp.logic

import com.charlotte.luke.nativeapp.data.MoodEntry
import com.charlotte.luke.nativeapp.data.ResolvedPhoto
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// Port of assets/js/on-this-day.js.
// A look back at real memories from past years: moods from
// /api/question-room?view=mood and photos from /api/gallery. It never
// invents a memory. Same month-day in a past year wins; otherwise the
// most recent past memory, labelled honestly.

val MOOD_LABELS = mapOf(
    "🥰" to "Loved",
    "😊" to "Happy",
    "💛" to "Calm",
    "🌙" to "Tired",
    "🤔" to "Unsure",
    "😤" to "Stressed",
    "😔" to "Low",
    "😢" to "Sad",
    "😰" to "Anxious",
    "😠" to "Angry",
    "😞" to "Depressed",
    "😶" to "Numb",
    "😭" to "Overwhelmed",
)

data class OnThisDayMood(
    val person: String,
    val emoji: String,
    val label: String,
    val note: String,
    val whenText: String,
)

data class OnThisDayPhoto(
    val url: String,
    val name: String,
    val uploadedBy: String,
    val whenText: String,
)

data class OnThisDay(
    val kind: String, // "same-day" | "recent" | "none"
    val heading: String,
    val moods: List<OnThisDayMood>,
    val photo: OnThisDayPhoto?,
)

/**
 * Honest, human label for when a past date was, relative to today.
 * Same port as describeWhen in on-this-day.js.
 */
fun describeWhen(date: LocalDate, today: LocalDate): String {
    if (date == today) return "today"
    if (date.month == today.month && date.dayOfMonth == today.dayOfMonth && date.year < today.year) {
        val years = today.year - date.year
        return if (years == 1) "a year ago today" else "$years years ago today"
    }
    val diffDays = ChronoUnit.DAYS.between(date, today).toInt()
    if (diffDays == 1) return "yesterday"
    if (diffDays in 2..6) return "$diffDays days ago"
    if (diffDays in 7..13) return "last week"
    if (diffDays in 14..59) return "${(diffDays + 3) / 7} weeks ago"
    if (diffDays in 60..364) {
        val months = (diffDays + 15) / 30
        return if (months <= 1) "last month" else "$months months ago"
    }
    val years = diffDays / 365
    if (years == 1) return "last year"
    if (years == 2) return "$years years ago"
    val monthNames = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    return "on ${date.dayOfMonth} ${monthNames[date.monthValue - 1]} ${date.year}"
}

private data class MoodFlat(val person: String, val date: LocalDate, val dateKey: String, val entry: MoodEntry)
private data class PhotoFlat(val date: LocalDate, val url: String, val name: String, val uploadedBy: String)

fun pickOnThisDay(
    moods: Map<String, Map<String, List<MoodEntry>>>,
    photos: List<ResolvedPhoto>,
    today: LocalDate,
): OnThisDay {
    val monthDay = "%02d-%02d".format(today.monthValue, today.dayOfMonth)

    val moodList = moods.flatMap { (person, byDate) ->
        byDate.flatMap { (dateKey, entries) ->
            val date = runCatching { LocalDate.parse(dateKey) }.getOrNull() ?: return@flatMap emptyList()
            entries.filter { it.mood.isNotBlank() }.map { MoodFlat(person, date, dateKey, it) }
        }
    }.filter { it.date < today }.sortedByDescending { it.date }

    val photoList = photos.mapNotNull { resolved ->
        val photo = resolved.photo
        if (resolved.thumbUrl.isBlank()) return@mapNotNull null
        val date = runCatching { LocalDate.parse(photo.uploadedAt.take(10)) }.getOrNull()
            ?: return@mapNotNull null
        PhotoFlat(date, resolved.thumbUrl, photo.name, photo.uploadedByName)
    }.filter { it.date < today }.sortedByDescending { it.date }

    val sameDayMoods = moodList.filter { it.dateKey.substring(5) == monthDay }
    val sameDayPhotos = photoList.filter {
        "%02d-%02d".format(it.date.monthValue, it.date.dayOfMonth) == monthDay
    }

    if (sameDayMoods.isNotEmpty() || sameDayPhotos.isNotEmpty()) {
        val chosenDate = if (sameDayMoods.isNotEmpty()) sameDayMoods[0].date else sameDayPhotos[0].date
        val heading = describeWhen(chosenDate, today)
        val byPerson = linkedMapOf<String, OnThisDayMood>()
        for (item in sameDayMoods) {
            if (item.date != chosenDate) continue
            if (!byPerson.containsKey(item.person)) {
                byPerson[item.person] = OnThisDayMood(
                    person = item.person,
                    emoji = item.entry.mood,
                    label = MOOD_LABELS[item.entry.mood] ?: "",
                    note = item.entry.note,
                    whenText = heading,
                )
            }
        }
        val photo = sameDayPhotos.firstOrNull()?.let {
            OnThisDayPhoto(it.url, it.name, it.uploadedBy, describeWhen(it.date, today))
        }
        return OnThisDay("same-day", heading, byPerson.values.toList(), photo)
    }

    if (moodList.isEmpty() && photoList.isEmpty()) {
        return OnThisDay("none", "", emptyList(), null)
    }

    val recentMoods = mutableListOf<OnThisDayMood>()
    if (moodList.isNotEmpty()) {
        val latestDate = moodList[0].date
        val seen = mutableSetOf<String>()
        for (item in moodList) {
            if (item.date != latestDate) break
            if (!seen.add(item.person)) continue
            recentMoods += OnThisDayMood(
                person = item.person,
                emoji = item.entry.mood,
                label = MOOD_LABELS[item.entry.mood] ?: "",
                note = item.entry.note,
                whenText = describeWhen(item.date, today),
            )
        }
    }
    val photo = photoList.firstOrNull()?.let {
        OnThisDayPhoto(it.url, it.name, it.uploadedBy, describeWhen(it.date, today))
    }
    return OnThisDay("recent", "A look back", recentMoods, photo)
}
