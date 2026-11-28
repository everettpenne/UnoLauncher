package com.jake.duolauncher

import com.jake.duolauncher.widgets.OpenTarget
import com.jake.duolauncher.widgets.UnoWidgets
import com.jake.duolauncher.widgets.WidgetOpen
import org.junit.Assert.*
import org.junit.Test

/** The Pixel-style widget flow: where Add puts a widget, the resize frame's four edges, and what a tap on a widget opens. */
class PixelWidgetFlowTest {
    private fun layout(vararg apps: Pair<Int, String>, widgets: List<WidgetPlacement> = emptyList(), pages: Int = 2): HomeLayout {
        var l = HomeLayout(slots = emptyList(), dock = List(4) { null }, widgetPlacements = widgets, minPages = pages)
        apps.forEach { (i, id) -> l = l.withSlot(i, id) }
        return l
    }

    @Test fun addGoesToEmptySpaceBeforeMovingAnyIcon() {
        // Icons fill the first two rows' left half, so the first empty 2 x 2 is at column 2.
        val l = layout(0 to "a", 1 to "b", GRID_COLUMNS to "c", GRID_COLUMNS + 1 to "d")
        assertEquals(2, firstWidgetSpot(l, 9, listOf(0, 1), 2, 2))
        assertTrue(widgetFitsEmpty(l, 9, 2, 2, 2))
        assertFalse("icons would move", widgetFitsEmpty(l, 9, 0, 2, 2))
    }

    @Test fun aFullPageSendsTheWidgetToTheNextPageNotOverItsIcons() {
        val full = (0 until HOME_CELLS).map { it to "app$it" }.toTypedArray()
        val l = layout(*full)
        assertEquals(homeCellIndex(1, 0), firstWidgetSpot(l, 9, listOf(0, 1), 2, 2))
    }

    @Test fun onlyWithNoEmptyRoomAnywhereDoIconsMoveAside() {
        val full = (0 until HOME_CELLS).map { it to "app$it" }.toTypedArray()
        assertEquals(0, firstWidgetSpot(layout(*full, pages = 1), 9, listOf(0), 2, 2))
    }

    @Test fun aLeadingEdgeMovesTheStartAndKeepsTheOtherEdge() {
        // Two cells wide from column 1; the left edge dragged one cell left: from column 0, three wide.
        assertEquals(0 to 3, dragFrameEdge(1, 2, -1, leading = true, min = 1, max = 4, count = 4))
        // Dragged right past the minimum it stops at the minimum, the right edge still where it was.
        assertEquals(2 to 1, dragFrameEdge(1, 2, 5, leading = true, min = 1, max = 4, count = 4))
        // Never past the grid's start.
        assertEquals(0 to 3, dragFrameEdge(1, 2, -9, leading = true, min = 1, max = 4, count = 4))
    }

    @Test fun aTrailingEdgeGrowsWithinTheGridAndTheWidgetsLimits() {
        assertEquals(1 to 3, dragFrameEdge(1, 2, 1, leading = false, min = 1, max = 4, count = 4))
        assertEquals(1 to 3, dragFrameEdge(1, 2, 9, leading = false, min = 1, max = 4, count = 4))
        assertEquals(1 to 2, dragFrameEdge(1, 2, 9, leading = false, min = 1, max = 2, count = 4))
        assertEquals(1 to 2, dragFrameEdge(1, 3, -5, leading = false, min = 2, max = 4, count = 4))
    }

    @Test fun reframingMovesAndResizesOrLeavesTheLayoutAlone() {
        val w = WidgetPlacement(5, CLOCK_WIDGET, 0, 2, 2, 2, 2)
        val l = layout(widgets = listOf(w))
        val moved = reframeWidget(l, 5, 1, 1, 3, 3)
        assertEquals(WidgetPlacement(5, CLOCK_WIDGET, 0, 1, 1, 3, 3), moved.placement(5))
        assertEquals("off the grid", l, reframeWidget(l, 5, 3, 1, 2, 2))
        val other = WidgetPlacement(6, DATE_WIDGET, 0, 0, 0, 2, 2)
        val both = layout(widgets = listOf(w, other))
        assertEquals("over another widget", both, reframeWidget(both, 5, 1, 1, 3, 3))
    }

    @Test fun aTapOpensWhatTheWidgetIsAbout() {
        assertEquals(OpenTarget.CLOCK, WidgetOpen.target(CLOCK_WIDGET))
        assertEquals(OpenTarget.CLOCK, WidgetOpen.target(UnoWidgets.ANALOG_CLOCK))
        listOf(DATE_WIDGET, UnoWidgets.MONTH, UnoWidgets.PROGRESS, UnoWidgets.GLANCE).forEach { assertEquals(OpenTarget.CALENDAR, WidgetOpen.target(it)) }
        listOf(UnoWidgets.BATTERY, UnoWidgets.LIQUID_BATTERY).forEach { assertEquals(OpenTarget.BATTERY, WidgetOpen.target(it)) }
        // Widgets whose tap does something of their own keep it; ones with nothing to open open Customize.
        listOf(UnoWidgets.COUNTER, UnoWidgets.NOTE, UnoWidgets.CHECKLIST, UnoWidgets.MOON, UnoWidgets.CONSOLE, FOLDER_WIDGET, 42)
            .forEach { assertNull(WidgetOpen.target(it)) }
        assertEquals("Open Clock", WidgetOpen.actionLabel(CLOCK_WIDGET))
        assertEquals("Customize widget", WidgetOpen.actionLabel(UnoWidgets.MOON))
    }
}
