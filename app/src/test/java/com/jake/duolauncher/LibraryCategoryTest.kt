package com.jake.duolauncher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.jake.duolauncher.search.LibraryCategoryRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The App Library's category tiles: their kept order, moving one, which place the finger is over, and landing one on Home. */
class LibraryCategoryTest {
    @Test fun theSavedOrderComesFirstAndNewCategoriesFollow() {
        val natural = listOf("Productivity", "Social", "Maps", "Games")
        assertEquals(listOf("Maps", "Productivity", "Social", "Games"),
            LibraryCategoryRules.order(natural, listOf("Maps", "Gone", "Productivity", "Maps")))
        assertEquals(natural, LibraryCategoryRules.order(natural, emptyList()))
    }

    @Test fun aMovedTileTakesItsNewPlaceAndTheRestCloseUp() {
        val order = listOf("A", "B", "C", "D")
        assertEquals(listOf("C", "A", "B", "D"), LibraryCategoryRules.move(order, "C", 0))
        assertEquals(listOf("B", "C", "D", "A"), LibraryCategoryRules.move(order, "A", 99))
        assertEquals(order, LibraryCategoryRules.move(order, "Z", 1))
    }

    @Test fun theFingerIsOverTheNearestPlace() {
        val places = listOf(Rect(0f, 0f, 100f, 100f), Rect(110f, 0f, 210f, 100f), Rect(0f, 130f, 100f, 230f))
        assertEquals(1, LibraryCategoryRules.slotUnder(Offset(190f, 20f), places))
        assertEquals(2, LibraryCategoryRules.slotUnder(Offset(40f, 300f), places))
        assertNull(LibraryCategoryRules.slotUnder(Offset.Zero, emptyList()))
    }

    @Test fun theOrderIsKeptAsText() {
        val order = listOf("Maps & Navigation", "Social \"&\" Communication")
        assertEquals(order, LibraryCategoryRules.parse(LibraryCategoryRules.serialize(order)))
        assertEquals(emptyList<String>(), LibraryCategoryRules.parse("not json"))
        assertEquals(emptyList<String>(), LibraryCategoryRules.parse(null))
    }

    @Test fun aTileDroppedOnHomeBecomesATwoByTwoLargeFolderThere() {
        val home = HomeLayout(listOf(null, null, null, null, null, "x"), List(4) { null }, widgetPlacements = emptyList())
        // Dropped with its top-left on cell 1 of the first page: the app in its way (cell 5) steps aside.
        val next = HomeResizeRules.placeLargeFolderAt(home, 9, homeCellIndex(0, 1))!!
        assertEquals(WidgetPlacement(9, FOLDER_WIDGET, 0, 1, 0, 2, 2), next.placement(9))
        assertTrue("x" in next.slots)
        assertTrue(next.slots.indexOf("x") !in next.placement(9)!!.coveredIndices())
    }

    @Test fun aTileDroppedAtTheGridsEdgeIsKeptOnTheGrid() {
        val home = HomeLayout(emptyList(), List(4) { null }, widgetPlacements = emptyList())
        val last = homeCellIndex(0, HOME_CELLS - 1)
        val placed = HomeResizeRules.placeLargeFolderAt(home, 3, last)!!.placement(3)!!
        assertEquals(GRID_COLUMNS - 2 to GRID_ROWS - 2, placed.column to placed.row)
    }

    @Test fun aTileDroppedOnAWidgetPushesItOrFindsTheNearestRoom() {
        val clock = WidgetPlacement(1, CLOCK_WIDGET, 0, 0, 0, 2, 2)
        val home = HomeLayout(emptyList(), List(4) { null }, widgetPlacements = listOf(clock))
        val next = HomeResizeRules.placeLargeFolderAt(home, 4, homeCellIndex(0, 0))
        assertNotNull(next)
        val folder = next!!.placement(4)!!
        val moved = next.placement(1)!!
        assertTrue(folder.coveredIndices().intersect(moved.coveredIndices()).isEmpty())
        // A slot already in use is refused.
        assertNull(HomeResizeRules.placeLargeFolderAt(home, 1, homeCellIndex(0, 8)))
    }
}
