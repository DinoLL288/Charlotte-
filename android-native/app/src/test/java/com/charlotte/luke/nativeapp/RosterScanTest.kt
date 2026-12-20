package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.logic.ROSTER_DATE_RE
import com.charlotte.luke.nativeapp.logic.formatRosterClock
import com.charlotte.luke.nativeapp.logic.formatRosterDayLabel
import com.charlotte.luke.nativeapp.logic.formatShiftDetails
import com.charlotte.luke.nativeapp.logic.isOvernightShift
import com.charlotte.luke.nativeapp.logic.parseRosterText
import com.charlotte.luke.nativeapp.logic.rosterShiftEventBody
import com.charlotte.luke.nativeapp.logic.to24Hour
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ports of the roster-scan.js behaviour: the myJob roster screenshot
 * parser, the shift event shape, and the preview formatting. The
 * sample texts mirror the lines Tesseract reads off a roster
 * screenshot (weekday + date header, uppercase location, role code,
 * Start/Finish times, break window, hours line).
 */
class RosterScanTest {

    private val sampleText = """
        Roster period 01/Dec/2026 - 14/Dec/2026
        Friday 04/Dec/2026
        EAST VICTORIA PARK WA
        PI:Production Intermediate
        Start 4:00 PM
        Finish 9:30 PM
        Break time 6:00 PM - 6:30 PM
        5:30hrs + 0:30hrs Break
        Saturday 05/Dec/2026
        EAST VICTORIA PARK WA
        PI: Production Intermediate
        Start 9:00 AM
        Finish 3:00 PM
        Last published 01/Dec/2026
    """.trimIndent()

    @Test
    fun to24HourConvertsAmPmAndDotSeparators() {
        assertEquals("16:00", to24Hour("4:00 PM"))
        assertEquals("16:00", to24Hour("4.00 PM"))
        assertEquals("00:00", to24Hour("12:00 AM"))
        assertEquals("12:30", to24Hour("12:30 PM"))
        assertEquals("09:05", to24Hour("9:05AM"))
        assertEquals("", to24Hour("not a time"))
        assertEquals("", to24Hour("13:00 PM"))
        assertEquals("", to24Hour("4:60 PM"))
    }

    @Test
    fun datePatternMatchesRosterDates() {
        assertTrue(ROSTER_DATE_RE.matches("04/Dec/2026"))
        assertTrue(ROSTER_DATE_RE.matches("4 Dec 2026"))
        assertTrue(ROSTER_DATE_RE.matches("04-Dec-2026"))
    }

    @Test
    fun parseRosterTextFindsTwoShiftsInOrder() {
        val shifts = parseRosterText(sampleText)
        assertEquals(2, shifts.size)

        val first = shifts[0]
        assertEquals("2026-12-04", first.date)
        assertEquals("16:00", first.startTime)
        assertEquals("21:30", first.endTime)
        assertEquals("EAST VICTORIA PARK WA", first.location)
        assertEquals("PI: Production Intermediate", first.role)
        assertEquals("6:00 PM - 6:30 PM", first.breakText)
        assertEquals("5:30hrs + 0:30hrs Break", first.hours)

        val second = shifts[1]
        assertEquals("2026-12-05", second.date)
        assertEquals("09:00", second.startTime)
        assertEquals("15:00", second.endTime)
    }

    @Test
    fun datePatternRejectsNonRosterDates() {
        assertFalse(ROSTER_DATE_RE.matches("04/Dec/26"))
        assertFalse(ROSTER_DATE_RE.matches("December 4 2026"))
        assertFalse(ROSTER_DATE_RE.matches("04/Dec/2026 extra"))
        assertFalse(ROSTER_DATE_RE.matches("04 Dec"))
        assertFalse(ROSTER_DATE_RE.matches("04//Dec//2026"))
    }

    @Test
    fun parseRosterTextFixesOcrDigitQuirks() {
        // OCR reads 0 as O in the date.
        val shifts = parseRosterText(
            "Friday O4/Dec/2026\nStart 4:00 PM\nFinish 9:00 PM\n",
        )
        assertEquals(1, shifts.size)
        assertEquals("2026-12-04", shifts[0].date)
    }

    @Test
    fun parseRosterTextFixesOcrDigitQuirksInYear() {
        // OCR reads 0 as O in the year too.
        val shifts = parseRosterText(
            "Friday O4/Dec/2O26\nStart 4:00 PM\nFinish 9:00 PM\n",
        )
        assertEquals(1, shifts.size)
        assertEquals("2026-12-04", shifts[0].date)
    }

    @Test
    fun parseRosterTextFixesDottedHoursAndBreak() {
        // OCR often reads ':' as '.' in times and hours.
        val shifts = parseRosterText(
            "Friday 04/Dec/2026\nStart 4:00 PM\nFinish 9:30 PM\n" +
                "Break time 6.00 PM - 6.30 PM\n5.30hrs + 0.30hrs break\n",
        )
        assertEquals(1, shifts.size)
        assertEquals("6:00 PM - 6:30 PM", shifts[0].breakText)
        assertEquals("5:30hrs + 0:30hrs Break", shifts[0].hours)
    }

