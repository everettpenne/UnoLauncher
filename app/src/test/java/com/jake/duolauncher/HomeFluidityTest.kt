package com.jake.duolauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules behind Home's resize and rearranging feel: pushing things aside, the nearest size that fits, the frame's pull and the reflow pace. */
class HomeFluidityTest {
    private fun large(slot: Int, column: Int, row: Int, spanX: Int, spanY: Int, page: Int = 0) =
        WidgetPlacement(slot, FOLDER_WIDGET, page, column, row, spanX, spanY)
    private fun layout(vararg widgets: WidgetPlacement, slots: List<String?> = emptyList()) =
        HomeLayout(slots, List(4) { null }, widgetPlacements = widgets.toList())

    @Test fun aGrowingFolderPushesTheOneInItsWayAside() {
        // A 2 x 2 at the left and a 1 x 3 beside it in column 2: widening the first to three columns moves the second rather than refusing.
        val home = layout(large(1, 0, 0, 2, 2), large(2, 2, 0, 1, 3))
        val (next, w, h) = HomeResizeRules.reframeNearest(home, 1, 3, 2, 2, 2)!!
        assertEquals(3 to 2, w to h)
        assertEquals(large(1, 0, 0, 3, 2), next.placement(1))
        val pushed = next.placement(2)!!
        assertEquals(1 to 3, pushed.spanX to pushed.spanY)
        // To the nearest place it fits: the next column over, where it was otherwise.
        assertEquals(3 to 0, pushed.column to pushed.row)
    }

    @Test fun iconsUnderAPushedFolderStepAside() {
        // Column 3 holds icons in rows 0 to 2: the pushed folder lands there and they move on, none is lost.
        val icons = MutableList<String?>(16) { null }.apply { this[3] = "a"; this[7] = "b"; this[11] = "c" }
        val home = layout(large(1, 0, 0, 2, 2), large(2, 2, 0, 1, 3), slots = icons)
        val (next, _, _) = HomeResizeRules.reframeNearest(home, 1, 3, 2, 2, 2)!!
        listOf("a", "b", "c").forEach { assertTrue(it in next.slots) }
        val covered = next.widgetPlacements.flatMap { it.coveredIndices() }.toSet()
        listOf("a", "b", "c").forEach { assertFalse(next.slots.indexOf(it) in covered) }
    }

    @Test fun aSizeThatCannotBeHadFallsBackToTheNearestThatCan() {
        // Four columns wide would need the grid's whole width at column 1: asked 4 x 3 from 2 x 2, it still grows down to 3 rows.
        val home = layout(large(1, 1, 0, 2, 2))
        val (next, w, h) = HomeResizeRules.reframeNearest(home, 1, 4, 3, 2, 2)!!
        assertEquals(3 to 3, w to h)
        assertEquals(large(1, 1, 0, 3, 3), next.placement(1))
    }

    @Test fun noRoomAnywhereKeepsTheSizeItHad() {
        val home = layout(large(1, 0, 0, 2, 2))
        val kept = HomeResizeRules.reframeNearest(home, 1, 2, 2, 2, 2)
        assertNotNull(kept)
        assertEquals(home, kept!!.first)
        // A large folder never becomes one cell this way (that is a folder again, see shrinkLargeFolder).
        assertNull(HomeResizeRules.reframeNearest(home, 1, 1, 1, 1, 1))
    }

    @Test fun onlyTheAllowedSizesAreTried() {
        val home = layout(WidgetPlacement(1, CLOCK_WIDGET, 0, 0, 0, 2, 2))
        val result = HomeResizeRules.reframeNearest(home, 1, 4, 4, 2, 2, allowed = { w, h -> w == 4 && h == 2 })!!
        assertEquals(4 to 2, result.second to result.third)
    }

    @Test fun placePushingLeavesAClearPlacementAlone() {
        val home = layout(large(1, 0, 0, 2, 2))
        assertEquals(placeWidget(home, large(1, 0, 0, 2, 3)), HomeResizeRules.placePushing(home, large(1, 0, 0, 2, 3)))
    }

    @Test fun theFrameFollowsTheFingerAndIsContinuousWhereTheSizeSteps() {
        val pitch = 100f
        assertEquals(30f, HomeResizeRules.give(30f, pitch), 0f)
        assertEquals(-45f, HomeResizeRules.give(-45f, pitch), 0f)
        // At the step: half a cell past the old size is half a cell short of the new one, the same place on screen.
        assertEquals(50f, HomeResizeRules.give(50f, pitch), 0f)
        assertEquals(100f + HomeResizeRules.give(-50f, pitch), 0f + HomeResizeRules.give(50f, pitch), 0f)
    }

    @Test fun pastWhatTheSizeCanFollowTheFrameGivesLessAndNeverACellMore() {
        val pitch = 100f
        val a = HomeResizeRules.give(80f, pitch); val b = HomeResizeRules.give(200f, pitch); val c = HomeResizeRules.give(5000f, pitch)
        assertTrue(a in 50f..80f && b > a && c > b && c < pitch)
        assertEquals(-b, HomeResizeRules.give(-200f, pitch), 0.001f)
        assertEquals(0f, HomeResizeRules.give(40f, 0f), 0f)
    }

    @Test fun iconsMakeRoomOnlyOnceTheFingerSlows() {
        val density = 2.625f
        // 10 dp in 40 ms is a finger going past; 4 dp is one looking for its place.
        assertFalse(ReflowPace.slow(10f * density, 40, density))
        assertTrue(ReflowPace.slow(4f * density, 40, density))
        assertTrue(ReflowPace.slow(0f, 40, density))
        assertFalse(ReflowPace.slow(0f, 0, density))
    }
}
