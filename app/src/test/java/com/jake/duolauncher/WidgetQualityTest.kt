package com.jake.duolauncher

import com.jake.duolauncher.widgets.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.random.Random

/** The rules behind the widget quality pass: aligned clocks, hero figures that fit, checklist rows, dice kinds and breathing patterns. */
class WidgetQualityTest {
    private val london = ZoneId.of("Europe/London")
    private fun at(text: String, zone: ZoneId = london) = ZonedDateTime.of(LocalDateTime.parse(text), zone)

    @Test fun aMinuteClockWakesOnTheNextWholeMinute() {
        assertEquals(30_500L, WidgetTicks.msToNext(at("2026-03-10T09:15:29.500"), TickUnit.Minute))
        // Exactly on the minute, it waits for the next one rather than spinning.
        assertEquals(60_000L, WidgetTicks.msToNext(at("2026-03-10T09:15:00"), TickUnit.Minute))
    }

    @Test fun tenMinutesAndAnHourAlignToTheClockFace() {
        assertEquals(at("2026-03-10T09:20"), WidgetTicks.nextBoundary(at("2026-03-10T09:15:29"), TickUnit.TenMinutes))
        assertEquals(at("2026-03-10T10:00"), WidgetTicks.nextBoundary(at("2026-03-10T09:50"), TickUnit.TenMinutes))
        assertEquals(at("2026-03-10T10:00"), WidgetTicks.nextBoundary(at("2026-03-10T09:00"), TickUnit.Hour))
    }

    @Test fun midnightIsTheStartOfTheNextLocalDay() {
        assertEquals(60_000L, WidgetTicks.msToNext(at("2026-03-10T23:59"), TickUnit.Midnight))
        assertEquals(24 * 3_600_000L, WidgetTicks.msToNext(at("2026-03-10T00:00"), TickUnit.Midnight))
    }

    @Test fun daylightSavingChangesAreCountedOnTheRealTimeline() {
        // London springs forward at 01:00 on 29 March 2026: the day is 23 hours long, and the night before is woken at its real midnight.
        assertEquals(23 * 3_600_000L, WidgetTicks.msToNext(at("2026-03-29T00:00"), TickUnit.Midnight))
        // At 00:30 the next hour on the clock is 02:00, half an hour away.
        assertEquals(30 * 60_000L, WidgetTicks.msToNext(at("2026-03-29T00:30"), TickUnit.Hour))
        // Where midnight itself is skipped (Santiago, 6 September 2026), the day starts at 01:00 and that is when it wakes.
        val santiago = ZoneId.of("America/Santiago")
        assertEquals(at("2026-09-06T01:00", santiago), WidgetTicks.nextBoundary(at("2026-09-05T23:30", santiago), TickUnit.Midnight))
        assertEquals(30 * 60_000L, WidgetTicks.msToNext(at("2026-09-05T23:30", santiago), TickUnit.Midnight))
    }

