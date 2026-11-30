package com.jake.duolauncher.widgets

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The orb's sums, apart from the drawing. Its outline is a circle whose rim ripples: the creature's ridges ([BlobMotion.amp]) become the
 * depth of the ripple and their travel ([BlobMotion.phase]) carries it round. Pure, so it is unit-tested.
 */
internal object BlobOrbRules {
    const val POINTS = 72
    /** The body's radius as a share of the widget's shorter side, before a breath or a ripple. */
    const val BODY = .33f

    /** How far the rim is from the centre at [theta], as a multiple of the radius: 1 all round when it is calm, lobed when it is worked up. */
    fun rim(theta: Float, amp: Float, phase: Float): Float {
        val a = max(0f, amp - .03f)
        return 1f + a * (.42f * sin(3f * theta + phase * 2f) + .26f * sin(5f * theta - phase * 3f) + .12f * sin(8f * theta + phase * 5f))
    }
    /** How far beyond the body's radius the fluid's picture reaches each way, so a rippling rim is always filled. */
    const val SPREAD = 1.25f
}

/**
 * The fluid inside the orb: [SIZE] by [SIZE] pixels, drawn stretched and smoothed to fill it, which suits what it is (soft wisps with no
 * edges). Each pixel is a few sines of a place that other sines have pushed about, so pale wisps wind through a deeper body and flow as
 * [BlobMotion.phase] runs; the creature's ridges ([BlobMotion.amp]) stir it harder, and its glow makes more of it pale. It goes from the
 * mood's deep colour through its middle one to its palest. Some two thousand pixels of a few table look-ups each, and none of the creature's solving.
 * It is what phones before Android 13 are given; later ones draw the fluid at the screen's own pixels ([BlobOrbShader]). Pure, so it is unit-tested.
 */
internal class BlobOrbField {
    val pixels = IntArray(SIZE * SIZE)

    fun render(m: BlobMotion) {
        // Whole multiples of the phase only: it wraps at a full turn, and the fluid must not jump when it does.
        val a = m.phase
        val stir = .22f + 1.5f * m.amp
        val c = m.colours
        val contrast = 1.05f + .5f * m.glow; val lift = .14f * (m.glow - .5f)
        for (py in 0 until SIZE) for (px in 0 until SIZE) {
            val u = (px + .5f) / SIZE * 2f - 1f; val v = (py + .5f) / SIZE * 2f - 1f
            val wx = u + stir * (.55f * BlobRaster.tsin(1.7f * v + a) + .3f * BlobRaster.tsin(3.1f * u - 2f * a + 1f))
            val wy = v + stir * (.55f * BlobRaster.tsin(1.9f * u - a + 2f) + .3f * BlobRaster.tsin(2.7f * v + 2f * a))
            var n = .5f + .26f * BlobRaster.tsin(2.1f * wx + 1.4f * wy + a) + .16f * BlobRaster.tsin(3.6f * wy - 2.2f * wx - 2f * a + .7f) +
                .09f * BlobRaster.tsin(6.3f * wx + 4.1f * wy + 3f * a)
            // Paler toward the upper left, deeper toward the lower right, so it is never one flat colour.
            n += .16f * (-.5f * u - .7f * v)
            n = ((n - .5f) * contrast + .5f + lift).coerceIn(0f, 1f)
            // Deep to middle to pale, each change eased.
            val low = n < .5f
            val k = (if (low) n * 2f else n * 2f - 1f).let { it * it * (3f - 2f * it) }
            val from = if (low) 6 else 9; val to = if (low) 9 else 15
            val r = c[from] + (c[to] - c[from]) * k; val g = c[from + 1] + (c[to + 1] - c[from + 1]) * k; val b = c[from + 2] + (c[to + 2] - c[from + 2]) * k
            pixels[py * SIZE + px] = (0xFF shl 24) or ((r * 255f + .5f).toInt().coerceIn(0, 255) shl 16) or ((g * 255f + .5f).toInt().coerceIn(0, 255) shl 8) or
                (b * 255f + .5f).toInt().coerceIn(0, 255)
        }
    }

    companion object { const val SIZE = 48 }
}

