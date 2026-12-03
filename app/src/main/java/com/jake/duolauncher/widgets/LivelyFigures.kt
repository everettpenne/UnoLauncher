package com.jake.duolauncher.widgets

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Whether figures may move here: the widget's persona allows it (Lively Figures, on by default) and Android's animations are not off
 * (Developer options › Animator duration scale at 0, which is also how some people ask for less motion).
 */
@Composable
internal fun livelyAllowed(): Boolean {
    val context = LocalContext.current
    val animations = remember {
        android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }
    return animations && LocalWidgetPersona.current.lively
}

/** The typeface figures fidget in ([Fidget]): the persona's face, which has a weight axis, and its own axes at rest. */
@Immutable
internal data class FidgetAxes(val face: WidgetTypeface, val axes: Map<String, Float>) {
    companion object {
        /** The persona's fidget, or null when its typeface has no weight to swell (or it has none): those figures hop instead. */
        fun of(persona: WidgetPersona): FidgetAxes? =
            WidgetTypefaces.find(persona.typeface)?.takeIf(Fidget::eligible)?.let { FidgetAxes(it, persona.axes) }
    }
}

/** The persona's fidget for the widget being drawn, or null (see [FidgetAxes.of]). */
@Composable
internal fun rememberFidget(): FidgetAxes? {
    val persona = LocalWidgetPersona.current
    return remember(persona.typeface, persona.axes) { FidgetAxes.of(persona) }
}

/**
 * Where figures were last touched, shared by every figure of one face so each can tell how far it is from the finger. [count] goes up
 * with each touch; [at] is the touch in window coordinates. Nothing here is read while drawing, so a touch costs no frame of its own.
 */
@Stable
internal class FigureTouch {
    var count by mutableIntStateOf(0)
    internal var at: Offset = Offset.Unspecified
    internal var coords: LayoutCoordinates? = null
}

@Composable
internal fun rememberFigureTouch(): FigureTouch = remember { FigureTouch() }

/** Counts touches on this layout into [touch], without taking them: the widget's own tap still happens. */
internal fun Modifier.figureTouch(touch: FigureTouch): Modifier = onPlaced { touch.coords = it }.pointerInput(touch) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        touch.at = touch.coords?.takeIf { it.isAttached }?.localToWindow(down.position) ?: Offset.Unspecified
        touch.count++
    }
}

/**
 * One figure's motion: a hop, or with [fidget] a swell, started when [pulse] changes (a touch) or [trigger] does (a new minute), never
 * when it first appears, never where figures may not move and never when not [enabled] (see [rememberFigureMotion]). Both are one-shot animations: at rest nothing runs and nothing redraws.
 */
@Stable
internal class FigureMotion {
    val hop = Animatable(0f)
    val swell = Animatable(0f)
    internal var coords: LayoutCoordinates? = null
    internal var first = true
    internal var lastPulse = 0
}

@Composable
internal fun rememberFigureMotion(index: Int, pulse: Int, trigger: Any?, fidget: FidgetAxes?, touch: FigureTouch?, enabled: Boolean = true): FigureMotion {
    val lively = livelyAllowed()
    val motion = remember { FigureMotion() }
    LaunchedEffect(pulse, trigger) {
        val touched = pulse != motion.lastPulse
        motion.lastPulse = pulse
        if (motion.first) { motion.first = false; return@LaunchedEffect }
        // Not where nothing would draw it either: an animation nobody sees still asks for frames.
        if (!lively || !enabled) return@LaunchedEffect
        if (fidget != null) {
            // From the finger outward on a touch, along the figures on a new minute.
            val wait = if (touched) touch?.let { figureDelay(motion, it) } ?: Fidget.orderDelayMs(index) else Fidget.orderDelayMs(index)
            kotlinx.coroutines.delay(wait)
            motion.swell.animateTo(1f, tween(Fidget.HALF_MS, easing = FastOutSlowInEasing))
            motion.swell.animateTo(0f, tween(Fidget.HALF_MS, easing = LinearOutSlowInEasing))
        } else {
            kotlinx.coroutines.delay(index * 55L)
            motion.hop.snapTo(1f)
            motion.hop.animateTo(0f, spring(dampingRatio = .32f, stiffness = 240f))
        }
    }
    return motion
}

