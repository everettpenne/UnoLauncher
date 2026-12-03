package com.jake.duolauncher

import com.jake.duolauncher.widgets.InflatedLettering
import com.jake.duolauncher.widgets.InflatedPalette
import com.jake.duolauncher.widgets.UnoWidgets
import com.jake.duolauncher.widgets.WidgetLook
import com.jake.duolauncher.widgets.WidgetLookRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InflatedWidgetsTest {
    @Test fun onlyAWidgetWithAnInflatedFaceIsDrawnInflatedInAStackToo() {
        val clock = UnoWidgets.ANALOG_CLOCK
        assertTrue(WidgetLookRules.eligible(clock))
        assertFalse(WidgetLookRules.eligible(UnoWidgets.NOTE)); assertFalse(WidgetLookRules.eligible(7))
        assertEquals(InflatedPalette.ICE, WidgetLookRules.resolve(WidgetLook.INFLATED, null, clock))
        assertEquals(InflatedPalette.SUNSET, WidgetLookRules.resolve(WidgetLook.INFLATED, InflatedPalette.SUNSET, clock))
        assertNull(WidgetLookRules.resolve(WidgetLook.STANDARD, InflatedPalette.SUNSET, clock))
        assertNull(WidgetLookRules.resolve(null, null, clock))
        assertNull(WidgetLookRules.resolve(WidgetLook.INFLATED, null, UnoWidgets.NOTE))
    }

    @Test fun aStackedWidgetsLookIsReadUnderItsMemberCodeAndAnAppWidgetHasNone() {
        // A clock that joined a stack from slot 12 is kept under its member code, as its shape is; the stack's first widget under the slot.
        val code = StackRules.unoCode(CLOCK_WIDGET, 12)
        val members = listOf(code, 7)
        assertEquals(code, WidgetShapeRules.stackKey(30, 1, members))
        assertEquals(30, WidgetShapeRules.stackKey(30, 0, members))
        val clockId = WidgetShapeRules.stackWidgetId(UnoWidgets.NOTE, 1, members)
        assertEquals(InflatedPalette.MINT, WidgetLookRules.resolve(WidgetLook.INFLATED, InflatedPalette.MINT, clockId))
        // The app's widget on page 2: its key is its Android id, and it never has a look, whatever is saved there.
        assertNull(WidgetLookRules.resolve(WidgetLook.INFLATED, InflatedPalette.MINT, WidgetShapeRules.stackWidgetId(UnoWidgets.NOTE, 2, members)))
    }

    @Test fun savedNamesReadBackAndUnknownOnesAreIgnored() {
        assertEquals(WidgetLook.INFLATED, WidgetLookRules.parseLook("INFLATED")); assertNull(WidgetLookRules.parseLook("PUFFY"))
        InflatedPalette.entries.forEach { assertEquals(it, WidgetLookRules.parsePalette(it.name)) }
        assertNull(WidgetLookRules.parsePalette("NEON"))
    }

    @Test fun theDialsNumeralsAreTheFourQuartersCrowdedOnTheMiddle() {
        assertEquals(listOf("12", "9", "3", "6"), WidgetLookRules.dial.map { it.first })
        WidgetLookRules.dial.forEach { (_, at) -> assertTrue(at.x in 0.15f..0.85f && at.y in 0.15f..0.85f) }
        // Each palette runs from a darker colour at the top to a paler one at the bottom.
        InflatedPalette.entries.forEach { p ->
            fun lum(c: Long) = ((c shr 16) and 0xFF) + ((c shr 8) and 0xFF) + (c and 0xFF)
            assertTrue(p.label, lum(p.deep) < lum(p.pale))
        }
    }

    @Test fun theClockDateBatteryDayAndMediaFacesCanBeInflated() {
        listOf(CLOCK_WIDGET, DATE_WIDGET, UnoWidgets.BATTERY, UnoWidgets.PROGRESS, UnoWidgets.MEDIA_PLAYER, UnoWidgets.ANALOG_CLOCK)
            .forEach { assertTrue("$it", WidgetLookRules.eligible(it)) }
        assertFalse(WidgetLookRules.eligible(UnoWidgets.MONTH))
    }

    @Test fun figuresCrowdButTheLastKeepsItsWidth() {
        assertEquals(0f, WidgetLookRules.runWidth(emptyList()), 0f)
        assertEquals(10f, WidgetLookRules.runWidth(listOf(10f)), 1e-4f)
        // Two figures overlap by a tenth of the first.
        assertEquals(19f, WidgetLookRules.runWidth(listOf(10f, 10f)), 1e-4f)
    }

    @Test fun figureSizesAreRoundedSoANudgedWidgetKeepsItsPictures() {
        assertEquals(0, WidgetLookRules.glyphEm(200) % 16)
        assertEquals(WidgetLookRules.glyphEm(200), WidgetLookRules.glyphEm(203))
        assertTrue(WidgetLookRules.glyphEm(0) > 0)
        assertTrue(WidgetLookRules.glyphEm(Int.MAX_VALUE) <= 2304)
    }

    @Test fun aBatteryFlattensALittleAsItRunsDown() {
        assertEquals(1f, WidgetLookRules.squash(100), 0f)
        assertEquals(WidgetLookRules.MIN_SQUASH, WidgetLookRules.squash(0), 0f)
        assertEquals(WidgetLookRules.MIN_SQUASH, WidgetLookRules.squash(-1), 0f)
        assertTrue(WidgetLookRules.squash(30) < WidgetLookRules.squash(70))
    }

    @Test fun squooshedFiguresShareTheSpaceAndStretchToFillIt() {
        // Every figure gets the same cell, a colon half of one; other letterings keep each figure's own width.
        assertEquals(listOf(10f, 5f, 10f), WidgetLookRules.cells("1:0", listOf(4f, 3f, 12f), 10f, InflatedLettering.SQUOOSHED))
        assertEquals(listOf(4f, 3f, 12f), WidgetLookRules.cells("1:0", listOf(4f, 3f, 12f), 10f, InflatedLettering.CLASSIC))
        // Classic keeps the figures' proportions; squooshed fills more of a tall box, but never past MAX_SQUOOSH.
        val (cx, cy) = WidgetLookRules.fit(100f, 50f, 100f, 200f, InflatedLettering.CLASSIC)
        assertEquals(cx, cy, 0f)
        val (sx, sy) = WidgetLookRules.fit(100f, 50f, 100f, 200f, InflatedLettering.SQUOOSHED)
        assertEquals(1f, sx, 1e-4f); assertEquals(WidgetLookRules.MAX_SQUOOSH, sy / sx, 1e-4f)
        // Squished figures are pressed closer than classic ones.
        assertTrue(WidgetLookRules.tracking(InflatedLettering.SQUISH) < WidgetLookRules.tracking(InflatedLettering.CLASSIC))
        assertEquals(InflatedLettering.WOBBLE, WidgetLookRules.parseLettering("WOBBLE")); assertNull(WidgetLookRules.parseLettering("WAVY"))
    }

    @Test fun aSquishedFigureBulgesAtItsMiddleAndMostTowardItsNeighbours() {
        val n = WidgetLookRules.MESH + 1
        fun x(mesh: FloatArray, row: Int, col: Int) = mesh[(row * n + col) * 2]
        fun y(mesh: FloatArray, row: Int, col: Int) = mesh[(row * n + col) * 2 + 1]
        val m = WidgetLookRules.MESH; val mid = m / 2
        val pressed = WidgetLookRules.squishMesh(hasLeft = true, hasRight = true)
        val end = WidgetLookRules.squishMesh(hasLeft = true, hasRight = false)
        // The middle of each side moves out; the corners stay put; the top comes down at the middle.
        assertTrue(x(pressed, mid, 0) < 0f); assertTrue(x(pressed, mid, m) > 1f)
        assertEquals(0f, x(pressed, 0, 0), 1e-5f); assertEquals(0f, y(pressed, 0, 0), 1e-5f)
        assertTrue(y(pressed, 0, mid) > 0f)
        // A free side bulges less than one pressed against a neighbour.
        assertTrue(x(end, mid, m) < x(pressed, mid, m))
    }

    @Test fun wobbleIsSteadyForAFigureInAPlace() {
        assertEquals(WidgetLookRules.wobble(2, '7'), WidgetLookRules.wobble(2, '7'))
        val tilts = (0..3).map { WidgetLookRules.wobble(it, '1').first }.toSet()
        assertTrue(tilts.size > 1)
        (0..20).forEach { i -> "0123456789:%".forEach { c -> val (t, r) = WidgetLookRules.wobble(i, c); assertTrue(kotlin.math.abs(t) <= 9f && kotlin.math.abs(r) <= .03f) } }
    }

    @Test fun anInflatedWidgetSitsOnItsPlateUnlessItChoseATile() {
        assertNull(WidgetLookRules.tile(null, glassAvailable = true))
        WidgetStyle.entries.forEach { assertEquals(it, WidgetLookRules.tile(it, glassAvailable = true)) }
        assertEquals("glass off everywhere", WidgetStyle.CARD, WidgetLookRules.tile(WidgetStyle.GLASS, glassAvailable = false))
        assertEquals(WidgetStyle.NONE, WidgetLookRules.tile(WidgetStyle.NONE, glassAvailable = false))
        assertEquals("below Android 13", WidgetStyle.GLASS, WidgetLookRules.tile(WidgetStyle.HYPER, glassAvailable = true, hyperAvailable = false))
        assertTrue(SettingsBackup.exportable(SettingsBackup.APPEARANCE, WidgetLookRules.TILE + 12))
    }
}
