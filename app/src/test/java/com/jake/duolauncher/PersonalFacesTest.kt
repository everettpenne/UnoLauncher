package com.jake.duolauncher

import com.jake.duolauncher.widgets.AnalogDial
import com.jake.duolauncher.widgets.BalancedLines
import com.jake.duolauncher.widgets.DateLayout
import com.jake.duolauncher.widgets.Fidget
import com.jake.duolauncher.widgets.FlipClock
import com.jake.duolauncher.widgets.LockClock
import com.jake.duolauncher.widgets.NoteSticker
import com.jake.duolauncher.widgets.TrackerKeys
import com.jake.duolauncher.widgets.WeekStrip
import com.jake.duolauncher.widgets.WidgetChoices
import com.jake.duolauncher.widgets.WidgetTypefaces
import com.jake.duolauncher.widgets.WordClock
import com.jake.duolauncher.widgets.UnoWidgets
import com.jake.duolauncher.widgets.hasOwnChoices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.WeekFields
import java.util.Locale

/** The rules behind the personal faces: the word clock, flip and fidget, the week strip, the sticker, the dials and the tracker's keys. */
class PersonalFacesTest {
    private fun words(h: Int, m: Int, s: Int = 0) = WordClock.phrase(LocalTime.of(h, m, s))

    @Test fun theWordClockSaysEveryFiveMinutes() {
        val expected = listOf("nine o'clock", "five past nine", "ten past nine", "quarter past nine", "twenty past nine", "twenty-five past nine",
            "half past nine", "twenty-five to ten", "twenty to ten", "quarter to ten", "ten to ten", "five to ten")
        assertEquals(expected, (0 until 60 step 5).map { words(9, it) })
    }

    @Test fun theWordClockRoundsToTheNearestFiveMinutes() {
        assertEquals("nine o'clock", words(9, 2, 29))
        assertEquals("five past nine", words(9, 2, 30))
        assertEquals("ten o'clock", words(9, 57, 30))
        assertEquals("five to ten", words(9, 57, 29))
        assertEquals("quarter past four", words(16, 13))
    }

    @Test fun theWordClockSaysNoonAndMidnightAndRollsTheHourOverThem() {
        assertEquals("noon", words(12, 0))
        assertEquals("noon", words(11, 58))
        assertEquals("five past twelve", words(12, 5))
        assertEquals("twenty to twelve", words(11, 40))
        assertEquals("midnight", words(0, 0))
        assertEquals("midnight", words(23, 58))
        assertEquals("midnight", words(0, 2))
        assertEquals("quarter to twelve", words(23, 45))
        assertEquals("ten past twelve", words(0, 10))
        assertEquals("one o'clock", words(13, 0))
        assertEquals("twenty-five to one", words(0, 35))
    }

    @Test fun theWordClockIsTheSameWhateverThe24HourSetting() {
        // The phrase is from the time alone: 21:15 and 9:15 are both said as people say them.
        for (h in 0 until 12) for (m in 0 until 60 step 5) {
            val am = words(h, m); val pm = words(h + 12, m)
            if (am != "midnight" && pm != "noon") assertEquals(am, pm)
        }
    }

    @Test fun wordsAreOfferedInEnglishOnlyAndFallBackToALine() {
        assertTrue(WordClock.offered("en")); assertFalse(WordClock.offered("fr"))
        assertEquals(LockClock.Layout.WORDS, LockClock.layout("words", "", "en"))
        assertEquals(LockClock.Layout.LINE, LockClock.layout("words", "", "de"))
        assertFalse(LockClock.Layout.WORDS in LockClock.layouts("de"))
        assertEquals(LockClock.Layout.entries, LockClock.layouts("en"))
    }

    @Test fun theOldStackedStyleReadsAsTheStackedLayoutUntilALayoutIsChosen() {
        assertEquals(LockClock.Layout.STACKED, LockClock.layout("", "STACKED", "en"))
        assertEquals(LockClock.Layout.LINE, LockClock.layout("", "BUBBLE", "en"))
        assertEquals(LockClock.Layout.LINE, LockClock.layout("", "", "en"))
        assertEquals(LockClock.Layout.FLIP, LockClock.layout("flip", "STACKED", "en"))
        assertEquals(LockClock.Layout.LINE, LockClock.layout("line", "STACKED", "en"))
        // The saved keys never change.
        assertEquals(listOf("line", "stacked", "words", "flip"), LockClock.Layout.entries.map { it.key })
    }

