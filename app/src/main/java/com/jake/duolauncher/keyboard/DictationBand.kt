package com.jake.duolauncher.keyboard

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** The colours and the easing of the dictation band, kept apart from drawing so they are tested. Colours are ARGB ints. The glow is the
 * keyboard's accent (the wallpaper's colour, when that is on) made bright and saturated enough to read as light, or a fresh green after
 * Pixel's voice typing when there is no accent or the accent is a grey; on the dark keyboard it is lighter with a near-white core, on
 * the light one deeper (a white glow vanishes on a pale panel) with a paler core. The Done button is the glow darkened until a
 * white tick stands out on it.
 */
internal object DictationGlow {
    /** The glow without an accent: the fresh green of Rambler. */
    const val DEFAULT = 0xFF2FD27A.toInt()
    const val WHITE = 0xFFFFFFFF.toInt()
    /** The least contrast the white tick keeps on the Done button (3:1 is the rule for graphics; a little more for margin). */
    const val TICK_CONTRAST = 3.2f

    /** The glow's main colour. A near-grey accent (a black-and-white wallpaper) has no hue worth glowing in, so the default stands. */
    fun base(accent: Int?, dark: Boolean): Int {
        val (h, s0, _) = hsl(if (accent == null || hsl(accent)[1] < .12f) DEFAULT else accent)
        val s = max(s0, .62f).coerceAtMost(.9f)
        if (dark) return fromHsl(h, s, .6f)
        // On the light keyboard a bright hue (yellow, cyan) is darkened until it stands off the pale panel.
        var l = .44f
        while (contrast(fromHsl(h, s, l), LIGHT_PANEL) < 1.9f && l > .2f) l -= .02f
        return fromHsl(h, s, l)
    }

    /** The light keyboard's panel, which the glow must stand off. */
    private const val LIGHT_PANEL = 0xFFF4F5F8.toInt()

    /** The bright middle of the band: nearly white on the dark keyboard, a pale tint of [base] on the light one. */
    fun core(base: Int, dark: Boolean): Int = mix(base, WHITE, if (dark) .74f else .62f)

    /** The Done button's fill: [base] made darker, a step at a time, until a white tick on it has at least [TICK_CONTRAST]. */
    fun doneFill(base: Int): Int {
        val (h, s, l0) = hsl(base)
        var l = min(l0, .5f)
        var fill = fromHsl(h, s, l)
        while (contrast(WHITE, fill) < TICK_CONTRAST && l > 0f) { l = (l - .02f).coerceAtLeast(0f); fill = fromHsl(h, s, l) }
        return fill
    }

    /** Eases the shown loudness toward [target] over [dt] seconds: it rises quickly (a syllable lands within a frame or two) and falls
     * more slowly, so the band breathes with speech instead of flickering with every sample. Frame-rate independent: two half steps
     * land where one whole step does.
     */
    fun ease(current: Float, target: Float, dt: Float): Float {
        val tau = if (target > current) .06f else .22f
        return current + (target - current) * (1f - exp(-dt / tau))
    }

    /** The loudness as the band shows it: quiet speech is lifted a little so ordinary talking fills the band. */
    fun shape(level: Float): Float = level.coerceIn(0f, 1f).pow(.7f)

    fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int) = ((a ushr shift and 255) * (1 - t) + (b ushr shift and 255) * t + .5f).toInt().coerceIn(0, 255)
        return (255 shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    fun luminance(c: Int): Float {
        fun lin(v: Int): Float { val x = v / 255f; return if (x <= .04045f) x / 12.92f else ((x + .055f) / 1.055f).pow(2.4f) }
        return .2126f * lin(c ushr 16 and 255) + .7152f * lin(c ushr 8 and 255) + .0722f * lin(c and 255)
    }

    fun contrast(a: Int, b: Int): Float { val x = luminance(a); val y = luminance(b); return (max(x, y) + .05f) / (min(x, y) + .05f) }

    /** Hue (0..360), saturation and lightness (0..1). */
    fun hsl(c: Int): FloatArray {
        val r = (c ushr 16 and 255) / 255f; val g = (c ushr 8 and 255) / 255f; val b = (c and 255) / 255f
        val hi = max(r, max(g, b)); val lo = min(r, min(g, b)); val l = (hi + lo) / 2f; val d = hi - lo
        if (d < 1e-6f) return floatArrayOf(0f, 0f, l)
        val s = d / (1f - kotlin.math.abs(2f * l - 1f))
        val h = when (hi) { r -> ((g - b) / d).mod(6f); g -> (b - r) / d + 2f; else -> (r - g) / d + 4f } * 60f
        return floatArrayOf(h, s.coerceIn(0f, 1f), l)
    }

    fun fromHsl(h: Float, s: Float, l: Float): Int {
        val c = (1f - kotlin.math.abs(2f * l - 1f)) * s; val x = c * (1f - kotlin.math.abs((h / 60f).mod(2f) - 1f)); val m = l - c / 2f
        val (r, g, b) = when ((h.mod(360f) / 60f).toInt()) { 0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x) }
        fun ch(v: Float) = ((v + m) * 255f + .5f).toInt().coerceIn(0, 255)
        return (255 shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    }
}

/** Whether the system's animations are on; "Remove animations" sets the animator scale to 0, and the band then holds still. */
@Composable
private fun animationsOn(): Boolean {
    val context = LocalContext.current
    return remember { android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f }
}

/** How long the band takes to fade away when a dictation ends. */
private const val FadeOutMs = 180

/** Whether the lane should show the dictation band: while a dictation is under way, and for a moment after it ends so the band can
 * fade out instead of vanishing (not at all when animations are off).
 */
@Composable
internal fun dictationLaneShown(ui: KeyboardUiState): Boolean {
    val on = ui.dictation != DictationPhase.OFF
    val animate = animationsOn()
    var lingering by remember { mutableStateOf(false) }
    LaunchedEffect(on) { if (on) lingering = animate else { delay(FadeOutMs.toLong()); lingering = false } }
    return on || lingering
}

/** The moving parts of the band, written once a frame by its clock and read only while drawing, so a change in loudness repaints the
 * band and nothing else. [level] is the eased loudness; [waveA] and [waveB] are the phases of the undulation (they run faster when the
 * voice is loud, accumulated rather than multiplied so a change in speed never jumps); [calm] goes from 0 (listening) to 1 (writing);
 * [sweep] is where the writing shimmer is along the band, 0 to 1.
 */
private class BandClock {
    val level = mutableFloatStateOf(0f)
    val waveA = mutableFloatStateOf(0f)
    val waveB = mutableFloatStateOf(0f)
    val calm = mutableFloatStateOf(0f)
    val sweep = mutableFloatStateOf(0f)

    fun step(dt: Float, listening: Boolean, raw: Float) {
        val l = DictationGlow.ease(level.floatValue, if (listening) DictationGlow.shape(raw) else 0f, dt); level.floatValue = l
        val c = calm.floatValue; val calmed = c + ((if (listening) 0f else 1f) - c) * (1f - exp(-dt / .25f)); calm.floatValue = calmed
        val speed = (1f + 2.4f * l) * (1f - .55f * calmed)
        waveA.floatValue += dt * 1.15f * speed
        waveB.floatValue += dt * .85f * speed
        sweep.floatValue = (sweep.floatValue + dt / 1.6f) % 1f
    }
}

/** How far the glow may spill above and below the lane: the panel's top padding is 7 dp and the gap to the keys 11 dp. */
private val Bleed = 6.dp

/** Pixel's "Rambler" voice typing, in the lane above the keys: a round ✕ to cancel at the left, a strong round ✓ at the right, and
 * between them a soft band of light, the keyboard's accent with a pale core and a faint halftone grain, whose edges undulate slowly
 * like a liquid and which swells and brightens with the voice. When ✓ has been tapped and the words are being written down the band
 * settles into a thin calm line with a shimmer travelling along it, and the ✓ becomes a quiet spinner. It blooms in when dictation
 * starts and fades out when it ends; with animations off it holds still and only its brightness follows the voice.
 *
 * The band is painted, not composed: one clock ticks each frame and the paths are refilled in place, so listening costs a redraw of
 * the lane and no allocation. The glow is three nested ribbons in a blurred layer (a wide faint haze, the colour, the bright core),
 * made taller than the lane so the blur is not cut off; the grain is a grid of dots seen through a soft mask as thick as the band, in a
 * layer of its own on top.
 */
