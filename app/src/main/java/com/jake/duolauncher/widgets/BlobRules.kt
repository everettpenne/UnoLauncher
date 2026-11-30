package com.jake.duolauncher.widgets

import com.jake.duolauncher.search.AssistantSession
import com.jake.duolauncher.search.agent.AgentState
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** The faces the blob can open its eyes with. The order is the number the shader is given. */
internal enum class BlobEyes { NEUTRAL, HAPPY, CURIOUS, SURPRISED, SLEEPY }

/**
 * A mood of the assistant's blob: its colours (dark to light, the first for its eyes), how fast its ridges travel round it ([spin]), how
 * tall they stand ([ridges]) and how bright it is ([glow]), each 0 to 1, with the face it wears when it pauses and opens its eyes.
 */
internal enum class BlobMood(val label: String, val palette: IntArray, val spin: Float, val ridges: Float, val glow: Float, val face: BlobEyes,
    val pulse: Boolean = false, val bounce: Boolean = false, val wobble: Boolean = false, val jitter: Boolean = false) {
    IDLE("resting", pal(0x03070d, 0x0b2140, 0x12507a, 0x1aa3b8, 0x7fe3dc, 0xe8fff9), .14f, .25f, .55f, BlobEyes.NEUTRAL),
    LISTENING("listening", pal(0x05050f, 0x1b1f5c, 0x3b4fb8, 0x6f8cff, 0xb9c8ff, 0xf2f4ff), .04f, .40f, .75f, BlobEyes.CURIOUS),
    THINKING("thinking", pal(0x07040f, 0x24104a, 0x4b22a8, 0x8a4dff, 0xc99bff, 0xf4eaff), .75f, .45f, .65f, BlobEyes.CURIOUS),
    TALKING("answering", pal(0x0a0406, 0x3a1026, 0x9a2a5c, 0xff5a7a, 0xffb08a, 0xfff0dc), .35f, .55f, .80f, BlobEyes.NEUTRAL, pulse = true),
    HAPPY("done", pal(0x0b0502, 0x4a1a06, 0xc2410c, 0xff8a1f, 0xffd24a, 0xfffbe0), .55f, .75f, .95f, BlobEyes.HAPPY, bounce = true),
    UNSURE("waiting for you", pal(0x060704, 0x262a12, 0x5e6a2a, 0xa7b84a, 0xe1e6a0, 0xf8f9e6), .25f, .35f, .50f, BlobEyes.CURIOUS, wobble = true),
    ALARMED("something went wrong", pal(0x0b0202, 0x3d0707, 0x8f1010, 0xe8262a, 0xff8a6a, 0xffe8dc), .90f, 1f, 1f, BlobEyes.SURPRISED, jitter = true),
    SLEEPY("asleep", pal(0x020308, 0x0a0f24, 0x1a2550, 0x33467e, 0x5e6fa6, 0xa9b4d8), .03f, .08f, .25f, BlobEyes.SLEEPY);
}

private fun pal(vararg rgb: Int) = IntArray(rgb.size) { rgb[it] or (0xFF shl 24) }

/** What the assistant's widget looks like: the dithered creature, or a smooth orb of drifting colour that costs the processor less. Both are driven by the same [BlobMotion]. */
internal enum class BlobLook(val label: String) {
    CREATURE("Creature"), ORB("Orb");
    companion object { fun of(raw: String): BlobLook = entries.firstOrNull { it.name == raw } ?: CREATURE }
}

/** Where the blob's moods take their colours from. */
internal enum class BlobColourSource(val label: String) {
    OWN("Its own"), MATERIAL("Material You"), WALLPAPER("Wallpaper");
    companion object { fun of(raw: String): BlobColourSource = entries.firstOrNull { it.name == raw } ?: OWN }
}

/**
 * The moods' colours made from three colours of the phone's (its Material You accents, or colours taken from the wallpaper) in place of
 * the blob's own. Each mood is a ramp of one of them, dark to light as its own palettes are: resting on the first, listening on the
 * second, thinking on the third; answering and done are brighter ramps of the first and third; waiting is the first nearly drained of
 * colour and asleep a dim ramp of it. Something going wrong stays red whatever the phone's colours are. Pure, so it is unit-tested.
 */
internal object BlobColours {
    private val DEEP = floatArrayOf(.05f, .14f, .30f, .48f, .72f, .93f)
    private val BRIGHT = floatArrayOf(.08f, .22f, .42f, .60f, .80f, .95f)
    private val DIM = floatArrayOf(.03f, .08f, .16f, .28f, .42f, .62f)