    @Test fun aFlipCardFoldsItsTopDownThenItsBottomIntoPlace() {
        assertEquals(0f to 90f, FlipClock.fold(0f))
        assertEquals(-45f to 90f, FlipClock.fold(.25f))
        assertEquals(-90f to 90f, FlipClock.fold(.5f))
        assertEquals(-90f to 45f, FlipClock.fold(.75f))
        assertEquals(-90f to 0f, FlipClock.fold(1f))
        assertEquals("09" to "41", FlipClock.cards("9:41"))
        assertEquals("23" to "05", FlipClock.cards("23:05"))
    }

    @Test fun fidgetSwellsInWholeStepsFromTheRestFont() {
        val flex = WidgetTypefaces.find("gsflex")!!
        assertTrue(Fidget.eligible(flex))
        assertFalse(Fidget.eligible(WidgetTypefaces.find("kablammo")!!))
        // Step 0 is exactly the rest font, so a still clock builds nothing new.
        assertEquals(WidgetTypefaces.axisValues(flex, emptyMap()), Fidget.axesAt(flex, emptyMap(), 0))
        val top = Fidget.axesAt(flex, emptyMap(), Fidget.STEPS)
        assertEquals(850f, top.getValue("wght"))
        assertEquals(60f, top.getValue("wdth"))
        assertEquals(0f, top.getValue("ROND"))
        // Every step is on the grid (weight in 25s, width in 5s), so one swell builds at most STEPS + 1 fonts.
        val steps = (0..Fidget.STEPS).map { Fidget.axesAt(flex, emptyMap(), it) }
        steps.forEach { assertEquals(0f, kotlin.math.abs((it.getValue("wght") - 600f) % 25f)); assertEquals(0f, kotlin.math.abs((it.getValue("wdth") - 100f) % 5f)) }
        assertTrue(steps.toSet().size <= Fidget.STEPS + 1)
        // Any progress lands on one of those steps.
        assertEquals(setOf(0, 1, 5, 10), listOf(0f, .04f, .06f, .5f, 1f, 1.4f, -.2f).map(Fidget::step).toSet())
        assertEquals(5, Fidget.step(.5f)); assertEquals(10, Fidget.step(2f)); assertEquals(0, Fidget.step(-1f))
    }

    @Test fun fidgetStaysWithinTheAxesAndLeavesANarrowWidthAlone() {
        val flex = WidgetTypefaces.find("gsflex")!!
        val heavy = Fidget.axesAt(flex, mapOf("wght" to 900f, "wdth" to 50f), Fidget.STEPS)
        assertEquals(1000f, heavy.getValue("wght"))
        assertEquals(50f, heavy.getValue("wdth"))
        // Only Google Sans Flex narrows; Recursive keeps its casual axis as it was.
        val recursive = WidgetTypefaces.find("recursive")!!
        val r = Fidget.axesAt(recursive, mapOf("CASL" to .5f), Fidget.STEPS)
        assertEquals(950f, r.getValue("wght")); assertEquals(.5f, r.getValue("CASL"))
    }

    @Test fun fidgetSpreadsFromTheFinger() {
        assertEquals(listOf(0L, 75L, 150L, 225L, 225L), listOf(0f, 1.2f, 2.5f, 3.1f, 9f).map { Fidget.delayMs(it * 100f, 100f) })
        assertEquals(0L, Fidget.delayMs(Float.NaN, 100f)); assertEquals(0L, Fidget.delayMs(50f, 0f))
        assertEquals(listOf(0L, 75L, 150L, 225L, 225L), (0..4).map(Fidget::orderDelayMs))
    }

