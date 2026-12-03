package com.jake.duolauncher

import org.junit.Assert.*
import org.junit.Test

class WidgetStyleRulesTest {
    @Test fun aWidgetFollowsTheDefaultUnlessItChoseItsOwn() {
        assertEquals(WidgetStyle.CARD, WidgetStyleRules.resolve(null, WidgetStyle.CARD, true))
        assertEquals(WidgetStyle.GLASS, WidgetStyleRules.resolve(null, WidgetStyle.GLASS, true))
        assertEquals(WidgetStyle.GLASS, WidgetStyleRules.resolve(WidgetStyle.GLASS, WidgetStyle.CARD, true))
        assertEquals(WidgetStyle.CARD, WidgetStyleRules.resolve(WidgetStyle.CARD, WidgetStyle.GLASS, true))
    }

    @Test fun withGlassOffEverywhereAWidgetIsAlwaysACard() {
        assertEquals(WidgetStyle.CARD, WidgetStyleRules.resolve(WidgetStyle.GLASS, WidgetStyle.GLASS, false))
    }

    @Test fun theStoredKeyAndValueRoundTrip() {
        assertEquals("widgetStyle_7", WidgetStyleRules.key(7))
        assertEquals(WidgetStyle.GLASS, WidgetStyleRules.parse("GLASS"))
        assertNull(WidgetStyleRules.parse("bogus")); assertNull(WidgetStyleRules.parse(null))
    }

    @Test fun theKeyIsAcceptedByTheSettingsBackup() {
        assertTrue(SettingsBackup.exportable(SettingsBackup.APPEARANCE, WidgetStyleRules.key(12)))
        assertTrue(SettingsBackup.exportable(SettingsBackup.APPEARANCE, "widgetStyle"))
    }

    @Test fun hyperGlassIsGlassWhereItCannotBeDrawn() {
        assertEquals(WidgetStyle.HYPER, WidgetStyleRules.resolve(WidgetStyle.HYPER, WidgetStyle.CARD, true))
        assertEquals(WidgetStyle.HYPER, WidgetStyleRules.resolve(null, WidgetStyle.HYPER, true))
        assertEquals("below Android 13", WidgetStyle.GLASS, WidgetStyleRules.resolve(WidgetStyle.HYPER, WidgetStyle.CARD, true, hyperAvailable = false))
        assertEquals("glass off everywhere", WidgetStyle.CARD, WidgetStyleRules.resolve(WidgetStyle.HYPER, WidgetStyle.CARD, false))
        assertEquals(WidgetStyle.HYPER, WidgetStyleRules.parse("HYPER"))
    }

    @Test fun frostedAndNoTileAreAWidgetsOwnChoiceAndNoTileNeedsNoGlass() {
        assertEquals(WidgetStyle.FROSTED, WidgetStyleRules.resolve(WidgetStyle.FROSTED, WidgetStyle.CARD, true))
        assertEquals(WidgetStyle.NONE, WidgetStyleRules.resolve(WidgetStyle.NONE, WidgetStyle.GLASS, true))
        assertEquals("glass off everywhere", WidgetStyle.CARD, WidgetStyleRules.resolve(WidgetStyle.FROSTED, WidgetStyle.CARD, false))
        assertEquals("no tile needs no glass", WidgetStyle.NONE, WidgetStyleRules.resolve(WidgetStyle.NONE, WidgetStyle.CARD, false))
        assertEquals(WidgetStyle.NONE, WidgetStyleRules.parse("NONE"))
        assertEquals(WidgetStyle.FROSTED, WidgetStyleRules.parse("FROSTED"))
        // Each look's tile (Card, Frosted, Hyper) can be the default, and Glass too.
        assertEquals(listOf(WidgetStyle.CARD, WidgetStyle.FROSTED, WidgetStyle.GLASS, WidgetStyle.HYPER), WidgetStyleRules.defaults)
        assertEquals("saved names keep their places", listOf("CARD", "GLASS", "HYPER"), WidgetStyle.entries.take(3).map { it.name })
    }

    @Test fun anAppsWidgetAndTheLockScreenClockHaveNoTileByDefaultButTakeAChosenOne() {
        val clock = com.jake.duolauncher.widgets.UnoWidgets.LOCK_CLOCK
        assertEquals(WidgetStyle.NONE, WidgetStyleRules.defaultFor(42, stacked = false, launcherDefault = WidgetStyle.GLASS))
        assertEquals(WidgetStyle.NONE, WidgetStyleRules.defaultFor(clock, stacked = false, launcherDefault = WidgetStyle.CARD))
        assertEquals("one it chose", WidgetStyle.FROSTED,
            WidgetStyleRules.resolve(WidgetStyle.FROSTED, WidgetStyleRules.defaultFor(42, false, WidgetStyle.GLASS), true))
        assertEquals("the clock's chosen card", WidgetStyle.CARD,
            WidgetStyleRules.resolve(WidgetStyle.CARD, WidgetStyleRules.defaultFor(clock, false, WidgetStyle.GLASS), true))
        assertEquals("no tile needs no glass", WidgetStyle.NONE, WidgetStyleRules.resolve(null, WidgetStyleRules.defaultFor(42, false, WidgetStyle.GLASS), false))
        // Uno's other widgets follow Appearance › Widgets, as before.
        assertEquals(WidgetStyle.HYPER, WidgetStyleRules.defaultFor(CLOCK_WIDGET, stacked = false, launcherDefault = WidgetStyle.HYPER))
        assertEquals(WidgetStyle.CARD, WidgetStyleRules.defaultFor(FOLDER_WIDGET, stacked = false, launcherDefault = WidgetStyle.CARD))
    }

    @Test fun aStackHasOneTileWhateverItsFirstWidget() {
        assertEquals(WidgetStyle.GLASS, WidgetStyleRules.defaultFor(42, stacked = true, launcherDefault = WidgetStyle.GLASS))
        assertEquals(WidgetStyle.FROSTED, WidgetStyleRules.defaultFor(com.jake.duolauncher.widgets.UnoWidgets.LOCK_CLOCK, stacked = true, launcherDefault = WidgetStyle.FROSTED))
    }

    @Test fun onlyAnotherWidgetInTheSlotIsAReplacement() {
        assertTrue(WidgetStyleRules.replaced(CLOCK_WIDGET, DATE_WIDGET))
        assertTrue("an app's widget for one of Uno's", WidgetStyleRules.replaced(CLOCK_WIDGET, 42))
        assertFalse("the same widget set again", WidgetStyleRules.replaced(CLOCK_WIDGET, CLOCK_WIDGET))
        assertFalse("an empty slot", WidgetStyleRules.replaced(null, CLOCK_WIDGET))
        assertFalse(WidgetStyleRules.replaced(EMPTY_WIDGET, CLOCK_WIDGET))
        assertFalse("a removal", WidgetStyleRules.replaced(CLOCK_WIDGET, EMPTY_WIDGET))
        assertFalse("a saved widget reconnected", WidgetStyleRules.replaced(NEEDS_BINDING_WIDGET, 42))
    }
}