@Composable
internal fun RowScope.DictationBand(ui: KeyboardUiState, dark: Boolean, ink: Color, pill: Color, pressedGlow: Color, actions: KeyboardActions) {
    val animate = animationsOn()
    // While fading out the phase is OFF; the band keeps the look of the phase it was in.
    val last = remember { arrayOf(DictationPhase.LISTENING) }
    val phase = if (ui.dictation == DictationPhase.OFF) last[0] else ui.dictation.also { last[0] = it }
    val leaving = ui.dictation == DictationPhase.OFF
    val listening = phase == DictationPhase.LISTENING
    val listeningNow by rememberUpdatedState(listening)

    val base = remember(ui.accent, dark) { DictationGlow.base(ui.accent, dark) }
    val glow = Color(base)
    val core = Color(DictationGlow.core(base, dark))
    val haze = Color(if (dark) base else DictationGlow.mix(base, DictationGlow.WHITE, .2f))
    // The grain: darker specks in the pale core on the dark keyboard, pale ones in the colour on the light one.
    val grain = Color(if (dark) DictationGlow.mix(base, 0xFF000000.toInt(), .1f) else DictationGlow.mix(base, DictationGlow.WHITE, .85f))
    val doneFill = Color(DictationGlow.doneFill(base))

    val appear = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(leaving) {
        if (!animate) return@LaunchedEffect
        if (leaving) appear.animateTo(0f, tween(FadeOutMs)) else appear.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
    }

    val clock = remember { BandClock() }
    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        var last = 0L
        while (true) withFrameNanos { now ->
            val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceIn(0f, .05f); last = now
            clock.step(dt, listeningNow, ui.dictationLevel)
        }
    }

    val rowAlpha = Modifier.graphicsLayer { alpha = appear.value.coerceIn(0f, 1f) }
    BandButton(Icons.Rounded.Close, "Cancel dictation", "dictation-cancel", pill, ink, pressedGlow, enabled = !leaving, ui, actions, rowAlpha) {
        actions.dictationCancel()
    }

    val state = when (phase) { DictationPhase.WRITING -> "Writing down what you said"; DictationPhase.TIDYING -> "Tidying"; else -> "Listening" }
    Box(Modifier.weight(1f).fillMaxHeight().testTag("dictation-band").semantics { stateDescription = state; contentDescription = "Dictation" }
        .layout { measurable, constraints ->
            // Drawn taller than the lane, laid out at the lane's height: the glow spills a little without moving anything.
            val bleed = Bleed.roundToPx(); val h = constraints.maxHeight + 2 * bleed
            val p = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
            layout(p.width, constraints.maxHeight) { p.place(0, -bleed) }
        }
        .graphicsLayer { val a = appear.value.coerceIn(0f, 1f); alpha = a; scaleX = .35f + .65f * a; scaleY = .6f + .4f * a }) {
        val blurPx = with(androidx.compose.ui.platform.LocalDensity.current) { 5.dp.toPx() }
        val blur = remember(blurPx) { BlurEffect(blurPx, blurPx, TileMode.Decal) }
        // The glow: blurred, so it reads as light rather than as a shape.
        Box(Modifier.matchParentSize().graphicsLayer { renderEffect = blur; clip = false }.drawWithCache {
            val haloPath = Path(); val colourPath = Path(); val corePath = Path(); val sparkPath = Path()
            val unit = 1.dp.toPx()
            // The ends fade out sideways rather than coming to a point.
            fun fading(c: Color) = Brush.horizontalGradient(0f to c.copy(alpha = 0f), .14f to c, .86f to c, 1f to c.copy(alpha = 0f))
            val hazeBrush = fading(haze); val glowBrush = fading(glow); val coreBrush = fading(core)
            onDrawBehind {
                val f = frame(clock, animate, listening, ui.dictationLevel)
                val cy = size.height / 2f
                ribbon(haloPath, size.width, cy, f.half * 2.3f, f, unit, spark = false)
                ribbon(colourPath, size.width, cy, f.half * 1.35f, f, unit, spark = false)
                ribbon(corePath, size.width, cy, f.half * .55f, f, unit, spark = false)
                drawPath(haloPath, hazeBrush, alpha = (if (dark) .42f else .38f) * f.bright)
                drawPath(colourPath, glowBrush, alpha = (if (dark) .9f else .72f) * f.bright)
                drawPath(corePath, coreBrush, alpha = f.bright)
                if (f.calm > .01f) { ribbon(sparkPath, size.width, cy, f.half * 1.2f, f, unit, spark = true); drawPath(sparkPath, core, alpha = f.calm) }
            }
        })
        // The halftone grain: dots seen through a soft mask as thick as the band, fading toward its edges and its ends.
        Box(Modifier.matchParentSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; alpha = if (dark) .4f else .5f }.drawWithCache {
            val unit = 1.dp.toPx(); val gap = 3.4f * unit; val cy = size.height / 2f; val reach = 12 * unit
            val dots = ArrayList<Offset>()
            var row = 0; var y = cy - reach
            while (y <= cy + reach) { var x = if (row % 2 == 0) 0f else gap / 2f; while (x < size.width) { dots += Offset(x, y); x += gap }; y += gap * .87f; row++ }
            val across = Brush.verticalGradient(0f to Color.Transparent, .5f to Color.White, 1f to Color.Transparent, startY = cy - reach, endY = cy + reach)
            val along = Brush.horizontalGradient(0f to Color.Transparent, .2f to Color.White, .8f to Color.White, 1f to Color.Transparent)
            val band = Offset(0f, cy - reach); val bandSize = androidx.compose.ui.geometry.Size(size.width, 2 * reach)
            onDrawBehind {
                val f = frame(clock, animate, listening, ui.dictationLevel)
                scale(1f, (f.half * .85f / 12f).coerceIn(.1f, 1f), pivot = Offset(size.width / 2f, cy)) { drawRect(across, band, bandSize, alpha = f.bright) }
                drawPoints(dots, PointMode.Points, grain, strokeWidth = 1.3f * unit, cap = StrokeCap.Round, blendMode = BlendMode.SrcIn)
                drawRect(along, blendMode = BlendMode.DstIn)
            }
        })
    }

    if (listening) BandButton(Icons.Rounded.Check, "Done", "dictation-done", doneFill, Color.White, Color(0x33000000), enabled = !leaving, ui, actions, rowAlpha) {
        actions.dictationDone()
    } else Box(Modifier.width(48.dp).fillMaxHeight().then(rowAlpha).testTag("dictation-working"), contentAlignment = Alignment.Center) {
        // Quiet: the words are being written down; the band carries the state, so this says nothing to a screen reader.
        Box(Modifier.size(34.dp).clip(CircleShape).background(pill).drawBehind {
            val r = 8.dp.toPx(); val w = 2.dp.toPx()
            val turn = if (animate) clock.sweep.floatValue * 360f * 1.6f else 0f
            drawArc(glow.copy(alpha = .9f), turn, 100f, false, topLeft = Offset(center.x - r, center.y - r), size = androidx.compose.ui.geometry.Size(2 * r, 2 * r),
                style = Stroke(w, cap = StrokeCap.Round))
        })
    }
}

