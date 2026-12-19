package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.Note
import com.charlotte.luke.nativeapp.data.parseRoomState
import com.charlotte.luke.nativeapp.logic.ADVENT_DOOR_COUNT
import com.charlotte.luke.nativeapp.logic.ADVENT_GRID_ORDER
import com.charlotte.luke.nativeapp.logic.ADVENT_SURPRISES
import com.charlotte.luke.nativeapp.logic.AdventDoorState
import com.charlotte.luke.nativeapp.logic.JOURNEY_FINAL_MESSAGE
import com.charlotte.luke.nativeapp.logic.JOURNEY_STOPS
import com.charlotte.luke.nativeapp.logic.OPEN_WHEN_LETTERS_BUILTIN
import com.charlotte.luke.nativeapp.logic.WOULD_YOU_RATHER_QUESTIONS
import com.charlotte.luke.nativeapp.logic.BathroomEvent
import com.charlotte.luke.nativeapp.logic.adventDoorOpensLabel
import com.charlotte.luke.nativeapp.logic.adventDoorState
import com.charlotte.luke.nativeapp.logic.adventOpenDoor
import com.charlotte.luke.nativeapp.logic.adventTotalTokens
import com.charlotte.luke.nativeapp.logic.apartStatusOf
import com.charlotte.luke.nativeapp.logic.ApartStatus
import com.charlotte.luke.nativeapp.logic.bathroomLeaderboardCounts
import com.charlotte.luke.nativeapp.logic.buildBathroomBreaks
import com.charlotte.luke.nativeapp.logic.isAdventDoorUnlocked
import com.charlotte.luke.nativeapp.logic.isJourneyComplete
import com.charlotte.luke.nativeapp.logic.isJourneyCorrectAnswer
import com.charlotte.luke.nativeapp.logic.isSecretsRiddleAnswer
import com.charlotte.luke.nativeapp.logic.journeyCollectedWords
import com.charlotte.luke.nativeapp.logic.journeySolvedCount
import com.charlotte.luke.nativeapp.logic.normalizeAdventOpened
import com.charlotte.luke.nativeapp.logic.normalizeSecretsGuess
import com.charlotte.luke.nativeapp.logic.normalizeWyrState
import com.charlotte.luke.nativeapp.logic.pickWouldYouRatherForDate
import com.charlotte.luke.nativeapp.logic.secretsProgress
import com.charlotte.luke.nativeapp.logic.secretsStageLabel
import com.charlotte.luke.nativeapp.logic.sortApartEntries
import com.charlotte.luke.nativeapp.logic.vaultCleanEntry
import com.charlotte.luke.nativeapp.logic.vaultGeneratePassword
import com.charlotte.luke.nativeapp.logic.vaultSeal
import com.charlotte.luke.nativeapp.logic.vaultStrengthLabel
import com.charlotte.luke.nativeapp.logic.vaultUnseal
import com.charlotte.luke.nativeapp.logic.wyrDayNumber
import com.charlotte.luke.nativeapp.logic.wyrHistoryEntries
import com.charlotte.luke.nativeapp.logic.wyrIsMatch
import com.charlotte.luke.nativeapp.logic.wyrMatchStreak
import com.charlotte.luke.nativeapp.logic.wyrPickedLine
import com.charlotte.luke.nativeapp.logic.wyrTotalMatches
import java.time.LocalDate
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Batch C tests: ports of the website's own pure helpers
 * (assets/js/advent.js, would-you-rather.js, secrets.js, journey.js,
 * apart.html, bathroom.js, vault.js, open-when-letters.js) so the
 * native logic matches the site exactly.
 */
class BatchCTest {

    // --- Advent (assets/js/advent.js) ---

    @Test
    fun adventDoorsUnlockOnTheirDay() {
        val dec1 = LocalDate.of(2026, 12, 1)
        assertTrue(isAdventDoorUnlocked(1, dec1))
        assertFalse(isAdventDoorUnlocked(2, dec1))
        assertFalse(isAdventDoorUnlocked(25, LocalDate.of(2026, 11, 30)))
        assertTrue(isAdventDoorUnlocked(25, LocalDate.of(2026, 12, 25)))
        assertTrue(isAdventDoorUnlocked(1, LocalDate.of(2027, 1, 5)))
        assertFalse(isAdventDoorUnlocked(1, LocalDate.of(2025, 12, 25)))
        assertFalse(isAdventDoorUnlocked(0, dec1))
        assertFalse(isAdventDoorUnlocked(26, dec1))
    }

