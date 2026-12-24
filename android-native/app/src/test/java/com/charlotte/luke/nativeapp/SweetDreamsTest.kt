package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.DreamItem
import com.charlotte.luke.nativeapp.logic.DREAM_FEELINGS
import com.charlotte.luke.nativeapp.logic.DREAM_FEELING_LABELS
import com.charlotte.luke.nativeapp.logic.formatDreamDate
import com.charlotte.luke.nativeapp.logic.isDreamBookFull
import com.charlotte.luke.nativeapp.logic.isValidDream
import com.charlotte.luke.nativeapp.logic.normalizeDream
import com.charlotte.luke.nativeapp.logic.sortDreamsNewest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SweetDreamsTest {

    @Test
    fun sortDreamsNewestFirstDatedDescUndatedLast() {
        val items = listOf(
            DreamItem(id = "u1", text = "no date", feeling = "sweet", from = "Luke", at = ""),
            DreamItem(id = "d1", text = "oldest", feeling = "funny", from = "Luke", at = "2026-12-21T10:00:00.000Z"),
            DreamItem(id = "d3", text = "newest", feeling = "weird", from = "Charlotte", at = "2026-12-23T10:00:00.000Z"),
            DreamItem(id = "u2", text = "bad date", feeling = "scary", from = "Charlotte", at = "not-a-date"),
            DreamItem(id = "d2", text = "middle", feeling = "sweet", from = "Luke", at = "2026-12-22T10:00:00.000Z"),
            // Invalid entries are dropped, not sorted.
            DreamItem(id = "bad1", text = "no feeling", feeling = "happy", from = "Luke", at = "2026-12-24T10:00:00.000Z"),
            DreamItem(id = "bad2", text = "   ", feeling = "sweet", from = "Luke", at = "2026-12-24T10:00:00.000Z"),
            DreamItem(id = "bad3", text = "stranger", feeling = "sweet", from = "Alex", at = "2026-12-24T10:00:00.000Z"),
        )
        assertEquals(listOf("d3", "d2", "d1", "u1", "u2"), sortDreamsNewest(items).map { it.id })
        // The input list is not mutated.
        assertEquals("u1", items[0].id)
    }

    @Test
    fun sortDreamsNewestHandlesEmpty() {
        assertTrue(sortDreamsNewest(emptyList()).isEmpty())
    }

    @Test
    fun isValidDreamNeedsWordsFeelingAndKnownPerson() {
        assertTrue(isValidDream("We flew on a turtle", "sweet", "Luke"))
        assertTrue(isValidDream("We flew on a turtle", "scary", "Charlotte"))
        assertFalse(isValidDream("   ", "sweet", "Luke"))
        assertFalse(isValidDream("We flew", "happy", "Luke"))
        assertFalse(isValidDream("We flew", "sweet", "Alex"))
        assertFalse(isValidDream("We flew", "sweet", ""))
    }

    @Test
    fun normalizeDreamTruncatesToFiveHundredCodePoints() {
        val long = "😊".repeat(600)
        val dream = normalizeDream(
            DreamItem(id = "x", text = "  $long  ", feeling = "funny", from = "Charlotte", at = "2026-12-24T00:00:00.000Z"),
        )
        val text = dream?.text ?: ""
        assertEquals("😊".repeat(500), text)
        assertEquals(500, text.codePointCount(0, text.length))
        assertEquals("funny", dream?.feeling)
        assertEquals("2026-12-24T00:00:00.000Z", dream?.at)
    }

    @Test
    fun normalizeDreamDropsDamagedEntries() {
        assertNull(normalizeDream(DreamItem(id = "", text = "x", feeling = "sweet", from = "Luke")))
        assertNull(normalizeDream(DreamItem(id = "x", text = "x", feeling = "happy", from = "Luke")))
        assertNull(normalizeDream(DreamItem(id = "x", text = "x", feeling = "sweet", from = "Alex")))
        assertNull(normalizeDream(DreamItem(id = "x", text = "   ", feeling = "sweet", from = "Luke")))
        assertNull(normalizeDream(null))
    }

    @Test
    fun formatDreamDateUsesPerthTime() {
        // 20:00 UTC on the 23rd is 04:00 on the 24th in Perth.
        assertEquals("24 Dec 2026", formatDreamDate("2026-12-23T20:00:00.000Z"))
        assertEquals("1 Nov 2026", formatDreamDate("2026-10-31T22:18:00.000Z"))
        assertEquals("", formatDreamDate(""))
        assertEquals("", formatDreamDate("not-a-date"))
    }

    @Test
    fun bookFullAtThreeHundredSixtyFive() {
        assertFalse(isDreamBookFull(0))
        assertFalse(isDreamBookFull(364))
        assertTrue(isDreamBookFull(365))
        assertTrue(isDreamBookFull(400))
    }

    @Test
    fun feelingLabelsCoverEveryFeeling() {
        assertEquals(DREAM_FEELINGS.toSet(), DREAM_FEELING_LABELS.keys)
        assertEquals("Sweet 😊", DREAM_FEELING_LABELS["sweet"])
        assertEquals("Funny 😂", DREAM_FEELING_LABELS["funny"])
        assertEquals("Weird 🤪", DREAM_FEELING_LABELS["weird"])
        assertEquals("Scary 😨", DREAM_FEELING_LABELS["scary"])
    }
}