/** How long the figure behind [motion] waits after [touch]: by its distance from the finger, in figure widths. */
private fun figureDelay(motion: FigureMotion, touch: FigureTouch): Long? {
    val c = motion.coords?.takeIf { it.isAttached } ?: return null
    if (!touch.at.isSpecified) return null
    val centre = c.localToWindow(Offset(c.size.width / 2f, c.size.height / 2f))
    return Fidget.delayMs((centre - touch.at).getDistance(), c.size.width.toFloat().coerceAtLeast(1f))
}

/** Places [motion]'s figure, so a touch can tell how far away it is. Placement only: nothing is called while the page scrolls. */
internal fun Modifier.figurePlace(motion: FigureMotion): Modifier = onPlaced { motion.coords = it }

/** [base] as drawn at [motion]'s current swell: the same style at rest, heavier (and narrower) as it swells, in whole steps. */
@Composable
internal fun fidgetStyle(base: TextStyle, fidget: FidgetAxes?, motion: FigureMotion): TextStyle {
    if (fidget == null) return base
    // Read through a derived state, so the figure recomposes once per step (about ten a swell), not once per frame.
    val step by remember(motion) { derivedStateOf { Fidget.step(motion.swell.value) } }
    if (step == 0) return base
    return remember(base, fidget, step) {
        val axes = Fidget.axesAt(fidget.face, fidget.axes, step)
        base.copy(fontFamily = WidgetTypefaces.family(fidget.face.key, axes),
            fontWeight = WidgetTypefaces.declaredWeight(fidget.face, WidgetTypefaces.axisValues(fidget.face, axes)))
    }
}

/** The hop drawn on a figure: up, a little bigger and turned, settling back to [restTilt]. Drawn in the layer, so it never relayouts. */
internal fun Modifier.hopLayer(motion: FigureMotion, index: Int, restTilt: Float): Modifier = graphicsLayer {
    val v = motion.hop.value
    translationY = -size.height * .14f * v
    scaleX = 1f + .10f * v; scaleY = 1f + .10f * v
    rotationZ = restTilt + (if (index % 2 == 0) 7f else -7f) * v
}

/**
 * One figure that moves: when [pulse] changes (a touch) or [trigger] does (a new minute) it hops (jumps up, a little bigger and turned a
 * few degrees, then settles on a loose spring, each figure [index] × 55 ms after the first so the hop runs along the text), or with
 * [fidget] swells and comes back, starting by its distance from the finger. Not when it first appears. It rests turned by [restTilt]
 * degrees. Where figures may not move ([livelyAllowed]) it is drawn still, at its rest tilt.
 */
@Composable
internal fun LivelyFigure(figure: Char, index: Int, pulse: Int, trigger: Any?, style: TextStyle, modifier: Modifier = Modifier, restTilt: Float = 0f,
    fidget: FidgetAxes? = null, touch: FigureTouch? = null) {
    val motion = rememberFigureMotion(index, pulse, trigger, fidget, touch)
    // A swollen figure may be wider than its cell: it draws over its neighbours' margins rather than pushing them along.
    Text(figure.toString(), maxLines = 1, softWrap = false, style = fidgetStyle(style, fidget, motion),
        modifier = modifier.figurePlace(motion).wrapContentWidth(unbounded = true).hopLayer(motion, index, restTilt))
}