    /** Six colours of [seed]'s hue, dark to light, at least [least] saturated (a grey seed still gives a mood a colour) and at most [most]. */
    fun ramp(seed: Int, stops: FloatArray, least: Float = .40f, most: Float = .90f): IntArray {
        val hsl = com.jake.duolauncher.appearance.AccentMath.toHsl(seed)
        val s = hsl[1].coerceIn(minOf(least, most), most)
        return IntArray(6) { com.jake.duolauncher.appearance.AccentMath.fromHsl(hsl[0], s * (if (it == 0 || it == 5) .6f else 1f), stops[it]) }
    }

    fun moods(first: Int, second: Int, third: Int): Map<BlobMood, IntArray> = mapOf(
        BlobMood.IDLE to ramp(first, DEEP), BlobMood.LISTENING to ramp(second, DEEP), BlobMood.THINKING to ramp(third, DEEP),
        BlobMood.TALKING to ramp(first, BRIGHT, least = .55f), BlobMood.HAPPY to ramp(third, BRIGHT, least = .60f),
        BlobMood.UNSURE to ramp(first, DEEP, least = .10f, most = .16f), BlobMood.SLEEPY to ramp(first, DIM, least = .20f, most = .35f),
        BlobMood.ALARMED to BlobMood.ALARMED.palette)

    /** Three colours from however many the wallpaper gave: missing ones are the first turned a third and two thirds round the wheel. */
    fun three(found: List<Int>): Triple<Int, Int, Int>? {
        val first = found.firstOrNull() ?: return null
        fun turned(by: Float): Int {
            val hsl = com.jake.duolauncher.appearance.AccentMath.toHsl(first)
            return com.jake.duolauncher.appearance.AccentMath.fromHsl((hsl[0] + by) % 360f, hsl[1], hsl[2])
        }
        return Triple(first, found.getOrNull(1) ?: turned(120f), found.getOrNull(2) ?: turned(240f))
    }
}

/** What the blob is doing: its mood, and whether it has stopped and opened its eyes. */
internal data class BlobPose(val mood: BlobMood, val eyes: Boolean,
    /** Asleep: a smooth, still ball with its eyes shut. Nothing is redrawn while it sleeps, but for a [clip] now and then. */
    val asleep: Boolean = false,
    /** The short animation it is in the middle of while asleep, and how many seconds into it. */
    val clip: BlobClip? = null, val clipT: Float = 0f,
    /** What it is doing because of something done on Home ([BlobNudge]), and how many seconds into it. */
    val nudge: BlobNudge? = null, val nudgeT: Float = 0f)

/**
 * What the blob does for a moment when something is done on Home, each a short clip that ends with it asleep again: a second tap tickles
 * it (it giggles, and search is not opened); coming back to its page has it open its eyes and look about; starting to edit Home startles
 * it awake, and finishing has it sigh and smile; a new wallpaper has it stare up, wide-eyed. [mood] is the colours it takes, [face] its eyes.
 */
internal enum class BlobNudge(val seconds: Float, val mood: BlobMood, val face: BlobEyes, val asleep: Boolean = false) {
    TICKLE(3.4f, BlobMood.HAPPY, BlobEyes.HAPPY),
    PEEK(3.6f, BlobMood.SLEEPY, BlobEyes.NEUTRAL, asleep = true),
    STARTLE(3.2f, BlobMood.LISTENING, BlobEyes.SURPRISED),
    RELIEF(3.8f, BlobMood.IDLE, BlobEyes.HAPPY),
    AWE(4.4f, BlobMood.THINKING, BlobEyes.SURPRISED);
}

/** What a sleeping blob does now and then: a slow breath, a few Z's drifting up, or stirring (its eyes open, it blinks, looks about, and sleeps again). */
internal enum class BlobClip(val seconds: Float) { BREATH(3.2f), ZS(4.2f), STIR(4.4f) }

/** How the assistant's state becomes the blob's pose. Pure, so it is unit-tested. */
internal object BlobRules {
    /** A tap's greeting lasts this long. */
    const val GREETING_MS = 3200L
    /** A finished task, a ready answer or a failure is shown for this long, then it goes back to sleep. */
    const val SEEN_MS = 20_000L
    /** After the assistant was last busy it stays up, ridged and turning slowly, for this long before it sleeps. */
    const val LINGER_MS = 8_000L
    /** Asleep, its clips come round on a cycle this long: a breath, a breath or (every third cycle) a stir, some Z's, a breath. */
    const val SLEEP_CYCLE_MS = 96_000L
    /** Coming back to its page gets a peek only this long after the last one, so not on every return to Home. */
    const val PEEK_EVERY_MS = 90_000L
    /** A second tap this soon after the first is a tickle; otherwise the one tap opens search when the time is up. */
    const val SECOND_TAP_MS = 420L
    private val CLIPS = listOf(0L to BlobClip.BREATH, 24_000L to BlobClip.BREATH, 48_000L to BlobClip.ZS, 72_000L to BlobClip.BREATH)