    @Test fun anEpochIntervalWakesWhenThePictureIsDue() {
        val now = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(3_600_000L * 100 + 1_000L), london)
        assertEquals(3_600_000L - 1_000L, WidgetTicks.msToNext(now, TickUnit.EpochEvery(3_600_000L)))
        assertTrue(WidgetTicks.msToNext(now, TickUnit.EpochEvery(1L)) >= 1L)
    }

    @Test fun aHeroFigureKeepsItsSizeWhenItFitsAndShrinksOnlyToFit() {
        assertEquals(40f, HeroFit.size(50f, 60f), 0f)
        assertEquals(30f, HeroFit.size(80f, 60f), .01f)
        assertEquals("never too small to read as the hero", HeroFit.MIN_SP, HeroFit.size(400f, 60f), 0f)
    }

    @Test fun aHeroFigureSetsItsUnitsSmall() {
        assertEquals(listOf("78" to true, "%" to false), HeroFit.runs("78%"))
        assertEquals(listOf("7.2" to true, " GB" to false), HeroFit.runs("7.2 GB"))
        assertEquals(listOf("3" to true, " h " to false, "12" to true, " min" to false), HeroFit.runs("3 h 12 min"))
        assertTrue(HeroFit.sideBySide(330f, 140f)); assertFalse(HeroFit.sideBySide(150f, 140f))
    }

    @Test fun theChecklistShowsTheRowsThatFitAndKeepsRoomForMore() {
        assertEquals("all fit", 2, Checklist.rowsThatFit(100f, 2))
        assertEquals("room kept for +N more", 3, Checklist.rowsThatFit(100f, 5))
        assertEquals("a short widget", 1, Checklist.rowsThatFit(50f, 5))
        assertEquals(3, Checklist.rowsThatFit(3 * Checklist.ROW_DP + Checklist.MORE_DP, 5))
        assertEquals("at most eight", Checklist.SHOWN, Checklist.rowsThatFit(2_000f, 12))
        assertEquals("a tiny widget still shows one", 1, Checklist.rowsThatFit(10f, 4))
    }

    @Test fun screenTimeShowsAppsOnlyWhereThereIsRoom() {
        assertEquals("a 2 by 2", 0, ScreenTime.appRowsThatFit(100f))
        assertEquals(ScreenTime.TOP, ScreenTime.appRowsThatFit(400f))
    }

    @Test fun eachDiceKindThrowsInItsOwnRange() {
        val random = Random(7)
        assertEquals(DiceLogic.Kind.PAIR, DiceLogic.Kind.of(null))
        assertEquals(DiceLogic.Kind.D20, DiceLogic.Kind.of("d20"))
        assertEquals(DiceLogic.Kind.PAIR, DiceLogic.Kind.of("bogus"))
        DiceLogic.Kind.entries.forEach { kind ->
            repeat(200) {
                val n = DiceLogic.roll(kind, random)
                assertEquals(kind.count, n.size)
                assertTrue(n.all { it in 1..kind.sides })
            }
        }
        // A d20 reaches both ends.
        val seen = (1..2_000).map { DiceLogic.roll(DiceLogic.Kind.D20, random).single() }.toSet()
        assertEquals((1..20).toSet(), seen)
    }

    @Test fun aSavedThrowIsKeptInRangeForItsKind() {
        assertEquals(17, DiceLogic.saved(DiceLogic.Kind.D20, "17", 5))
        assertEquals("a d20's 17 is not a die face", 5, DiceLogic.saved(DiceLogic.Kind.ONE, "17", 5))
        assertEquals(2, DiceLogic.saved(DiceLogic.Kind.COIN, null, 5))
        assertEquals(DiceLogic.Word.HEADS, DiceLogic.word(DiceLogic.Kind.COIN, 1))
        assertEquals(DiceLogic.Word.NO, DiceLogic.word(DiceLogic.Kind.YES_NO, 2))
        assertNull(DiceLogic.word(DiceLogic.Kind.PAIR, 3))
        assertTrue(DiceLogic.Kind.ONE.pips); assertFalse(DiceLogic.Kind.D20.pips)
    }

    @Test fun breathingPatternsTimeTheirPhases() {
        assertEquals("box, four rounds, is the minute it was", BreatheLogic.SESSION_MS, BreatheLogic.sessionMs(BreatheLogic.Pattern.BOX, 4))
        assertEquals(19_000L, BreatheLogic.Pattern.RELAX.roundMs)
        assertEquals(30_000L, BreatheLogic.sessionMs(BreatheLogic.Pattern.CALM, 3))
        assertEquals(BreatheLogic.Pattern.BOX, BreatheLogic.Pattern.of(null))
        assertEquals(BreatheLogic.Pattern.RELAX, BreatheLogic.Pattern.of("relax"))
        assertEquals(BreatheLogic.DEFAULT_ROUNDS, BreatheLogic.rounds("5")); assertEquals(6, BreatheLogic.rounds("6"))
        // 4-7-8: in for 4 s, hold for 7, out for 8.
        assertEquals(BreatheLogic.Step.IN, BreatheLogic.at(3_999, BreatheLogic.Pattern.RELAX).first)
        assertEquals(BreatheLogic.Step.HOLD_IN, BreatheLogic.at(4_000, BreatheLogic.Pattern.RELAX).first)
        assertEquals(BreatheLogic.Step.OUT, BreatheLogic.at(11_000, BreatheLogic.Pattern.RELAX).first)
        assertEquals("the next round", BreatheLogic.Step.IN, BreatheLogic.at(19_500, BreatheLogic.Pattern.RELAX).first)
        assertEquals(.5f, BreatheLogic.at(7_500, BreatheLogic.Pattern.CALM).second, .01f)
    }

    @Test fun thePhaseIndexChangesExactlyAtEachTurnOfTheBreath() {
        val calm = BreatheLogic.Pattern.CALM
        assertEquals(0, BreatheLogic.phaseIndex(4_999, calm))
        assertEquals(1, BreatheLogic.phaseIndex(5_000, calm))
        assertEquals(2, BreatheLogic.phaseIndex(10_000, calm))
        val changes = (0L until BreatheLogic.sessionMs(BreatheLogic.Pattern.BOX, 4) step 100).map { BreatheLogic.phaseIndex(it, BreatheLogic.Pattern.BOX) }
            .zipWithNext().count { (a, b) -> a != b }
        assertEquals("a tick at each of the 15 turns after the first breath in", 15, changes)
    }

    @Test fun aConsoleLineNamesTheAppWhenItCan() {
        assertEquals("Signal", ConsoleEvents.appName("Signal", "org.thoughtcrime.securesms"))
        assertEquals("org.example.gone", ConsoleEvents.appName(null, "org.example.gone"))
        assertEquals("org.example.blank", ConsoleEvents.appName("  ", "org.example.blank"))
        assertEquals("Installed Signal", ConsoleEvents.packageAdded(ConsoleEvents.appName("Signal", "org.thoughtcrime.securesms")))
    }
}
