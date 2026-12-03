package com.jake.duolauncher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.jake.duolauncher.folders.FolderEntry
import com.jake.duolauncher.folders.LargeFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Arranging Home: a drag that cannot ping-pong two icons, and resizing folders and widgets by the corner. */
class HomeArrangeTest {
    private fun cell(index: Int, left: Float) = DragRegion(DropTarget.Home(index), Rect(left, 0f, left + 100f, 120f), null, 0)
    private val a = cell(4, 0f)
    private val b = cell(5, 100f)

    @Test fun aFingerOnTheLineBetweenTwoCellsKeepsTheCellItWasOver() {
        // Just over the line into b, but within the margin of a: still a.
        assertSame(a, DragHysteresis.keep(a, b, Offset(110f, 60f)))
        // Well inside b: b.
        assertSame(b, DragHysteresis.keep(a, b, Offset(150f, 60f)))
        // And back again the same way: the answer does not flick with each small movement.
        assertSame(b, DragHysteresis.keep(b, a, Offset(92f, 60f)))
    }

    @Test fun onlyHomeCellsAreSticky() {
        val dock = DragRegion(DropTarget.Dock(0), Rect(100f, 0f, 200f, 120f), null, null)
        assertSame(dock, DragHysteresis.keep(a, dock, Offset(105f, 60f)))
        val remove = DragRegion(DropTarget.Remove, Rect(100f, 0f, 200f, 120f), null, null)
        assertSame(remove, DragHysteresis.keep(a, remove, Offset(105f, 60f)))
        assertSame(b, DragHysteresis.keep(null, b, Offset(105f, 60f)))
        assertNull(DragHysteresis.keep(a, null, Offset(105f, 60f)))
    }

    @Test fun theMiddleOfAnAppIsHardToEnterAndHardToLeave() {
        val occupied = DragRegion(DropTarget.Home(3), Rect(0f, 0f, 100f, 120f), "b", 0)
        val source = DragRegion(DropTarget.Home(1), Rect(200f, 0f, 300f, 120f), "a", 0)
        // 35 % out from the middle: not yet a folder when coming in...
        assertNull(folderDropTarget(occupied, Offset(85f, 60f), source, { false }))
        // ...but still one once it is (so a finger resting on that line does not flick the app away and back).
        assertEquals("b", folderDropTarget(occupied, Offset(85f, 60f), source, { false }, held = "b"))
        assertEquals("b", folderDropTarget(occupied, Offset(70f, 60f), source, { false }))
        assertNull(folderDropTarget(occupied, Offset(95f, 60f), source, { false }, held = "b"))
    }

    @Test fun theSameFingerGivesTheSameArrangement() {
        val layout = HomeLayout(listOf("a", "b", null, null), List(4) { null }, widgetPlacements = emptyList())
        assertEquals(dropApp(layout, "a", DropTarget.Home(1)), dropApp(layout, "a", DropTarget.Home(1)))
    }

    private val fid = "folder:" + java.util.UUID(0, 9)
    private val folder = FolderEntry(fid, "Work", listOf("m", "n", "o", "p", "q"))
    private fun home(vararg cells: String?) = HomeLayout(cells.toList(), List(4) { null }, widgetPlacements = emptyList(), folders = listOf(folder))

    @Test fun aFolderGrowsIntoALargeFolderFromItsOwnCell() {
        val layout = home(null, null, null, null, null, null, null, null, fid, "x")
        val grown = HomeResizeRules.enlargeFolder(layout, fid, 7, 2, 2)
        val placement = grown.placement(7)!!
        assertEquals(FOLDER_WIDGET, placement.id)
        assertEquals(listOf(0, 2, 0, 2, 2), listOf(placement.page, placement.row, placement.column, placement.spanX, placement.spanY))
        assertNull(grown.folder(fid))
        assertTrue(fid !in grown.slots)
        // The app that was in the way stepped aside rather than vanishing.
        assertTrue("x" in grown.slots)
    }

    @Test fun aFolderCannotGrowPastTheGridOrToOneCell() {
        val layout = home(null, null, null, fid)
        assertEquals(layout, HomeResizeRules.enlargeFolder(layout, fid, 7, 2, 2))
        assertEquals(layout, HomeResizeRules.enlargeFolder(layout, fid, 7, 1, 1))
        assertEquals(layout, HomeResizeRules.enlargeFolder(layout, "folder:none", 7, 2, 2))
    }