    /**
     * Unless the assistant is in use, the blob is asleep: a smooth, still ball with its eyes shut, redrawn only for a short clip now and
     * then ([asleep]). The assistant wakes it. While it works the blob is its ridged, spinning self, eyes shut: thinking while it plans
     * or waits for the model, pulsing while it acts or its answer streams in. When it turns to the person it stops and opens its eyes: a
     * question or a yes it needs (for as long as it waits), a finished task, a ready answer or a failure (for [SEEN_MS]). A tap gets a
     * greeting, an open search has it listening, and it stays up a little after ([LINGER_MS]) before it sleeps again.
     *
     * [agent] is a task's turn (null with none), [session] an answer's; [streaming] is whether the answer's words are arriving; [searching]
     * whether search is open; [restMs] a clock for the sleeping clips; [greetedAgoMs] how long ago it was tapped; [stateAgeMs] how long the
     * assistant has been in its present state; [sinceActiveMs] how long since the blob was last anything but resting; [nudge] the last
     * thing done to it on Home and [nudgedAgoMs] how long ago.
     */
    fun pose(agent: AgentState?, session: AssistantSession.State, streaming: Boolean, searching: Boolean, restMs: Long,
        greetedAgoMs: Long?, stateAgeMs: Long = 0L, sinceActiveMs: Long = Long.MAX_VALUE / 4,
        nudge: BlobNudge? = null, nudgedAgoMs: Long = 0L): BlobPose {
        val fresh = stateAgeMs < SEEN_MS
        when (agent) {
            is AgentState.Planning -> return BlobPose(BlobMood.THINKING, false)
            is AgentState.Acting -> return BlobPose(BlobMood.TALKING, false)
            is AgentState.Confirming, is AgentState.Asking -> return BlobPose(BlobMood.UNSURE, true)
            is AgentState.Done -> if (fresh) return BlobPose(BlobMood.HAPPY, true)
            is AgentState.Failed -> if (fresh) return BlobPose(BlobMood.ALARMED, true)
            else -> {}
        }
        when (session) {
            is AssistantSession.State.Running -> return BlobPose(if (streaming) BlobMood.TALKING else BlobMood.THINKING, false)
            is AssistantSession.State.Ready -> if (fresh) return BlobPose(BlobMood.HAPPY, true)
            is AssistantSession.State.Failed -> if (fresh) return BlobPose(BlobMood.ALARMED, true)
            else -> {}
        }
        // Something done on Home: a short reaction, unless the assistant is busy (above), and then asleep again.
        if (nudge != null && nudgedAgoMs >= 0 && nudgedAgoMs < (nudge.seconds * 1000f).toLong())
            return BlobPose(nudge.mood, true, asleep = nudge.asleep, nudge = nudge, nudgeT = nudgedAgoMs / 1000f)
        if (greetedAgoMs != null && greetedAgoMs in 0 until GREETING_MS) return BlobPose(BlobMood.HAPPY, true)
        if (searching) return BlobPose(BlobMood.LISTENING, false)
        if (sinceActiveMs in 0 until LINGER_MS) return BlobPose(BlobMood.IDLE, false)
        return asleep(restMs)
    }

    /** The sleeping pose at [restMs]: still, or part-way through the clip the cycle has reached. Every third cycle its second breath is a stir. */
    fun asleep(restMs: Long): BlobPose {
        val at = Math.floorMod(restMs, SLEEP_CYCLE_MS)
        val cycle = Math.floorDiv(restMs, SLEEP_CYCLE_MS)
        for ((start, planned) in CLIPS) {
            val clip = if (start == 24_000L && Math.floorMod(cycle, 3L) == 2L) BlobClip.STIR else planned
            val into = (at - start) / 1000f
            if (into >= 0f && into < clip.seconds) return BlobPose(BlobMood.SLEEPY, false, asleep = true, clip = clip, clipT = into)
        }
        return BlobPose(BlobMood.SLEEPY, false, asleep = true)
    }