/** One frame's look of the band: the half-thickness in px-per-dp units, the brightness 0..1, how calm (writing) it is, and the wave state. */
private class BandFrame { var half = 0f; var bright = 0f; var calm = 0f; var waveA = 0f; var waveB = 0f; var amp = 0f; var sweep = 0f }
private val SharedFrame = BandFrame()

/** Reads the clock (subscribing the draw to it) into a frame. Without animations the band is still: a fixed shape at a middling
 * thickness whose brightness alone follows the voice.
 */
private fun frame(clock: BandClock, animate: Boolean, listening: Boolean, rawLevel: Float): BandFrame = SharedFrame.apply {
    if (!animate) {
        val l = if (listening) DictationGlow.shape(rawLevel) else 0f
        half = 4.5f; bright = if (listening) .45f + .55f * l else .7f; calm = 0f; waveA = 1.3f; waveB = .4f; amp = .3f; sweep = 0f
        return@apply
    }
    val l = clock.level.floatValue; val c = clock.calm.floatValue
    calm = c; waveA = clock.waveA.floatValue; waveB = clock.waveB.floatValue; sweep = clock.sweep.floatValue
    val listenHalf = 3.6f + 6f * l
    half = listenHalf + (2.2f - listenHalf) * c
    amp = (.38f + .5f * l) * (1f - .6f * c)
    bright = (.62f + .38f * l) * (1f - c) + .8f * c
}

