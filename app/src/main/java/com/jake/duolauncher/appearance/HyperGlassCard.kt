package com.jake.duolauncher.appearance

import android.graphics.Bitmap
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.repeatOnLifecycle
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.effect
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * Hyper glass cards (Appearance › Glass › Hyper Glass Cards, off unless chosen): the panels that hold text (the feed, the App Library, menus,
 * the search results) as a nearly clear pane with film grain, in place of the frosted tint. What makes it:
 *
 *  - the wallpaper behind, well blurred, with almost no fill over it ([FILL] of white, where regular glass paints 44 %);
 *  - a fixed grain over the whole pane, in screen pixels, so it is the same size on every card: two tiles of noise of different sizes, one
 *    turned, so the pattern does not come round again within a screen;
 *  - chromatic aberration, as a lens has: everything on the card (its words, its icons, the grain, the picture behind) has its red and
 *    blue read a little to either side of its green, by nothing at the card's middle and by [SPLIT_DP] at its edge, so a word near the
 *    edge has a fringe of colour and one in the middle is clean. The border is drawn over that, plain, so there is no coloured rim;
 *  - a slow drift of the picture behind ([DRIFT] of the card, round a loop every [PERIOD_MS]), stepped a few times a second, and only
 *    while a card is on screen;
 *  - a kick as Home changes page: the colours part further while the pages move ([SPLIT_KICKED_DP]), and come back as they land
 *    ([KICK_MS]).
 *
 * The numbers and the clock's sums are pure, so they are unit-tested.
 */
internal object HyperGlassCards {
    /** Whether the cards are drawn this way now: the setting, with glass on, on Android 13 or later (the shader needs it). */
    var on by mutableStateOf(false)

    const val FILL = .08f
    const val BORDER = .12f
    /** The blur of the live backdrop under a menu or the search results, in dp. 30 px (11 dp) left the icons behind a menu as plain
     *  shapes that its words had to be read across, so it is a little more. */
    const val BLUR_DP = 18f
    /** How far red and blue sit from green at the card's edge, at rest and at the height of a kick, in dp. Nothing at the middle. It was
     *  .0008 of the card's width, read from the blurred picture alone: under a pixel, of something with no edges, so it was never seen. */
    const val SPLIT_DP = 1.1f
    const val SPLIT_KICKED_DP = 4f
    /** A little of the split is sideways everywhere, so the middle of a wide card is not left wholly without it. */
    const val SPLIT_FLOOR = .22f
    const val DRIFT = .003f
    const val PERIOD_MS = 20_000L
    /** How often the drift is stepped. It moves a few pixels over seconds, so more often would only cost frames. */
    const val STEP_MS = 66L
    const val KICK_MS = 420
    const val KICK_IN_MS = 90
    /** How strongly the grain is laid over the pane. */
    const val GRAIN = .4f
    /** How much of a panel's own tint is kept under the grain, so its ink still reads on a wallpaper that is the wrong way round for it. */
    const val SHADE_SHARE = .35f
    /** The same for a card over Home's icons (a menu), which has more behind it to be read across. */
    const val LIVE_SHADE_SHARE = .6f

    /** Where the drift is round its loop, in radians: there is no seam where the loop closes. */
    var phase by mutableFloatStateOf(0f)
        private set
    /** The kick, 1 while Home's pages move and falling to 0 once they land. Read as a card is drawn, so it recomposes nothing. */
    val kick = Animatable(0f)
    /** How many cards are on screen. The clock only runs while there is one. */
    var showing by mutableIntStateOf(0)

    fun phaseAt(ms: Long): Float = ((ms % PERIOD_MS + PERIOD_MS) % PERIOD_MS).toFloat() / PERIOD_MS * (2f * Math.PI.toFloat())
    fun splitDp(kick: Float): Float = SPLIT_DP + (SPLIT_KICKED_DP - SPLIT_DP) * kick.coerceIn(0f, 1f)

