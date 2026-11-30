package com.jake.duolauncher.widgets

import com.jake.duolauncher.search.AssistantSession
import com.jake.duolauncher.search.agent.AgentState
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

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
internal data class BlobPose(val mood: BlobMood, val eyes: Boolean)

/** How the assistant's state becomes the blob's pose. Pure, so it is unit-tested. */
internal object BlobRules {
    /** A tap's greeting lasts this long. */
    const val GREETING_MS = 2600L
    /** At rest it stops and looks about once in every [PEEK_EVERY_MS], for [PEEK_MS]. */
    const val PEEK_EVERY_MS = 26_000L
    const val PEEK_MS = 4_500L

    /**
     * While the assistant works the blob is its ridged, spinning self, eyes shut: thinking while it plans or waits for the model, pulsing while
     * it acts or its answer streams in. When it turns to the person it stops and opens its eyes: a question or a yes it needs, a finished
     * task or a ready answer, a failure. Otherwise a tap gets a greeting, an open search has it listening, and at rest (asleep at
     * night) it only looks about now and then.
     *
     * [agent] is a task's turn (null with none), [session] an answer's; [streaming] is whether the answer's words are arriving; [searching]
     * whether search is open; [hour] the hour of the day; [restMs] a clock for the look-about; [greetedAgoMs] how long ago it was tapped.
     */
    fun pose(agent: AgentState?, session: AssistantSession.State, streaming: Boolean, searching: Boolean, hour: Int, restMs: Long,
        greetedAgoMs: Long?): BlobPose {
        when (agent) {
            is AgentState.Planning -> return BlobPose(BlobMood.THINKING, false)
            is AgentState.Acting -> return BlobPose(BlobMood.TALKING, false)
            is AgentState.Confirming, is AgentState.Asking -> return BlobPose(BlobMood.UNSURE, true)
            is AgentState.Done -> return BlobPose(BlobMood.HAPPY, true)
            is AgentState.Failed -> return BlobPose(BlobMood.ALARMED, true)
            else -> {}
        }
        when (session) {
            is AssistantSession.State.Running -> return BlobPose(if (streaming) BlobMood.TALKING else BlobMood.THINKING, false)
            is AssistantSession.State.Ready -> return BlobPose(BlobMood.HAPPY, true)
            is AssistantSession.State.Failed -> return BlobPose(BlobMood.ALARMED, true)
            else -> {}
        }
        if (greetedAgoMs != null && greetedAgoMs in 0 until GREETING_MS) return BlobPose(BlobMood.HAPPY, true)
        if (searching) return BlobPose(BlobMood.LISTENING, false)
        val peeking = Math.floorMod(restMs, PEEK_EVERY_MS) >= PEEK_EVERY_MS - PEEK_MS
        return BlobPose(if (night(hour)) BlobMood.SLEEPY else BlobMood.IDLE, peeking)
    }

    fun night(hour: Int): Boolean = hour >= 23 || hour < 6

    /** What a screen reader is told. */
    fun describe(pose: BlobPose): String = "Assistant, ${pose.mood.label}"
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

    /** Moves [dt] seconds toward [pose] at time [t] (seconds, any origin). [shake] is a number in -1..1 for the alarmed jitter. */
    fun step(dt: Float, t: Float, pose: BlobPose, shake: Float = 0f, palette: IntArray = pose.mood.palette) {
        val mood = pose.mood
        if (!seeded) { seeded = true; setColours(palette, 1f); glow = mood.glow; spin = mood.spin; ridges = mood.ridges }
        if (pose.eyes) face = mood.face
        eye += ((if (pose.eyes) 1f else 0f) - eye) * min(1f, dt * 4f)
        val calm = 1f - eye
        spin += (mood.spin * calm - spin) * min(1f, dt * 3.5f)
        ridges += (mood.ridges * (1f - eye) - ridges) * min(1f, dt * 3.5f)
        glow += (mood.glow - glow) * min(1f, dt * 3.5f)
        setColours(palette, min(1f, dt * 2.5f))
        val direction = if (mood.wobble && sin(t * .9f) < 0f) -1f else 1f
        val racing = if (mood.jitter && calm > .5f) 1f + .5f * sin(t * 29f) else 1f
        phase = (phase + direction * dt * (.12f * calm + spin * 4.2f) * racing) % TAU
        var height = ridges
        if (mood.pulse && calm > .5f) height *= .45f + .8f * abs(sin(t * 8.5f) * sin(t * 3.3f))
        amp = .02f * calm + .26f * height
        sharp = 1.2f + 2.6f * height
        offsetY = if (mood.bounce) -.1f * abs(sin(t * 4.4f)) * (.4f + .6f * calm) else 0f
        if (face == BlobEyes.HAPPY && eye > .5f) offsetY -= .03f * abs(sin(t * 5f))
        offsetX = if (mood.jitter && calm > .5f) shake * .015f else 0f
        val blinks = face == BlobEyes.NEUTRAL || face == BlobEyes.CURIOUS
        blink = if (blinks && t % 3.9f < .13f) .12f else 1f
        lookX = when (face) { BlobEyes.NEUTRAL -> .035f * sin(t * .8f); BlobEyes.CURIOUS -> .05f; else -> 0f }
        lookY = when (face) { BlobEyes.NEUTRAL -> .02f * sin(t * .5f); BlobEyes.CURIOUS -> -.06f; else -> 0f }
    }

    private fun setColours(palette: IntArray, k: Float) {
        for (i in 0 until 6) {
            val c = palette[i]
            val rgb = floatArrayOf((c shr 16 and 0xFF) / 255f, (c shr 8 and 0xFF) / 255f, (c and 0xFF) / 255f)
            for (j in 0 until 3) colours[i * 3 + j] += (rgb[j] - colours[i * 3 + j]) * k
        }
    }

    private companion object { const val TAU = 6.2831855f }
}