/**
 * [text] drawn figure by figure so each can hop ([LivelyFigure]) on a touch and when the text changes, as the Lock Screen clock's
 * playful styles do. With [tabular] every digit sits in a cell as wide as the widest digit in [style], so "11:11" and "10:08" take the same
 * room and the time never jitters as it changes; other characters (a colon, a space) keep their own width. Where figures may not move
 * ([livelyAllowed]: the persona's Lively Figures is off, or animations are off) it is one plain Text (a style with "tnum" keeps its
 * figures one width there).
 *
 * With [fidget] (the persona's typeface has a weight axis, see [rememberFidget]) a figure swells instead of hopping, Pixel's clock's
 * "fidget": heavier and back over half a second, from the finger outward.
 *
 * A screen reader hears [contentDescription] (the text itself by default) once, not figure by figure; pass null when a parent already
 * describes it. [hopOnTouch] lets a touch anywhere on the figures start a hop without taking the touch from the widget's own tap; [pulse]
 * is a counter the caller can bump to start one (its own touch area, a stack turning to it), and [touch] where the caller counts the
 * touches itself, so the swell knows where the finger was.
 */
@Composable
internal fun LivelyFigures(text: String, style: TextStyle, modifier: Modifier = Modifier, pulse: Int = 0, tabular: Boolean = true,
    hopOnTouch: Boolean = true, contentDescription: String? = text, spacing: Dp = 0.dp, restTilt: (Int) -> Float = { 0f },
    fidget: FidgetAxes? = null, touch: FigureTouch? = null) {
    val described = if (contentDescription != null) Modifier.clearAndSetSemantics { this.contentDescription = contentDescription }
        else Modifier.clearAndSetSemantics { }
    if (!livelyAllowed()) {
        // Still, but still even: a persona's face may have no tabular figures of its own, so its digits keep their cells.
        if (tabular && WidgetTypefaces.find(LocalWidgetPersona.current.typeface) != null) FixedCells(text, style, modifier.then(described))
        else Text(text, style = style, maxLines = 1, modifier = modifier.then(described))
        return
    }
    val own = rememberFigureTouch()
    val touches = touch ?: own
    val cell = if (tabular) digitCell(style) else null
    val listen = if (hopOnTouch && touch == null) Modifier.figureTouch(own) else Modifier
    Row(modifier.then(listen).then(described), horizontalArrangement = Arrangement.spacedBy(spacing), verticalAlignment = Alignment.CenterVertically) {
        text.forEachIndexed { index, figure ->
            val inCell = cell != null && figure.isDigit()
            Box(if (inCell) Modifier.width(cell!!) else Modifier, contentAlignment = Alignment.Center) {
                LivelyFigure(figure, index, pulse + touches.count, text, style, restTilt = restTilt(index), fidget = fidget, touch = touches)
            }
        }
    }
}

/** The width of the widest digit in [style], so every digit can sit in a cell that wide. */
@Composable
private fun digitCell(style: TextStyle): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(style, density) { with(density) { (0..9).maxOf { measurer.measure(it.toString(), style).size.width }.toDp() } }
}

/** [text] with each digit in a cell as wide as the widest, and nothing moving. */
@Composable
private fun FixedCells(text: String, style: TextStyle, modifier: Modifier) {
    val cell = digitCell(style)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        text.forEach { c ->
            if (c.isDigit()) Box(Modifier.width(cell), contentAlignment = Alignment.Center) { Text(c.toString(), style = style, maxLines = 1, softWrap = false) }
            else Text(c.toString(), style = style, maxLines = 1, softWrap = false)
        }
    }
}

/**
 * A running figure (a stopwatch, a timer) that must not jitter as it counts: the launcher's own figures are already one width ("tnum"),
 * so they stay one Text; a persona's typeface may not have tabular figures, so its digits are set in even cells. Never moves: it changes
 * too often for a hop. A screen reader hears [text] once.
 */
@Composable
internal fun TabularFigures(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    if (WidgetTypefaces.find(LocalWidgetPersona.current.typeface) == null) { Text(text, style = style, maxLines = 1, modifier = modifier); return }
    FixedCells(text, style, modifier.clearAndSetSemantics { contentDescription = text })
}
