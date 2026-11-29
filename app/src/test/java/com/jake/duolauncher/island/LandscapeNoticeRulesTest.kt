package com.jake.duolauncher.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LandscapeNoticeRulesTest {
    private fun peek(navigation: Boolean = false, quickActions: Boolean = false, kind: LiveKind? = null, charging: Boolean = false) =
        PeekNotification("pkg", "App", "Title", "Text", null, null, 5, navigation = navigation, quickActions = quickActions, kind = kind,
            chargingCard = charging)

    @Test fun sidewaysANotificationDropsFromTheTopInsteadOfOpeningTheIsland() {
        assertTrue(LandscapeNoticeRules.toTopCard(cameraOnSide = true, peek()))
        assertFalse("upright the island shows it", LandscapeNoticeRules.toTopCard(cameraOnSide = false, peek()))
    }

    @Test fun turnByTurnQuickActionsAndActivitiesStayOnTheIsland() {
        assertFalse("a car mount's next turn keeps the island's large card", LandscapeNoticeRules.toTopCard(true, peek(navigation = true)))
        assertFalse(LandscapeNoticeRules.toTopCard(true, peek(quickActions = true)))
        assertFalse(LandscapeNoticeRules.toTopCard(true, peek(charging = true)))
        assertFalse(LandscapeNoticeRules.toTopCard(true, peek(kind = LiveKind.entries.first())))
    }

    @Test fun theCardIsAPhonesWidthNeverASlabAcrossTheScreen() {
        assertEquals(460f, LandscapeNoticeRules.widthDp(915f), .01f)
        assertEquals(328f, LandscapeNoticeRules.widthDp(360f), .01f)
        assertEquals(240f, LandscapeNoticeRules.widthDp(200f), .01f)
    }
}