    /** Whether the blob is resting (asleep, or up but idle): anything else counts as the assistant being in use. */
    fun resting(pose: BlobPose): Boolean = pose.asleep || pose.mood == BlobMood.IDLE || pose.nudge != null

    /**
     * How many times a second the blob is redrawn; none while it sleeps and nothing is changing. Measured on a Pixel 10a, every redraw of
     * Home costs the phone about the same (some 20 ms of its drawing thread) however little has changed, so the number of redraws is what
     * the widget costs. Asleep it is drawn once and left; its clips play at eight a second (about ten seconds in every ninety-six); up
     * but idle it ticks at three; a reaction to something done on Home plays at ten for its two seconds or so; and it has fifteen only while the assistant is busy, or it is changing from one pose to another ([settling]).
     */
    fun framesPerSecond(pose: BlobPose, settling: Boolean, twirling: Boolean = false): Int = when {
        twirling -> TWIRL_FPS
        settling -> BUSY_FPS
        pose.nudge != null -> 10
        pose.asleep -> if (pose.clip == null) 0 else if (pose.clip == BlobClip.STIR) 10 else 8
        pose.mood == BlobMood.IDLE -> 3
        pose.mood == BlobMood.LISTENING -> 8
        // Stopped with its eyes open and nothing changing (a finished task waiting to be seen): the blink and the bob need little.
        pose.eyes -> 6
        else -> BUSY_FPS
    }
    const val BUSY_FPS = 15
    /** The second or so of spin between two poses is drawn a little faster, so the turn reads as a turn. */
    const val TWIRL_FPS = 20

    /** The longest step of the motion, in seconds: at a frame a second it must still turn by a whole second's worth. */
    const val LONGEST_STEP = 1.2f

    /** What a screen reader is told. */
    fun describe(pose: BlobPose): String = "Assistant, ${if (pose.asleep) "asleep" else pose.mood.label}"
}

/**
 * The blob's moving parts, eased toward a pose a frame at a time, and the numbers its picture is drawn from. No Android or Compose in it,
 * so the motion is unit-tested: stopping to open its eyes takes the spin and the ridges away and gives them back after.
 */
internal class BlobMotion {
    var spin = 0f; private set
    var ridges = 0f; private set
    var glow = .5f; private set
    /** 0 eyes shut, 1 open. */
    var eye = 0f; private set
    var face = BlobEyes.NEUTRAL; private set
    /** Six colours, each red, green, blue in 0..1. */
    val colours = FloatArray(18)
    var phase = 0f; private set
    var amp = .05f; private set
    var sharp = 1.5f; private set
    var offsetX = 0f; private set
    var offsetY = 0f; private set
    var blink = 1f; private set
    var lookX = 0f; private set
    var lookY = 0f; private set
    private var seeded = false
    /** 0 awake, 1 asleep: asleep it is a smooth ball, its ridges and lumps gone, its eyes two closed lines. */
    var doze = 0f; private set
    /** How much bigger than usual it is: a sleeping breath in. */
    var swell = 0f; private set
    /** Seconds into a clip of Z's, or below zero with none. */
    var zs = -1f; private set
    /** Whether it is still easing from one pose to another (eyes opening or shutting, colours drifting): drawn at the busy rate until it is not. */
    var settling = false; private set
    /**
     * The turn between two poses, 1 as it starts and 0 when it is over: it shuts its eyes, its ridges rise and whirl once round it, and it
     * comes to rest as what it is next. Not between two sleeping poses (a clip, a peek), which stay still.
     */
    var twirl = 0f; private set
    /** How far it has turned in all, not wrapped at a full turn as [phase] is: the clock the orb's fluid flows by, which stops when it sleeps. */
    var flow = 0f; private set
    private var was: BlobPose? = null