    /** How long the drift goes on after Home's pages last moved. At rest it holds still: it moves a few pixels in twenty seconds, which
     *  nobody sees on a still screen, and stepping it redrew every hyper card (the dock among them, live glass and all) fifteen times a
     *  second for as long as Home was showing, which kept the graphics chip half busy on a screen where nothing was happening. */
    const val STIR_LINGER_MS = 2_500L
    /** Whether Home's pages are moving now, and when they last did (uptime). */
    @Volatile private var moving = false
    @Volatile private var stirredAt = 0L
    /** The time the drift has run for, so it carries on from where it stopped instead of jumping to where the clock says it would be. */
    private var driftMs = 0L

    /** Whether the drift should be stepped at [now]: while the pages move and for [STIR_LINGER_MS] after. Pure but for the two fields. */
    internal fun stirring(now: Long): Boolean = moving || now - stirredAt < STIR_LINGER_MS

    internal fun step(dtMs: Long) { driftMs = (driftMs + dtMs.coerceIn(0L, 250L)) % PERIOD_MS; phase = phaseAt(driftMs) }

    /** Home's pages are [moving] or have come to rest: the colours part as a swipe begins and come back once it lands. */
    suspend fun kicked(moving: Boolean) {
        this.moving = moving; stirredAt = android.os.SystemClock.uptimeMillis()
        if (!on && kick.value == 0f) return
        if (moving) kick.animateTo(1f, tween(KICK_IN_MS, easing = LinearEasing)) else kick.animateTo(0f, tween(KICK_MS, easing = LinearEasing))
    }

    /** The sides of the two grain tiles, in pixels: primes, so laid over one another they line up again only every [GRAIN_A] x [GRAIN_B]
     *  pixels, far more than a screen. One tile of 128 repeated showed its pattern across a card. */
    const val GRAIN_A = 181
    const val GRAIN_B = 149
    /** The second tile is turned, so its rows do not run along the first's. */
    const val GRAIN_TURN = 31f

    private fun grainTile(side: Int, seed: Long, turn: Float): android.graphics.Shader {
        val random = java.util.Random(seed)
        val pixels = IntArray(side * side) { val v = (128 + random.nextGaussian() * 46).toInt().coerceIn(0, 255); (0xFF shl 24) or (v shl 16) or (v shl 8) or v }
        val tile = Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888)
        val shader = android.graphics.BitmapShader(tile, android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT)
        if (turn != 0f) shader.setLocalMatrix(android.graphics.Matrix().apply { setRotate(turn) })
        return shader
    }

    /** The grain: two tiles of grey noise of different sizes, one turned, each laid over at [GRAIN] / sqrt 2 so together they are as strong
     *  as one was. The same every time (fixed seeds), so a screenshot test sees the same picture twice. */
    val grainShaders: List<android.graphics.Shader> by lazy { listOf(grainTile(GRAIN_A, 7, 0f), grainTile(GRAIN_B, 11, GRAIN_TURN)) }
    val grain: List<ShaderBrush> by lazy { grainShaders.map { ShaderBrush(it) } }

    /** The glass's thick edge on the feed and the App Library, as on the hyper glass icons: within [BEND_REACH_DP] of the outline each
     *  point looks inwards, straight across the edge, by up to [BEND_DP] at the edge itself, falling away as a square, so the wallpaper
     *  and the grain under the card are drawn in towards its edge; the middle is untouched. The words and pictures on the card are not.
 *  Steepest at the edge, 2 x BEND / REACH: kept under 1, or the picture folds over itself (26 dp of 40 showed streaks). */
    const val BEND_REACH_DP = 40f
    const val BEND_DP = 14f
    /** The most of a card's shorter side the edge may reach in. */
    const val SMALL_REACH = .1f
    /** The icons' narrow blue light just inside the rim: how far in it reaches and how strong it is. */
    const val RIM_REACH_DP = 7f
    const val RIM_ALPHA = .32f

    /** How far a point [insidePx] inside the outline looks inwards: [BEND_DP] at the edge, nothing past [BEND_REACH_DP]. Pure, for the tests. */
    fun bendPx(insidePx: Float, density: Float): Float {
        val t = 1f - (insidePx / (BEND_REACH_DP * density)).coerceIn(0f, 1f)
        return BEND_DP * density * t * t
    }
}

