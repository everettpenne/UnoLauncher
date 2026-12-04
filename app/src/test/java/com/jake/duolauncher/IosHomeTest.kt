package com.jake.duolauncher

import androidx.compose.ui.graphics.Color
import com.jake.duolauncher.appearance.GlassFinish
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IosHomeTest {
    @Test fun anIphoneSizedScreenGetsTheIphonesGrid() {
        // Apple's 393 pt iPhone: widgets 158 square (small), 338 wide (medium, large), 354 tall (large), 60 pt icons.
        val g = iosHomeGeometry(393f, 900f, labels = true)
        val pitchX = g.gridWidth / GRID_COLUMNS
        assertEquals(158f, 2 * pitchX - g.widgetGapX, .01f)
        assertEquals(338f, 4 * pitchX - g.widgetGapX, .01f)
        assertEquals(158f, 2 * g.rowHeight - g.widgetGapY, .01f)
        assertEquals(354f, 4 * g.rowHeight - g.widgetGapY, .01f)
        assertEquals(60f, g.iconSize, .01f)
        // 27.5 pt from each side to the widgets' edges.
        assertEquals(27.5f, g.gridStart + g.widgetGapX / 2f, .01f)
        assertTrue(g.ios)
    }

    @Test fun theGridIsUniform() {
        // The widget band's pitch (the side layout's two top rows) is the row pitch, so every row is the same height.
        for (w in listOf(360f, 393f, 411f, 430f)) {
            val g = iosHomeGeometry(w, 860f, labels = true)
            assertEquals((g.widgetHeight + g.widgetGapY) / 2f, g.rowHeight, .01f)
            assertEquals(homeRowTop(3, (g.widgetHeight + g.widgetGapY) / 2f, g.rowHeight), 3 * g.rowHeight, .01f)
        }
    }

    @Test fun itScalesWithThePhone() {
        // With height to spare the grid is the iPhone's at the phone's width over 393.
        val pixel = iosHomeGeometry(411f, 1000f, labels = true)
        assertEquals(60f * 411f / 393f, pixel.iconSize, .05f)
        assertEquals(2 * pixel.gridWidth / GRID_COLUMNS - pixel.widgetGapX, pixel.widgetHeight, .05f)
        assertEquals(27.5f * 411f / 393f, pixel.gridStart + pixel.widgetGapX / 2f, .05f)
    }

    @Test fun aTallNarrowPhoneScalesTheWholeGridSoSevenRowsFit() {
        // A Pixel 10a's safe area is about 411 x 845 dp: seven iPhone rows at 411 / 393 do not fit above the dock, so the whole grid is a
        // little smaller instead of only its rows being squeezed.
        val g = iosHomeGeometry(411f, 845f, labels = true)
        val pitchX = g.gridWidth / GRID_COLUMNS
        assertTrue(g.iconSize < 60f * 411f / 393f)
        assertTrue(g.contentTop + GRID_ROWS * g.rowHeight + g.bottomBarReserve <= 845f + .01f)
        // Still the iPhone's proportions: icons 60 to a row pitch of 98 and a column pitch of 90.
        assertEquals(98f / 60f, g.rowHeight / g.iconSize, .001f)
        assertEquals(90f / 60f, pitchX / g.iconSize, .001f)
        // The grid is centred, with what width is left over as margin.
        assertEquals((411f - g.gridWidth) / 2f, g.gridStart, .01f)
    }

    @Test fun aWidgetEndsWhereTheIconsOfItsLastRowEnd() {
        // On every phone the grid can be scaled to, a small widget is square and its bottom is the bottom of its second row's icons, so a
        // widget beside icons or a folder shares its top and its bottom with them. (It used to end about 6 dp below them on a Pixel.)
        for ((w, h) in listOf(360f to 780f, 393f to 852f, 411f to 845f, 411f to 923f, 430f to 932f, 480f to 1000f)) {
            val g = iosHomeGeometry(w, h, labels = true)
            assertEquals("$w x $h bottom", g.rowHeight + g.box, g.widgetHeight, .01f)
            assertEquals("$w x $h square", 2 * g.gridWidth / GRID_COLUMNS - g.widgetGapX, g.widgetHeight, .01f)
        }
    }

    @Test fun aScreenTooShortSqueezesItsRowsRatherThanShrinkingTheGridFurther() {
        // A foldable's cover, about 411 x 730: the grid is a tenth smaller than its width's scale and no more; the rows give the rest.
        val g = iosHomeGeometry(411f, 730f, labels = true)
        assertEquals(90f * (411f / 393f) * .9f, g.gridWidth / GRID_COLUMNS, .01f)
        assertTrue(g.rowHeight < 98f * (411f / 393f) * .9f)
        assertTrue(g.contentTop + GRID_ROWS * g.rowHeight + g.bottomBarReserve <= 730f + .01f)
    }

    @Test fun theDockNarrowsWithTheGrid() {
        // Apple's 393 pt: the dock's slab is 10 pt from each side, 17.5 pt outside the widgets' edges. That distance is kept as the grid narrows.
        val iphone = iosHomeGeometry(393f, 1000f, labels = true)
        assertEquals(10f, iphone.dockBarSide, .01f)
        val pixel = iosHomeGeometry(411f, 845f, labels = true)
        val s = pixel.iconSize / 60f
        assertEquals(pixel.gridStart + pixel.widgetGapX / 2f - 17.5f * s, pixel.dockBarSide, .01f)
        // The dock's four apps are set in a row as wide as the grid, so each stands in a Home column.
        assertTrue(pixel.gridWidth <= 411f - 2 * pixel.dockBarSide)
    }

    @Test fun aShortScreenShrinksTheRowsSoNothingRunsUnderTheDock() {
        // A foldable's cover screen, less its bars: about 411 x 730.
        val g = iosHomeGeometry(411f, 730f, labels = true)
        assertTrue(g.contentTop + GRID_ROWS * g.rowHeight + g.bottomBarReserve <= 730f + .01f)
        // Home's first row starts where My feed and the App Library start, on any phone width, so the tops line up as the pages turn.
        for (w in listOf(360f, 393f, 411f, 430f)) assertEquals(PAGE_TOP_DP, iosHomeGeometry(w, 780f, true).contentTop, 0f)
        // The name still fits under the icon.
        assertTrue(g.iconSize + 20f <= g.rowHeight)
        assertTrue(g.widgetGapY > 0f)
    }

    @Test fun theBottomBarReservesTheDockAndSearch() {
        val g = iosHomeGeometry(393f, 900f, labels = true)
        assertEquals(g.dockBarBottom + g.dockBarHeight + 2 * g.pillGap + g.pillHeight, g.bottomBarReserve, .01f)
        assertTrue(g.dockBarHeight > g.iconSize)
    }

    @Test fun widgetsSnapToTheIosSizes() {
        assertEquals(IosWidgetSizes.SMALL, IosWidgetSizes.snap(WidgetSpan(2, 2)))
        assertEquals(IosWidgetSizes.SMALL, IosWidgetSizes.snap(WidgetSpan(1, 1)))
        // Never squeezed below what it asked for when a bigger iOS size fits.
        assertEquals(IosWidgetSizes.MEDIUM, IosWidgetSizes.snap(WidgetSpan(3, 2)))
        assertEquals(IosWidgetSizes.MEDIUM, IosWidgetSizes.snap(WidgetSpan(4, 1)))
        assertEquals(IosWidgetSizes.LARGE, IosWidgetSizes.snap(WidgetSpan(4, 3)))
        assertEquals(IosWidgetSizes.LARGE, IosWidgetSizes.snap(WidgetSpan(2, 4)))
    }

    @Test fun aSnapRespectsWhatTheWidgetAllows() {
        // At most 2 columns wide: only small fits, even for a wide request.
        val narrow = WidgetSpanConstraints(WidgetSpan(2, 2), WidgetSpan(1, 1), WidgetSpan(2, 6), true, true)
        assertEquals(listOf(IosWidgetSizes.SMALL), IosWidgetSizes.allowed(narrow))
        assertEquals(IosWidgetSizes.SMALL, IosWidgetSizes.snap(WidgetSpan(4, 2), narrow))
        // A fixed 3 x 1 fits no iOS size and keeps its own.
        val fixed = WidgetSpanConstraints(WidgetSpan(3, 1), WidgetSpan(3, 1), WidgetSpan(3, 1), false, false)
        assertEquals(WidgetSpan(3, 1), IosWidgetSizes.snap(WidgetSpan(3, 1), fixed))
        assertEquals("Medium", IosWidgetSizes.label(IosWidgetSizes.MEDIUM))
        assertEquals(null, IosWidgetSizes.label(WidgetSpan(3, 1)))
    }

    @Test fun clearGlassClearsOnlyLightSurfaces() {
        val dock = Color.White.copy(alpha = .12f)
        val sheet = Color.White.copy(alpha = .58f)
        assertEquals(.12f * GlassFinish.CLEAR_TINT_SHARE, GlassFinish.tint(dock, clear = true).alpha, 4e-3f)
        assertEquals(.12f, GlassFinish.tint(dock, clear = false).alpha, 4e-3f)
        assertEquals(.58f, GlassFinish.tint(sheet, clear = true).alpha, 4e-3f)
        assertTrue(GlassFinish.clearEdge(dock, clear = true))
        assertFalse(GlassFinish.clearEdge(sheet, clear = true))
        assertFalse(GlassFinish.clearEdge(dock, clear = false))
    }
}