    /** Moves [dt] seconds toward [pose] at time [t] (seconds, any origin). [shake] is a number in -1..1 for the alarmed jitter. */
    fun step(dt: Float, t: Float, pose: BlobPose, shake: Float = 0f, palette: IntArray = pose.mood.palette) {
        val mood = pose.mood
        if (!seeded) { seeded = true; setColours(palette, 1f); glow = mood.glow; spin = mood.spin; ridges = mood.ridges }
        val clip = pose.clip; val ct = pose.clipT
        // Stirring in its sleep: its eyes come open for most of the clip, and shut again before it ends.
        val stirring = clip == BlobClip.STIR && ct > .3f && ct < BlobClip.STIR.seconds - 1f
        val nudge = pose.nudge; val nt = pose.nudgeT
        // A new pose: one turn on the way to it, unless it only shifts in its sleep.
        val now = pose.copy(clip = null, clipT = 0f, nudgeT = 0f)
        val before = was; was = now
        if (before != null && before != now && !(before.asleep && now.asleep)) twirl = 1f
        twirl = max(0f, twirl - dt / TWIRL_SECONDS)
        // The turn's swell: nothing at either end, most in the middle, so it starts and stops without a jolt.
        val turn = sin(3.1415927f * twirl).let { it * it }
        // Its eyes stay shut through the first part of the turn, and shut before they change to another face.
        val wanted = if (pose.eyes) nudge?.face ?: mood.face else if (stirring) BlobEyes.NEUTRAL else face
        val changing = wanted != face && eye > .12f
        if (!changing) face = wanted
        val eyeTo = if ((pose.eyes || stirring) && twirl < .6f && !changing) 1f else 0f
        val dozeTo = if (pose.asleep) 1f else 0f
        doze += (dozeTo - doze) * min(1f, dt * 2.2f)
        swell = when {
            clip == BlobClip.BREATH -> .055f * sin(3.1415927f * ct / BlobClip.BREATH.seconds).let { it * it }
            // A sigh: one long breath out. A giggle: quick little puffs. A start: it swells at once and settles.
            nudge == BlobNudge.RELIEF -> .07f * sin(3.1415927f * min(1f, nt / 2.6f)).let { it * it }
            nudge == BlobNudge.TICKLE -> .035f * abs(sin(nt * 11f)) * max(0f, 1f - nt / BlobNudge.TICKLE.seconds)
            nudge == BlobNudge.STARTLE -> .08f * max(0f, 1f - nt / .5f)
            else -> 0f
        }
        zs = if (clip == BlobClip.ZS) ct else -1f
        val colourGap = (0 until 3).maxOf { abs(colours[9 + it] - (palette[3] shr (16 - 8 * it) and 0xFF) / 255f) }
        settling = twirl > 0f || (abs(eyeTo - eye) > .03f && clip == null && nudge == null) || colourGap > .03f || abs(mood.glow - glow) > .03f || abs(dozeTo - doze) > .03f
        eye += (eyeTo - eye) * min(1f, dt * (if (eyeTo < eye) 6f else 3.4f))
        val calm = (1f - eye) * (1f - doze)
        spin += (mood.spin * calm - spin) * min(1f, dt * 2.6f)
        ridges += (mood.ridges * calm - ridges) * min(1f, dt * 2.6f)
        glow += (mood.glow - glow) * min(1f, dt * 2.4f)
        setColours(palette, min(1f, dt * 2.0f))
        val direction = if (mood.wobble && sin(t * .9f) < 0f) -1f else 1f
        val racing = if (mood.jitter && calm > .5f) 1f + .5f * sin(t * 29f) else 1f
        val turned = direction * dt * ((.12f * calm + spin * 4.2f) * racing + TWIRL_SPEED * turn)
        phase = (phase + turned) % TAU
        flow = (flow + turned) % FLOW_WRAP
        var height = ridges
        if (mood.pulse && calm > .5f) height *= .45f + .8f * abs(sin(t * 8.5f) * sin(t * 3.3f))
        // The turn raises its ridges whatever it was and whatever it will be, a sleeping ball's too.
        height = max(height, .5f * turn)
        amp = .02f * calm + .26f * height
        sharp = 1.2f + 2.6f * height
        offsetY = if (mood.bounce) -.1f * abs(sin(t * 4.4f)) * (.4f + .6f * calm) else 0f
        if (face == BlobEyes.HAPPY && eye > .5f) offsetY -= .03f * abs(sin(t * 5f))
        offsetX = if (mood.jitter && calm > .5f) shake * .015f else 0f
        when (nudge) {
            // Tickled, it squirms from side to side as it hops; startled, it jumps and shakes for a moment.
            BlobNudge.TICKLE -> offsetX = .05f * sin(nt * 14f) * max(0f, 1f - nt / BlobNudge.TICKLE.seconds)
            BlobNudge.STARTLE -> { val k = max(0f, 1f - nt / .6f); offsetX = shake * .03f * k; offsetY = -.09f * k }
            else -> {}
        }
        val blinks = face == BlobEyes.NEUTRAL || face == BlobEyes.CURIOUS
        blink = if (clip == BlobClip.STIR) (if (ct in 1.5f..1.66f || ct in 2.3f..2.46f) .12f else 1f) else if (blinks && t % 3.9f < .13f) .12f else 1f
        lookX = if (clip == BlobClip.STIR) .05f * sin(ct * 2.4f) else when (face) { BlobEyes.NEUTRAL -> .035f * sin(t * .8f); BlobEyes.CURIOUS -> .05f; else -> 0f }
        when (nudge) {
            // Peeking, it looks one way and then the other; in awe it looks up and slowly across.
            BlobNudge.PEEK -> lookX = .07f * sin(nt * 2.2f)
            BlobNudge.AWE -> lookX = .05f * sin(nt * 1.2f)
            // Once it has landed it looks about to see what is going on.
            BlobNudge.STARTLE -> lookX = if (nt > 1.1f) .06f * sin((nt - 1.1f) * 3f) else 0f
            else -> {}
        }
        if (nudge != null && nudge != BlobNudge.PEEK) blink = 1f
        lookY = if (nudge == BlobNudge.AWE) -.07f else when (face) { BlobEyes.NEUTRAL -> .02f * sin(t * .5f); BlobEyes.CURIOUS -> -.06f; else -> 0f }
    }