    @Test
    fun adventDoorStates() {
        val dec3 = LocalDate.of(2026, 12, 3)
        assertEquals(AdventDoorState.LOCKED, adventDoorState(4, dec3, emptyList()))
        assertEquals(AdventDoorState.READY, adventDoorState(3, dec3, emptyList()))
        assertEquals(AdventDoorState.OPENED, adventDoorState(3, dec3, listOf(3)))
        assertEquals("Opens tomorrow", adventDoorOpensLabel(4, dec3))
        assertEquals("Opens in 2 days", adventDoorOpensLabel(5, dec3))
        assertEquals("Opens 25 December", adventDoorOpensLabel(25, LocalDate.of(2026, 11, 1)))
    }

    @Test
    fun adventOpenedNormalizesAndTotals() {
        assertEquals(listOf(1, 3, 25), normalizeAdventOpened(listOf(25, 1, 3, 3, 0, 26)))
        assertEquals(listOf(1, 2), adventOpenDoor(listOf(1), 2, LocalDate.of(2026, 12, 2)))
        // A locked door cannot be opened.
        assertEquals(listOf(1), adventOpenDoor(listOf(1), 2, LocalDate.of(2026, 12, 1)))
        assertEquals(40, adventTotalTokens())
        assertEquals(25, ADVENT_SURPRISES.size)
        assertEquals(ADVENT_DOOR_COUNT, ADVENT_GRID_ORDER.toSet().size)
        assertEquals((1..25).toSet(), ADVENT_GRID_ORDER.toSet())
    }

    // --- Would you rather (assets/js/would-you-rather.js) ---

    @Test
    fun wyrQuestionPicksFromDayNumber() {
        // 2026-12-03 is day 20790; 20790 % 365 = 350.
        assertEquals(20790L, wyrDayNumber("2026-12-03"))
        val q = pickWouldYouRatherForDate("2026-12-03")
        assertEquals(WOULD_YOU_RATHER_QUESTIONS[350], q)
        assertEquals("Have a cake with a hundred candles", q.a)
        assertEquals("Have a cake shaped like your favourite animal", q.b)
        // Consecutive days walk through the list in order.
        assertEquals(WOULD_YOU_RATHER_QUESTIONS[351], pickWouldYouRatherForDate("2026-12-04"))
        assertEquals(365, WOULD_YOU_RATHER_QUESTIONS.size)
    }

    @Test
    fun wyrMatchingAndStreak() {
        val state = normalizeWyrState(
            mapOf(
                "2026-12-01" to mapOf("Luke" to "a", "Charlotte" to "a"),
                "2026-12-02" to mapOf("Luke" to "a", "Charlotte" to "b"),
                "2026-12-03" to mapOf("Luke" to "b"),
                "junk" to mapOf("Luke" to "a"),
                "2026-12-03" to mapOf("Luke" to "b", "Charlotte" to "x"),
            ),
            "2026-12-03",
        )
        assertEquals(1, wyrTotalMatches(state))
        assertTrue(wyrIsMatch(state["2026-12-01"]))
        assertFalse(wyrIsMatch(state["2026-12-02"]))
        // Today is not a match yet, so the streak counts back from yesterday.
        assertEquals(0, wyrMatchStreak(state, "2026-12-03"))
        assertEquals(1, wyrMatchStreak(state, "2026-12-02"))
        assertEquals("You picked — now waiting for Charlotte…", wyrPickedLine(state["2026-12-03"], "Luke"))
        assertEquals("Nobody has picked yet today — be the first!", wyrPickedLine(null, "Luke"))
        assertEquals(2, wyrHistoryEntries(state, "2026-12-03").size)
    }

    // --- Secrets + Journey (assets/js/secrets.js, journey.js) ---

    @Test
    fun secretsRiddleAnswers() {
        assertTrue(isSecretsRiddleAnswer("memory"))
        assertTrue(isSecretsRiddleAnswer("Memories!"))
        assertFalse(isSecretsRiddleAnswer("starlight"))
        assertEquals("memories", normalizeSecretsGuess(" Memories "))
    }

    @Test
    fun secretsProgressStages() {
        var p = secretsProgress(emptySet())
        assertEquals(1, p.stage)
        assertFalse(p.complete)
        assertEquals("Stage 1 of 3 · Find the three hidden whispers", secretsStageLabel(p))
        p = secretsProgress(setOf("w1", "w2", "w3"))
        assertEquals(2, p.stage)
        p = secretsProgress(setOf("w1", "w2", "w3", "riddle", "1", "2"))
        assertEquals(3, p.stage)
        p = secretsProgress(setOf("w1", "w2", "w3", "riddle", "1", "2", "3", "4", "5"))
        assertTrue(p.complete)
        assertEquals("All secrets found! 🎉", secretsStageLabel(p))
    }