    @Test fun theWeekStripStartsOnTheLocalesFirstDay() {
        val thursday = LocalDate.of(2026, 12, 3)
        assertEquals(DayOfWeek.THURSDAY, thursday.dayOfWeek)
        val mondayFirst = WeekStrip.days(thursday, WeekFields.of(Locale.UK).firstDayOfWeek)
        assertEquals((30..30).map { LocalDate.of(2026, 11, it) } + (1..6).map { LocalDate.of(2026, 12, it) }, mondayFirst)
        assertEquals(3, WeekStrip.todayIndex(mondayFirst, thursday))
        val sundayFirst = WeekStrip.days(thursday, WeekFields.of(Locale.US).firstDayOfWeek)
        assertEquals(LocalDate.of(2026, 11, 29), sundayFirst.first()); assertEquals(LocalDate.of(2026, 12, 5), sundayFirst.last())
        assertEquals(4, WeekStrip.todayIndex(sundayFirst, thursday))
        // A Sunday ends a Monday week and starts a Sunday one.
        val sunday = LocalDate.of(2026, 12, 6)
        assertEquals(6, WeekStrip.todayIndex(WeekStrip.days(sunday, DayOfWeek.MONDAY), sunday))
        assertEquals(0, WeekStrip.todayIndex(WeekStrip.days(sunday, DayOfWeek.SUNDAY), sunday))
        assertTrue(WeekStrip.days(sunday, DayOfWeek.MONDAY).zipWithNext().all { (a, b) -> b == a.plusDays(1) })
    }

    @Test fun linesAreBalancedSoTheWidestIsAsNarrowAsItCanBe() {
        assertEquals(listOf("quarter", "past nine"), BalancedLines.balance(BalancedLines.words("quarter past nine"), 2))
        assertEquals(listOf("twenty-five", "to twelve"), BalancedLines.balance(BalancedLines.words("twenty-five to twelve"), 2))
        assertEquals(listOf("half", "past", "two"), BalancedLines.balance(BalancedLines.words("half past two"), 3))
        assertEquals(listOf("noon"), BalancedLines.balance(listOf("noon"), 3))
        assertEquals(emptyList<String>(), BalancedLines.balance(BalancedLines.words("  \n "), 3))
        // A note's line breaks and runs of spaces are one gap each.
        assertEquals(listOf("Buy", "oat", "milk"), BalancedLines.words(" Buy\n oat   milk "))
        val sticker = BalancedLines.balance(BalancedLines.words("Call Sam about the train on Friday"), 3)
        assertEquals("Call Sam about the train on Friday", sticker.joinToString(" "))
        assertTrue(sticker.none { it.isEmpty() })
        assertEquals(listOf("Call Sam about", "the train", "on Friday"), sticker)
    }

    @Test fun balancingUsesTheFewestLinesThatAreAsNarrow() {
        // One very long word sets the width; more lines would not make it narrower, so the short words share a line.
        assertEquals(listOf("extraordinarily", "big day"), BalancedLines.balance(BalancedLines.words("extraordinarily big day"), 3))
        // A measured width (here: a wide "m") is honoured over the character count.
        val wide = { s: String -> s.sumOf { if (it == 'm') 3.0 else 1.0 }.toFloat() }
        assertEquals(listOf("mmm", "aaa aaa"), BalancedLines.balance(listOf("mmm", "aaa", "aaa"), 2, wide))
    }

    @Test fun theStickersChoicesAreReadSafely() {
        assertEquals(NoteSticker.Mode.NOTE, NoteSticker.Mode.of(""))
        assertEquals(NoteSticker.Mode.STICKER, NoteSticker.Mode.of("sticker"))
        assertEquals(listOf(-6, -3, 0, 3, 6), NoteSticker.TILTS)
        assertEquals(3, NoteSticker.tilt("3")); assertEquals(-6, NoteSticker.tilt("-6"))
        assertEquals(0, NoteSticker.tilt("4")); assertEquals(0, NoteSticker.tilt("x")); assertEquals(0, NoteSticker.tilt("12"))
        assertEquals(DateLayout.DAY, DateLayout.of("")); assertEquals(DateLayout.WEEK, DateLayout.of("week"))
    }

