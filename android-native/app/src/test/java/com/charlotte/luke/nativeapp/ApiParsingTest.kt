package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.CalendarResponse
import com.charlotte.luke.nativeapp.data.CustomMoodsResponse
import com.charlotte.luke.nativeapp.data.PlantResponse
import com.charlotte.luke.nativeapp.data.calendarEventBody
import com.charlotte.luke.nativeapp.data.calendarRepeatBody
import com.charlotte.luke.nativeapp.data.normalizeMoodData
import com.charlotte.luke.nativeapp.data.siteJson
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Parsing tests against the real sample files in src/test/resources
 * (copies of data/plant.json, data/calendar-events.json and
 * data/custom-moods.json from the website repo).
 */
class ApiParsingTest {

    private fun resource(name: String): String =
        javaClass.classLoader!!.getResource(name)!!.readText()

    @Test
    fun plantSampleParses() {
        val plant = siteJson.decodeFromString<PlantResponse>(resource("plant.json"))
        assertEquals("2026-12-01", plant.plantedAt)
        assertEquals(4, plant.totalWaters)
        assertEquals("2026-12-03", plant.lastWatered["Luke"])
        assertEquals(4, plant.log.size)
        assertEquals("Luke", plant.log[0].by)
    }

    @Test
    fun calendarSampleParsesDefensively() {
        val calendar = siteJson.decodeFromString<CalendarResponse>(resource("calendar-events.json"))
        assertTrue(calendar.events.isNotEmpty())
        val first = calendar.events.values.flatten().first()
        assertTrue(first.title.isNotEmpty())
        // Old records carry odd extra fields (e.g. a free-text "date"); the
        // model must ignore them instead of failing.
        val withKind = calendar.events.values.flatten().firstOrNull { it.kind == "whatsapp-call" }
        assertTrue(withKind != null)
    }

    @Test
    fun customMoodsSampleParses() {
        // The live sample file is currently {"moods": []} (no customs yet),
        // so check the shape with an inline example too.
        val empty = siteJson.decodeFromString<CustomMoodsResponse>(resource("custom-moods.json"))
        assertEquals(0, empty.moods.size)
        val sample = siteJson.decodeFromString<CustomMoodsResponse>(
            """{"moods":[{"id":"abc","emoji":"🫠","name":"Melting","author":"Luke","createdAt":"2026-11-30T00:00:00.000Z"}]}"""
        )
        assertEquals(1, sample.moods.size)
        assertEquals("🫠", sample.moods[0].emoji)
        assertEquals("Melting", sample.moods[0].name)
        assertEquals("Luke", sample.moods[0].author)
    }

    @Test
    fun moodDataNormalizesBothShapes() {
        // Worker GET shape: {moods: {Luke: {date: [entries]}}}
        val getShape = siteJson.parseToJsonElement(
            """{"moods":{"Luke":{"2026-12-03":[{"mood":"😊","intensity":3,"note":"","time":"2026-12-03T01:00:00.000Z","id":"abc"}]}}}"""
        ).jsonObject
        val fromGet = normalizeMoodData(getShape)
        assertEquals(1, fromGet["Luke"]?.get("2026-12-03")?.size)
        assertEquals("😊", fromGet["Luke"]?.get("2026-12-03")?.first()?.mood)

        // POST shape: {entries: {Luke: {...}, Charlotte: {...}}}
        val postShape = siteJson.parseToJsonElement(
            """{"ok":true,"entries":{"Charlotte":{"2026-12-02":[{"mood":"🥰","intensity":5,"note":"x","time":"t","id":"d1"}]}}}"""
        ).jsonObject
        val fromPost = normalizeMoodData(postShape)
        assertEquals("🥰", fromPost["Charlotte"]?.get("2026-12-02")?.first()?.mood)
    }

    @Test
    fun trackersMoodUsesEmojiField() {
        // /api/trackers returns {mood: {Luke: {emoji, label, intensity, date, time} | null}}.
        val trackers = siteJson.decodeFromString<com.charlotte.luke.nativeapp.data.TrackersResponse>(
            """{"updatedAt":"2026-12-03T00:00:00.000Z","mood":{"Luke":{"emoji":"😊","label":"Happy","intensity":3,"date":"2026-12-03","time":"2026-12-03T01:00:00.000Z"},"Charlotte":null},"bathroom":{}}"""
        )
        assertEquals("😊", trackers.mood["Luke"]?.emoji)
        assertEquals("Happy", trackers.mood["Luke"]?.label)
        assertEquals(null, trackers.mood["Charlotte"])
    }

    @Test
    fun moodEntryDefaultsSurviveMissingFields() {
        val shape = siteJson.parseToJsonElement(
            """{"moods":{"Luke":{"2026-12-03":[{"mood":"🌙"}]}}}"""
        ).jsonObject
        val entry = normalizeMoodData(shape)["Luke"]?.get("2026-12-03")?.first()
        assertEquals("🌙", entry?.mood)
        assertEquals(3, entry?.intensity)
        assertEquals("", entry?.note)
    }