    private fun setColours(palette: IntArray, k: Float) {
        for (i in 0 until 6) {
            val c = palette[i]
            val rgb = floatArrayOf((c shr 16 and 0xFF) / 255f, (c shr 8 and 0xFF) / 255f, (c and 0xFF) / 255f)
            for (j in 0 until 3) colours[i * 3 + j] += (rgb[j] - colours[i * 3 + j]) * k
        }
    }

    private companion object {
        const val TAU = 6.2831855f
        const val TWIRL_SECONDS = 1.1f
        const val FLOW_WRAP = 4096f
        /** Enough that the ridges go about once round in a turn. */
        const val TWIRL_SPEED = 11f
    }
}

/**
 * The blob's picture: [SIZE] by [SIZE] pixels, worked out a pixel at a time and drawn scaled up with its pixels left square. For each
 * pixel a line of sight is stepped forward until it meets the body (a ball whose ridges wrap it on a tilted axis and turn with
 * [BlobMotion.phase]); the spot is lit from the upper left and given one of five colours through an ordered dither, and the eyes are set
 * over it. About three thousand pixels, so a frame is a millisecond or two of one core: it was a GPU program first, which did this sum for
 * every screen pixel of the widget (forty times as many) and kept the phone's drawing thread busy. Pure, so it is unit-tested.
 */
internal class BlobRaster {
    val pixels = IntArray(SIZE * SIZE)
    private var cp = 1f; private var sp = 0f; private var amp = 0f; private var sharp = 1f; private var tt = 0f
    private var crest = 0f
    private var lumps = 1f; private var grow = 1f
    private val crests = FloatArray(TABLE)
    private val depth = FloatArray(SIZE * SIZE)
    private val crestAt = FloatArray(SIZE * SIZE)
    private val gap = FloatArray(SIZE * SIZE)

    /** How far the body's surface is from its centre in the direction of (x, y, z); leaves how near a ridge's crest that is in [crest]. */
    private fun radius(x: Float, y: Float, z: Float): Float {
        val l = max(sqrt(x * x + y * y + z * z), 1e-6f)
        var qx = x / l; var qy = y / l; var qz = z / l
        var a = qx * CTZ + qy * STZ; var b = -qx * STZ + qy * CTZ; qx = a; qy = b
        a = qy * CTX + qz * STX; b = -qy * STX + qz * CTX; qy = a; qz = b
        a = qx * cp + qz * sp; b = -qx * sp + qz * cp; qx = a; qz = b
        // Latitude and longitude by short polynomials, and every sine from a table: this sum is done some thousands of times a frame. The
        // picture is five colours on a coarse grid; it cannot show the difference.
        val lat = fastAsin(qy.coerceIn(-1f, 1f)); val lon = fastAtan2(qz, qx)
        crest = crests[(abs(tsin(7f * lat + 2f * lon)) * (TABLE - 1)).toInt()]
        val lump = (.05f * tsin(3f * lon + 2f * lat + tt * .6f) + .035f * tsin(2f * lon - 3f * lat + 1.7f)) * lumps
        return (R + lump + amp * crest * (.25f + .75f * tsin(lat + HALF_PI))) * grow
    }