class IosWidgetTypeTest {
    @Test fun headersDarkenOnLightGlassAndKeepTheirColourOnDark() {
        val gold = Color(0xFFFFD60A)
        // Dark ink means a light wallpaper: the gold header is darkened so it reads.
        val onLight = com.jake.duolauncher.widgets.WidgetType.legibleAccent(gold, Color(0xFF1C1C1E))
        assertTrue(onLight.red < gold.red && onLight.green < gold.green)
        assertEquals(gold, com.jake.duolauncher.widgets.WidgetType.legibleAccent(gold, Color.White))
    }

    @Test fun onACardAHeaderKeepsItsSystemColourUnlessItIsVeryPale() {
        val red = Color(0xFFFF3B30); val orange = Color(0xFFFF9F0A); val gold = Color(0xFFFFD60A)
        val dark = Color(0xFF0B0B0D)
        assertEquals(red, com.jake.duolauncher.widgets.WidgetType.legibleAccent(red, dark, card = true))
        assertEquals(orange, com.jake.duolauncher.widgets.WidgetType.legibleAccent(orange, dark, card = true))
        assertNotEquals(gold, com.jake.duolauncher.widgets.WidgetType.legibleAccent(gold, dark, card = true))
        assertEquals(gold, com.jake.duolauncher.widgets.WidgetType.legibleAccent(gold, Color.White, card = true))
    }

    @Test fun bigFiguresAreSemiboldTabularAndTight() {
        val style = com.jake.duolauncher.widgets.WidgetType.numberStyle(androidx.compose.ui.unit.TextUnit(40f, androidx.compose.ui.unit.TextUnitType.Sp))
        assertEquals(androidx.compose.ui.text.font.FontWeight.SemiBold, style.fontWeight)
        assertEquals("tnum", style.fontFeatureSettings)
        assertTrue(style.letterSpacing.value < 0f)
    }
}

class StatusIconsTest {
    @Test fun iconsFollowTheWallpaperUnderTheStatusBar() {
        assertFalse(com.jake.duolauncher.appearance.StatusIcons.dark(null, false))
        assertFalse(com.jake.duolauncher.appearance.StatusIcons.dark(.02f, false))
        assertTrue(com.jake.duolauncher.appearance.StatusIcons.dark(.8f, false))
        // The dead band: once dark, a strip just under the crossover keeps them dark rather than flickering.
        val edge = (0..100).map { it / 100f }.first { com.jake.duolauncher.appearance.StatusIcons.dark(it, false) }
        assertTrue(com.jake.duolauncher.appearance.StatusIcons.dark(edge - .05f, true))
    }
}