    @Test
    fun journeyAnswersAndFinalMessage() {
        val first = JOURNEY_STOPS[0]
        assertTrue(isJourneyCorrectAnswer(first, "You!"))
        assertFalse(isJourneyCorrectAnswer(first, "me"))
        assertTrue(isJourneyCorrectAnswer(JOURNEY_STOPS[3], "favorite"))
        assertEquals("YOU ARE MY FAVOURITE ADVENTURE", JOURNEY_FINAL_MESSAGE)
        assertEquals(5, JOURNEY_STOPS.size)
        val solved = setOf("journey-1", "journey-2")
        assertEquals(2, journeySolvedCount(solved))
        assertEquals(listOf("YOU", "ARE", null, null, null), journeyCollectedWords(solved))
        assertFalse(isJourneyComplete(solved))
        assertTrue(isJourneyComplete(JOURNEY_STOPS.map { it.id }.toSet()))
    }

    // --- Open-when letters (assets/js/open-when-letters.js) ---

    @Test
    fun openWhenLettersBuiltin() {
        assertEquals(8, OPEN_WHEN_LETTERS_BUILTIN.size)
        assertEquals(
            listOf("miss-me", "cant-sleep", "bad-day", "need-a-laugh", "need-courage", "amazing-day", "far-apart", "special-day"),
            OPEN_WHEN_LETTERS_BUILTIN.map { it.id },
        )
        assertEquals("Open when you miss me", OPEN_WHEN_LETTERS_BUILTIN[0].title)
        assertTrue(OPEN_WHEN_LETTERS_BUILTIN.all { it.body.isNotEmpty() && it.written == "29 November 2026" })
    }

    // --- Notes rules (messages.html) ---

    @Test
    fun notePermissions() {
        val mine = Note(id = "1", author = "Luke")
        val theirs = Note(id = "2", author = "Charlotte")
        val locked = Note(id = "3", author = "Charlotte", locked = true, lockedBy = "Luke")
        val lockedByOther = Note(id = "4", author = "Luke", locked = true, lockedBy = "Charlotte")
        assertTrue(mine.canDelete("Luke"))
        assertFalse(theirs.canDelete("Luke"))
        assertTrue(theirs.canLock("Luke"))
        assertFalse(mine.canLock("Luke"))
        assertTrue(locked.canUnlock("Luke"))
        assertFalse(lockedByOther.canUnlock("Luke"))
        assertFalse(locked.canDelete("Luke"))
        assertTrue(mine.canEdit("Luke"))
        assertFalse(theirs.canEdit("Luke"))
    }

    // --- Apart (apart.html) ---

    @Test
    fun apartStatuses() {
        val today = LocalDate.of(2026, 12, 3)
        assertEquals(ApartStatus.ACTIVE, apartStatusOf("2026-12-01", "2026-12-05", today))
        assertEquals(ApartStatus.ACTIVE, apartStatusOf("2026-12-03", "2026-12-03", today))
        assertEquals(ApartStatus.UPCOMING, apartStatusOf("2026-12-10", "2026-12-12", today))
        assertEquals(ApartStatus.PAST, apartStatusOf("2026-11-20", "2026-11-22", today))
        val entries = listOf(
            Triple("2026-11-20", "2026-11-22", "past"),
            Triple("2026-12-10", "2026-12-12", "upcoming"),
            Triple("2026-12-01", "2026-12-05", "active"),
        )
        val sorted = sortApartEntries(entries, fromOf = { it.first }, statusOf = { apartStatusOf(it.first, it.second, today) })
        assertEquals(listOf("active", "upcoming", "past"), sorted.map { it.third })
    }

    // --- Bathroom (assets/js/bathroom.js) ---

    @Test
    fun bathroomBreaksPairStartAndReturn() {
        val events = listOf(
            BathroomEvent("1", "Luke", "start", "2026-12-03T10:00:00Z"),
            BathroomEvent("2", "Luke", "return", "2026-12-03T10:05:00Z"),
            BathroomEvent("3", "Charlotte", "start", "2026-12-03T11:00:00Z"),
            BathroomEvent("4", "Luke", "return", "2026-12-02T09:00:00Z"),
        )
        val breaks = buildBathroomBreaks(events)
        assertEquals(3, breaks.size)
        val lukeDone = breaks.first { it.user == "Luke" && it.startAt == "2026-12-03T10:00:00Z" }
        assertEquals("2026-12-03T10:05:00Z", lukeDone.endAt)
        assertFalse(lukeDone.returnMissing)
        val charlotte = breaks.first { it.user == "Charlotte" }
        assertTrue(charlotte.returnMissing)
        assertEquals(null, charlotte.endAt)
        val orphan = breaks.first { it.startAt == null }
        assertEquals("2026-12-02T09:00:00Z", orphan.endAt)
    }

