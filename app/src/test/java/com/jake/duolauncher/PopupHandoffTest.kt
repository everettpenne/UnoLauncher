package com.jake.duolauncher

import com.jake.duolauncher.island.IncomingCallSurface
import com.jake.duolauncher.island.IslandNarration
import com.jake.duolauncher.island.IslandSpeech
import com.jake.duolauncher.island.PopupHandoff
import com.jake.duolauncher.island.PopupHandoff.Action
import com.jake.duolauncher.island.PopupHandoff.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The island in place of Android's pop-ups: when Uno turns them off, when it puts them back, and ringing calls. */
class PopupHandoffTest {
    @Test fun wantedOnlyWhenTheIslandCanShowEverywhere() {
        assertTrue(PopupHandoff.wanted(option = true, peekOn = true, listenerConnected = true, islandEverywhere = true, overlayShowing = true))
        assertFalse(PopupHandoff.wanted(option = false, peekOn = true, listenerConnected = true, islandEverywhere = true, overlayShowing = true))
        assertFalse(PopupHandoff.wanted(option = true, peekOn = false, listenerConnected = true, islandEverywhere = true, overlayShowing = true))
        assertFalse(PopupHandoff.wanted(option = true, peekOn = true, listenerConnected = false, islandEverywhere = true, overlayShowing = true))
        // Island on Home only: in another app a notification would sound with nothing on screen.
        assertFalse(PopupHandoff.wanted(option = true, peekOn = true, listenerConnected = true, islandEverywhere = false, overlayShowing = true))
        assertFalse(PopupHandoff.wanted(option = true, peekOn = true, listenerConnected = true, islandEverywhere = true, overlayShowing = false))
        assertFalse(PopupHandoff.wanted(option = true, peekOn = true, listenerConnected = true, islandEverywhere = true, overlayShowing = true, homeReady = false))
    }

    @Test fun turnsOffWhenWantedAndOn() = assertEquals(Action.TURN_OFF, PopupHandoff.next(wanted = true, popupsOn = true, turnedOffByUno = false))

    @Test fun putsBackWhatItTurnedOff() = assertEquals(Action.TURN_ON, PopupHandoff.next(wanted = false, popupsOn = false, turnedOffByUno = true))

    @Test fun leavesAlonePopupsThePersonTurnedOff() =
        assertEquals(Action.NONE, PopupHandoff.next(wanted = false, popupsOn = false, turnedOffByUno = false))

    @Test fun nothingToDoWhenAlreadyRight() {
        assertEquals(Action.NONE, PopupHandoff.next(wanted = true, popupsOn = false, turnedOffByUno = true))
        assertEquals(Action.NONE, PopupHandoff.next(wanted = false, popupsOn = true, turnedOffByUno = false))
    }

    @Test fun statusNamesTheFirstThingMissing() {
        assertEquals(Status.NEEDS_GRANT, PopupHandoff.status(granted = false, listenerConnected = false, islandEverywhere = false, overlayShowing = false))
        assertEquals(Status.NEEDS_ACCESS, PopupHandoff.status(granted = true, listenerConnected = false, islandEverywhere = false, overlayShowing = false))
        assertEquals(Status.NEEDS_EVERYWHERE, PopupHandoff.status(granted = true, listenerConnected = true, islandEverywhere = false, overlayShowing = false))
        assertEquals(Status.NEEDS_ISLAND_SHOWING, PopupHandoff.status(granted = true, listenerConnected = true, islandEverywhere = true, overlayShowing = false))
        assertEquals(Status.ACTIVE, PopupHandoff.status(granted = true, listenerConnected = true, islandEverywhere = true, overlayShowing = true))
    }

    @Test fun grantCommandNamesThePackage() =
        assertEquals("adb shell pm grant com.jake.duolauncher android.permission.WRITE_SECURE_SETTINGS",
            PopupHandoff.GRANT_COMMAND.format("com.jake.duolauncher"))

    @Test fun ringingFromTheCallStyle() {
        assertTrue(CallLogic.ringing(CallLogic.CALL_TYPE_INCOMING, hasAnswer = false, hasFullScreen = false))
        assertTrue(CallLogic.ringing(CallLogic.CALL_TYPE_SCREENING, hasAnswer = false, hasFullScreen = false))
        assertFalse(CallLogic.ringing(2, hasAnswer = true, hasFullScreen = true))
    }

    @Test fun ringingWithoutTheCallStyle() {
        assertTrue(CallLogic.ringing(0, hasAnswer = true, hasFullScreen = false))
        assertTrue(CallLogic.ringing(0, hasAnswer = false, hasFullScreen = true))
        assertFalse(CallLogic.ringing(0, hasAnswer = false, hasFullScreen = false))
    }

    @Test fun aCallGoesToTheIslandOnlyWhereItCanBeSeen() {
        assertEquals(IncomingCallSurface.Where.ISLAND, IncomingCallSurface.where(islandCovered = false, islandShowing = true))
        assertEquals(IncomingCallSurface.Where.CALL_SCREEN, IncomingCallSurface.where(islandCovered = true, islandShowing = true))
        assertEquals(IncomingCallSurface.Where.CALL_SCREEN, IncomingCallSurface.where(islandCovered = false, islandShowing = false))
    }

    @Test fun aRingingCallIsCalledIncoming() {
        assertEquals("Incoming call", IslandNarration.label(cardShown = false, callActive = true, navigating = false, ringing = false,
            timerActive = false, stopwatchRunning = false, mediaShown = false, liveUpdate = false, callRinging = true))
        assertEquals("You're on a call", IslandNarration.label(cardShown = false, callActive = true, navigating = false, ringing = false,
            timerActive = false, stopwatchRunning = false, mediaShown = false, liveUpdate = false, callRinging = false))
        assertEquals("Dynamic island, incoming call", IslandSpeech.describe(null, false, true, false, false, false, callRinging = true))
    }

    @Test fun answerAndDeclineByTitleForPhoneAppsWithoutTheCallStyle() {
        assertEquals(1, CallLogic.answerIndex(listOf("Decline", "Answer")))
        assertEquals(0, CallLogic.declineIndex(listOf("Decline", "Answer")))
        assertEquals(null, CallLogic.answerIndex(listOf("Mute", "Speaker")))
    }

    @Test fun anAlarmOpensItsScreenOnlyWhenNothingElseWould() {
        assertTrue(PopupHandoff.opensFullScreen(hasFullScreen = true, isCall = false, ownApp = false, firstPost = true, handedOff = true, locked = false))
        // Android opens it itself over the lock screen, and with pop-ups on.
        assertFalse(PopupHandoff.opensFullScreen(hasFullScreen = true, isCall = false, ownApp = false, firstPost = true, handedOff = true, locked = true))
        assertFalse(PopupHandoff.opensFullScreen(hasFullScreen = true, isCall = false, ownApp = false, firstPost = true, handedOff = false, locked = false))
        // A call has the island's card; an update doesn't reopen it.
        assertFalse(PopupHandoff.opensFullScreen(hasFullScreen = true, isCall = true, ownApp = false, firstPost = true, handedOff = true, locked = false))
        assertFalse(PopupHandoff.opensFullScreen(hasFullScreen = true, isCall = false, ownApp = false, firstPost = false, handedOff = true, locked = false))
        assertFalse(PopupHandoff.opensFullScreen(hasFullScreen = false, isCall = false, ownApp = false, firstPost = true, handedOff = true, locked = false))
    }
}
