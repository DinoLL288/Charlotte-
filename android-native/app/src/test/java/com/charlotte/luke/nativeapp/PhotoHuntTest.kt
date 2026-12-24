package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.HuntMission
import com.charlotte.luke.nativeapp.logic.formatDayMonth
import com.charlotte.luke.nativeapp.logic.huntAllDone
import com.charlotte.luke.nativeapp.logic.huntCanUntick
import com.charlotte.luke.nativeapp.logic.huntCountDone
import com.charlotte.luke.nativeapp.logic.huntDoneLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoHuntTest {

    private fun mission(id: String, doneBy: String = "", doneAt: String = "") =
        HuntMission(id = id, text = "Test", emoji = "📸", doneBy = doneBy, doneAt = doneAt)

    @Test
    fun canUntickOnlyOwnMission() {
        assertTrue(huntCanUntick(mission("a", doneBy = "Luke"), "Luke"))
        assertFalse(huntCanUntick(mission("a", doneBy = "Luke"), "Charlotte"))
        assertFalse(huntCanUntick(mission("a", doneBy = "Charlotte"), "Luke"))
        assertFalse(huntCanUntick(mission("a"), "Luke"))
        assertFalse(huntCanUntick(null, "Luke"))
    }

    @Test
    fun countDoneCountsOnlyTicked() {
        val missions = listOf(
            mission("a", doneBy = "Luke"),
            mission("b"),
            mission("c", doneBy = "Charlotte"),
        )
        assertEquals(2, huntCountDone(missions))
        assertEquals(0, huntCountDone(emptyList()))
        assertEquals(0, huntCountDone(null))
    }

    @Test
    fun allDoneNeedsEveryMission() {
        val missions = (1..12).map { mission("m$it", doneBy = "Luke") }
        assertTrue(huntAllDone(missions))
        val oneShort = missions.toMutableList()
        oneShort[5] = mission("m6")
        assertFalse(huntAllDone(oneShort))
        assertFalse(huntAllDone(emptyList()))
        assertFalse(huntAllDone(null))
    }

    @Test
    fun doneLabelUsesPerthDayAndMonth() {
        // 16:00 UTC on 21 Dec is 00:00 on 22 Dec in Perth.
        assertEquals(
            "Done by Luke · 22 Dec",
            huntDoneLabel(mission("a", doneBy = "Luke", doneAt = "2026-12-21T16:00:00.000Z")),
        )
        assertEquals(
            "Done by Charlotte · 1 Nov",
            huntDoneLabel(mission("a", doneBy = "Charlotte", doneAt = "2026-10-31T22:18:00.000Z")),
        )
    }

    @Test
    fun doneLabelWithoutADateStillNamesTheTicker() {
        assertEquals("Done by Luke", huntDoneLabel(mission("a", doneBy = "Luke")))
        assertEquals("Done by ?", huntDoneLabel(mission("a")))
    }

    @Test
    fun formatDayMonthUsesPerthTime() {
        assertEquals("24 Dec", formatDayMonth("2026-12-23T20:00:00.000Z"))
        assertEquals("", formatDayMonth(""))
        assertEquals("", formatDayMonth("not-a-date"))
    }
}
