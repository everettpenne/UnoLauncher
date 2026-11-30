package com.jake.duolauncher

import androidx.compose.ui.graphics.Color
import com.jake.duolauncher.appearance.AccentMath
import com.jake.duolauncher.appearance.IconAccentRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IconAccentRulesTest {
    private fun whiteOn(argb: Int) = AccentMath.contrast(Color.White, Color(argb))

    @Test fun everyPresetIsOpaqueAndDistinct() {
        assertEquals(IconAccentRules.presets.size, IconAccentRules.presets.toSet().size)
        IconAccentRules.presets.forEach { assertEquals(0xFF, it ushr 24) }
        assertTrue(IconAccentRules.AUTOMATIC !in IconAccentRules.presets)
    }

    @Test fun aWhitePictureStaysReadableOnAnyCard() {
        val colours = IconAccentRules.presets + (0 until 360 step 15).flatMap { h -> listOf(0f, .25f, .5f, .75f, 1f).map { IconAccentRules.custom(h.toFloat(), it) } } +
            listOf(0xFFFFFFFF.toInt(), 0xFFFFFF00.toInt(), 0xFFE0FFE0.toInt())
        colours.forEach { assertTrue("white on #%08X".format(it), whiteOn(IconAccentRules.card(it)) >= IconAccentRules.MIN_WHITE_CONTRAST - .01f) }
    }

    @Test fun aColourAlreadyDarkEnoughIsLeftAlone() {
        assertEquals(0xFF0A84FF.toInt(), IconAccentRules.card(0xFF0A84FF.toInt()))
        assertEquals(0xFF2C2C2E.toInt(), IconAccentRules.card(0xFF2C2C2E.toInt()))
    }

    @Test fun cardKeepsTheHueWhenItDarkens() {
        val yellow = 0xFFFFE94A.toInt()
        assertTrue(IconAccentRules.hueDistance(IconAccentRules.hueOf(yellow), IconAccentRules.hueOf(IconAccentRules.card(yellow))) < 3f)
    }

    @Test fun hueAndToneComeBackFromTheColourTheyMade() {
        for (h in 0 until 360 step 30) for (t in listOf(.1f, .5f, .9f)) {
            val c = IconAccentRules.custom(h.toFloat(), t)
            assertTrue("hue $h", IconAccentRules.hueDistance(h.toFloat(), IconAccentRules.hueOf(c)) < 2.5f)
            assertEquals("tone $t", t, IconAccentRules.toneOf(c), .02f)
        }
    }

    @Test fun toneRunsFromPaleToDeep() {
        fun lightness(t: Float) = AccentMath.toHsl(IconAccentRules.custom(210f, t))[2]
        assertTrue(lightness(0f) > lightness(.5f) && lightness(.5f) > lightness(1f))
    }

    @Test fun wallpaperChoicesSkipGreysAndRepeatedHues() {
        val swatches = listOf(0xFF808080, 0xFF2060C0, 0xFF2468C8, 0xFF1F5AB0, 0xFFC04020, 0xFFEEEEEE, 0xFF30A050, 0xFFB03020).map { it.toInt() }
        val picks = IconAccentRules.fromWallpaper(swatches)
        assertEquals(3, picks.size)
        for (i in picks.indices) for (j in 0 until i)
            assertTrue(IconAccentRules.hueDistance(IconAccentRules.hueOf(picks[i]), IconAccentRules.hueOf(picks[j])) >= 20f)
        picks.forEach { assertTrue(whiteOn(it) >= IconAccentRules.MIN_WHITE_CONTRAST - .01f) }
    }

    @Test fun wallpaperChoicesAreCapped() {
        val wheel = (0 until 360 step 30).map { AccentMath.fromHsl(it.toFloat(), .7f, .5f) }
        assertEquals(6, IconAccentRules.fromWallpaper(wheel).size)
        assertTrue(IconAccentRules.fromWallpaper(emptyList()).isEmpty())
    }

    @Test fun suggestionsAreAFewFromTheWallpaperThenTheSystemsOwn() {
        val wheel = (0 until 360 step 30).map { AccentMath.fromHsl(it.toFloat(), .7f, .5f) }
        val system = listOf(AccentMath.fromHsl(15f, .6f, .5f), AccentMath.fromHsl(200f, .6f, .5f), AccentMath.fromHsl(2f, .6f, .5f), 0xFF777777.toInt())
        val picks = IconAccentRules.suggested(wheel, system)
        // Five from the wallpaper (0, 30 .. 120 degrees), then the one system colour that is a new hue; a repeat and a grey are left out.
        assertEquals(6, picks.size)
        assertTrue(IconAccentRules.hueDistance(IconAccentRules.hueOf(picks[5]), 200f) < 3f)
        assertTrue(IconAccentRules.suggested(wheel, (0 until 360 step 10).map { AccentMath.fromHsl(it + 5f, .7f, .45f) }, apart = 4f).size == IconAccentRules.MAX_SUGGESTED)
        // A grey wallpaper still gets the system's colours.
        assertEquals(2, IconAccentRules.suggested(listOf(0xFF808080.toInt()), system.take(2)).size)
        picks.forEach { assertTrue(whiteOn(it) >= IconAccentRules.MIN_WHITE_CONTRAST - .01f) }
    }

    @Test fun onlyStylesWithAColourOfferOne() {
        assertTrue(IconAccentRules.applies(IconStyle.HYPER_ACCENT))
        assertTrue(IconAccentRules.applies(IconStyle.THEMED))
        assertTrue(IconAccentRules.applies(IconStyle.TINTED))
        listOf(IconStyle.ORIGINAL, IconStyle.DARK, IconStyle.HYPER, IconStyle.HYPER_COLOR, IconStyle.HYPER_CLEAR).forEach { assertTrue(!IconAccentRules.applies(it)) }
    }

    @Test fun aChosenColourIsTheCardItself() {
        val accent = IconAccentRules.accent(0xFF5E5CE6.toInt(), dark = false)
        assertEquals(Color(0xFF5E5CE6), accent.accent)
        assertTrue(AccentMath.contrast(accent.ink, accent.glass) >= 7f)
    }
}