/** The glass's edge on a card with round corners: where a point looks, bent inwards across the nearest edge (see HyperGlassCards.BEND_DP). */
private const val BEND_AGSL = """
uniform float2 size;
uniform float radius;
uniform float reach;
uniform float bend;

// How far inside the card the point is (0 on the outline), and which way its nearest edge faces.
float2 bent(float2 coord, out float inside) {
    float2 hs = size * 0.5;
    float2 p = coord - hs;
    float2 q = abs(p) - (hs - float2(radius));
    float2 n;
    if (q.x > 0.0 && q.y > 0.0) {
        inside = radius - length(q);
        n = normalize(q) * sign(p);
    } else {
        inside = radius - max(q.x, q.y);
        n = q.x > q.y ? float2(sign(p.x), 0.0) : float2(0.0, sign(p.y));
    }
    float t = 1.0 - clamp(inside / reach, 0.0, 1.0);
    return coord - n * (bend * t * t);
}
"""

/** The picture behind a card, drifted a little. */
private const val CARD_AGSL = """
uniform shader content;
uniform float2 size;
uniform float2 offset;
uniform float phase;
uniform float drift;

half4 main(float2 coord) {
    // The picture may be bigger than the card by a margin all round (the room a blur needs): offset is where the card starts in it.
    float2 uv = (coord + offset) / size;
    uv += float2(sin(uv.y * 2.0 + phase), cos(uv.x * 2.0 + phase)) * drift;
    float2 lo = float2(0.5);
    float2 hi = size - offset * 2.0 - float2(0.5);
    return content.eval(clamp(uv * size - offset, lo, hi));
}
"""

/**
 * The same edge for any other outline (a widget in one of Material's shapes): how far in a point is and which way its nearest edge faces are
 * read from two small pictures of the outline ([CardEdgeMaps]), placed over the card by their shaders' own matrices.
 */
private const val MAPPED_BEND_AGSL = """
uniform shader distanceMap;
uniform shader directionMap;
uniform float2 size;
uniform float range;
uniform float reach;
uniform float bend;

float2 bent(float2 coord, out float inside) {
    half4 dv = distanceMap.eval(coord);
    inside = float(dv.r + dv.g + dv.b) / 3.0 * range;
    float2 n = float2(directionMap.eval(coord).rg) * 2.0 - 1.0;
    float t = 1.0 - clamp(inside / reach, 0.0, 1.0);
    return coord - n * (bend * t * t);
}
"""

/** The picture behind a feed or library card: bent at the edge as the icons' glass is, then drifted, with a narrow blue light inside the rim. */
private const val BENT_CARD_MAIN = """
uniform shader content;
uniform float phase;
uniform float drift;
uniform float rimReach;
uniform float rimAlpha;

half4 main(float2 coord) {
    float inside;
    float2 at = bent(coord, inside);
    float2 uv = at / size;
    uv += float2(sin(uv.y * 2.0 + phase), cos(uv.x * 2.0 + phase)) * drift;
    half4 c = content.eval(clamp(uv * size, float2(0.5), size - float2(0.5)));
    float rim = 1.0 - clamp(inside / rimReach, 0.0, 1.0);
    rim = rimAlpha * rim * rim;
    return half4(mix(c.rgb, half3(0.24, 0.44, 1.0), rim), c.a);
}
"""

/** The grain under the same bend, so the film grain is drawn in towards the edge with the picture behind it. */
private const val BENT_GRAIN_MAIN = """
uniform shader grain;

half4 main(float2 coord) {
    float inside;
    return grain.eval(bent(coord, inside));
}
"""

