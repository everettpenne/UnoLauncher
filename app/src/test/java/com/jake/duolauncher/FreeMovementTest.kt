package com.jake.duolauncher

import org.junit.Assert.*
import org.junit.Test

/** Free placement on Home, as Pixel moves things: what is dropped goes where it is dropped, and as little else moves as can be. */
class FreeMovementTest {
    private fun layout(vararg apps: Pair<Int, String>, widgets: List<WidgetPlacement> = emptyList()): HomeLayout {
        var l = HomeLayout(slots = emptyList(), dock = List(4) { null }, widgetPlacements = widgets, minPages = 2)
        apps.forEach { (i, id) -> l = l.withSlot(i, id) }
        return l
    }

    @Test fun anIconGoesExactlyWhereItIsDroppedLeavingGaps() {
        val next = dropApp(layout(0 to "a", 1 to "b"), "a", DropTarget.Home(10))
        assertEquals("a", next.slotAt(10)); assertNull(next.slotAt(0)); assertEquals("b", next.slotAt(1))
    }

    @Test fun anIconDroppedOnAWidgetLandsInTheNearestFreeCell() {
        val clock = WidgetPlacement(0, CLOCK_WIDGET, 0, 0, 0, 2, 2) // cells 0, 1, 4, 5
        val next = dropApp(layout(12 to "a", widgets = listOf(clock)), "a", DropTarget.Home(5))
        assertEquals("beside the widget, not refused", "a", next.slotAt(6))
        assertNull(next.slotAt(12))
        assertEquals(listOf(clock), next.widgetPlacements)
    }

    @Test fun onlyTheIconLandedOnMovesAndItGoesToTheNearestEmptyCell() {
        val l = layout(0 to "a", 1 to "b", 2 to "c", 3 to "d", 4 to "e")
        val next = dropApp(l, "e", DropTarget.Home(2))
        assertEquals("e", next.slotAt(2))
        assertEquals("c steps to the empty cell nearest where it was, just below", "c", next.slotAt(6))
        assertEquals(listOf("a", "b", "d"), listOf(0, 1, 3).map { next.slotAt(it) })
    }

    @Test fun nearestEmptyCellPrefersTheClosestThenTheEarliest() {
        val slots = MutableList<String?>(12) { "x" }.apply { this[0] = null; this[11] = null }
        assertEquals(0, nearestEmptyCell(slots, emptySet(), 5))
        assertEquals("the cell an icon is leaving counts as empty", 4, nearestEmptyCell(slots, emptySet(), 5, free = 4))
        assertEquals("a widget's cells never do", 11, nearestEmptyCell(slots, setOf(0), 10))
    }

    @Test fun aWidgetDroppedOverAnotherSettlesInTheNearestRoomNearby() {
        val a = WidgetPlacement(1, CLOCK_WIDGET, 0, 0, 0, 2, 2)
        val b = WidgetPlacement(2, DATE_WIDGET, 0, 2, 2, 2, 2)
        val l = layout(widgets = listOf(a, b))
        // b dropped with its corner on a's: it can't overlap, so it goes just beside a instead of springing back.
        val next = moveWidget(l, 2, homeCellIndex(0, 1))
        val moved = next.placement(2)!!
        assertNotEquals(b, moved)
        assertFalse(overlapsForTest(moved, a))
        assertTrue("within a couple of cells of the drop", (moved.column - 1) * (moved.column - 1) + moved.row * moved.row <= WIDGET_NUDGE)
    }

    @Test fun aWidgetDroppedFarFromAnyRoomStaysWhereItWas() {
        val wide = WidgetPlacement(1, CLOCK_WIDGET, 0, 0, 0, 4, 6)
        val small = WidgetPlacement(2, DATE_WIDGET, 0, 0, 6, 2, 1)
        val l = layout(widgets = listOf(wide, small))
        assertEquals(l, moveWidget(l, 2, homeCellIndex(0, 0)))
    }

    private fun overlapsForTest(a: WidgetPlacement, b: WidgetPlacement) =
        a.column < b.column + b.spanX && b.column < a.column + a.spanX && a.row < b.row + b.spanY && b.row < a.row + a.spanY
}
