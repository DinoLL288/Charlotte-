package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.BATHROOM_ROOM_SESSION_DATE
import com.charlotte.luke.nativeapp.data.MOOD_ROOM_SESSION_DATE
import com.charlotte.luke.nativeapp.data.liveMessageType
import com.charlotte.luke.nativeapp.data.parseBathroomMessage
import com.charlotte.luke.nativeapp.data.parseRoomState
import com.charlotte.luke.nativeapp.data.siteJson
import com.charlotte.luke.nativeapp.logic.popSoundRate
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchFTest {

    private fun roomJson(raw: String) = siteJson.parseToJsonElement(raw).jsonObject

    // ---- Live-room message routing (question-room-worker/index.js) ----

    @Test
    fun liveMessageTypesRouteToTheRightHandler() {
        assertEquals("refresh", liveMessageType(roomJson("""{"type":"refresh"}""")))
        assertEquals("bathroom", liveMessageType(roomJson("""{"type":"bathroom","event":{"id":"e1"}}""")))
        assertEquals("state", liveMessageType(roomJson("""{"type":"state","online":["Luke"],"ready":{},"open":false}""")))
        assertNull(liveMessageType(roomJson("""{"online":[]}""")))
        // Unknown types are ignored, never crash the socket.
        assertEquals("music", liveMessageType(roomJson("""{"type":"music"}""")))
    }

    @Test
    fun bathroomMessageCarriesOneEventForACheckIn() {
        val ids = parseBathroomMessage(
            roomJson("""{"type":"bathroom","event":{"id":"abc","user":"Charlotte","action":"start","at":"2026-12-03T10:00:00Z"}}"""),
        )
        assertEquals(listOf("abc"), ids)
    }

    @Test
    fun bathroomMessageCarriesAnArrayForAHistorySession() {
        val ids = parseBathroomMessage(
            roomJson("""{"type":"bathroom","event":[{"id":"s1","action":"start"},{"id":"r1","action":"return"}]}"""),
        )
        assertEquals(listOf("s1", "r1"), ids)
    }

    @Test
    fun bathroomMessageWithoutAnEventHasNoIds() {
        assertTrue(parseBathroomMessage(roomJson("""{"type":"bathroom","status":{},"stats":{}}""")).isEmpty())
        assertTrue(parseBathroomMessage(roomJson("""{"type":"refresh"}""")).isEmpty())
        assertTrue(parseBathroomMessage(roomJson("""{"type":"bathroom","event":{"user":"Luke"}}""")).isEmpty())
        assertTrue(parseBathroomMessage(roomJson("""{"type":"bathroom","event":"nope"}""")).isEmpty())
    }

    @Test
    fun liveRoomsUseTheSameDummyDatesAsTheSite() {
        // mood.html opens 2000-01-07, bathroom.js opens 2000-01-01.
        assertEquals("2000-01-07", MOOD_ROOM_SESSION_DATE)
        assertEquals("2000-01-01", BATHROOM_ROOM_SESSION_DATE)
    }

    @Test
    fun roomStateParsesOnlineReadyAndOpen() {
        val (online, ready, open) = parseRoomState(
            roomJson("""{"type":"state","online":["Luke","Charlotte"],"ready":{"Luke":true,"Charlotte":false},"open":false}"""),
        )
        assertEquals(listOf("Luke", "Charlotte"), online)
        assertEquals(mapOf("Luke" to true, "Charlotte" to false), ready)
        assertEquals(false, open)
    }

    // ---- Bubble Pop tones (bubble-pop.html popSound) ----

    @Test
    fun popSoundRateMatchesTheSitesPitchLadder() {
        // The site plays 400 + combo*30 Hz; the bundled sample is 400 Hz.
        assertEquals(1.0f, popSoundRate(0), 0.001f)
        assertEquals(1.075f, popSoundRate(1), 0.001f)
        assertEquals(1.375f, popSoundRate(5), 0.001f)
        assertEquals(1.75f, popSoundRate(10), 0.001f)
    }

    @Test
    fun popSoundRateCapsAtTheSoundPoolLimit() {
        // SoundPool rates run 0.5–2.0; a long combo tops out at 800 Hz.
        assertEquals(2.0f, popSoundRate(14), 0.001f)
        assertEquals(2.0f, popSoundRate(100), 0.001f)
        assertEquals(1.0f, popSoundRate(-3), 0.001f)
    }
}