/**
 * The aberration, over the whole card: red is read from a little further out from the card's middle than green and blue from a little
 * further in, by an amount that grows from the middle to the edge, as through a simple lens. Where a reading falls off the card (past its
 * edge, or outside a rounded corner) the middle one stands in, so the card's own outline gains no colour.
 */
private const val SPLIT_AGSL = """
uniform shader content;
uniform float2 size;
uniform float split;
uniform float side;
uniform float even;

half4 main(float2 coord) {
    // Measured from the middle to the long side's edge, the short sides' edges get less than the full amount (half, on a tile twice as
    // wide as tall). With [even] each axis is measured to its own edge, so every edge has what a square's has.
    float2 q = (coord - size * 0.5) / mix(float2(max(size.x, size.y) * 0.5), size * 0.5, even);
    float2 apart = q * split + float2(split * side, 0.0);
    float2 lo = float2(0.5);
    float2 hi = size - float2(0.5);
    half4 g = content.eval(coord);
    half4 r = content.eval(clamp(coord + apart, lo, hi));
    half4 b = content.eval(clamp(coord - apart, lo, hi));
    half red = r.r + (1.0 - r.a) * g.r;
    half blue = b.b + (1.0 - b.a) * g.b;
    return half4(min(red, g.a), g.g, min(blue, g.a), g.a);
}
"""

/** The aberration as a layer's effect, made again only when its amount changes (a render effect keeps the numbers it was made with). */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class SplitEffect(private val even: Boolean = false) {
    private val shader = android.graphics.RuntimeShader(SPLIT_AGSL)
    private var made: androidx.compose.ui.graphics.RenderEffect? = null
    private var w = 0f; private var h = 0f; private var amount = -1f

    fun of(width: Float, height: Float, splitPx: Float): androidx.compose.ui.graphics.RenderEffect? {
        if (width <= 0f || height <= 0f) return null
        made?.let { if (width == w && height == h && splitPx == amount) return it }
        shader.setFloatUniform("size", width, height)
        shader.setFloatUniform("split", splitPx)
        shader.setFloatUniform("side", HyperGlassCards.SPLIT_FLOOR)
        shader.setFloatUniform("even", if (even) 1f else 0f)
        w = width; h = height; amount = splitPx
        return android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect().also { made = it }
    }
}

/** Everything drawn after this in the chain, and the card's own content, through the aberration. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun Modifier.hyperSplit(even: Boolean = false): Modifier {
    val effect = remember(even) { SplitEffect(even) }
    return graphicsLayer {
        renderEffect = effect.of(size.width, size.height, HyperGlassCards.splitDp(HyperGlassCards.kick.value).dp.toPx())
    }
}

/** The card's fine border, plain white, drawn over the content and outside the aberration. */
private fun Modifier.hyperBorder(shape: Shape): Modifier = drawWithContent {
    drawContent()
    drawOutline(shape.createOutline(size, layoutDirection, this), Color.White.copy(alpha = HyperGlassCards.BORDER + .1f * HyperGlassCards.kick.value),
        style = Stroke(1.dp.toPx().coerceAtLeast(1f)))
}

/** What is drawn over the picture behind, the same on every card: the fill and the grain. */
private fun DrawScope.hyperCardFace(outline: Outline, clipped: Boolean) {
    fun face() {
        drawRect(Color.White.copy(alpha = HyperGlassCards.FILL))
        HyperGlassCards.grain.forEach { drawRect(it, alpha = HyperGlassCards.GRAIN * .7071f, blendMode = BlendMode.Overlay) }
    }
    if (clipped) face() else clipPath(Path().apply { addOutline(outline) }) { face() }
}

/** Counts this card as on screen while [shown] is last told so, and not once it has left the composition. */
private class CardPresence {
    private var shown = false
    fun set(value: Boolean) { if (value != shown) { shown = value; HyperGlassCards.showing += if (value) 1 else -1 } }
}

@Composable
private fun rememberCardPresence(): CardPresence {
    val presence = remember { CardPresence() }
    DisposableEffect(presence) { onDispose { presence.set(false) } }
    return presence
}

