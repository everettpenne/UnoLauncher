package com.jake.duolauncher

import com.jake.duolauncher.search.AssistantSession
import com.jake.duolauncher.search.agent.AgentState
import com.jake.duolauncher.widgets.BlobEyes
import com.jake.duolauncher.widgets.BlobMood
import com.jake.duolauncher.widgets.BlobMotion
import com.jake.duolauncher.widgets.BlobNudge
import com.jake.duolauncher.widgets.BlobPose
import com.jake.duolauncher.widgets.BlobRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Test

class BlobRulesTest {
    private val idle = AssistantSession.State.Idle
    private fun pose(agent: AgentState? = null, session: AssistantSession.State = idle, streaming: Boolean = false, searching: Boolean = false,
        restMs: Long = 10_000L, greetedAgoMs: Long? = null, stateAgeMs: Long = 0L, sinceActiveMs: Long = 3_600_000L) =
        BlobRules.pose(agent, session, streaming, searching, restMs, greetedAgoMs, stateAgeMs, sinceActiveMs)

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
        assertTrue("then back to sleep", pose(greetedAgoMs = BlobRules.GREETING_MS).asleep)
        assertEquals(BlobPose(BlobMood.LISTENING, false), pose(searching = true))
        assertEquals("the greeting first", BlobMood.HAPPY, pose(searching = true, greetedAgoMs = 100).mood)
    }

    @Test fun unlessTheAssistantIsInUseItIsAsleep() {
        val p = pose()
        assertTrue(p.asleep); assertFalse(p.eyes); assertEquals(null, p.clip)
        assertEquals("nothing is redrawn while it sleeps", 0, BlobRules.framesPerSecond(p, settling = false))
        assertTrue(BlobRules.describe(p).contains("asleep"))
        // Whatever the hour: sleep is its rest, not a time of day.
        assertTrue(pose(restMs = 5_000L).asleep)
    }

    @Test fun whatItFinishedIsShownForAWhileAndThenItSleeps() {
        val done = AgentState.Done("Timer set", canUndo = true)
        assertEquals(BlobPose(BlobMood.HAPPY, true), pose(agent = done, stateAgeMs = BlobRules.SEEN_MS - 1))
        assertTrue(pose(agent = done, stateAgeMs = BlobRules.SEEN_MS).asleep)
        assertTrue(pose(session = AssistantSession.State.Ready("q", "a", null, 1L), stateAgeMs = BlobRules.SEEN_MS).asleep)
        assertTrue(pose(agent = AgentState.Failed("why"), stateAgeMs = BlobRules.SEEN_MS).asleep)
        // A question it is waiting on keeps it up for as long as it waits; so does work in hand.
        assertEquals(BlobMood.UNSURE, pose(agent = AgentState.Asking("Which?"), stateAgeMs = 3_600_000L).mood)
        assertEquals(BlobMood.THINKING, pose(agent = AgentState.Planning("x"), stateAgeMs = 3_600_000L).mood)
    }

    @Test fun itStaysUpALittleAfterItWasLastInUse() {
        assertEquals(BlobPose(BlobMood.IDLE, false), pose(sinceActiveMs = 0))
        assertEquals(BlobPose(BlobMood.IDLE, false), pose(sinceActiveMs = BlobRules.LINGER_MS - 1))
        assertTrue(pose(sinceActiveMs = BlobRules.LINGER_MS).asleep)
        assertTrue(BlobRules.resting(pose())); assertTrue(BlobRules.resting(pose(sinceActiveMs = 0)))
        assertFalse(BlobRules.resting(pose(searching = true))); assertFalse(BlobRules.resting(pose(greetedAgoMs = 10)))
    }

    @Test fun asleepItBreathesLetsOffZsAndNowAndThenStirs() {
        val cycle = BlobRules.SLEEP_CYCLE_MS
        assertEquals(com.jake.duolauncher.widgets.BlobClip.BREATH, BlobRules.asleep(100).clip)
        assertEquals(.1f, BlobRules.asleep(100).clipT, .001f)
        assertEquals(null, BlobRules.asleep(10_000).clip)
        assertEquals(com.jake.duolauncher.widgets.BlobClip.ZS, BlobRules.asleep(49_000).clip)
        assertEquals(com.jake.duolauncher.widgets.BlobClip.BREATH, BlobRules.asleep(25_000).clip)
        // Every third time round, the second breath is a stir.
        assertEquals(com.jake.duolauncher.widgets.BlobClip.STIR, BlobRules.asleep(2 * cycle + 25_000).clip)
        assertEquals(com.jake.duolauncher.widgets.BlobClip.BREATH, BlobRules.asleep(3 * cycle + 25_000).clip)
        // Mostly it is still: a clip is playing for under a sixth of the time.
        val moving = (0 until 3 * cycle step 200).count { BlobRules.asleep(it).clip != null } * 200L
        assertTrue("moving $moving ms of ${3 * cycle}", moving < 3 * cycle / 6)
        assertTrue(BlobRules.asleep(0).asleep && BlobRules.asleep(-5).asleep)
    }

    @Test fun asleepItIsASmoothStillBallAndWakingBringsItsRidgesBack() {
        val m = BlobMotion()
        fun run(pose: BlobPose, seconds: Int) { repeat(seconds * 15) { m.step(1f / 15f, it / 15f, pose) } }
        run(BlobPose(BlobMood.THINKING, false), 3)
        val tall = m.amp
        run(BlobRules.asleep(10_000), 4)
        assertEquals(1f, m.doze, .02f); assertEquals(0f, m.spin, .01f); assertTrue(m.amp < .01f); assertFalse(m.settling)
        val still = m.phase
        run(BlobRules.asleep(10_000), 2)
        assertEquals(still, m.phase, .001f)
        run(BlobPose(BlobMood.THINKING, false), 3)
        assertEquals(0f, m.doze, .02f); assertEquals(tall, m.amp, .03f)
    }

    @Test fun aBreathSwellsItAStirOpensItsEyesAndBothLeaveItAsItWas() {
        val m = BlobMotion()
        repeat(60) { m.step(1f / 15f, it / 15f, BlobRules.asleep(10_000)) }
        m.step(1f / 8f, 0f, BlobPose(BlobMood.SLEEPY, false, asleep = true, clip = com.jake.duolauncher.widgets.BlobClip.BREATH, clipT = 1.6f))
        assertTrue("breathing in", m.swell > .04f)
        m.step(1f / 8f, 0f, BlobRules.asleep(10_000))
        assertEquals(0f, m.swell, 0f)
        val stir = com.jake.duolauncher.widgets.BlobClip.STIR
        var opened = false
        for (i in 0 until (stir.seconds * 10).toInt()) {
            m.step(.1f, i / 10f, BlobPose(BlobMood.SLEEPY, false, asleep = true, clip = stir, clipT = i / 10f))
            if (m.eye > .8f) opened = true
        }
        assertTrue("its eyes came open", opened)
        repeat(20) { m.step(.1f, 0f, BlobRules.asleep(10_000)) }
        assertEquals("and shut again", 0f, m.eye, .05f); assertEquals(1f, m.doze, .02f)
        m.step(.1f, 0f, BlobPose(BlobMood.SLEEPY, false, asleep = true, clip = com.jake.duolauncher.widgets.BlobClip.ZS, clipT = 1f))
        assertEquals(1f, m.zs, 0f)
    }

    @Test fun asleepItsPictureIsARoundBallWithTwoClosedEyesAndZsAreDrawnAboveIt() {
        val m = BlobMotion(); val raster = com.jake.duolauncher.widgets.BlobRaster(); val n = com.jake.duolauncher.widgets.BlobRaster.SIZE
        repeat(90) { m.step(1f / 15f, it / 15f, BlobRules.asleep(10_000)) }
        raster.render(m, 1f)
        val dark = BlobMood.SLEEPY.palette[0]
        val lids = raster.pixels.count { it == dark }
        assertTrue("closed eyes: $lids", lids in 8..60)
        // Round: as wide as it is tall, to within a pixel or two.
        val xs = (0 until n * n).filter { raster.pixels[it] ushr 24 == 0xFF && raster.pixels[it] != BlobMood.SLEEPY.palette[2] }.map { it % n }
        val ys = (0 until n * n).filter { raster.pixels[it] ushr 24 == 0xFF && raster.pixels[it] != BlobMood.SLEEPY.palette[2] }.map { it / n }
        assertEquals((xs.max() - xs.min()).toFloat(), (ys.max() - ys.min()).toFloat(), 3f)
        val before = raster.pixels.copyOf()
        m.step(1f / 8f, 1f, BlobPose(BlobMood.SLEEPY, false, asleep = true, clip = com.jake.duolauncher.widgets.BlobClip.ZS, clipT = 1.2f))
        raster.render(m, 1f)
        assertTrue("Z's are drawn", (0 until n * n).count { raster.pixels[it] != before[it] } >= 6)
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
        assertEquals(0, BlobRules.framesPerSecond(BlobRules.asleep(10_000), false))
        assertEquals(8, BlobRules.framesPerSecond(BlobRules.asleep(100), false))
        assertEquals("falling asleep is drawn until it has", BlobRules.BUSY_FPS, BlobRules.framesPerSecond(BlobRules.asleep(10_000), true))
        assertEquals(3, fps(BlobMood.IDLE))
        assertEquals(BlobRules.BUSY_FPS, fps(BlobMood.THINKING)); assertEquals(BlobRules.BUSY_FPS, fps(BlobMood.TALKING))
        assertTrue("stopped with its eyes open it needs little", fps(BlobMood.HAPPY, eyes = true) <= 6)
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

    private fun nudged(nudge: BlobNudge, agoMs: Long, agent: com.jake.duolauncher.search.agent.AgentState? = null,
        session: com.jake.duolauncher.search.AssistantSession.State = com.jake.duolauncher.search.AssistantSession.State.Idle) =
        BlobRules.pose(agent, session, false, false, 10_000L, null, nudge = nudge, nudgedAgoMs = agoMs)

    @Test fun somethingDoneOnHomeGetsAShortReactionAndThenItSleepsAgain() {
        for (nudge in BlobNudge.entries) {
            val during = nudged(nudge, 500L)
            assertEquals(nudge, during.nudge); assertTrue(during.eyes); assertEquals(.5f, during.nudgeT, .001f)
            assertEquals(nudge.mood, during.mood)
            // It counts as resting, so it does not linger awake afterwards, and is drawn at a modest rate.
            assertTrue(BlobRules.resting(during)); assertEquals(10, BlobRules.framesPerSecond(during, false))
            val after = nudged(nudge, (nudge.seconds * 1000f).toLong() + 1)
            assertTrue(after.asleep); assertNull(after.nudge)
            // Ten seconds into the sleep cycle no clip is playing: nothing is redrawn.
            assertEquals(0, BlobRules.framesPerSecond(after, false))
        }
    }

    @Test fun aBusyAssistantIsNotInterruptedByAReaction() {
        val busy = nudged(BlobNudge.TICKLE, 200L, session = com.jake.duolauncher.search.AssistantSession.State.Running("why"))
        assertNull(busy.nudge); assertEquals(BlobMood.THINKING, busy.mood)
    }

    @Test fun eachReactionMovesItsOwnWay() {
        fun at(nudge: BlobNudge, seconds: Float): BlobMotion {
            val m = BlobMotion(); var t = 0f
            while (t < seconds) { t += .1f; m.step(.1f, t, BlobPose(nudge.mood, true, asleep = nudge.asleep, nudge = nudge, nudgeT = t), shake = 1f) }
            return m
        }
        // Its eyes are open with the reaction's face, and opening them is not counted as changing pose (which would be drawn at the busy rate).
        for (nudge in BlobNudge.entries) { val m = at(nudge, 1f); assertTrue(m.eye > .9f); assertEquals(nudge.face, m.face) }
        // A peek keeps it the sleeping ball; the others wake it.
        assertTrue(at(BlobNudge.PEEK, 1f).doze > .9f); assertTrue(at(BlobNudge.TICKLE, 1f).doze < .2f)
        // Startled it jumps at once and has come down by a second in; in awe it looks up; a sigh swells it.
        assertTrue(at(BlobNudge.STARTLE, .1f).offsetY < -.05f); assertEquals(0f, at(BlobNudge.STARTLE, 1f).offsetY, .001f)
        assertTrue(at(BlobNudge.AWE, 1f).lookY < -.05f)
        assertTrue(at(BlobNudge.RELIEF, .8f).swell > .03f)
        // Tickled it squirms: it is not where it was a moment before.
        assertTrue(abs(at(BlobNudge.TICKLE, .3f).offsetX - at(BlobNudge.TICKLE, .5f).offsetX) > .005f)
    }

    @Test fun aNewPoseIsReachedThroughOneTurn() {
        val m = BlobMotion(); var t = 0f
        fun run(pose: BlobPose, seconds: Float, each: () -> Unit = {}) { var left = seconds; while (left > 0f) { t += .05f; left -= .05f; m.step(.05f, t, pose); each() } }
        val asleep = BlobPose(BlobMood.SLEEPY, false, asleep = true)
        run(asleep, 4f)
        assertEquals(0f, m.twirl, 0f); assertFalse(m.settling)
        val still = m.phase
        // Woken by a tickle: its ridges rise and travel, its eyes stay shut at first, and it is drawn at the turn's rate.
        val tickled = BlobPose(BlobMood.HAPPY, true, nudge = BlobNudge.TICKLE)
        var tallest = 0f
        run(tickled, .3f) { tallest = maxOf(tallest, m.amp) }
        assertTrue(m.twirl > 0f); assertTrue(m.eye < .1f); assertTrue(m.settling)
        assertEquals(BlobRules.TWIRL_FPS, BlobRules.framesPerSecond(tickled, m.settling, m.twirl > 0f))
        run(tickled, 1.6f) { tallest = maxOf(tallest, m.amp) }
        assertTrue(tallest > .1f); assertTrue(abs(m.phase - still) > .5f)
        // Then it is over, with its eyes open, and the reaction goes on at its own rate. The clock running on in a reaction is not a new pose.
        run(tickled.copy(nudgeT = 2f), .5f)
        assertEquals(0f, m.twirl, 0f); assertTrue(m.eye > .9f)
        // A sleeping blob's clips and its peek start no turn.
        val n = BlobMotion(); n.step(.1f, 0f, asleep); n.step(.1f, .1f, asleep.copy(clip = com.jake.duolauncher.widgets.BlobClip.BREATH, clipT = .1f))
        n.step(.1f, .2f, BlobPose(BlobMood.SLEEPY, true, asleep = true, nudge = BlobNudge.PEEK))
        assertEquals(0f, n.twirl, 0f)
    }

    @Test fun itsEyesShutBeforeTheyChangeFace() {
        val m = BlobMotion(); var t = 0f
        repeat(40) { t += .05f; m.step(.05f, t, BlobPose(BlobMood.HAPPY, true)) }
        assertEquals(BlobEyes.HAPPY, m.face); assertTrue(m.eye > .9f)
        t += .05f; m.step(.05f, t, BlobPose(BlobMood.ALARMED, true))
        // Still the old face while they close; the new one once they are shut.
        assertEquals(BlobEyes.HAPPY, m.face)
        repeat(60) { t += .05f; m.step(.05f, t, BlobPose(BlobMood.ALARMED, true)) }
        assertEquals(BlobEyes.SURPRISED, m.face); assertTrue(m.eye > .9f)
    }

    @Test fun theOrbIsRoundWhenCalmAndRipplesWhenWorkedUp() {
        val r = com.jake.duolauncher.widgets.BlobOrbRules
        // Asleep (no ridges to speak of) its rim is a circle; worked up it is lobed, and the lobes travel as the creature's ridges do.
        for (i in 0 until 12) assertEquals(1f, r.rim(i * .5f, .02f, 1f), 0f)
        val lobed = (0 until 72).map { r.rim(it * 6.2831855f / 72, .28f, 0f) }
        assertTrue(lobed.max() - lobed.min() > .15f); assertTrue(lobed.min() > .75f)
        assertTrue(abs(r.rim(1f, .28f, 0f) - r.rim(1f, .28f, .6f)) > .02f)
        // Its fluid: every pixel filled, not one flat colour, flowing while it works and still while it sleeps.
        val f = com.jake.duolauncher.widgets.BlobOrbField(); val m = BlobMotion(); var t = 0f
        fun shown(pose: BlobPose, seconds: Float): IntArray { var left = seconds; while (left > 0f) { t += .1f; left -= .1f; m.step(.1f, t, pose) }; f.render(m); return f.pixels.copyOf() }
        val thinking = BlobPose(BlobMood.THINKING, false)
        val one = shown(thinking, 3f); val flowed = m.flow; val two = shown(thinking, .3f)
        // The clock its fluid flows by runs while it works.
        assertTrue(m.flow > flowed + .3f)
        assertTrue(one.all { it ushr 24 == 0xFF }); assertTrue(one.toSet().size > 50); assertFalse(one.contentEquals(two))
        val asleep = BlobPose(BlobMood.SLEEPY, false, asleep = true)
        shown(asleep, 12f); val still = shown(asleep, 2f); val stopped = m.flow
        var most = 0
        shown(asleep, 2f).forEachIndexed { i, p -> for (s in 0..16 step 8) most = maxOf(most, abs((p shr s and 0xFF) - (still[i] shr s and 0xFF))) }
        assertTrue("a sleeping orb should be still, moved by $most", most <= 2)
        assertEquals(stopped, m.flow, .01f)
        assertEquals(com.jake.duolauncher.widgets.BlobLook.CREATURE, com.jake.duolauncher.widgets.BlobLook.of(""))
        assertEquals(com.jake.duolauncher.widgets.BlobLook.ORB, com.jake.duolauncher.widgets.BlobLook.of("ORB"))
    }
}