/**
 * The orb's fluid worked out by the graphics chip for every screen pixel of the disc (Android 13 and later), so it is as fine as the
 * screen. Mostly it is two clean tones, the mood's pale colour and its vivid one, with a soft, wandering boundary between them; where they
 * meet there are fine streaks, drawn out lengthways like mist. Slow noise pushes the whole of it about as [BlobMotion.flow] runs; the
 * creature's ridges stir it harder and its glow gives the pale more room. It is one small sum a pixel over the disc alone, a few times a
 * second: unlike the first, GPU-drawn creature, which stepped a line of sight through a solid for every pixel of the widget on every frame.
 */
@androidx.annotation.RequiresApi(33)
internal class BlobOrbShader {
    private val shader = android.graphics.RuntimeShader(SOURCE)

    fun brush(m: BlobMotion, centre: Offset, reach: Float): Brush {
        shader.setFloatUniform("centre", centre.x, centre.y)
        shader.setFloatUniform("reach", reach)
        shader.setFloatUniform("flow", m.flow)
        shader.setFloatUniform("stir", m.amp)
        shader.setFloatUniform("glow", m.glow)
        val c = m.colours
        shader.setFloatUniform("vivid", c[9], c[10], c[11])
        shader.setFloatUniform("soft", c[12], c[13], c[14])
        shader.setFloatUniform("pale", c[15], c[16], c[17])
        return androidx.compose.ui.graphics.ShaderBrush(shader)
    }

    private companion object {
        const val SOURCE = """
uniform float2 centre; uniform float reach; uniform float flow; uniform float stir; uniform float glow;
uniform float3 vivid; uniform float3 soft; uniform float3 pale;
float hash(float2 p) { p = fract(p * float2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }
float noise(float2 p) {
    float2 i = floor(p); float2 f = fract(p); f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), f.x), mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), f.x), f.y);
}
float fbm3(float2 p) { float v = 0.0; float a = 0.5; for (int i = 0; i < 3; i++) { v += a * noise(p); p = p * 2.03 + float2(17.1, 9.2); a *= 0.5; } return v / 0.875; }
float fbm5(float2 p) { float v = 0.0; float a = 0.5; for (int i = 0; i < 5; i++) { v += a * noise(p); p = p * 2.03 + float2(17.1, 9.2); a *= 0.5; } return v / 0.96875; }
half4 main(float2 xy) {
    float2 p = (xy - centre) / reach;
    float t = flow;
    // Slow noise that pushes everything about.
    float2 push = float2(fbm3(p * 1.2 + float2(3.0, t * 0.16)), fbm3(p * 1.2 + float2(-t * 0.13, 8.0))) - 0.5;
    float2 q = p + push * (1.1 + 2.2 * stir);
    // The big shapes: which of the two tones a place is. Pale gathers above and to the left.
    float n = fbm3(q * 0.95 + float2(t * 0.07, -t * 0.11)) + 0.30 * (-0.45 * p.x - 0.9 * p.y) + 0.10 * (glow - 0.5);
    // Fine streaks, long one way and close the other, only where the tones meet.
    float edge = 1.0 - smoothstep(0.0, 0.3, abs(n - 0.5));
    n += (fbm5(float2(q.x * 2.6 + q.y * 0.8, q.y * 0.9) + float2(0.0, -t * 0.3)) - 0.5) * 0.17 * edge;
    float k = smoothstep(0.30, 0.70, n);
    float3 colour = mix(vivid, soft, smoothstep(0.0, 0.6, k));
    colour = mix(colour, pale, smoothstep(0.3, 1.0, k));
    return half4(colour, 1.0);
}
"""
    }
}

private fun BlobMotion.colour(i: Int, alpha: Float = 1f) = Color(colours[i * 3].coerceIn(0f, 1f), colours[i * 3 + 1].coerceIn(0f, 1f), colours[i * 3 + 2].coerceIn(0f, 1f), alpha.coerceIn(0f, 1f))

/**
 * The assistant as an orb: a flat disc of flowing fluid ([BlobOrbField]), pale wisps winding through a deeper colour, in place of the
 * dithered creature. It is the same animal underneath ([BlobMotion]): its colour is the mood, the fluid flows as fast as the creature's
 * ridges turn and is stirred as hard as they stand, its rim ripples with them, it glows as brightly, and it has the same eyes, the same
 * sleep and the same reactions.
 */
