package com.jake.duolauncher

import com.jake.duolauncher.search.SearchFieldText
import com.jake.duolauncher.widgets.AnalogDial
import com.jake.duolauncher.widgets.MediaWidget
import com.jake.duolauncher.widgets.MonthGrid
import java.time.DayOfWeek
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure parts of the wide media card's artwork, the all-hours dial, the Month widget's full grid and the wrapping search field. */
class IosLikeFacesTest {
    @Test fun `the all-hours dial has every hour as a figure, twelve at the top`() {
        val marks = AnalogDial.marks(AnalogDial.Kind.HOURS)
        assertEquals(listOf("12", "1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11"), marks.map { it.numeral })
        assertEquals(0f, marks.first().degrees)
        assertTrue(AnalogDial.hasNumerals(AnalogDial.Kind.HOURS) && AnalogDial.hasNumerals(AnalogDial.Kind.NUMERALS))
        assertFalse(AnalogDial.hasNumerals(AnalogDial.Kind.TICKS))
    }

    @Test fun `twelve figures do not run into each other`() {
        // Neighbouring hours are 30 degrees apart on the figures' radius; a two-figure hour is about 1.15 times its height wide.
        val between = 2 * AnalogDial.numeralRadius(AnalogDial.Kind.HOURS) * Math.sin(Math.toRadians(15.0)).toFloat()
        assertTrue(between > AnalogDial.numeralSize(AnalogDial.Kind.HOURS) * 1.15f)
        assertTrue(AnalogDial.numeralRadius(AnalogDial.Kind.HOURS) + AnalogDial.numeralSize(AnalogDial.Kind.HOURS) / 2f < 1f)
    }

    @Test fun `a stored dial that is unknown is the ticks, and the old keys still read`() {
        assertEquals(AnalogDial.Kind.TICKS, AnalogDial.Kind.of(""))
        assertEquals(AnalogDial.Kind.NUMERALS, AnalogDial.Kind.of("numerals"))
        assertEquals(AnalogDial.Kind.HOURS, AnalogDial.Kind.of("hours"))
    }

    @Test fun `the full grid fills its empty squares from the months either side`() {
        // December 2026 starts on a Tuesday: from Sunday, two days of November lead it, and two of January follow.
        val days = MonthGrid.filled(YearMonth.of(2026, 12), DayOfWeek.SUNDAY)
        assertEquals(35, days.size)
        assertEquals(listOf(MonthGrid.Day(29, false), MonthGrid.Day(30, false), MonthGrid.Day(1, true)), days.take(3))
        assertEquals(listOf(MonthGrid.Day(31, true), MonthGrid.Day(1, false), MonthGrid.Day(2, false)), days.takeLast(3))
    }

    @Test fun `the full grid agrees with the plain one for every month and first day`() {
        for (year in 2024..2028) for (m in 1..12) for (first in DayOfWeek.entries) {
            val month = YearMonth.of(year, m)
            val plain = MonthGrid.cells(month, first); val full = MonthGrid.filled(month, first)
            assertEquals(plain.size, full.size)
            plain.forEachIndexed { i, day -> if (day != null) assertEquals(MonthGrid.Day(day, true), full[i]) else assertFalse(full[i].inMonth) }
            val lead = full.takeWhile { !it.inMonth }.map { it.day }
            val before = month.minusMonths(1).lengthOfMonth()
            assertEquals((before - lead.size + 1..before).toList(), lead)
            assertEquals((1..full.takeLastWhile { !it.inMonth }.size).toList(), full.takeLastWhile { !it.inMonth }.map { it.day })
        }
    }

    @Test fun `the month's layout defaults to the plain grid`() {
        assertEquals(MonthGrid.Style.GRID, MonthGrid.Style.of(""))
        assertEquals(MonthGrid.Style.BIG_DAY, MonthGrid.Style.of("big"))
    }

    @Test fun `the wide card's artwork is about as wide as the card is tall and never half the card`() {
        assertEquals(112f, MediaWidget.bleedWidth(340f, 100f), .01f)
        assertEquals(240f * MediaWidget.BLEED_MAX, MediaWidget.bleedWidth(240f, 160f), .01f)
        assertTrue(MediaWidget.BLEED_MAX < .5f)
        assertEquals(0f, MediaWidget.bleedWidth(0f, 0f), 0f)
    }

    @Test fun `typing in the search field is kept as typed`() {
        assertEquals("weather tomorrow" to false, SearchFieldText.typed("weather tomorro", "weather tomorrow"))
        assertEquals("" to false, SearchFieldText.typed("a", ""))
    }

    @Test fun `a line break typed into the search field is Enter and is not kept`() {
        assertEquals("maps" to true, SearchFieldText.typed("maps", "maps\n"))
        assertEquals("maps" to true, SearchFieldText.typed("maps", "ma\nps"))
        assertEquals("maps" to true, SearchFieldText.typed("maps", "maps\r"))
    }

    @Test fun `pasted lines become one line and do not search`() {
        assertEquals("one two three" to false, SearchFieldText.typed("", "one\ntwo\r\nthree"))
        assertEquals("ab c" to false, SearchFieldText.typed("a", "ab\nc"))
    }
}
