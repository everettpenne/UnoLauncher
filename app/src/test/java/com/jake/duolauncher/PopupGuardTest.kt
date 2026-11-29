package com.jake.duolauncher

import com.jake.duolauncher.island.IncomingCallSurface
import com.jake.duolauncher.island.IslandNarration
import com.jake.duolauncher.island.IslandSpeech
import android.app.Notification
import android.app.NotificationManager
import com.jake.duolauncher.island.PopupChannels
import com.jake.duolauncher.island.PopupGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The island never stacks on Android's own pop-up, the channels offered for handing over, and ringing calls. */
class PopupGuardTest {
    private val high = NotificationManager.IMPORTANCE_HIGH
    private val peek = NotificationManager.Policy.SUPPRESSED_EFFECT_PEEK

    @Test fun androidPopsUpAHighImportanceNotification() = assertTrue(PopupGuard.systemPopsUp(high, 0, headsUpOn = true))

    @Test fun popOnScreenOffLeavesItToTheIsland() =
        assertFalse(PopupGuard.systemPopsUp(NotificationManager.IMPORTANCE_DEFAULT, 0, headsUpOn = true))

    @Test fun doNotDisturbHidingThePeekLeavesItToTheIsland() = assertFalse(PopupGuard.systemPopsUp(high, peek, headsUpOn = true))

    @Test fun anUnreadableRankingCountsAsAPopup() {
        assertTrue(PopupGuard.systemPopsUp(null, null, headsUpOn = true))
        assertTrue(PopupGuard.systemPopsUp(high, null, headsUpOn = true))
    }

    @Test fun nothingPopsUpWithAndroidsPopupsOffEverywhere() = assertFalse(PopupGuard.systemPopsUp(high, 0, headsUpOn = false))

    @Test fun callsAndAlarmsAreNeverOfferedForHandingOver() {
        assertFalse(PopupGuard.handable(Notification.CATEGORY_CALL))
        assertFalse(PopupGuard.handable(Notification.CATEGORY_ALARM))
        assertTrue(PopupGuard.handable(Notification.CATEGORY_MESSAGE))
        assertTrue(PopupGuard.handable(null))
    }

    private fun entry(pkg: String, channel: String = "c", seen: Long = 0L) = PopupChannels.Entry(pkg, channel, "Chats", null, seen)

    @Test fun aChannelThatPopsUpIsListedNewestFirst() {
        val list = PopupChannels.seen(PopupChannels.seen(emptyList(), entry("a"), poppedUp = true, now = 1), entry("b"), poppedUp = true, now = 2)
        assertEquals(listOf("b", "a"), list.map { it.packageName })
        assertEquals(1, PopupChannels.seen(list, entry("a"), poppedUp = true, now = 3).count { it.packageName == "a" })
    }

    @Test fun aChannelLeavesOnceItNoLongerPopsUp() =
        assertEquals(listOf("b"), PopupChannels.seen(listOf(entry("a", seen = 1), entry("b", seen = 1)), entry("a"), poppedUp = false, now = 2).map { it.packageName })

    @Test fun oldChannelsAreForgotten() =
        assertEquals(listOf("b"), PopupChannels.seen(listOf(entry("a", seen = 0)), entry("b"), poppedUp = true, now = PopupChannels.KEEP_MS + 1).map { it.packageName })

    @Test fun theListIsKeptShortAndRoundTrips() {
        var list = emptyList<PopupChannels.Entry>()
        (1..20).forEach { list = PopupChannels.seen(list, entry("p$it"), poppedUp = true, now = it.toLong()) }
        assertEquals(PopupChannels.MAX, list.size)
        val withProfile = list + PopupChannels.Entry("w", "c2", "Work chats", 10L, 5L)
        assertEquals(withProfile, PopupChannels.parse(PopupChannels.serialize(withProfile)))
    }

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

    @Test fun aCallCardOnlyWhereTheIslandIsShowing() {
        assertTrue(IncomingCallSurface.shows(islandCovered = false, islandShowing = true))
        assertFalse(IncomingCallSurface.shows(islandCovered = true, islandShowing = true))
        assertFalse(IncomingCallSurface.shows(islandCovered = false, islandShowing = false))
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

}
