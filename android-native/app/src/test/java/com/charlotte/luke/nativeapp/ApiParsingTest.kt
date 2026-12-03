package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.CalendarResponse
import com.charlotte.luke.nativeapp.data.CustomMoodsResponse
import com.charlotte.luke.nativeapp.data.PlantResponse
import com.charlotte.luke.nativeapp.data.normalizeMoodData
import com.charlotte.luke.nativeapp.data.siteJson
import kotlinx.serialization.json.jsonObject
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
}
