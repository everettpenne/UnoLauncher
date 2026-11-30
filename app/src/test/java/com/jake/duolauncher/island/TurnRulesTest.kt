package com.jake.duolauncher.island

import android.view.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TurnRulesTest {
    @Test fun theWayUpIsReadFromTheTilt() {
        assertEquals(Surface.ROTATION_0, TurnRules.held(0, Surface.ROTATION_90))
        assertEquals(Surface.ROTATION_0, TurnRules.held(350, Surface.ROTATION_90))
        assertEquals(Surface.ROTATION_0, TurnRules.held(25, Surface.ROTATION_90))
        // Left side up is the screen turned three quarters; right side up, one quarter.
        assertEquals(Surface.ROTATION_270, TurnRules.held(90, Surface.ROTATION_0))
        assertEquals(Surface.ROTATION_90, TurnRules.held(270, Surface.ROTATION_0))
        assertEquals(Surface.ROTATION_90, TurnRules.held(250, Surface.ROTATION_0))
    }

    @Test fun betweenTwoWaysUpTheLastAnswerStands() {
        assertEquals(Surface.ROTATION_0, TurnRules.held(45, Surface.ROTATION_0))
        assertEquals(Surface.ROTATION_270, TurnRules.held(45, Surface.ROTATION_270))
        assertEquals(Surface.ROTATION_90, TurnRules.held(315, Surface.ROTATION_90))
    }

    @Test fun flatAndUpsideDownChangeNothing() {
        assertEquals(Surface.ROTATION_90, TurnRules.held(-1, Surface.ROTATION_90))
        assertEquals(Surface.ROTATION_0, TurnRules.held(180, Surface.ROTATION_0))
        assertEquals(Surface.ROTATION_270, TurnRules.held(170, Surface.ROTATION_270))
    }

    @Test fun theIslandHidesOnlyForATurnTheScreenWillFollow() {
        assertTrue(TurnRules.hide(Surface.ROTATION_90, Surface.ROTATION_0, autoRotate = true, waitedMs = 0))
        assertFalse(TurnRules.hide(Surface.ROTATION_0, Surface.ROTATION_0, autoRotate = true, waitedMs = 0))
        // Rotation locked: the screen is not going to turn.
        assertFalse(TurnRules.hide(Surface.ROTATION_90, Surface.ROTATION_0, autoRotate = false, waitedMs = 0))
        // An app holding the screen as it is: the island does not wait for ever.
        assertFalse(TurnRules.hide(Surface.ROTATION_90, Surface.ROTATION_0, autoRotate = true, waitedMs = TurnRules.GIVE_UP_MS))
        assertTrue(TurnRules.GIVE_UP_MS in 800L..2500L && TurnRules.RETURN_MS in 200L..800L)
    }
}