/**
 * An outline that is not a rounded rectangle, as the bent card's shader needs it: the distance in from the edge (packed as [HyperGlass.Field]'s
 * is, red, green and blue a third of a step apart) and the edge's direction, measured once from a drawing of the outline [SIDE] pixels
 * square. Like [PolygonShape] it is fitted to the card's shorter side and centred.
 */
internal class CardEdgeMap(val distance: Bitmap, val direction: Bitmap) {
    /** The distance the packed numbers run to, in the map's pixels: from the edge to the middle, so nothing saturates. */
    val range: Float get() = SIDE / 2f
    companion object { const val SIDE = 160 }
}

internal object CardEdgeMaps {
    private const val FINE = 3
    private val cache = HashMap<Shape, CardEdgeMap>()

    fun cached(shape: Shape): CardEdgeMap? = synchronized(cache) { cache[shape] }

    /** The map for [shape] (made once a shape and kept: there are only Material's few). Slow enough to keep off the main thread. */
    fun of(shape: Shape): CardEdgeMap {
        cached(shape)?.let { return it }
        val side = CardEdgeMap.SIDE
        val fine = side * FINE
        val outline = shape.createOutline(androidx.compose.ui.geometry.Size(fine.toFloat(), fine.toFloat()), androidx.compose.ui.unit.LayoutDirection.Ltr,
            androidx.compose.ui.unit.Density(1f))
        val drawing = Bitmap.createBitmap(fine, fine, Bitmap.Config.ARGB_8888)
        val canvas = androidx.compose.ui.graphics.Canvas(drawing.asImageBitmap())
        canvas.drawPath(Path().apply { addOutline(outline) }, androidx.compose.ui.graphics.Paint().apply { color = Color.White; isAntiAlias = false })
        val pixels = IntArray(fine * fine).also { drawing.getPixels(it, 0, fine, 0, 0, fine, fine) }
        drawing.recycle()
        val field = HyperGlass.maskField(BooleanArray(fine * fine) { (pixels[it] ushr 24) > 127 }, side, side, FINE)
        val map = CardEdgeMap(
            Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also { it.setPixels(packDistance(field.d, side / 2f), 0, side, 0, 0, side, side) },
            Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also { it.setPixels(field.packedDirection(), 0, side, 0, 0, side, side) })
        return synchronized(cache) { cache.getOrPut(shape) { map } }
    }