    /** 0 nothing, 1 the dark of an eye, 2 its glint. */
    private fun eyes(m: BlobMotion, x: Float, y: Float): Int {
        if (m.eye < .05f) return 0
        var k = 0
        for (side in 0..1) {
            val s = if (side == 0) -1f else 1f
            val dx = x - (s * .21f + m.lookX); val dy = y - (-.06f + m.lookY)
            if (m.face == BlobEyes.HAPPY) {
                val d = sqrt(dx * dx + (dy - .05f) * (dy - .05f))
                if (d > .07f && d < .07f + .055f * m.eye && dy < .04f) k = 1
            } else {
                val r = when (m.face) { BlobEyes.CURIOUS -> if (s < 0f) .065f else .11f; BlobEyes.SURPRISED -> .115f; else -> .085f }
                val sleepy = m.face == BlobEyes.SLEEPY
                val ry = max(.004f, r * 1.25f * m.eye * m.blink * (if (sleepy) .8f else 1f))
                if ((dx / r) * (dx / r) + (dy / ry) * (dy / ry) < 1f && !(sleepy && dy < -.005f)) {
                    k = 1
                    val gx = dx + r * .3f; val gy = dy + r * .45f
                    if (m.eye > .7f && m.blink > .5f && !sleepy && sqrt(gx * gx + gy * gy) < r * .33f) k = 2
                }
            }
        }
        return k
    }

    /** Draws [m] at time [t] (seconds) into [pixels]: ARGB, clear where there is no blob. */
    fun render(m: BlobMotion, t: Float) {
        cp = cos(m.phase); sp = sin(m.phase); amp = m.amp; sharp = m.sharp; tt = t
        // Asleep it is a smooth ball: the lumps that make it a creature go, and a breath swells it.
        lumps = 1f - .9f * m.doze; grow = 1f + m.swell
        // A ridge's profile for this frame's sharpness, by how far from its crest (|sin| of the ridge's angle).
        for (i in 0 until TABLE) crests[i] = (1f - i / (TABLE - 1f)).pow(sharp)
        val c = m.colours
        val argb = IntArray(6) { i -> (0xFF shl 24) or ((c[i * 3] * 255f + .5f).toInt().coerceIn(0, 255) shl 16) or
            ((c[i * 3 + 1] * 255f + .5f).toInt().coerceIn(0, 255) shl 8) or (c[i * 3 + 2] * 255f + .5f).toInt().coerceIn(0, 255) }
        val glow = m.glow; val reach = (R + amp + .1f) * grow
        // First, where each pixel's line of sight meets the body: the surface's distance from the centre depends on the direction, and the
        // direction on where the line meets it, so the two are settled against each other in a few rounds (it was stepped along the line
        // until it met, twenty-odd sums a pixel where this is four). A pixel that misses keeps how far outside the outline it is.
        for (py in 0 until SIZE) for (px in 0 until SIZE) {
            val i = py * SIZE + px
            val x = (px + .5f) / SIZE * 2f - 1f - m.offsetX
            val y = (py + .5f) / SIZE * 2f - 1f - m.offsetY - .03f
            val rr = x * x + y * y
            if (rr >= reach * reach) { depth[i] = MISS; gap[i] = sqrt(rr) - reach + .1f; continue }
            var rho = R + amp * .5f
            var z = if (rr < rho * rho) -sqrt(rho * rho - rr) else 0f
            var found = rho
            for (round in 0 until ROUNDS) {
                found = radius(x, y, z)
                rho += (found - rho) * .8f
                z = if (rr < rho * rho) -sqrt(rho * rho - rr) else 0f
            }
            if (rr < found * found && rr < rho * rho) { depth[i] = z; crestAt[i] = crest } else { depth[i] = MISS; gap[i] = max(0f, sqrt(rr) - found) }
        }
        // Then its light, from how the depth changes to the pixels beside and below (no more sums of the body), and its colour.
        val step = 2f / SIZE
        for (py in 0 until SIZE) for (px in 0 until SIZE) {
            val i = py * SIZE + px
            val th = BAYER[(py and 3) * 4 + (px and 3)]
            val z = depth[i]
            var colour = 0
            if (z != MISS) {
                val x = (px + .5f) / SIZE * 2f - 1f - m.offsetX
                val y = (py + .5f) / SIZE * 2f - 1f - m.offsetY - .03f
                val left = if (px > 0) depth[i - 1] else MISS; val right = if (px < SIZE - 1) depth[i + 1] else MISS
                val up = if (py > 0) depth[i - SIZE] else MISS; val down = if (py < SIZE - 1) depth[i + SIZE] else MISS
                // At the outline a neighbour is missing: the body turns away there, as steeply as a pixel can show.
                val zx = when { left != MISS && right != MISS -> (right - left) / (2f * step); right != MISS -> (right - z) / step
                    left != MISS -> (z - left) / step; else -> 0f }
                val zy = when { up != MISS && down != MISS -> (down - up) / (2f * step); down != MISS -> (down - z) / step
                    up != MISS -> (z - up) / step; else -> 0f }
                var nx = zx; var ny = zy; var nz = -1f
                if (left == MISS) nx -= EDGE; if (right == MISS) nx += EDGE; if (up == MISS) ny -= EDGE; if (down == MISS) ny += EDGE
                val nl = sqrt(nx * nx + ny * ny + nz * nz); nx /= nl; ny /= nl; nz /= nl
                val lam = max(0f, -.5f * nx - .58f * ny - .64f * nz)
                val rim = (1f + nz).pow(3) * .25f
                val v = (.06f + .5f * lam + .34f * crestAt[i] * (.35f + .65f * lam) * (1f - .7f * m.eye) + rim) * (.5f + .7f * glow)
                colour = argb[(1 + floor(v * 5f + th - .25f).toInt()).coerceIn(1, 5)]
                when (eyes(m, x, y)) { 1 -> colour = argb[0]; 2 -> colour = argb[5] }
                // Asleep, its eyes are two closed lines, each a shallow curve with its ends turned up.
                if (m.doze > .6f && m.eye < .3f && m.twirl < .2f) for (side in 0..1) {
                    val dx = x - (if (side == 0) -.21f else .21f); val dy = y + .02f
                    if (abs(dx) < .1f && abs(dy - .04f * (1f - (dx / .1f) * (dx / .1f))) < .024f) colour = argb[0]
                }
            } else if (th < (1f - gap[i] / (.05f + .16f * glow)) * .6f * glow) colour = argb[2]
            pixels[i] = colour
        }
        if (m.zs >= 0f) drawZs(m.zs, argb[4])
    }

