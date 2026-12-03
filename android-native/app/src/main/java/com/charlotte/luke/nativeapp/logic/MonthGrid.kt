package com.charlotte.luke.nativeapp.logic

import java.time.LocalDate

// Month grid for the calendar, matching calendar.html: weeks start on
// Sunday, and the days before the 1st are the previous month's days
// (muted), exactly like the website's pad cells.

data class MonthCell(val date: LocalDate, val inMonth: Boolean)

/** Rows of 7 cells (Sunday first) covering `year`/`month`. */
fun monthGrid(year: Int, month: Int): List<List<MonthCell>> {
    val first = LocalDate.of(year, month, 1)
    // Sunday = 0 … Saturday = 6.
    val leading = first.dayOfWeek.value % 7
    val totalDays = first.lengthOfMonth()
    val cells = mutableListOf<MonthCell>()
    var cursor = first.minusDays(leading.toLong())
    val total = leading + totalDays
    val rows = (total + 6) / 7
    repeat(rows * 7) {
        cells += MonthCell(cursor, cursor.monthValue == month)
        cursor = cursor.plusDays(1)
    }
    return cells.chunked(7)
}
