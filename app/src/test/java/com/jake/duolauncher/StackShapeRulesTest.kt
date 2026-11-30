package com.jake.duolauncher

import com.jake.duolauncher.appearance.ShapeMorphs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StackShapeRulesTest {
    private val date = StackRules.unoCode(DATE_WIDGET, 7)      // the Date widget that was at slot 7
    private val members = listOf(date, 42)                     // and an app's widget, id 42

    @Test fun eachWidgetOfAStackKeepsItsShapeUnderAKeyOfItsOwn() {
        assertEquals(3, WidgetShapeRules.stackKey(3, 0, members))
        assertEquals(date, WidgetShapeRules.stackKey(3, 1, members))
        assertEquals(42, WidgetShapeRules.stackKey(3, 2, members))
        // A member's key is below every slot, so it can never be a placed widget's.
        assertTrue(WidgetShapeRules.stackKey(3, 1, members) < 0)
        assertNotEquals(WidgetShapeRules.stackKey(3, 0, members), WidgetShapeRules.stackKey(3, 1, members))
        // A page that is not there falls back to the stack's own.
        assertEquals(3, WidgetShapeRules.stackKey(3, 9, members))
    }

    @Test fun theWidgetOnAPageIsNamedAsShapesKnowWidgets() {
        assertEquals(CLOCK_WIDGET, WidgetShapeRules.stackWidgetId(CLOCK_WIDGET, 0, members))
        assertEquals(DATE_WIDGET, WidgetShapeRules.stackWidgetId(CLOCK_WIDGET, 1, members))
        assertEquals(42, WidgetShapeRules.stackWidgetId(CLOCK_WIDGET, 2, members))
    }

    @Test fun aStackTakesTheShapeOfTheWidgetItShows() {
        fun at(page: Int, own: WidgetShape?, allowed: Boolean = true, square: Boolean = true) =
            WidgetShapeRules.resolveInStack(own, CLOCK_WIDGET, page, members, allowed, square)
        assertEquals(WidgetShape.COOKIE, at(0, WidgetShape.COOKIE))
        assertEquals(WidgetShape.SUNNY, at(1, WidgetShape.SUNNY))
        // An app's widget draws its own background: no shape, so the stack is its rounded square while it shows.
        assertEquals(WidgetShape.DEFAULT, at(2, WidgetShape.SUNNY))
        assertEquals(WidgetShape.DEFAULT, at(0, null))
        // The same limits as a widget on its own: the style must allow shapes, and the stack must be square.
        assertEquals(WidgetShape.DEFAULT, at(0, WidgetShape.COOKIE, allowed = false))
        assertEquals(WidgetShape.DEFAULT, at(1, WidgetShape.SUNNY, square = false))
    }

    @Test fun aWidgetOnItsOwnStillHasNoShapeFromTheOldStackRule() {
        // The slot-level rule (what the hold menu's window follows) is unchanged: a stack there is the rounded square.
        assertEquals(WidgetShape.DEFAULT, WidgetShapeRules.resolve(WidgetShape.COOKIE, CLOCK_WIDGET, stacked = true, shapesAllowed = true))
    }

    @Test fun theRoundedSquaresCornerIsKeptInBounds() {
        assertEquals(17, ShapeMorphs.squareKey(.17f))
        assertEquals(2, ShapeMorphs.squareKey(0f))
        assertEquals(50, ShapeMorphs.squareKey(3f))
        assertEquals(16, ShapeMorphs.squareKey(Float.NaN))
        assertTrue(ShapeMorphs.MIN < 0f && ShapeMorphs.MAX > 1f)
    }
}