    @Test
    fun moodDataHandlesStringAndSingleObjectEntries() {
        // Old format: a bare emoji string as an entry, next to a normal one.
        val mixed = siteJson.parseToJsonElement(
            """{"moods":{"Luke":{"2026-12-03":["😊",{"mood":"🥰","intensity":5,"note":"x","time":"t","id":"d1"}]}}}"""
        ).jsonObject
        val entries = normalizeMoodData(mixed)["Luke"]?.get("2026-12-03").orEmpty()
        assertEquals(2, entries.size)
        assertEquals("😊", entries[0].mood)
        assertEquals("🥰", entries[1].mood)
        assertEquals(5, entries[1].intensity)

        // Old format: a single object for a date instead of an array.
        val single = siteJson.parseToJsonElement(
            """{"moods":{"Charlotte":{"2026-12-02":{"mood":"🌙","intensity":2,"note":"","time":"","id":"x"}}}}"""
        ).jsonObject
        assertEquals("🌙", normalizeMoodData(single)["Charlotte"]?.get("2026-12-02")?.first()?.mood)
    }

    @Test
    fun moodDataSkipsJsonNulls() {
        // A JSON null is not a mood: JsonNull.jsonPrimitive.content is
        // the string "null", so a null mood/id used to become a mood
        // called "null" that broke delete and dedupe.
        val nulls = siteJson.parseToJsonElement(
            """{"moods":{"Luke":{"2026-12-03":[{"mood":null,"intensity":3,"note":"","time":"t","id":null}]}}}"""
        ).jsonObject
        assertEquals(0, normalizeMoodData(nulls)["Luke"]?.get("2026-12-03").orEmpty().size)

        // A bare null day value is not a day with a mood called "null".
        val nullDay = siteJson.parseToJsonElement(
            """{"moods":{"Luke":{"2026-12-03":null}}}"""
        ).jsonObject
        assertEquals(0, normalizeMoodData(nullDay)["Luke"]?.get("2026-12-03").orEmpty().size)

        // A null user value is skipped, not turned into a "null" user.
        val nullUser = siteJson.parseToJsonElement(
            """{"moods":{"Luke":null}}"""
        ).jsonObject
        assertTrue(normalizeMoodData(nullUser).isEmpty())

        // "entries" as an array (not an object) must not throw.
        val arrayEntries = siteJson.parseToJsonElement(
            """{"entries":[{"mood":"😊"}]}"""
        ).jsonObject
        assertTrue(normalizeMoodData(arrayEntries).isEmpty())
    }

    @Test
    fun moodIntensityReadsDecimal() {
        // The server writes intensity as a JSON number; 4.0 used to
        // fall back to 3 because "4.0".toIntOrNull() is null.
        val shape = siteJson.parseToJsonElement(
            """{"moods":{"Luke":{"2026-12-03":[{"mood":"😊","intensity":4.0,"note":"","time":"t","id":"a"}]}}}"""
        ).jsonObject
        assertEquals(4, normalizeMoodData(shape)["Luke"]?.get("2026-12-03")?.first()?.intensity)
    }

    @Test
    fun galleryUploaderFallsBackLikeWebsite() {
        // gallery.js: photo.uploadedBy || photo.uploader || 'One of us'.
        val photo = siteJson.decodeFromString<com.charlotte.luke.nativeapp.data.GalleryPhoto>(
            """{"id":"1","provider":"b2","url":"https://example.invalid/x.jpg"}"""
        )
        assertEquals("One of us", photo.uploadedByName)
        val named = siteJson.decodeFromString<com.charlotte.luke.nativeapp.data.GalleryPhoto>(
            """{"id":"2","provider":"b2","uploader":"Charlotte","url":"https://example.invalid/y.jpg"}"""
        )
        assertEquals("Charlotte", named.uploadedByName)
    }

    @Test
    fun calendarAddBodyMatchesWebsiteShape() {
        val body = calendarEventBody("Date night", "18:00", "20:00", "Cinema", "both", "Luke")
        assertEquals("Date night", body["title"]?.jsonPrimitive?.content)
        assertEquals("18:00", body["startTime"]?.jsonPrimitive?.content)
        assertEquals("20:00", body["endTime"]?.jsonPrimitive?.content)
        assertEquals("Cinema", body["time"]?.jsonPrimitive?.content)
        assertEquals("both", body["for"]?.jsonPrimitive?.content)
        assertEquals("Luke", body["author"]?.jsonPrimitive?.content)

        val repeat = calendarRepeatBody("every-n-days", "2026-12-31", 3)
        assertEquals("every-n-days", repeat["frequency"]?.jsonPrimitive?.content)
        assertEquals("2026-12-31", repeat["until"]?.jsonPrimitive?.content)
        assertEquals(3, repeat["interval"]?.jsonPrimitive?.int)
        val withRepeat = calendarEventBody("Walk", "", "", "", "both", "Luke", repeat)
        assertEquals(
            "every-n-days",
            withRepeat["repeat"]?.jsonObject?.get("frequency")?.jsonPrimitive?.content,
        )
    }
}