    @Test
    fun parseRosterTextDropsUnknownMonths() {
        // A month the lookup does not know never starts a block.
        assertTrue(parseRosterText("Friday 04/Xxx/2026\nStart 4:00 PM\nFinish 9:00 PM\n").isEmpty())
    }

    @Test
    fun parseRosterTextAcceptsHeaderWithTrailingText() {
        // The header regex is not end-anchored: trailing text after
        // the date does not stop the block starting.
        val shifts = parseRosterText(
            "Friday 04/Dec/2026 (Week 1)\nStart 4:00 PM\nFinish 9:00 PM\n",
        )
        assertEquals(1, shifts.size)
        assertEquals("2026-12-04", shifts[0].date)
        assertEquals("16:00", shifts[0].startTime)
        assertEquals("21:00", shifts[0].endTime)
    }

    @Test
    fun parseRosterTextFixesMisreadRoleCodes() {
        // OCR misreads "PI" as "Pl" or "P1", and ";" for ":".
        val pl = parseRosterText("04/Dec/2026\nPl; Production Intermediate\nStart 4:00 PM\n")
        assertEquals("PI: Production Intermediate", pl[0].role)
        val p1 = parseRosterText("04/Dec/2026\nP1:Production Intermediate\nStart 4:00 PM\n")
        assertEquals("PI: Production Intermediate", p1[0].role)
        // A role line with no readable code still counts.
        val bare = parseRosterText("04/Dec/2026\nProduction Intermediate\nStart 4:00 PM\n")
        assertEquals("PI: Production Intermediate", bare[0].role)
    }

    @Test
    fun parseRosterTextDropsShiftsWithoutTimesAndNoiseOnlyText() {
        // A header with no times is not a shift.
        assertTrue(parseRosterText("Friday 04/Dec/2026\nEAST VICTORIA PARK WA\n").isEmpty())
        // Noise lines alone are nothing.
        assertTrue(parseRosterText("Roster period 01/Dec/2026 - 14/Dec/2026\nLast published 01/Dec/2026\n").isEmpty())
        // An impossible date never starts a block.
        assertTrue(parseRosterText("Friday 31/Feb/2026\nStart 4:00 PM\n").isEmpty())
    }

    @Test
    fun parseRosterTextKeepsOvernightTimesVerbatim() {
        // The Charlotte site stores the parsed times as-is (no
        // cross-midnight note treatment — that is group-site only).
        val shifts = parseRosterText("04/Dec/2026\nStart 10:00 PM\nFinish 2:00 AM\n")
        assertEquals(1, shifts.size)
        assertEquals("22:00", shifts[0].startTime)
        assertEquals("02:00", shifts[0].endTime)
    }

    @Test
    fun shiftEventBodyMatchesTheWebsiteShape() {
        val shift = parseRosterText(sampleText)[0]
        val body = rosterShiftEventBody(shift, "Luke")
        assertEquals("Luke's job shift", body["title"]?.jsonPrimitive?.content)
        assertEquals("16:00", body["startTime"]?.jsonPrimitive?.content)
        assertEquals("21:30", body["endTime"]?.jsonPrimitive?.content)
        assertEquals("Break 6:00 PM - 6:30 PM", body["time"]?.jsonPrimitive?.content)
        assertEquals("Luke", body["author"]?.jsonPrimitive?.content)
        assertEquals("Luke", body["for"]?.jsonPrimitive?.content)

        // An author who is neither Luke nor Charlotte scans for both.
        val other = rosterShiftEventBody(shift, "Sam")
        assertEquals("both", other["for"]?.jsonPrimitive?.content)
        assertEquals("Sam's job shift", other["title"]?.jsonPrimitive?.content)
    }

    @Test
    fun formatShiftDetailsIsBreakOnly() {
        val shift = parseRosterText(sampleText)[0]
        assertEquals("Break 6:00 PM - 6:30 PM", formatShiftDetails(shift))
        val noBreak = parseRosterText("05/Dec/2026\nStart 9:00 AM\nFinish 3:00 PM\n")[0]
        assertEquals("", formatShiftDetails(noBreak))
    }

    @Test
    fun isOvernightShiftFlagsPastMidnightShifts() {
        val overnight = parseRosterText("04/Dec/2026\nStart 10:00 PM\nFinish 2:00 AM\n")[0]
        assertTrue(isOvernightShift(overnight))
        val day = parseRosterText("04/Dec/2026\nStart 9:00 AM\nFinish 3:00 PM\n")[0]
        assertFalse(isOvernightShift(day))
        val noEnd = parseRosterText("04/Dec/2026\nStart 9:00 AM\n")[0]
        assertFalse(isOvernightShift(noEnd))
    }

    @Test
    fun previewFormatsDayAndClock() {
        assertEquals("Friday 4 December 2026", formatRosterDayLabel("2026-12-04"))
        assertEquals("2026-12-04", formatRosterDayLabel("not a date"))
        assertEquals("4:00 PM", formatRosterClock("16:00"))
        assertEquals("12:30 AM", formatRosterClock("00:30"))
        assertEquals("", formatRosterClock(""))
        assertEquals("99:99", formatRosterClock("99:99"))
    }
}