internal fun DrawScope.drawOrb(m: BlobMotion, path: Path, fluid: androidx.compose.ui.graphics.ImageBitmap, sharp: ((BlobMotion, Offset, Float) -> Brush)?) {
    val r = size.minDimension * BlobOrbRules.BODY * (1f + m.swell)
    val unit = r / .62f   // the creature's own units, so its eyes and its hops land where they do on the creature
    val c = Offset(center.x + m.offsetX * unit, center.y + (m.offsetY + .03f) * unit)
    // The glow round it: wide and bright when it is worked up, barely there asleep.
    val halo = r * (1.25f + .35f * m.glow)
    drawCircle(Brush.radialGradient(0f to m.colour(3, .34f * m.glow), .68f to m.colour(3, .16f * m.glow), 1f to m.colour(3, 0f), center = c, radius = halo), halo, c)
    path.rewind()
    for (i in 0 until BlobOrbRules.POINTS) {
        val theta = i * 6.2831855f / BlobOrbRules.POINTS
        val d = r * BlobOrbRules.rim(theta, m.amp, m.phase)
        val x = c.x + d * cos(theta); val y = c.y + d * sin(theta)
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    // A flat disc of fluid, as wide as its rim at any moment: no shading, no highlight.
    if (sharp != null) drawPath(path, sharp(m, c, r * BlobOrbRules.SPREAD)) else clipPath(path) {
        val half = r * BlobOrbRules.SPREAD
        drawImage(fluid, dstOffset = androidx.compose.ui.unit.IntOffset((c.x - half).toInt(), (c.y - half).toInt()),
            dstSize = androidx.compose.ui.unit.IntSize((half * 2f).toInt() + 1, (half * 2f).toInt() + 1), filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium)
    }
    drawEyes(m, c, unit)
    if (m.zs >= 0f) drawZs(m, c, r)
}

private fun DrawScope.drawEyes(m: BlobMotion, c: Offset, unit: Float) {
    val dark = m.colour(0)
    // Asleep, its eyes are two closed lines, each a shallow curve with its ends turned up.
    if (m.doze > .6f && m.eye < .3f && m.twirl < .2f) {
        for (s in floatArrayOf(-1f, 1f)) drawArc(dark, 20f, 140f, false, Offset(c.x + (s * .21f - .1f) * unit, c.y - .1f * unit), Size(.2f * unit, .13f * unit),
            style = Stroke(.045f * unit, cap = StrokeCap.Round))
        return
    }
    if (m.eye < .05f) return
    for (s in floatArrayOf(-1f, 1f)) {
        val at = Offset(c.x + (s * .21f + m.lookX) * unit, c.y + (-.09f + m.lookY) * unit)
        if (m.face == BlobEyes.HAPPY) {
            // Smiling eyes: two arches, which open as they come.
            val w = .19f * unit
            drawArc(dark, 200f, 140f * m.eye, false, Offset(at.x - w / 2f, at.y - .02f * unit), Size(w, w * .95f), style = Stroke(.055f * unit, cap = StrokeCap.Round))
            continue
        }
        val rx = unit * when (m.face) { BlobEyes.CURIOUS -> if (s < 0f) .065f else .105f; BlobEyes.SURPRISED -> .11f; else -> .082f }
        val ry = max(.006f * unit, rx * 1.25f * m.eye * m.blink)
        drawOval(dark, Offset(at.x - rx, at.y - ry), Size(rx * 2f, ry * 2f))
        if (m.eye > .7f && m.blink > .5f) drawCircle(m.colour(5), rx * .3f, Offset(at.x - rx * .3f, at.y - ry * .4f))
    }
}

/** Three Z's, one after another, each rising from its upper right, growing as it goes and fading at the end. */
private fun DrawScope.drawZs(m: BlobMotion, c: Offset, r: Float) {
    for (k in 0 until 3) {
        val age = m.zs - k * .75f
        if (age < 0f || age > 2.4f) continue
        val side = r * (.16f + .05f * age)
        val left = c.x + r * (.62f + .16f * age); val top = c.y - r * (.72f + .3f * age)
        val ink = m.colour(4, min(1f, (1f - age / 2.4f) * 1.6f)); val pen = side * .2f
        drawLine(ink, Offset(left, top), Offset(left + side, top), pen, StrokeCap.Round)
        drawLine(ink, Offset(left + side, top), Offset(left, top + side), pen, StrokeCap.Round)
        drawLine(ink, Offset(left, top + side), Offset(left + side, top + side), pen, StrokeCap.Round)
    }
}
