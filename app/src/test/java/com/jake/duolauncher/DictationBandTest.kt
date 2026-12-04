package com.jake.duolauncher

import com.jake.duolauncher.keyboard.DictationGlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DictationBandTest {
    private val accents = listOf<Int?>(null, 0xFF4A7BD0.toInt(), 0xFFE05A8A.toInt(), 0xFFFFF59D.toInt(), 0xFF0A1A0A.toInt(), 0xFF808080.toInt(),
        0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFFF9500.toInt(), 0xFF00E5FF.toInt())

    @Test fun theTickStandsOutOnTheDoneButtonWhateverTheAccent() = accents.forEach { a -> listOf(true, false).forEach { dark ->
        val fill = DictationGlow.doneFill(DictationGlow.base(a, dark))
        assertTrue("accent $a dark $dark", DictationGlow.contrast(DictationGlow.WHITE, fill) >= 3f)
    } }

    @Test fun withoutAnAccentTheGlowIsGreen() = listOf(true, false).forEach { dark ->
        val h = DictationGlow.hsl(DictationGlow.base(null, dark))[0]
        assertTrue("hue $h", h in 120f..160f)
    }

    @Test fun aGreyAccentFallsBackToTheDefault() = assertEquals(DictationGlow.base(null, true), DictationGlow.base(0xFF808080.toInt(), true))

    @Test fun theGlowKeepsTheAccentsHue() {
        val h = DictationGlow.hsl(DictationGlow.base(0xFF4A7BD0.toInt(), true))[0]
        assertEquals(DictationGlow.hsl(0xFF4A7BD0.toInt())[0], h, 3f)
    }

    @Test fun theGlowIsSaturatedEnoughToReadAsLight() = accents.forEach { a -> assertTrue(DictationGlow.hsl(DictationGlow.base(a, true))[1] >= .6f) }

    @Test fun theCoreIsBrighterThanTheGlowAndBrightestOnTheDarkKeyboard() = accents.forEach { a ->
        val dark = DictationGlow.base(a, true); val light = DictationGlow.base(a, false)
        assertTrue(DictationGlow.luminance(DictationGlow.core(dark, true)) > DictationGlow.luminance(dark))
        assertTrue(DictationGlow.luminance(DictationGlow.core(dark, true)) > .6f)
        // On the light keyboard the glow is deeper than the pale panel, so it still shows.
        assertTrue(DictationGlow.contrast(light, 0xFFF4F5F8.toInt()) > 1.8f)
    }

    @Test fun easingRisesFastAndFallsSlowly() {
        val up = DictationGlow.ease(0f, 1f, .05f); val down = 1f - DictationGlow.ease(1f, 0f, .05f)
        assertTrue(up > .5f); assertTrue(down < up)
    }

    @Test fun easingDoesNotDependOnTheFrameRate() {
        var at120 = .2f; repeat(12) { at120 = DictationGlow.ease(at120, .9f, 1 / 120f) }
        var at60 = .2f; repeat(6) { at60 = DictationGlow.ease(at60, .9f, 1 / 60f) }
        assertEquals(at60, at120, 1e-4f)
    }

    @Test fun easingNeverOvershoots() {
        assertTrue(DictationGlow.ease(0f, 1f, 10f) <= 1f); assertEquals(.5f, DictationGlow.ease(.5f, .5f, .016f), 0f)
    }

    @Test fun shapedLevelStaysInRangeAndLiftsQuietSpeech() {
        assertEquals(0f, DictationGlow.shape(-1f), 0f); assertEquals(1f, DictationGlow.shape(3f), 0f); assertTrue(DictationGlow.shape(.2f) > .2f)
    }

    @Test fun hslRoundTrips() = listOf(0xFF4A7BD0.toInt(), 0xFFE05A8A.toInt(), 0xFF2FD27A.toInt(), 0xFFFF9500.toInt()).forEach { c ->
        val (h, s, l) = DictationGlow.hsl(c); val back = DictationGlow.fromHsl(h, s, l)
        listOf(16, 8, 0).forEach { sh -> assertEquals((c ushr sh and 255).toFloat(), (back ushr sh and 255).toFloat(), 1.5f) }
    }
}