    @Test
    fun bathroomBreakStartAfterStartMarksFirstReturnMissing() {
        // A start followed by another start (no return in between):
        // the first break must show "Return not recorded", not stay
        // open forever — the old code only copied the local variable
        // and never wrote it back into the list.
        val events = listOf(
            BathroomEvent("1", "Luke", "start", "2026-12-03T10:00:00Z"),
            BathroomEvent("2", "Luke", "start", "2026-12-03T11:00:00Z"),
            BathroomEvent("3", "Luke", "return", "2026-12-03T11:05:00Z"),
        )
        val breaks = buildBathroomBreaks(events)
        assertEquals(2, breaks.size)
        val first = breaks.first { it.startAt == "2026-12-03T10:00:00Z" }
        assertTrue(first.returnMissing)
        assertEquals(null, first.endAt)
        val second = breaks.first { it.startAt == "2026-12-03T11:00:00Z" }
        assertFalse(second.returnMissing)
        assertEquals("2026-12-03T11:05:00Z", second.endAt)
    }

    @Test
    fun bathroomLeaderboardCounts() {
        val daily = mapOf(
            "2026-12-03" to mapOf("Charlotte" to 2, "Luke" to 1),
            "2026-12-02" to mapOf("Charlotte" to 1, "Luke" to 3),
            "2026-11-15" to mapOf("Charlotte" to 5, "Luke" to 0),
        )
        val allTime = mapOf("Charlotte" to 8, "Luke" to 4)
        val today = LocalDate.of(2026, 12, 3)
        assertEquals(mapOf("Charlotte" to 2, "Luke" to 1), bathroomLeaderboardCounts(daily, allTime, "day", today))
        assertEquals(mapOf("Charlotte" to 3, "Luke" to 4), bathroomLeaderboardCounts(daily, allTime, "month", today))
        assertEquals(mapOf("Charlotte" to 8, "Luke" to 4), bathroomLeaderboardCounts(daily, allTime, "year", today))
        assertEquals(mapOf("Charlotte" to 8, "Luke" to 4), bathroomLeaderboardCounts(daily, allTime, "all", today))
    }

    // --- Vault crypto (assets/js/vault.js) ---

    @Test
    fun vaultSealUnsealRoundTrip() {
        val plaintext = """{"version":1,"entries":[{"id":"1","title":"Test login","username":"luke","password":"secret","notes":"","createdAt":"2026-12-03T00:00:00Z","updatedAt":"2026-12-03T00:00:00Z"}],"updatedAt":"2026-12-03T00:00:00Z"}"""
        val blob = vaultSeal(plaintext, "our shared passphrase")
        assertEquals(310000, blob.iterations)
        assertEquals("PBKDF2-SHA256", blob.kdf)
        assertEquals(plaintext, vaultUnseal(blob, "our shared passphrase"))
        // A fresh seal uses a fresh salt/IV, so the ciphertext differs.
        val blob2 = vaultSeal(plaintext, "our shared passphrase")
        assertNotEquals(blob.ciphertext, blob2.ciphertext)
        assertNotEquals(blob.salt, blob2.salt)
    }

    @Test
    fun vaultWrongPassphraseFails() {
        val blob = vaultSeal("""{"version":1,"entries":[],"updatedAt":"2026-12-03T00:00:00Z"}""", "correct horse battery staple")
        var failed = false
        try {
            vaultUnseal(blob, "wrong passphrase")
        } catch (e: Exception) {
            failed = true
        }
        assertTrue(failed)
    }

    @Test
    fun vaultPasswordAndStrength() {
        val generated = vaultGeneratePassword(20)
        assertEquals(20, generated.length)
        assertTrue(generated.any { it.isLowerCase() })
        assertTrue(generated.any { it.isUpperCase() })
        assertTrue(generated.any { it.isDigit() })
        assertTrue(generated.any { "!@#$%^&*-_+=?".contains(it) })
        assertEquals("", vaultStrengthLabel(""))
        assertEquals("Strength: a little short", vaultStrengthLabel("short"))
        assertEquals("Strength: lovely and long", vaultStrengthLabel("a very long passphrase with numbers 123"))
        val cleaned = vaultCleanEntry(
            com.charlotte.luke.nativeapp.logic.VaultEntry(id = "", title = "  ", username = "u", password = "p", notes = "n"),
            "2026-12-03T00:00:00Z",
            "new-id",
        )
        assertEquals("Untitled login", cleaned.title)
        assertEquals("new-id", cleaned.id)
    }

    // --- Question-room socket state (question-night.html) ---

    @Test
    fun roomStateParses() {
        val json = buildJsonObject {
            put("type", "state")
            put("online", kotlinx.serialization.json.buildJsonArray {
                add("Charlotte"); add("Luke")
            })
            put("ready", buildJsonObject { put("Charlotte", true); put("Luke", false) })
            put("open", false)
        }
        val (online, ready, open) = parseRoomState(json)
        assertEquals(listOf("Charlotte", "Luke"), online)
        assertEquals(mapOf("Charlotte" to true, "Luke" to false), ready)
        assertFalse(open)
    }
}
