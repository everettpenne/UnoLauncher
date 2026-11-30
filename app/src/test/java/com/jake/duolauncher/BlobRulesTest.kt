package com.jake.duolauncher

import com.jake.duolauncher.search.AssistantSession
import com.jake.duolauncher.search.agent.AgentState
import com.jake.duolauncher.widgets.BlobEyes
import com.jake.duolauncher.widgets.BlobMood
import com.jake.duolauncher.widgets.BlobMotion
import com.jake.duolauncher.widgets.BlobPose
import com.jake.duolauncher.widgets.BlobRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlobRulesTest {
    private val idle = AssistantSession.State.Idle
    private fun pose(agent: AgentState? = null, session: AssistantSession.State = idle, streaming: Boolean = false, searching: Boolean = false,
        hour: Int = 14, restMs: Long = 0L, greetedAgoMs: Long? = null) = BlobRules.pose(agent, session, streaming, searching, hour, restMs, greetedAgoMs)

    @Test fun workingItSpinsWithItsEyesShut() {
        assertEquals(BlobPose(BlobMood.THINKING, false), pose(agent = AgentState.Planning("set a timer")))
        assertEquals(BlobPose(BlobMood.THINKING, false), pose(session = AssistantSession.State.Running("why is the sky blue")))
        assertEquals(BlobPose(BlobMood.TALKING, false), pose(session = AssistantSession.State.Running("why is the sky blue"), streaming = true))
    }

    @Test fun turningToYouItStopsAndOpensItsEyes() {
        assertEquals(BlobPose(BlobMood.UNSURE, true), pose(agent = AgentState.Asking("Which alarm?")))
        assertEquals(BlobPose(BlobMood.UNSURE, true), pose(agent = AgentState.Confirming(listOf("Send the message"))))
        assertEquals(BlobPose(BlobMood.HAPPY, true), pose(agent = AgentState.Done("Timer set", canUndo = true)))
        assertEquals(BlobPose(BlobMood.ALARMED, true), pose(agent = AgentState.Failed("No such app")))
        assertEquals(BlobPose(BlobMood.HAPPY, true), pose(session = AssistantSession.State.Ready("q", "An answer", null, 900L)))
        assertEquals(BlobPose(BlobMood.ALARMED, true), pose(session = AssistantSession.State.Failed("q", "The model is not loaded")))
    }

    @Test fun aTaskComesBeforeAnAnswerAndBothBeforeEverythingElse() {
        assertEquals(BlobMood.THINKING, pose(agent = AgentState.Planning("x"), session = AssistantSession.State.Failed("q", "why"), searching = true).mood)
        assertEquals(BlobMood.ALARMED, pose(agent = AgentState.Idle, session = AssistantSession.State.Failed("q", "why"), searching = true, greetedAgoMs = 10).mood)
    }

    @Test fun aTapIsGreetedForAMomentAndAnOpenSearchIsListenedTo() {
        assertEquals(BlobPose(BlobMood.HAPPY, true), pose(greetedAgoMs = 100))
        assertEquals(BlobMood.IDLE, pose(greetedAgoMs = BlobRules.GREETING_MS).mood)
        assertEquals(BlobPose(BlobMood.LISTENING, false), pose(searching = true))
        assertEquals("the greeting first", BlobMood.HAPPY, pose(searching = true, greetedAgoMs = 100).mood)
    }

    @Test fun atRestItLooksAboutNowAndThenAndSleepsAtNight() {
        assertEquals(BlobPose(BlobMood.IDLE, false), pose(restMs = 0))
        assertEquals(BlobPose(BlobMood.IDLE, true), pose(restMs = BlobRules.PEEK_EVERY_MS - 1))
        assertEquals(BlobPose(BlobMood.IDLE, false), pose(restMs = BlobRules.PEEK_EVERY_MS))
        val open = (0 until BlobRules.PEEK_EVERY_MS step 100).count { pose(restMs = it).eyes } * 100L
        assertEquals(BlobRules.PEEK_MS, open)
        assertEquals(BlobMood.SLEEPY, pose(hour = 23).mood); assertEquals(BlobMood.SLEEPY, pose(hour = 3).mood)
        assertEquals(BlobMood.IDLE, pose(hour = 6).mood); assertEquals(BlobMood.IDLE, pose(hour = 22).mood)
    }

    @Test fun everyMoodHasSixOpaqueColoursDarkToLightAndItsOwnLook() {
        BlobMood.entries.forEach { m ->
            assertEquals(6, m.palette.size)
            m.palette.forEach { assertEquals(0xFF, it ushr 24) }
            fun lum(c: Int) = (c shr 16 and 0xFF) * 3 + (c shr 8 and 0xFF) * 6 + (c and 0xFF)
            assertTrue(m.name, m.palette.toList().zipWithNext().all { (a, b) -> lum(a) < lum(b) })
            assertTrue(m.spin in 0f..1f && m.ridges in 0f..1f && m.glow in 0f..1f)
        }
        assertEquals(BlobMood.entries.size, BlobMood.entries.map { it.palette.toList() }.toSet().size)
        assertEquals(BlobEyes.SURPRISED, BlobMood.ALARMED.face); assertEquals(BlobEyes.SLEEPY, BlobMood.SLEEPY.face)
        assertTrue(BlobRules.describe(BlobPose(BlobMood.THINKING, false)).contains("thinking"))
    }

    @Test fun openingItsEyesStopsTheSpinAndSmoothsTheRidgesAndClosingThemBringsBothBack() {
        val m = BlobMotion()
        fun run(pose: BlobPose, seconds: Int) { repeat(seconds * 30) { m.step(1f / 30f, it / 30f, pose) } }
        run(BlobPose(BlobMood.THINKING, false), 3)
        assertEquals(0f, m.eye, .01f); assertEquals(BlobMood.THINKING.spin, m.spin, .02f)
        val tall = m.amp
        run(BlobPose(BlobMood.THINKING, true), 3)
        assertEquals(1f, m.eye, .01f); assertEquals(0f, m.spin, .01f)
        assertTrue("nearly smooth", m.amp < tall * .25f)
        assertEquals(BlobEyes.CURIOUS, m.face)
        val still = m.phase
        run(BlobPose(BlobMood.THINKING, true), 1)
        assertEquals("it has stopped turning", still, m.phase, .01f)
        run(BlobPose(BlobMood.THINKING, false), 3)
        assertEquals(0f, m.eye, .01f); assertEquals(tall, m.amp, .02f)
        // The face it last wore stays while the eyes close, so they do not change shape on the way shut.
        assertEquals(BlobEyes.CURIOUS, m.face)
    }

    @Test fun theColoursDriftFromOneMoodToTheNextAndArrive() {
        val m = BlobMotion()
        m.step(1f / 30f, 0f, BlobPose(BlobMood.IDLE, false))
        val first = m.colours.copyOf()
        m.step(1f / 30f, .03f, BlobPose(BlobMood.ALARMED, false))
        assertFalse("not at once", m.colours.contentEquals(first))
        val red = (BlobMood.ALARMED.palette[3] shr 16 and 0xFF) / 255f
        assertTrue("part way", kotlin.math.abs(m.colours[9] - red) > .2f)
        repeat(150) { m.step(1f / 30f, it / 30f, BlobPose(BlobMood.ALARMED, false)) }
        assertEquals(red, m.colours[9], .01f)
    }

    @Test fun onlyAnAlarmShakesItAndOnlyJoyBouncesIt() {
        val m = BlobMotion()
        repeat(60) { m.step(1f / 30f, it / 30f + .2f, BlobPose(BlobMood.IDLE, false), shake = 1f) }
        assertEquals(0f, m.offsetX, 0f); assertEquals(0f, m.offsetY, 0f)
        repeat(60) { m.step(1f / 30f, it / 30f + .2f, BlobPose(BlobMood.ALARMED, false), shake = 1f) }
        assertTrue(m.offsetX > 0f)
        var lifted = false
        repeat(60) { m.step(1f / 30f, it / 30f + .2f, BlobPose(BlobMood.HAPPY, false)); if (m.offsetY < -.02f) lifted = true }
        assertTrue(lifted)
    }

    @Test fun thePhonesColoursGiveEveryMoodARampDarkToLightAndKeepRedForTrouble() {
        val moods = com.jake.duolauncher.widgets.BlobColours.moods(0xFF3D6EDB.toInt(), 0xFF7A8A6B.toInt(), 0xFFB04FA0.toInt())
        assertEquals(BlobMood.entries.toSet(), moods.keys)
        fun lum(c: Int) = (c shr 16 and 0xFF) * 3 + (c shr 8 and 0xFF) * 6 + (c and 0xFF)
        moods.forEach { (mood, ramp) ->
            assertEquals(6, ramp.size)
            assertTrue(mood.name, ramp.toList().zipWithNext().all { (a, b) -> lum(a) < lum(b) })
            ramp.forEach { assertEquals(0xFF, it ushr 24) }
        }
        assertTrue(moods.getValue(BlobMood.ALARMED).contentEquals(BlobMood.ALARMED.palette))
        fun hue(c: Int) = com.jake.duolauncher.appearance.AccentMath.toHsl(c)[0]
        fun sat(c: Int) = com.jake.duolauncher.appearance.AccentMath.toHsl(c)[1]
        // Resting is the first colour's hue, thinking the third's; waiting is the first nearly drained of colour.
        assertEquals(hue(0xFF3D6EDB.toInt()), hue(moods.getValue(BlobMood.IDLE)[3]), 3f)
        assertEquals(hue(0xFFB04FA0.toInt()), hue(moods.getValue(BlobMood.THINKING)[3]), 3f)
        assertTrue(sat(moods.getValue(BlobMood.UNSURE)[3]) < .2f)
        // A grey seed still gives its mood a colour.
        assertTrue(sat(com.jake.duolauncher.widgets.BlobColours.ramp(0xFF808080.toInt(), floatArrayOf(.1f, .2f, .3f, .5f, .7f, .9f))[3]) >= .35f)
    }

    @Test fun aWallpaperWithOneColourStillGivesThreeAndOneWithNoneGivesNone() {
        assertEquals(null, com.jake.duolauncher.widgets.BlobColours.three(emptyList()))
        val (a, b, c) = com.jake.duolauncher.widgets.BlobColours.three(listOf(0xFF2060C0.toInt()))!!
        fun hue(x: Int) = com.jake.duolauncher.appearance.AccentMath.toHsl(x)[0]
        assertEquals(0xFF2060C0.toInt(), a)
        assertEquals(120f, (hue(b) - hue(a) + 360f) % 360f, 3f); assertEquals(240f, (hue(c) - hue(a) + 360f) % 360f, 3f)
        assertEquals(Triple(1, 2, 3), com.jake.duolauncher.widgets.BlobColours.three(listOf(1, 2, 3, 4)))
        assertEquals(com.jake.duolauncher.widgets.BlobColourSource.OWN, com.jake.duolauncher.widgets.BlobColourSource.of("nonsense"))
        assertEquals(com.jake.duolauncher.widgets.BlobColourSource.MATERIAL, com.jake.duolauncher.widgets.BlobColourSource.of("MATERIAL"))
    }

    @Test fun theQuickSumsAreCloseEnoughForAPictureOfFiveColours() {
        val r = com.jake.duolauncher.widgets.BlobRaster
        var worstSin = 0f; var worstAsin = 0f; var worstAtan = 0f
        for (i in -2000..2000) {
            val x = i / 100f
            worstSin = maxOf(worstSin, kotlin.math.abs(r.tsin(x) - kotlin.math.sin(x)))
            val u = i / 2000f
            worstAsin = maxOf(worstAsin, kotlin.math.abs(r.fastAsin(u) - kotlin.math.asin(u)))
        }
        for (a in 0 until 720) { val y = kotlin.math.sin(a * .00873f); val x = kotlin.math.cos(a * .00873f)
            worstAtan = maxOf(worstAtan, kotlin.math.abs(r.fastAtan2(y, x) - kotlin.math.atan2(y, x))) }
        assertTrue("sin $worstSin", worstSin < .01f); assertTrue("asin $worstAsin", worstAsin < .002f); assertTrue("atan2 $worstAtan", worstAtan < .01f)
    }

    @Test fun thePictureHasABodyInTheMiddleClearCornersAndDarkEyesWhenTheyOpen() {
        val m = BlobMotion(); val raster = com.jake.duolauncher.widgets.BlobRaster(); val n = com.jake.duolauncher.widgets.BlobRaster.SIZE
        repeat(90) { m.step(1f / 30f, it / 30f, BlobPose(BlobMood.IDLE, false)) }
        raster.render(m, 3f)
        fun at(x: Int, y: Int) = raster.pixels[y * n + x]
        assertEquals("clear corner", 0, at(0, 0)); assertEquals(0, at(n - 1, n - 1))
        assertEquals("solid middle", 0xFF, at(n / 2, n / 2) ushr 24)
        val solid = raster.pixels.count { it ushr 24 == 0xFF }
        assertTrue("a body, not a full square: $solid", solid in n * n / 5..n * n * 3 / 4)
        // Only the mood's own colours are used: the picture is dithered, not blended.
        val allowed = (1..5).map { BlobMood.IDLE.palette[it] }.toSet() + 0
        assertTrue(raster.pixels.all { it in allowed })
        val dark = BlobMood.IDLE.palette[0]
        assertEquals("eyes shut: no eye colour", 0, raster.pixels.count { it == dark })
        repeat(90) { m.step(1f / 30f, 3f + it / 30f, BlobPose(BlobMood.IDLE, true)) }
        raster.render(m, 6.5f)
        assertTrue("eyes open", raster.pixels.count { it == dark } >= 12)
    }

    @Test fun itIsRedrawnOnlyAsOftenAsItsPoseNeeds() {
        fun fps(mood: BlobMood, eyes: Boolean = false, settling: Boolean = false) = BlobRules.framesPerSecond(BlobPose(mood, eyes), settling)
        assertEquals(1, fps(BlobMood.SLEEPY)); assertEquals(3, fps(BlobMood.IDLE)); assertTrue(fps(BlobMood.IDLE, eyes = true) <= 4)
        assertEquals(BlobRules.BUSY_FPS, fps(BlobMood.THINKING)); assertEquals(BlobRules.BUSY_FPS, fps(BlobMood.TALKING))
        assertTrue("stopped with its eyes open it needs little", fps(BlobMood.HAPPY, eyes = true) <= 6)
        assertEquals("changing pose is drawn at the busy rate", BlobRules.BUSY_FPS, fps(BlobMood.SLEEPY, settling = true))
        BlobMood.entries.forEach { assertTrue(fps(it) in 1..BlobRules.BUSY_FPS && fps(it, eyes = true) in 1..BlobRules.BUSY_FPS) }
    }

    @Test fun atAFrameASecondItStillTurnsAWholeSecondsWorth() {
        val slow = BlobMotion(); val fast = BlobMotion()
        val pose = BlobPose(BlobMood.IDLE, false)
        slow.step(.01f, 0f, pose); fast.step(.01f, 0f, pose)
        val from = slow.phase
        repeat(3) { slow.step(1f, 1f + it, pose) }
        repeat(90) { fast.step(1f / 30f, 1f + it / 30f, pose) }
        assertEquals(fast.phase - from, slow.phase - from, .05f)
        assertTrue(BlobRules.LONGEST_STEP >= 1f)
    }
}