    @Test fun largeAndBackKeepsTheAppsAndTheirOrder() {
        val layout = home(null, null, null, null, fid)
        val grown = HomeResizeRules.enlargeFolder(layout, fid, 3, 4, 2)
        val large: LargeFolder = HomeResizeRules.asLarge(folder)
        val back = HomeResizeRules.shrinkLargeFolder(grown, 3, HomeResizeRules.asFolder(fid, large))
        assertEquals(folder, back.folder(fid))
        assertEquals(4, back.slots.indexOf(fid))
        assertNull(back.placement(3))
    }

    @Test fun aShrunkFolderTakesItsAppsOffHomeButNotOutOfOtherFolders() {
        val other = FolderEntry("folder:" + java.util.UUID(0, 3), "Other", listOf("n", "z"))
        val layout = HomeLayout(listOf("m", null, null, null), List(4) { null }, folders = listOf(other),
            widgetPlacements = listOf(WidgetPlacement(5, FOLDER_WIDGET, 0, 0, 2, 2, 2)))
        val back = HomeResizeRules.shrinkLargeFolder(layout, 5, FolderEntry(fid, "Work", listOf("m", "n", "o")))
        assertEquals(listOf("m", "o"), back.folder(fid)!!.appIds)
        assertEquals(listOf("n", "z"), back.folder(other.id)!!.appIds)
        assertTrue("m" !in back.slots)
        assertEquals(8, back.slots.indexOf(fid))
        // Fewer than two apps left to make a folder: it stays large.
        assertEquals(layout, HomeResizeRules.shrinkLargeFolder(layout, 5, FolderEntry(fid, "Work", listOf("n", "o"))))
    }

    @Test fun theCornerSnapsToWholeCellsAndRowLines() {
        assertEquals(3, HomeResizeRules.spanAcross(2, 0, 60f, 100f))
        assertEquals(2, HomeResizeRules.spanAcross(2, 0, 40f, 100f))
        assertEquals(4, HomeResizeRules.spanAcross(2, 0, 900f, 100f))
        assertEquals(2, HomeResizeRules.spanAcross(2, 2, 900f, 100f))
        assertEquals(1, HomeResizeRules.spanAcross(2, 0, -400f, 100f))
        // Rows of different heights: the widget band's half rows are 80, the app rows 110.
        val top = { row: Int -> if (row <= 2) row * 80f else 160f + (row - 2) * 110f }
        assertEquals(3, HomeResizeRules.spanDown(2, 0, 100f, top))
        assertEquals(2, HomeResizeRules.spanDown(2, 0, 30f, top))
        assertEquals(1, HomeResizeRules.spanDown(2, 0, -500f, top))
        assertEquals(GRID_ROWS, HomeResizeRules.spanDown(2, 0, 5000f, top))
    }

    @Test fun aHeldCellOnAnotherPageNoLongerCounts() {
        val here = DragRegion(DropTarget.Home(4), Rect(0f, 0f, 100f, 120f), null, 0)
        val there = DragRegion(DropTarget.Home(32), Rect(0f, 0f, 100f, 120f), null, 1)
        // The page turned under the finger: the cell found on the new page answers, even at the same spot.
        assertSame(there, DragHysteresis.keep(here, there, Offset(50f, 60f)))
    }

    @Test fun aFolderTooBigForALargeFolderStaysAFolder() {
        val many = FolderEntry(fid, "Work", (1..30).map { "app$it" })
        val layout = HomeLayout(listOf(fid), List(4) { null }, folders = listOf(many))
        assertEquals(layout, HomeResizeRules.enlargeFolder(layout, fid, 3, 2, 2))
        val long = FolderEntry(fid, "A folder with a very long name indeed", listOf("m", "n"))
        assertEquals(false, HomeResizeRules.fitsLarge(long))
    }

    @Test fun ungroupingPutsTheAppsBackFromTheFoldersCellOn() {
        val layout = home(null, "x", fid, null, null, null)
        val out = HomeResizeRules.ungroupFolder(layout, fid)
        assertNull(out.folder(fid))
        assertEquals(listOf(null, "x", "m", "n", "o", "p", "q"), out.slots.take(7))
    }