    /** [d] (pixels in from the edge; outside it is nought) as 0..1 of [range], in three channels a third of a step apart. Pure, so it is unit-tested. */
    fun packDistance(d: FloatArray, range: Float): IntArray = IntArray(d.size) {
        val v = (d[it] / range).coerceIn(0f, 1f) * 255f
        val r = v.toInt().coerceIn(0, 255); val g = (v + 1f / 3f).toInt().coerceIn(0, 255); val b = (v + 2f / 3f).toInt().coerceIn(0, 255)
        (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** What the shader reads back from [packDistance]'s pixel, in pixels. */
    fun unpack(pixel: Int, range: Float): Float = (((pixel shr 16) and 0xFF) + ((pixel shr 8) and 0xFF) + (pixel and 0xFF)) / 3f / 255f * range
}

/** The edge map for a card's [shape] when it is not a rounded rectangle; null until it is made (the card is drawn unbent meanwhile) and for a rounded one. */
@Composable
internal fun rememberCardEdgeMap(shape: Shape): CardEdgeMap? {
    if (shape is androidx.compose.foundation.shape.CornerBasedShape) return null
    // An outline on its way from one shape to another is a new shape every frame: a map for each was built and kept for good (megabytes per
    // change of shape). It is drawn unbent until it lands, as a finished shape is until its map is ready.
    if (shape is MorphingShape) return null
    // Held per shape: a widget changed from one shape to another must not keep the first one's map (produceState keeps its value across keys).
    val map = remember(shape) { mutableStateOf(CardEdgeMaps.cached(shape)) }
    LaunchedEffect(shape) {
        if (map.value == null) map.value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { CardEdgeMaps.of(shape) }
    }
    return map.value
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class FrostedCardShader {
    /** The picture's shader and the grains' for one way of finding the edge. */
    private class Program(bend: String) {
        val shader = android.graphics.RuntimeShader(bend + BENT_CARD_MAIN)
        val grains = HyperGlassCards.grainShaders.map { android.graphics.RuntimeShader(bend + BENT_GRAIN_MAIN).apply { setInputShader("grain", it) } }
    }
    private val rounded by lazy { Program(BEND_AGSL) }
    private val mapped by lazy { Program(MAPPED_BEND_AGSL) }
    private val paint = android.graphics.Paint()
    private val grainPaint = android.graphics.Paint().apply { blendMode = android.graphics.BlendMode.OVERLAY }
    private val matrix = android.graphics.Matrix()
    private val mapMatrix = android.graphics.Matrix()
    private var picture: android.graphics.BitmapShader? = null
    private var pictureOf: ImageBitmap? = null
    private var maps: Pair<android.graphics.BitmapShader, android.graphics.BitmapShader>? = null
    private var mapsOf: CardEdgeMap? = null

    private fun mapShaders(map: CardEdgeMap): Pair<android.graphics.BitmapShader, android.graphics.BitmapShader> {
        maps?.takeIf { mapsOf === map }?.let { return it }
        fun of(b: Bitmap) = android.graphics.BitmapShader(b, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
            .apply { filterMode = android.graphics.BitmapShader.FILTER_MODE_LINEAR }
        return (of(map.distance) to of(map.direction)).also { maps = it; mapsOf = map }
    }

    /** [map] null: a rounded rectangle of corner [radius]. [flat]: no bend and no rim light (an outline whose map is not made yet). */
    private fun android.graphics.RuntimeShader.edge(width: Float, height: Float, radius: Float, density: Float, map: CardEdgeMap?, flat: Boolean) {
        // On something small (a widget) the edge reaches in only a little ([HyperGlassCards.SMALL_REACH] of its side) and bends as much
        // less, keeping its slope: a quarter of the side turned the grain into streaks across most of a widget.
        val reach = minOf(HyperGlassCards.BEND_REACH_DP * density, minOf(width, height) * HyperGlassCards.SMALL_REACH)
        setFloatUniform("size", width, height)
        setFloatUniform("reach", reach)
        setFloatUniform("bend", if (flat) 0f else HyperGlassCards.BEND_DP / HyperGlassCards.BEND_REACH_DP * reach)
        if (map == null) { setFloatUniform("radius", radius); return }
        // The map is a square fitted to the shorter side and centred, as the outline is.
        val side = minOf(width, height)
        val scale = side / CardEdgeMap.SIDE
        mapMatrix.setScale(scale, scale); mapMatrix.postTranslate((width - side) / 2f, (height - side) / 2f)
        val (distance, direction) = mapShaders(map)
        distance.setLocalMatrix(mapMatrix); direction.setLocalMatrix(mapMatrix)
        setInputShader("distanceMap", distance); setInputShader("directionMap", direction)
        setFloatUniform("range", map.range * scale)
    }

    /**
     * The picture behind, bent and drifted, with the rim's light; then [shade]; then the plain fill and the grain, bent the same way. [map] is
     * the outline's edge when it is not a rounded rectangle; [flat] says it is not but its map is not ready, so nothing is bent.
     */
    fun draw(scope: DrawScope, image: ImageBitmap, origin: Offset, rootWidth: Int, rootHeight: Int, filter: android.graphics.ColorFilter?, path: Path,
        radius: Float, shade: Color, map: CardEdgeMap? = null, flat: Boolean = false) = with(scope) {
        if (pictureOf !== image) {
            picture = android.graphics.BitmapShader(image.asAndroidBitmap(), android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
                .apply { filterMode = android.graphics.BitmapShader.FILTER_MODE_LINEAR }
            pictureOf = image
        }
        val source = picture ?: return
        val program = if (map != null) mapped else rounded
        val shader = program.shader
        // The picture is the whole screen's wallpaper: placed at the screen's own place, so it lies where the real wallpaper does under the card.
        matrix.setScale(rootWidth.toFloat() / image.width, rootHeight.toFloat() / image.height)
        matrix.postTranslate(-origin.x, -origin.y)
        source.setLocalMatrix(matrix)
        shader.setInputShader("content", source)
        shader.edge(size.width, size.height, radius, density, map, flat)
        shader.setFloatUniform("phase", HyperGlassCards.phase)
        shader.setFloatUniform("drift", HyperGlassCards.DRIFT)
        shader.setFloatUniform("rimReach", HyperGlassCards.RIM_REACH_DP * density)
        shader.setFloatUniform("rimAlpha", if (flat) 0f else HyperGlassCards.RIM_ALPHA)
        paint.shader = shader
        paint.colorFilter = filter
        clipPath(path) {
            drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) }
            drawRect(shade)
            drawRect(Color.White.copy(alpha = HyperGlassCards.FILL))
            grainPaint.alpha = (HyperGlassCards.GRAIN * .7071f * 255f).toInt()
            for (g in program.grains) {
                g.edge(size.width, size.height, radius, density, map, flat)
                grainPaint.shader = g
                drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, grainPaint) }
            }
        }
    }
}

/**
 * A hyper glass card over the wallpaper alone (the feed, the App Library): the wallpaper blurred once ([image], see [FrostedWallpaper]),
 * so the card costs one draw while its page moves. [shade] is the little of the panel's own tint that is kept, to hold its ink up.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun Modifier.hyperFrostedCard(shape: Shape, image: ImageBitmap, shade: Color, elevated: Boolean, drifts: Boolean = true,
    /** Whether what is on the card (its words and icons) is split into colour too. Off for a panel of text: a settings page's small print
     *  fringed red and blue was hard to read, so a panel keeps the grain, the fill and the border, and only Home's chrome splits: the dock,
     *  its widgets, and the two pages beside it (My feed and the App Library). */
    split: Boolean = false): Modifier {
    val root = LocalWindowInfo.current.containerSize
    var origin by remember { mutableStateOf(Offset.Zero) }
    val presence = rememberCardPresence()
    val shader = remember { FrostedCardShader() }
    val tone = rememberGlassTone()
    val filter = remember(tone) { com.kyant.backdrop.effects.colorControlsColorFilter(tone.brightness, tone.contrast, 1.45f) }
    val dark = DuoAppearanceRuntime.dark
    val path = remember { Path() }
    val edgeMap = rememberCardEdgeMap(shape)
    val rounded = shape is androidx.compose.foundation.shape.CornerBasedShape
    return this
        .then(if (!elevated) Modifier else Modifier.shadow(16.dp, shape, clip = false, ambientColor = Color.Black.copy(alpha = if (dark) .26f else .10f),
            spotColor = Color.Black.copy(alpha = if (dark) .34f else .16f)))
        .hyperBorder(shape)
        // A widget ([drifts] false) splits evenly: every edge of a wide or tall one has what the square widget's edges have.
        .then(if (split) Modifier.hyperSplit(even = !drifts) else Modifier)
        .onGloballyPositioned {
            origin = it.positionInRoot()
            // A widget ([drifts] false) does not run the drift's clock: it is on Home at rest, where nothing should be redrawn.
            presence.set(drifts && origin.x < root.width && origin.x + it.size.width > 0f && origin.y < root.height && origin.y + it.size.height > 0f)
        }
        .drawBehind {
            val outline = shape.createOutline(size, layoutDirection, this)
            path.rewind(); path.addOutline(outline)
            // The corner as a plain round one: near enough to the continuous corner for where the edge bends.
            val radius = (shape as? androidx.compose.foundation.shape.CornerBasedShape)?.topStart?.toPx(size, this)
                ?: (Corner.XLARGE_DP.dp.toPx())
            shader.draw(this, image, origin, root.width, root.height, filter, path, radius.coerceAtMost(size.minDimension / 2f), shade,
                map = edgeMap, flat = !rounded && edgeMap == null)
        }
}

