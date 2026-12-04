package com.jake.duolauncher

import com.jake.duolauncher.widgets.LockClock
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class LockClockTest {
    private val at = LocalDateTime.of(2026, 10, 24, 21, 41)

    @Test fun theTimeHasNoLeadingZeroOrAmPmAsOnIos() {
        assertEquals("9:41", LockClock.time(at, is24Hour = false))
        assertEquals("21:41", LockClock.time(at, is24Hour = true))
        assertEquals("9:05", LockClock.time(LocalDateTime.of(2026, 10, 24, 9, 5), is24Hour = true))
    }

    @Test fun anUnknownSavedChoiceFallsBackToClassicWhite() {
        assertEquals(LockClock.Style.CLASSIC, LockClock.style(""))
        assertEquals(LockClock.Style.SERIF, LockClock.style("SERIF"))
        assertEquals(LockClock.Tint.WHITE, LockClock.tint("PURPLE"))
        // A Colour of the widget's own colours the figures whatever was saved: it is Accent, even over a saved (or missing) White.
        assertEquals(LockClock.Tint.ACCENT, LockClock.tint("", ownColour = true))
        assertEquals(LockClock.Tint.ACCENT, LockClock.tint("WHITE", ownColour = true))
        assertEquals(LockClock.Tint.WHITE, LockClock.tint("", ownColour = false))
        assertEquals(LockClock.Tint.ACCENT, LockClock.tint("ACCENT", ownColour = false))
    }

    @Test fun thePlayfulStylesAreKeptAndKnown() {
        assertEquals(LockClock.Style.STACKED, LockClock.style("STACKED"))
        assertEquals(LockClock.Style.PIXEL, LockClock.style("PIXEL"))
        assertEquals(listOf(LockClock.Style.BUBBLE, LockClock.Style.PIXEL, LockClock.Style.STACKED), LockClock.Style.entries.filter(LockClock::playful))
        // The earlier styles keep their places, so a saved choice still means what it did.
        assertEquals(listOf("CLASSIC", "HEAVY", "THIN", "SERIF", "MONO"), LockClock.Style.entries.take(5).map { it.name })
    }

    @Test fun stackedSetsTheHourOverTheMinutesTwoFiguresEach() {
        assertEquals("09" to "41", LockClock.stacked("9:41"))
        assertEquals("19" to "47", LockClock.stacked("19:47"))
        assertEquals("12" to "05", LockClock.stacked("12:05"))
        assertEquals("00" to "00", LockClock.stacked(""))
    }

    @Test fun stackedsTonesAreACheckerboardAndItsFiguresLeanBothWays() {
        assertEquals(listOf(false, true, true, false), listOf(0 to 0, 0 to 1, 1 to 0, 1 to 1).map { (r, c) -> LockClock.secondTone(r, c) })
        org.junit.Assert.assertTrue(LockClock.lean(0) < 0f && LockClock.lean(1) > 0f)
        org.junit.Assert.assertTrue((0..3).all { kotlin.math.abs(LockClock.lean(it)) <= 5f })
    }
}
