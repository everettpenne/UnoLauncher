package com.jake.duolauncher

import com.jake.duolauncher.widgets.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/** The rules of the Stopwatch, Habit, Water, Breathe, Year in dots, Dice and Storage widgets. */
class MoreWidgetsTest {
    @Test fun aStopwatchAddsTheRunningStretchToWhatWasBanked() {
        assertEquals(5_000L, StopwatchLogic.elapsed(null, 5_000L, 99_000L))
        assertEquals(12_000L, StopwatchLogic.elapsed(90_000L, 5_000L, 97_000L))
        assertEquals("a clock set back never runs it backwards", 5_000L, StopwatchLogic.elapsed(100_000L, 5_000L, 90_000L))
        assertEquals("0:00", StopwatchLogic.format(0)); assertEquals("4:07", StopwatchLogic.format(247_999))
        assertEquals("1:02:09", StopwatchLogic.format(3_729_000))
    }

    @Test fun aHabitStreakCountsBackFromTodayOrYesterday() {
        val today = LocalDate.of(2026, 11, 28)
        val days = (1L..3L).map { today.minusDays(it) }.toSet()
        assertEquals("not done yet today: the streak from yesterday still stands", 3, HabitLogic.streak(days, today))
        assertEquals(4, HabitLogic.streak(days + today, today))
        assertEquals("a gap before yesterday ends it", 0, HabitLogic.streak(setOf(today.minusDays(2)), today))
        assertEquals(listOf(false, false, false, true, true, true, false), HabitLogic.week(days, today))
    }

    @Test fun tickingTodayTwiceUndoesItAndOldDaysAreLetGo() {
        val today = LocalDate.of(2026, 11, 28)
        val old = today.minusDays(HabitLogic.KEEP_DAYS + 1)
        val once = HabitLogic.toggle(setOf(old), today)
        assertEquals(setOf(today), once)
        assertEquals(emptySet<LocalDate>(), HabitLogic.toggle(once, today))
        assertEquals(once, HabitLogic.parse(HabitLogic.save(once)))
        assertEquals("rubbish in a saved list is skipped", setOf(today), HabitLogic.parse("nonsense,$today"))
    }

    @Test fun waterStartsEachDayAtNone() {
        val today = LocalDate.of(2026, 11, 28)
        assertEquals(5, WaterLogic.today(today.toString(), 5, today))
        assertEquals(0, WaterLogic.today(today.minusDays(1).toString(), 5, today))
        assertEquals(0, WaterLogic.add(0, -1)); assertEquals(99, WaterLogic.add(99, 1))
    }

    @Test fun breathingGoesInHoldOutHold() {
        assertEquals(BreatheLogic.Step.IN, BreatheLogic.at(0).first); assertEquals(0f, BreatheLogic.at(0).second, .001f)
        assertEquals(BreatheLogic.Step.HOLD_IN, BreatheLogic.at(4_500).first); assertEquals(1f, BreatheLogic.at(4_500).second, .001f)
        assertEquals(BreatheLogic.Step.OUT, BreatheLogic.at(10_000).first); assertEquals(.5f, BreatheLogic.at(10_000).second, .01f)
        assertEquals(BreatheLogic.Step.HOLD_OUT, BreatheLogic.at(13_000).first)
        assertEquals("the cycle repeats", BreatheLogic.Step.IN, BreatheLogic.at(16_000).first)
    }

    @Test fun everyDayOfTheYearFitsItsBox() {
        listOf(365, 366).forEach { n -> listOf(160f to 160f, 320f to 140f, 120f to 300f).forEach { (w, h) ->
            val cols = YearDotsLogic.columns(n, w, h)
            val rows = (n + cols - 1) / cols
            assertTrue(cols * rows >= n)
            assertTrue("a square box gets a squarish grid", w != h || cols in 17..22)
        } }
    }

    @Test fun eachDieFaceHasItsNumberOfPips() {
        (1..6).forEach { n -> val pips = DiceLogic.pips(n); assertEquals(n, pips.size); assertEquals(n, pips.toSet().size)
            assertTrue(pips.all { (c, r) -> c in 0..2 && r in 0..2 }) }
    }

    @Test fun storageReadsAsSettingsDoes() {
        assertEquals("72 GB", StorageLogic.gb(72_400_000_000L)); assertEquals("3.5 GB", StorageLogic.gb(3_500_000_000L))
        assertEquals(.25f, StorageLogic.usedFraction(75, 100), .001f); assertEquals(0f, StorageLogic.usedFraction(1, 0), .001f)
    }

    @Test fun newWidgetsOpenWhatTheyAreAbout() {
        assertEquals(OpenTarget.CALENDAR, WidgetOpen.target(UnoWidgets.YEAR_DOTS))
        assertEquals(OpenTarget.STORAGE, WidgetOpen.target(UnoWidgets.STORAGE))
        listOf(UnoWidgets.STOPWATCH, UnoWidgets.HABIT, UnoWidgets.WATER, UnoWidgets.BREATHE, UnoWidgets.DICE, UnoWidgets.TORCH)
            .forEach { assertNull("$it has a tap of its own", WidgetOpen.target(it)) }
    }
}