/**
 * A Home widget drawn as hyper glass (its style, Hyper Glass): the same as a feed or library card, with a third of the glass's [tint] kept so
 * the widget's ink still reads. Until the wallpaper's blurred picture is ready it is [fallback].
 */
@Composable
internal fun Modifier.hyperWidget(shape: Shape, tint: Color, fallback: @Composable Modifier.() -> Modifier): Modifier {
    val image = LocalFrostedWallpaper.current?.image
    if (image == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return fallback()
    return hyperFrostedCard(shape, image, tint.copy(alpha = GlassKind.CLEAR.tintAlpha * HyperGlassCards.SHADE_SHARE), elevated = false, drifts = false,
        split = true)
}

/**
 * A hyper glass card over whatever is behind it (a menu over Home's icons, the search results): the live [backdrop], blurred, through the
 * same drift and split, with the same face.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun Modifier.hyperLiveCard(backdrop: Backdrop, shape: Shape, shade: Color, depth: Boolean, exportedBackdrop: LayerBackdrop?,
    /** See [hyperFrostedCard]'s: only Home's chrome (the dock, pills) splits what is on it; panels of text do not. */
    split: Boolean = false): Modifier {
    val tone = rememberGlassTone()
    val presence = rememberCardPresence()
    LaunchedEffect(presence) { presence.set(true) }
    val dark = DuoAppearanceRuntime.dark
    // The shadow is drawn here, outside the aberration's layer, which holds only what is inside the card.
    return this
        .then(if (!depth) Modifier else Modifier.shadow(16.dp, shape, clip = false, ambientColor = Color.Black.copy(alpha = if (dark) .26f else .10f),
            spotColor = Color.Black.copy(alpha = if (dark) .34f else .16f)))
        .hyperBorder(shape)
        .then(if (split) Modifier.hyperSplit() else Modifier)
        .drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            glassColor(tone)
            blur(HyperGlassCards.BLUR_DP.dp.toPx())
            val s = renderScale
            val shader = obtainRuntimeShader("HyperGlassCard", CARD_AGSL)
            shader.setFloatUniform("size", size.width * s, size.height * s)
            // The blur before this one has asked for a margin round the card (see the library's lens, which does the same).
            shader.setFloatUniform("offset", -padding * s, -padding * s)
            shader.setFloatUniform("phase", HyperGlassCards.phase)
            shader.setFloatUniform("drift", HyperGlassCards.DRIFT)
            effect(android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content"))
        },
        highlight = { null },
        shadow = { null },
        exportedBackdrop = exportedBackdrop,
        onDrawSurface = {
            drawRect(shade)
            hyperCardFace(shape.createOutline(size, layoutDirection, this), clipped = true)
        },
        renderScale = GlassKind.REGULAR.renderScale,
    )
}

/**
 * The drift's clock, for the screen that shows the cards: stepped a few times a second while the setting is on, a card is on screen, the
 * screen is in front and Android's animations are on. Otherwise nothing runs and the cards are still.
 */
@Composable
internal fun HyperGlassCardClock() {
    val context = LocalContext.current
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            val animations = android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
            if (!animations) return@repeatOnLifecycle
            snapshotFlow { HyperGlassCards.on && HyperGlassCards.showing > 0 }.collectLatest { run ->
                var last = android.os.SystemClock.uptimeMillis()
                while (run) {
                    val now = android.os.SystemClock.uptimeMillis()
                    // At rest the drift is not stepped, so nothing is redrawn: it only looks again, now and then, for the pages moving.
                    if (HyperGlassCards.stirring(now)) { HyperGlassCards.step(now - last); last = now; delay(HyperGlassCards.STEP_MS) }
                    else { last = now; delay(200L) }
                }
            }
        }
    }
}