    @Test fun eachDialPlacesItsOwnMarks() {
        assertEquals(AnalogDial.Kind.TICKS, AnalogDial.Kind.of(""))
        assertEquals(AnalogDial.Kind.TICKS, AnalogDial.Kind.of("sundial"))
        assertEquals(listOf("ticks", "numerals", "hours", "minimal", "dots"), AnalogDial.Kind.entries.map { it.key })
        val ticks = AnalogDial.marks(AnalogDial.Kind.TICKS)
        assertEquals(12, ticks.size); assertEquals(listOf(0, 3, 6, 9), ticks.filter { it.major }.map { it.hour })
        assertTrue(ticks.filter { it.major }.all { m -> ticks.filterNot { it.major }.all { it.length < m.length } })
        assertEquals(listOf(0), ticks.filter { it.accent }.map { it.hour })
        val numerals = AnalogDial.marks(AnalogDial.Kind.NUMERALS)
        assertEquals(listOf("12", "3", "6", "9"), numerals.mapNotNull { it.numeral })
        assertEquals(listOf(0f, 90f, 180f, 270f), numerals.filter { it.numeral != null }.map { it.degrees })
        assertTrue(AnalogDial.marks(AnalogDial.Kind.MINIMAL).isEmpty())
        val dots = AnalogDial.marks(AnalogDial.Kind.DOTS)
        assertEquals(12, dots.size); assertTrue(dots.all { it.dot > 0f })
        assertTrue(dots.first { it.hour == 3 }.dot > dots.first { it.hour == 1 }.dot)
        assertTrue(dots.single { it.accent }.hour == 0)
    }

    @Test fun oldWaterDataIsReadWhereItWasAndMoved() {
        val saved = mutableMapOf("count" to "5", "date" to "2026-12-03", "goal" to "10", "name" to "Water")
        val get = { k: String -> saved[k].orEmpty() }
        assertTrue(TrackerKeys.hasOldWater(get))
        assertEquals(TrackerKeys.Water(5, "2026-12-03", "10"), TrackerKeys.water(get))
        TrackerKeys.migration(get).forEach { (k, v) -> if (v == null) saved.remove(k) else saved[k] = v }
        assertEquals(mapOf("w_count" to "5", "w_date" to "2026-12-03", "w_goal" to "10", "name" to "Water"), saved)
        assertFalse(TrackerKeys.hasOldWater(get))
        assertEquals(TrackerKeys.Water(5, "2026-12-03", "10"), TrackerKeys.water(get))
        assertTrue(TrackerKeys.migration(get).isEmpty())
    }

    @Test fun aCountersTotalIsNeverTakenForGlassesOfWater() {
        val counter = mapOf("count" to "41", "name" to "Coffees")
        val get = { k: String -> counter[k].orEmpty() }
        assertFalse(TrackerKeys.hasOldWater(get))
        assertEquals(TrackerKeys.Water(0, "", ""), TrackerKeys.water(get))
        assertTrue(TrackerKeys.migration(get).isEmpty())
        // Water's own keys win over anything old, and a goal never set is not written.
        val both = mapOf("w_count" to "2", "w_date" to "2026-12-03", "count" to "9", "date" to "2026-11-01")
        assertEquals(TrackerKeys.Water(2, "2026-12-03", ""), TrackerKeys.water { both[it].orEmpty() })
        val noGoal = mapOf("count" to "3", "date" to "2026-12-03")
        assertFalse(TrackerKeys.migration { noGoal[it].orEmpty() }.any { it.first == "w_goal" })
    }

    @Test fun aDefaultOrBlankNameIsNotSavedSoSiblingFacesKeepTheirOwn() {
        assertNull(TrackerKeys.nameToSave("  ", "Water"))
        assertNull(TrackerKeys.nameToSave("Counter", "Counter"))
        assertEquals("Coffees", TrackerKeys.nameToSave(" Coffees ", "Counter"))
        // A default title saved by the old dialogs is not shown on a sibling face.
        val defaults = listOf("Counter", "Water", "Habit")
        assertNull(TrackerKeys.shownName("Counter", defaults)); assertNull(TrackerKeys.shownName("", defaults))
        assertEquals("Read", TrackerKeys.shownName("Read ", defaults))
    }

    @Test fun theCustomizeSheetKnowsWhichWidgetsHaveChoicesOfTheirOwn() {
        listOf(UnoWidgets.LOCK_CLOCK, UnoWidgets.ANALOG_CLOCK, UnoWidgets.MONTH, DATE_WIDGET, UnoWidgets.NOTE, UnoWidgets.DICE, UnoWidgets.BREATHE)
            .forEach { assertTrue("$it", hasOwnChoices(it)) }
        listOf(CLOCK_WIDGET, UnoWidgets.COUNTER, UnoWidgets.WATER).forEach { assertFalse("$it", hasOwnChoices(it)) }
        assertEquals(7, WidgetChoices.ids.size)
    }
}
