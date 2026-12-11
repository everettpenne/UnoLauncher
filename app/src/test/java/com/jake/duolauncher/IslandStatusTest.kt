package com.jake.duolauncher

import com.jake.duolauncher.island.*

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandStatusTest {
    private val player = PlayerSeen("a.player", playing = true, hasTitle = true, hasArt = true)
    private val good = IslandStatusSnapshot(version = "1 (1)", accessGranted = true, listenerConnected = true, mediaDetails = true,
        sessions = listOf(player), sessionsError = null, following = player, islandOn = true, overOtherApps = true, homeOverlay = true,
        serviceEnabled = true, serviceConnected = true, overlayDrawn = true, otherUno = null, activities = 1, activitiesShown = 1, call = false,
        stepAside = true, sideways = false, playerUnchecked = false)
    private fun only(s: IslandStatusSnapshot): String = IslandStatus.findings(s).single()

    @Test fun aWorkingIslandHasNothingToReport() {
        assertEquals("Nothing looks wrong from here.", only(good))
    }

    @Test fun eachBrokenLinkIsNamedOnItsOwn() {
        assertTrue(only(good.copy(mediaDetails = false)).startsWith("Media Details is off"))
        assertTrue(only(good.copy(accessGranted = false, listenerConnected = false)).startsWith("Notification access is off"))
        assertTrue(only(good.copy(listenerConnected = false)).startsWith("Notification access is on but"))
        assertTrue(only(good.copy(overOtherApps = false, homeOverlay = false)).startsWith("Over Other Apps is off"))
        assertTrue(only(good.copy(serviceEnabled = false, serviceConnected = false, overlayDrawn = false)).startsWith("Uno's accessibility service is off"))
        assertTrue(only(good.copy(overlayDrawn = false)).contains("is not drawing the island"))
        assertTrue(only(good.copy(otherUno = "com.jake.duolauncher.dev")).startsWith("Another Uno (com.jake.duolauncher.dev)"))
        assertTrue(only(good.copy(sideways = true)).startsWith("The phone is sideways"))
        assertTrue(only(good.copy(activities = 2, activitiesShown = 1)).contains("stepped aside"))
        assertTrue(only(good.copy(playerUnchecked = true)).contains("unchecked"))
    }

    @Test fun mediaFaultsAreToldApart() {
        assertTrue(only(good.copy(sessions = emptyList(), following = null)).startsWith("Android reports no media player"))
        assertTrue(only(good.copy(following = null)).startsWith("Android reports a player but"))
        assertTrue(only(good.copy(sessions = null, sessionsError = "SecurityException", following = null)).contains("SecurityException"))
        assertTrue(only(good.copy(following = player.copy(packageName = "b.gone"))).contains("no longer lists"))
        assertTrue(only(good.copy(following = player.copy(playing = false))).startsWith("Something is playing but"))
        assertTrue(only(good.copy(sessions = listOf(player.copy(hasArt = false)), following = player.copy(hasArt = false))).startsWith("The player gives no artwork"))
    }

    @Test fun anotherUnosServiceIsFoundInAndroidsList() {
        val both = "com.jake.duolauncher/com.jake.duolauncher.SystemShadeAccessibilityService:com.jake.duolauncher.dev/com.jake.duolauncher.SystemShadeAccessibilityService:org.other/.S"
        assertEquals(true to "com.jake.duolauncher.dev", IslandStatus.services(both, "com.jake.duolauncher"))
        assertEquals(true to "com.jake.duolauncher", IslandStatus.services(both, "com.jake.duolauncher.dev"))
        assertEquals(false to null, IslandStatus.services("org.other/.S", "com.jake.duolauncher"))
        assertEquals(false to null, IslandStatus.services(null, "com.jake.duolauncher"))
    }

    @Test fun theCopiedTextCarriesFindingsValuesAndHistoryButNoTrackName() {
        val text = IslandStatus.text(good.copy(mediaDetails = false), listOf("12:00:01  media none, activities 0, Home in front"))
        assertTrue(text.startsWith("Uno island status\n! Media Details is off"))
        assertTrue("Media Details: Off" in text)
        assertTrue("Island is following: a.player (playing, title, art)" in text)
        assertTrue(text.endsWith("12:00:01  media none, activities 0, Home in front"))
        assertTrue(IslandStatus.text(good, emptyList()).endsWith("none"))
    }

    @Test fun historyLinesSayWhatChangedAndKeepOnlyTheLatest() {
        assertEquals("media playing, activities 2 (1 shown, stepped aside), app in front",
            IslandStatusLog.line(true, IslandStatusLog.media(true, true, true), 2, 1, false, true, false, false))
        assertEquals("listener off, media none, activities 0, call, island not drawn by service, Home in front, sideways",
            IslandStatusLog.line(false, IslandStatusLog.media(false, false, false), 0, 0, true, false, true, true))
        assertEquals("paused, no art", IslandStatusLog.media(true, false, false))
        repeat(60) { IslandStatusLog.add(0L, "line $it") }
        val recent = IslandStatusLog.recent()
        assertEquals(40, recent.size)
        assertTrue(recent.first().endsWith("line 59"))
        assertFalse(recent.any { it.endsWith("line 19") })
        assertNull(IslandStatus.services("", "x").second)
    }
}