    /** Three Z's, one after another, each rising from its upper right, growing as it goes and thinning out at the end. */
    private fun drawZs(into: Float, light: Int) {
        for (k in 0 until 3) {
            val age = into - k * .75f
            if (age < 0f || age > Z_LIFE) continue
            val size = 3 + (age * 1.1f).toInt().coerceAtMost(2)
            val left = (38f + age * 3.2f).toInt(); val top = (17f - age * 5.5f).toInt()
            val fade = 1f - age / Z_LIFE
            for (zy in 0 until size) for (zx in 0 until size) {
                // A Z: its top and bottom rows, and the diagonal between them.
                if (!(zy == 0 || zy == size - 1 || zx == size - 1 - zy)) continue
                val px = left + zx; val py = top + zy
                if (px !in 0 until SIZE || py !in 0 until SIZE) continue
                if (BAYER[(py and 3) * 4 + (px and 3)] < fade * 1.6f) pixels[py * SIZE + px] = light
            }
        }
    }

    companion object {
        const val SIZE = 56
        private const val ROUNDS = 4
        private const val Z_LIFE = 2.4f
        private const val MISS = 9f
        private const val EDGE = 2.5f
        private const val R = .62f
        private val CTX = cos(.5f); private val STX = sin(.5f); private val CTZ = cos(.35f); private val STZ = sin(.35f)
        private const val TABLE = 256
        private const val HALF_PI = 1.5707964f
        private const val TAU = 6.2831855f
        private const val SINES = 1024
        private val SINE = FloatArray(SINES + 1) { sin(it * TAU / SINES) }
        /** A sine from the table, good to about 0.006. */
        fun tsin(x: Float): Float { val u = x * (SINES / TAU); val i = floor(u).toInt(); return SINE[i and (SINES - 1)] }
        /** asin, good to about 0.0007 radians. */
        fun fastAsin(x: Float): Float { val a = abs(x); val r = HALF_PI - sqrt(1f - a) * (1.5707288f + a * (-.2121144f + a * (.0742610f - .0187293f * a))); return if (x < 0f) -r else r }
        /** atan2, good to about 0.005 radians. */
        fun fastAtan2(y: Float, x: Float): Float {
            val ax = abs(x); val ay = abs(y); val hi = max(ax, ay)
            if (hi < 1e-9f) return 0f
            val a = min(ax, ay) / hi; val q = a * a
            var r = ((-.0464964749f * q + .15931422f) * q - .327622764f) * q * a + a
            if (ay > ax) r = HALF_PI - r
            if (x < 0f) r = 3.1415927f - r
            return if (y < 0f) -r else r
        }
        private val BAYER = floatArrayOf(0f, 8f, 2f, 10f, 12f, 4f, 14f, 6f, 3f, 11f, 1f, 9f, 15f, 7f, 13f, 5f).map { (it + .5f) / 16f }.toFloatArray()
    }
}