    @Test fun ungroupingSkipsWidgetsAndWrapsToTheStartOfThePage() {
        // The folder is in the last row's first cell (24); the row above (20 to 23) is a widget.
        val widget = WidgetPlacement(1, CLOCK_WIDGET, 0, 0, 5, 4, 1)
        val layout = HomeLayout(List(24) { null } + listOf(fid), List(4) { null }, widgetPlacements = listOf(widget), folders = listOf(folder))
        val out = HomeResizeRules.ungroupFolder(layout, fid)
        assertEquals(listOf("m", "n", "o", "p"), (24..27).map { out.slotAt(it) })
        // The page's end reached, the last app goes back to its start, not under the widget.
        assertEquals("q", out.slotAt(0))
        assertTrue((20..23).all { out.slotAt(it) == null })
    }

    @Test fun removingAFolderLeavesItsAppsOffHome() {
        val out = HomeResizeRules.removeFolder(home(fid, "x"), fid)
        assertNull(out.folder(fid))
        assertEquals(listOf(null, "x"), out.slots.take(2))
        assertTrue(listOf("m", "n").none { it in out.slots })
    }

    @Test fun ungroupingALargeFolderTakesItsCorner() {
        val layout = HomeLayout(listOf("x"), List(4) { null }, widgetPlacements = listOf(WidgetPlacement(5, FOLDER_WIDGET, 0, 1, 2, 2, 2)))
        val out = HomeResizeRules.ungroupLargeFolder(layout, 5, listOf("a", "b", "x"))
        assertNull(out.placement(5))
        assertEquals("a", out.slotAt(9)); assertEquals("b", out.slotAt(10))
        assertEquals(1, out.slots.count { it == "x" })
    }

    @Test fun aResizeHoldsItsSizeUntilTheFingerIsClearlyPastTheLine() {
        // On the halfway line, and a little either side of it, the size held stays: no flicking between two sizes.
        assertEquals(2, HomeResizeRules.steady(2, 2.5f, 1, 4))
        assertEquals(2, HomeResizeRules.steady(2, 2.6f, 1, 4))
        assertEquals(3, HomeResizeRules.steady(3, 2.4f, 1, 4))
        // Clearly past it, the size steps, and coming back takes the same margin the other way.
        assertEquals(3, HomeResizeRules.steady(2, 2.7f, 1, 4))
        assertEquals(2, HomeResizeRules.steady(3, 2.3f, 1, 4))
        // More than one cell at once, and the grid's limits.
        assertEquals(4, HomeResizeRules.steady(2, 9f, 1, 4))
        assertEquals(1, HomeResizeRules.steady(2, -3f, 1, 4))
    }

    @Test fun theHeightAskedForIsReadBetweenRowLinesOfDifferentHeights() {
        val tops = floatArrayOf(0f, 100f, 250f, 300f, 400f, 500f, 600f, 700f, 800f, 900f, 1000f, 1100f, 1200f, 1300f)
        val rowTop = { row: Int -> tops[row.coerceIn(0, tops.lastIndex)] }
        assertEquals(1f, HomeResizeRules.exactDown(1, 0, 0f, rowTop), .001f)
        assertEquals(1.5f, HomeResizeRules.exactDown(1, 0, 75f, rowTop), .001f)   // halfway down the second row, which is 150 tall
        assertEquals(2f, HomeResizeRules.exactDown(1, 0, 150f, rowTop), .001f)
        assertEquals(0f, HomeResizeRules.exactDown(1, 0, -500f, rowTop), .001f)
        assertEquals(2.5f, HomeResizeRules.exactAcross(2, 50f, 100f), .001f)
    }

    @Test fun anAppMovedInAFolderTakesThePlaceItIsHeldOver() {
        val apps = listOf("a", "b", "c", "d")
        // Forwards: it takes c's place, and b and c step back one.
        assertEquals(listOf("b", "c", "a", "d"), com.jake.duolauncher.folders.FolderPages.moved(apps, "a", 2))
        // Backwards: it takes b's place, and b and c step on one.
        assertEquals(listOf("a", "d", "b", "c"), com.jake.duolauncher.folders.FolderPages.moved(apps, "d", 1))
        assertEquals(apps, com.jake.duolauncher.folders.FolderPages.moved(apps, "b", 1))
        assertEquals(apps, com.jake.duolauncher.folders.FolderPages.moved(apps, "x", 0))
        assertEquals(listOf("b", "c", "d", "a"), com.jake.duolauncher.folders.FolderPages.moved(apps, "a", 99))
    }
}