private fun smooth(e0: Float, e1: Float, x: Float): Float { val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f); return t * t * (3f - 2f * t) }

private const val TAU = (2 * PI).toFloat()

/** Refills [path] with the band's ribbon: [half] dp thick each side of [cy] at its fullest, thinning to nothing at both ends, its top and
 * bottom edges each a sum of slow waves so it undulates like a liquid. While writing, a swelling travels along it with the shimmer; with
 * [spark] the ribbon is that swelling alone, the bright highlight of the shimmer.
 */
private fun ribbon(path: Path, w: Float, cy: Float, half: Float, f: BandFrame, unit: Float, spark: Boolean) {
    path.rewind()
    if (w <= 0f) return
    val n = (w / (3f * unit)).toInt().coerceIn(24, 180)
    val s = -.15f + 1.3f * f.sweep
    val a = f.waveA; val b = f.waveB
    // Top edge, left to right, then the bottom edge back.
    for (pass in 0..1) for (j in 0..n) {
        val i = if (pass == 0) j else n - j
        val u = i / n.toFloat(); val x = u * w
        val g = exp(-((u - s) / .08f).let { it * it })
        val env = if (spark) .9f * g else (.35f + .65f * smooth(0f, .3f, u) * smooth(0f, .3f, 1f - u)) * (1f + 1.1f * g * f.calm)
        val wave = if (pass == 0) .55f * sin(u * TAU * 1.3f + a) + .3f * sin(u * TAU * 2.7f - b * 1.4f + 1.1f) + .15f * sin(u * TAU * 5.1f + a * 2.1f)
            else .55f * sin(u * TAU * 1.1f - b + 2f) + .3f * sin(u * TAU * 3.1f + a * 1.2f) + .15f * sin(u * TAU * 4.6f - b * 1.8f + .4f)
        val drift = half * .3f * f.amp * sin(u * TAU * .8f + a * .7f) * unit
        val edge = half * unit * env * max(.15f, 1f + f.amp * wave)
        val y = cy + drift + if (pass == 0) -edge else edge
        if (i == 0 && pass == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
}

/** A round button at an end of the band: a 34 dp circle in a hit area the lane's full height and 48 dp wide. Like the lane's other
 * buttons it ticks as the finger lands and acts when it lifts; screen readers get its name and a click action.
 */
@Composable
private fun BandButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, tag: String, fill: Color, tint: Color, pressedGlow: Color,
    enabled: Boolean, ui: KeyboardUiState, actions: KeyboardActions, modifier: Modifier, onClick: () -> Unit) {
    val click by rememberUpdatedState(onClick)
    val live by rememberUpdatedState(enabled)
    var pressed by remember { mutableStateOf(false) }
    Box(Modifier.width(48.dp).fillMaxHeight().then(modifier)
        .semantics { contentDescription = description; role = Role.Button; onClick { if (live) click(); live } }
        .pointerInput(Unit) { awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            if (!live) return@awaitEachGesture
            pressed = true; actions.haptic(HapticKind.MODIFIER)
            val up = waitForUpOrCancellation(); pressed = false
            if (up != null && live) { ui.touches.landed(); click() }
        } }
        .testTag(tag), contentAlignment = Alignment.Center) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(fill).drawBehind { if (pressed) drawRect(pressedGlow) }, contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        }
    }
}
