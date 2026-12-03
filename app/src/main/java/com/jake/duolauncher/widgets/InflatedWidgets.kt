package com.jake.duolauncher.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.luminance
import com.jake.duolauncher.GlassCard
import com.jake.duolauncher.WidgetStyle
import com.jake.duolauncher.WidgetStyleRules
import com.jake.duolauncher.appearance.LocalGlassInk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Inflated widgets: a look a widget can take in its options (Widget options › Look), as playful as a watch face. A black plate with a fine
 * rim, and big numerals that look blown up like a balloon: heavy and wide, coloured top to bottom from deep to pale, darker toward their
 * own edges, each with a dark halo so where they overlap they read as layers. What moves (a clock's hands) is drawn live over them.
 *
 * The numerals are baked into a picture once for a size and colour, as icons are: on Home at rest nothing is drawn again but the hands, once a
 * minute. The picture is drawn on the phone's own canvas in software (the inner shading needs it), off the main thread.
 */
internal enum class WidgetLook { STANDARD, INFLATED }

/** The colours an inflated widget's numerals run through, top to bottom, and the glow inside its plate's rim. */
internal enum class InflatedPalette(val label: String, val deep: Long, val pale: Long, val glow: Long) {
    ICE("Ice", 0xFF1E50FF, 0xFFF6F9FF, 0xFF3B6BFF),
    SUNSET("Sunset", 0xFFFF4D2E, 0xFFFFE9CF, 0xFFFF6A3D),
    MINT("Mint", 0xFF0FAE73, 0xFFE4FFF2, 0xFF19C487),
    GRAPE("Grape", 0xFF7547FF, 0xFFF1EAFF, 0xFF8A5CFF),
    MONO("Mono", 0xFF5E5E66, 0xFFFFFFFF, 0xFF8E8E96);

    val deepColor get() = Color(deep)
    val paleColor get() = Color(pale)
    val glowColor get() = Color(glow)
}

/**
 * How an inflated widget's figures sit together (Widget options › Lettering). Classic lays them side by side, overlapping a little.
 * Squooshed stretches each to fill its share of the space, out of proportion as signwriters' stretched type is: a 1 goes fat, a lone
 * number tall. Squish presses neighbours into each other, flattening where they touch, like balloons. Wobble tips each one a little,
 * differently for each figure and place.
 */
internal enum class InflatedLettering(val label: String) {
    CLASSIC("Classic"), SQUOOSHED("Squooshed"), SQUISH("Squish"), WOBBLE("Wobble")
}

/** Which widgets have an inflated face, and how choices are saved. Pure, so it is unit-tested. */
internal object WidgetLookRules {
    const val LOOK = "widgetLook_"
    const val PALETTE = "widgetPalette_"
    const val LETTERING = "widgetLettering_"
    const val TILE = "widgetLookTile_"

    /** What an inflated widget sits on: its own [tile] choice, as it can be drawn (see WidgetStyleRules.available), or null for its black plate. */
    fun tile(tile: WidgetStyle?, glassAvailable: Boolean, hyperAvailable: Boolean = true): WidgetStyle? =
        tile?.let { WidgetStyleRules.available(it, glassAvailable, hyperAvailable) }

    /** The widgets drawn inflated: their face is made for it. Others keep their standard look and are not offered one. */
    val inflatable = setOf(UnoWidgets.ANALOG_CLOCK, com.jake.duolauncher.CLOCK_WIDGET, com.jake.duolauncher.DATE_WIDGET, UnoWidgets.BATTERY,
        UnoWidgets.PROGRESS, UnoWidgets.MEDIA_PLAYER)

    fun eligible(id: Int): Boolean = id in inflatable

    fun parseLook(value: String?): WidgetLook? = WidgetLook.entries.firstOrNull { it.name == value }
    fun parsePalette(value: String?): InflatedPalette? = InflatedPalette.entries.firstOrNull { it.name == value }
    fun parseLettering(value: String?): InflatedLettering? = InflatedLettering.entries.firstOrNull { it.name == value }

    /** The palette a widget is drawn inflated in, or null for its standard look (or a widget with no inflated face). A widget in a stack keeps
     *  its own look there too: an inflated clock stays inflated as the stack turns, its figures drawn on the stack's one tile. */
    fun resolve(look: WidgetLook?, palette: InflatedPalette?, id: Int): InflatedPalette? =
        if (look != WidgetLook.INFLATED || !eligible(id)) null else palette ?: InflatedPalette.ICE

    /**
     * Where each of a dial's four numerals sits, as the centre of its ink in a unit square, in the order they are drawn (the later on top):
     * crowded in on the middle so they overlap, as a bold watch face's do.
     */
    val dial: List<Pair<String, Offset>> = listOf(
        "12" to Offset(.50f, .27f), "9" to Offset(.23f, .51f), "3" to Offset(.77f, .51f), "6" to Offset(.50f, .75f))

    /** The numerals' size: "12" spans [DIAL_WIDTH] of the side. */
    const val DIAL_WIDTH = .60f

    /** The figures a number is laid out from. */
    const val FIGURES = "0123456789:%"

    /** How far the pen moves after a figure, as a share of its width: less than one, so the figures crowd and overlap. */
    const val TRACKING = .9f

    /** How wide a run of figures with these [advances] is, laid out with [TRACKING]: the last one keeps its full width. */
    fun runWidth(advances: List<Float>, tracking: Float = TRACKING): Float =
        if (advances.isEmpty()) 0f else advances.sum() * tracking + advances.last() * (1f - tracking)

    /** How far the pen moves after a figure, by lettering: squished figures are pressed closer, so they meet. */
    fun tracking(lettering: InflatedLettering): Float = when (lettering) {
        InflatedLettering.SQUISH -> .86f
        InflatedLettering.SQUOOSHED -> .93f
        else -> TRACKING
    }

    /**
     * The width each figure takes. Squooshed gives every figure the same [cell] (a colon half of one), so a narrow 1 is stretched fat and a
     * wide 0 pressed thin; otherwise each keeps its own [advances].
     */
    fun cells(text: String, advances: List<Float>, cell: Float, lettering: InflatedLettering): List<Float> =
        if (lettering != InflatedLettering.SQUOOSHED) advances else text.map { if (it == ':') cell * .5f else cell }

    /**
     * How far a squooshed number may stretch beyond its natural shape to fill its space: up to this much wider than tall, or taller than
     * wide. More and it stops reading as the figure.
     */
    const val MAX_SQUOOSH = 1.7f

    /** The horizontal and vertical scale that fit figures [runWidth] by [inkHeight] in [boxWidth] by [boxHeight]. */
    fun fit(runWidth: Float, inkHeight: Float, boxWidth: Float, boxHeight: Float, lettering: InflatedLettering): Pair<Float, Float> {
        val sx = boxWidth / runWidth.coerceAtLeast(1f); val sy = boxHeight / inkHeight.coerceAtLeast(1f)
        val s = min(sx, sy)
        return if (lettering == InflatedLettering.SQUOOSHED) min(sx, s * MAX_SQUOOSH) to min(sy, s * MAX_SQUOOSH) else s to s
    }

    /** A wobbling figure's tilt in degrees and its rise as a share of its height: steady for a figure in a place, different between them. */
    fun wobble(index: Int, figure: Char): Pair<Float, Float> {
        val tilts = floatArrayOf(-7f, 5f, -3.5f, 8f, -6f, 3f, -8.5f)
        val seed = index * 31 + figure.code * 7
        return tilts[seed % tilts.size] to ((seed * 13) % 7 - 3) / 100f
    }

    /** Rows and columns of the grid a squished figure is bent on. */
    const val MESH = 8

    /** How far a squished figure's sides bulge out at its middle, as a share of its picture's width. */
    const val SQUISH = .11f

    /**
     * The bent grid for a squished figure, in its picture's own unit square: (MESH+1)² points, x then y. It is squashed from above, as a
     * balloon sat on: its sides bulge out at the middle and its top and bottom come in, so pressed close (see [tracking]) neighbours push into
     * each other. A side with a neighbour bulges more than a free one.
     */
    fun squishMesh(hasLeft: Boolean, hasRight: Boolean): FloatArray {
        val points = FloatArray((MESH + 1) * (MESH + 1) * 2)
        var i = 0
        for (row in 0..MESH) for (col in 0..MESH) {
            val u = col.toFloat() / MESH; val v = row.toFloat() / MESH
            val middle = sin(Math.PI * v).toFloat()
            val across = sin(Math.PI * u).toFloat()
            val side = if (u < .5f) (if (hasLeft) 1f else .5f) else (if (hasRight) 1f else .5f)
            val x = u + (u - .5f) * 2f * SQUISH * middle * side
            val y = v - (v - .5f) * .1f * across
            points[i++] = x; points[i++] = y
        }
        return points
    }

    /**
     * The size the figures are made at for a space [heightPx] tall: a heavy face's figures are about .7 of it, and it is rounded to 16 pixels so
     * a widget nudged a little in size keeps the pictures it has.
     */
    fun glyphEm(heightPx: Int): Int = ((heightPx.coerceIn(16, 1600) / .7f) / 16f).roundToInt().coerceAtLeast(1) * 16

    /** A battery's figures flatten as it runs down, a little: from their full height at 100 % to [MIN_SQUASH] of it when empty. */
    const val MIN_SQUASH = .8f
    fun squash(level: Int): Float = MIN_SQUASH + (1f - MIN_SQUASH) * level.coerceIn(0, 100) / 100f
}

/** Each widget's own look and palette, kept in the "appearance" preferences (so they are in a settings backup) under the keys above. */
internal object WidgetLooks {
    private val looks = mutableStateMapOf<Int, WidgetLook>()
    private val palettes = mutableStateMapOf<Int, InflatedPalette>()
    private val letterings = mutableStateMapOf<Int, InflatedLettering>()
    private val tiles = mutableStateMapOf<Int, WidgetStyle>()
    private var loaded = false

    fun load(context: Context) { if (!loaded) reload(context) }

    fun reload(context: Context) {
        loaded = true
        looks.clear(); palettes.clear(); letterings.clear(); tiles.clear()
        context.getSharedPreferences("appearance", Context.MODE_PRIVATE).all.forEach { (key, value) ->
            when {
                key.startsWith(WidgetLookRules.LOOK) -> key.removePrefix(WidgetLookRules.LOOK).toIntOrNull()?.let { slot ->
                    WidgetLookRules.parseLook(value as? String)?.takeIf { it != WidgetLook.STANDARD }?.let { looks[slot] = it } }
                key.startsWith(WidgetLookRules.PALETTE) -> key.removePrefix(WidgetLookRules.PALETTE).toIntOrNull()?.let { slot ->
                    WidgetLookRules.parsePalette(value as? String)?.let { palettes[slot] = it } }
                key.startsWith(WidgetLookRules.LETTERING) -> key.removePrefix(WidgetLookRules.LETTERING).toIntOrNull()?.let { slot ->
                    WidgetLookRules.parseLettering(value as? String)?.let { letterings[slot] = it } }
                key.startsWith(WidgetLookRules.TILE) -> key.removePrefix(WidgetLookRules.TILE).toIntOrNull()?.let { slot ->
                    WidgetStyleRules.parse(value as? String)?.let { tiles[slot] = it } }
            }
        }
    }

    fun look(slot: Int): WidgetLook = looks[slot] ?: WidgetLook.STANDARD
    fun palette(slot: Int): InflatedPalette = palettes[slot] ?: InflatedPalette.ICE
    fun lettering(slot: Int): InflatedLettering = letterings[slot] ?: InflatedLettering.CLASSIC
    /** The tile an inflated widget sits on, or null for its black plate. Kept apart from the widget's standard style. */
    fun tile(slot: Int): WidgetStyle? = tiles[slot]

    /** The palette the widget [id] kept under [slot] (a stack member's under its stack key) is drawn inflated in now, or null. */
    fun resolve(slot: Int, id: Int): InflatedPalette? = WidgetLookRules.resolve(looks[slot], palettes[slot], id)

    /**
     * Moves a widget's look, palette and lettering from [from] to [to]: a widget joining a stack takes its look with it, to the key the stack
     * keeps it under. Its plate or tile choice is not taken: in a stack the stack's one tile is what every widget sits on.
     */
    fun move(context: Context, from: Int, to: Int) {
        if (from == to) return
        val look = looks[from]; val palette = palettes[from]; val lettering = letterings[from]
        clear(context, to)
        look?.let { setLook(context, to, it) }
        palette?.let { setPalette(context, to, it) }
        lettering?.let { setLettering(context, to, it) }
        clear(context, from)
    }

    fun setLook(context: Context, slot: Int, look: WidgetLook?) {
        val edit = context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit()
        if (look == null || look == WidgetLook.STANDARD) { edit.remove(WidgetLookRules.LOOK + slot); looks.remove(slot) }
        else { edit.putString(WidgetLookRules.LOOK + slot, look.name); looks[slot] = look }
        edit.apply()
    }

    fun setPalette(context: Context, slot: Int, palette: InflatedPalette) {
        context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit().putString(WidgetLookRules.PALETTE + slot, palette.name).apply()
        palettes[slot] = palette
    }

    fun setLettering(context: Context, slot: Int, lettering: InflatedLettering) {
        context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit().putString(WidgetLookRules.LETTERING + slot, lettering.name).apply()
        letterings[slot] = lettering
    }

    /** Sets the tile an inflated widget sits on; null puts it back on its plate. */
    fun setTile(context: Context, slot: Int, tile: WidgetStyle?) {
        val edit = context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit()
        if (tile == null) { edit.remove(WidgetLookRules.TILE + slot); tiles.remove(slot) }
        else { edit.putString(WidgetLookRules.TILE + slot, tile.name); tiles[slot] = tile }
        edit.apply()
    }

    /** Forgets a removed widget's look, so a slot used again starts plain. */
    fun clear(context: Context, slot: Int) {
        context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit().remove(WidgetLookRules.LOOK + slot).remove(WidgetLookRules.PALETTE + slot)
            .remove(WidgetLookRules.LETTERING + slot).remove(WidgetLookRules.TILE + slot).apply()
        looks.remove(slot); palettes.remove(slot); letterings.remove(slot); tiles.remove(slot)
    }
}

/** The palette of the inflated widget being drawn, or null when it has its standard look. Its slot paints the plate. */
internal val LocalWidgetLook = compositionLocalOf<InflatedPalette?> { null }
/** True while the inflated widget being drawn sits on its black plate (it has no tile of its own), so its ink is white. */
internal val LocalOnPlate = compositionLocalOf { false }

/** How the inflated widget being drawn lays its figures out (see [InflatedLettering]). */
internal val LocalLettering = compositionLocalOf { InflatedLettering.CLASSIC }

/** The black plate an inflated widget sits on: a fine light along its top edge, a faint glow of [palette] inside its rim, a fine border. */
internal fun Modifier.inflatedPlate(shape: Shape, palette: InflatedPalette): Modifier = drawBehind {
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = Path().apply { addOutline(outline) }
    drawOutline(outline, Color(0xFF050608))
    clipPath(path) {
        // A blurred stroke along the edge, clipped to the inside: a soft glow, with no steps in it.
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawPath(path.asAndroidPath(), android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE; strokeWidth = 10.dp.toPx(); color = palette.glowColor.copy(alpha = .38f).toArgb()
                maskFilter = BlurMaskFilter(9.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
            })
        }
        drawOutline(outline, Brush.verticalGradient(0f to Color.White.copy(alpha = .5f), .3f to Color.White.copy(alpha = 0f), endY = size.height),
            style = Stroke(2.dp.toPx()))
    }
    drawOutline(outline, Color.White.copy(alpha = .12f), style = Stroke(1.dp.toPx()))
}

/** The pictures of inflated numerals: a clock's dial, and sets of single figures (a glyph atlas) that any number is laid out from. */
internal object InflatedArt {
    /** Sized by bytes: six faces, at a few sizes and colours, would turn over a count-based cache all the time. */
    private val cache = object : android.util.LruCache<String, Any>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Any): Int = when (value) {
            is Bitmap -> value.byteCount
            is InflatedGlyphs -> value.byteCount
            else -> 1
        }
    }

    /** Roboto Flex at its heaviest and widest where the phone has it (round-shouldered, as a bold watch face's figures are), else the heaviest system face. Built once. */
    private val face: Typeface by lazy {
        val path = com.jake.duolauncher.appearance.DisplayFonts.fileFor(com.jake.duolauncher.appearance.DisplayFace.CHUNKY)
        path?.let { runCatching { Typeface.Builder(java.io.File(path)).setFontVariationSettings("'wght' 1000, 'wdth' 130, 'opsz' 144").build() }.getOrNull() }
            ?: Typeface.create(Typeface.DEFAULT, 900, false)
    }

    fun cached(key: String): Any? = cache.get(key)

    fun dialKey(px: Int, palette: InflatedPalette, lettering: InflatedLettering) = "dial:$px:${palette.name}:${lettering.name}:3"
    fun glyphKey(em: Int, palette: InflatedPalette) = "glyphs:$em:${palette.name}:1"

    /** One gradient top to bottom over [top]..[bottom]: deep, then pale, as light from below would leave the figures. */
    private fun body(palette: InflatedPalette, top: Float, bottom: Float): LinearGradient {
        val middle = androidx.compose.ui.graphics.lerp(palette.deepColor, palette.paleColor, .35f).toArgb()
        return LinearGradient(0f, top, 0f, bottom, intArrayOf(palette.deep.toInt(), palette.deep.toInt(), middle, palette.pale.toInt()),
            floatArrayOf(0f, .2f, .55f, .9f), Shader.TileMode.CLAMP)
    }

    /** The edge shading is the deep colour itself, darker: a grey one left the figures dull. */
    private fun shade(palette: InflatedPalette) = android.graphics.Color.argb(0x8C, ((palette.deep shr 16 and 0xFF) * 45 / 100).toInt(),
        ((palette.deep shr 8 and 0xFF) * 45 / 100).toInt(), ((palette.deep and 0xFF) * 60 / 100).toInt())

    /**
     * Draws [text] at ([x], [y]) (its baseline) in the inflated way: a dark halo under it, the [fill], darker toward its own edges inside it
     * (what makes it look blown up rather than flat), and a soft light on its upper half. [bounds] is the text's ink, measured.
     */
    private fun inflate(canvas: android.graphics.Canvas, text: String, x: Float, y: Float, paint: Paint, fill: Shader, palette: InflatedPalette,
        soft: Float, bounds: Rect) {
        val halo = Paint(paint).apply { color = android.graphics.Color.BLACK; setShadowLayer(soft * 1.6f, 0f, soft * .5f, 0xE6000000.toInt()) }
        canvas.drawText(text, x, y, halo)
        canvas.drawText(text, x, y, Paint(paint).apply { shader = fill })
        canvas.drawText(text, x, y, Paint(paint).apply { color = shade(palette); maskFilter = BlurMaskFilter(soft, BlurMaskFilter.Blur.INNER) })
        val top = y + bounds.top
        canvas.drawText(text, x, y, Paint(paint).apply {
            shader = LinearGradient(0f, top, 0f, top + bounds.height() * .6f, 0x4DFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
            maskFilter = BlurMaskFilter(soft * 1.6f, BlurMaskFilter.Blur.INNER)
        })
    }

    /** A clock's four numerals ([WidgetLookRules.dial]) in a [px]-pixel square. */
    fun dial(px: Int, palette: InflatedPalette, lettering: InflatedLettering = InflatedLettering.CLASSIC): Bitmap {
        val key = dialKey(px, palette, lettering)
        (cache.get(key) as? Bitmap)?.let { return it }
        val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = 100f }
        val bounds = Rect()
        paint.getTextBounds("12", 0, 2, bounds)
        paint.textSize = 100f * WidgetLookRules.DIAL_WIDTH * px / bounds.width().coerceAtLeast(1)
        val soft = px * .045f
        // One gradient over the whole square, so the top numeral is deep and the bottom one pale.
        val fill = body(palette, 0f, px.toFloat())
        WidgetLookRules.dial.forEachIndexed { index, (text, at) ->
            paint.getTextBounds(text, 0, text.length, bounds)
            val cx = at.x * px; val cy = at.y * px
            canvas.save()
            // Each numeral bent its own way about its centre: stretched tall, pressed flat, or tipped.
            when (lettering) {
                InflatedLettering.SQUOOSHED -> canvas.scale(.8f, 1.25f, cx, cy)
                InflatedLettering.SQUISH -> canvas.scale(1.14f, .88f, cx, cy)
                InflatedLettering.WOBBLE -> canvas.rotate(WidgetLookRules.wobble(index, text[0]).first * 1.3f, cx, cy)
                InflatedLettering.CLASSIC -> Unit
            }
            inflate(canvas, text, cx - bounds.exactCenterX(), cy - bounds.exactCenterY(), paint, fill, palette, soft, bounds)
            canvas.restore()
        }
        cache.put(key, bitmap)
        return bitmap
    }

    /**
     * Each of [WidgetLookRules.FIGURES] inflated on its own, at [em] pixels: a number is drawn from these, figure by figure, so a time that changes
     * every second costs a few pictures drawn, not a new one made. Each picture carries its own halo, so a figure laid over the one before it
     * reads as a layer, as on the dial.
     */
    fun glyphs(em: Int, palette: InflatedPalette): InflatedGlyphs {
        val key = glyphKey(em, palette)
        (cache.get(key) as? InflatedGlyphs)?.let { return it }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = em.toFloat() }
        val bounds = Rect()
        paint.getTextBounds("0123456789", 0, 10, bounds)
        val inkTop = bounds.top.toFloat(); val inkHeight = bounds.height().toFloat().coerceAtLeast(1f)
        val soft = inkHeight * .085f
        val pad = kotlin.math.ceil(soft * 3.2f).toInt()
        val height = kotlin.math.ceil(inkHeight).toInt() + pad * 2 + kotlin.math.ceil(em * .04f).toInt()
        val baseline = pad - inkTop
        val fill = body(palette, pad.toFloat(), pad + inkHeight)
        val glyphs = WidgetLookRules.FIGURES.associateWith { ch ->
            val text = ch.toString()
            paint.getTextBounds(text, 0, 1, bounds)
            val bitmap = Bitmap.createBitmap((bounds.width() + pad * 2).coerceAtLeast(1), height, Bitmap.Config.ARGB_8888)
            val x = pad - bounds.left.toFloat()
            inflate(android.graphics.Canvas(bitmap), text, x, baseline, paint, fill, palette, soft, bounds)
            InflatedGlyphs.Glyph(bitmap, bitmap.asImageBitmap(), bitmap.width, x, paint.measureText(text))
        }
        val cell = "0123456789".map { glyphs.getValue(it).advance }.average().toFloat()
        val set = InflatedGlyphs(glyphs, height, pad.toFloat(), inkHeight, cell, glyphs.values.sumOf { it.width * height * 4 })
        cache.put(key, set)
        return set
    }
}

/** A set of inflated figures at one size and colour (see [InflatedArt.glyphs]). Positions are in the pictures' own pixels. */
internal class InflatedGlyphs(val glyphs: Map<Char, Glyph>, val height: Int, val inkTop: Float, val inkHeight: Float, val cell: Float, val byteCount: Int) {
    /** One figure's picture; [originX] is where its pen starts in it, and [advance] how far the pen moves after it, before tracking. */
    class Glyph(val bitmap: Bitmap, val image: androidx.compose.ui.graphics.ImageBitmap, val width: Int, val originX: Float, val advance: Float)

    /** [text] less anything there is no figure for. */
    fun shown(text: String): String = text.filter { it in glyphs }

    fun cells(text: String, lettering: InflatedLettering): List<Float> =
        shown(text).let { t -> WidgetLookRules.cells(t, t.map { glyphs.getValue(it).advance }, cell, lettering) }

    fun width(text: String, lettering: InflatedLettering = InflatedLettering.CLASSIC): Float =
        WidgetLookRules.runWidth(cells(text, lettering), WidgetLookRules.tracking(lettering))
}

/** Keeps an inflated picture for [key], made off the main thread when it is not cached. A new key starts again (never shows the last key's picture). */
@Composable
internal fun <T : Any> rememberInflated(key: String, bake: () -> T): T? {
    @Suppress("UNCHECKED_CAST")
    val state = remember(key) { mutableStateOf(InflatedArt.cached(key) as? T) }
    LaunchedEffect(key) { if (state.value == null) state.value = withContext(Dispatchers.Default) { bake() } }
    return state.value
}

private val meshPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

/**
 * Lays [text] out from [g] with its ink centred on [center], scaled [scaleX] across and [scaleY] up, in [lettering]'s way; [squashY] flattens it
 * toward its foot (1 leaves it).
 */
internal fun DrawScope.drawFigures(g: InflatedGlyphs, text: String, center: Offset, scaleX: Float, scaleY: Float = scaleX, squashY: Float = 1f,
    lettering: InflatedLettering = InflatedLettering.CLASSIC) {
    val shown = g.shown(text)
    val cells = g.cells(shown, lettering)
    val tracking = WidgetLookRules.tracking(lettering)
    val top = center.y - (g.inkTop + g.inkHeight / 2f) * scaleY
    val foot = center.y + g.inkHeight / 2f * scaleY
    val h = g.height * scaleY
    scale(1f, squashY, pivot = Offset(center.x, foot)) {
        var pen = center.x - WidgetLookRules.runWidth(cells, tracking) * scaleX / 2f
        shown.forEachIndexed { i, ch ->
            val glyph = g.glyphs.getValue(ch)
            // A squooshed figure is stretched to its cell; others keep their own width.
            val gx = scaleX * cells[i] / glyph.advance
            val left = pen - glyph.originX * gx
            val w = glyph.width * gx
            when (lettering) {
                InflatedLettering.WOBBLE -> {
                    val (tilt, rise) = WidgetLookRules.wobble(i, ch)
                    rotate(tilt, pivot = Offset(pen + cells[i] * scaleX / 2f, center.y)) {
                        drawImage(glyph.image, dstOffset = IntOffset(left.roundToInt(), (top - rise * g.inkHeight * scaleY).roundToInt()),
                            dstSize = IntSize(w.roundToInt(), h.roundToInt()))
                    }
                }
                InflatedLettering.SQUISH -> {
                    val mesh = WidgetLookRules.squishMesh(hasLeft = i > 0, hasRight = i < shown.lastIndex)
                    for (k in mesh.indices step 2) { mesh[k] = left + mesh[k] * w; mesh[k + 1] = top + mesh[k + 1] * h }
                    drawIntoCanvas { it.nativeCanvas.drawBitmapMesh(glyph.bitmap, WidgetLookRules.MESH, WidgetLookRules.MESH, mesh, 0, null, 0, meshPaint) }
                }
                else -> drawImage(glyph.image, dstOffset = IntOffset(left.roundToInt(), top.roundToInt()), dstSize = IntSize(w.roundToInt(), h.roundToInt()))
            }
            pen += cells[i] * scaleX * tracking
        }
    }
}

/**
 * A number in inflated figures, as large as fits the space it is given: as tall as it is, or less where [fit] (the widest text it will show, so
 * the size holds steady as the number changes) would not fit across. [description] is what a screen reader says.
 */
@Composable
internal fun InflatedFigures(text: String, palette: InflatedPalette, modifier: Modifier, fit: String = text, squashY: Float = 1f, description: String? = null) {
    BoxWithConstraints(modifier.then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)) {
        val em = WidgetLookRules.glyphEm(constraints.maxHeight)
        val glyphs = rememberInflated(InflatedArt.glyphKey(em, palette)) { InflatedArt.glyphs(em, palette) }
        val lettering = LocalLettering.current
        Canvas(Modifier.fillMaxSize()) {
            val g = glyphs ?: return@Canvas
            val (sx, sy) = WidgetLookRules.fit(g.width(fit, lettering), g.inkHeight, size.width, size.height, lettering)
            drawFigures(g, text, Offset(size.width / 2f, size.height / 2f), sx, sy, squashY, lettering)
        }
    }
}

/** A ring for a share of something (the battery, the day): a faint track, a soft glow of [palette] under the filled part, and the part in [tint]. */
internal fun DrawScope.inflatedRing(fraction: Float, palette: InflatedPalette, stroke: Float, ink: Color = Color.White, tint: Color = ink) {
    val inset = stroke * 1.1f
    val arc = androidx.compose.ui.geometry.Size(size.minDimension - inset * 2f, size.minDimension - inset * 2f)
    val topLeft = Offset((size.width - arc.width) / 2f, (size.height - arc.height) / 2f)
    drawArc(ink.copy(alpha = .14f), -90f, 360f, false, topLeft, arc, style = Stroke(stroke))
    val sweep = 360f * fraction.coerceIn(0f, 1f)
    if (sweep <= 0f) return
    drawArc(palette.glowColor.copy(alpha = .45f), -90f, sweep, false, topLeft, arc, style = Stroke(stroke * 2.2f, cap = StrokeCap.Round))
    drawArc(Color.Black.copy(alpha = .4f), -90f, sweep, false, topLeft, arc, style = Stroke(stroke + 2.dp.toPx(), cap = StrokeCap.Round))
    drawArc(tint, -90f, sweep, false, topLeft, arc, style = Stroke(stroke, cap = StrokeCap.Round))
}

/** The small capitals an inflated face labels itself with (a weekday, a month): white on the plate, else the tile's ink. */
@Composable
internal fun InflatedCaption(text: String, modifier: Modifier = Modifier, color: Color = LocalGlassInk.current.soft(.9f)) {
    Text(text.uppercase(), color = color, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = modifier,
        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = .14.sp))
}

/** A little squeeze when an inflated widget is pressed, as a balloon gives: bigger and back in a quarter of a second. Only a scale, so it is cheap. */
@Composable
internal fun Modifier.inflatedPress(): Modifier {
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    return this
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                scope.launch { scale.animateTo(1.06f, tween(110)); scale.animateTo(1f, tween(140)) }
            }
        }
        .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}

/** The Analog clock, inflated: four big numerals, white hands over them, and the weekday small beside the six. */
@Composable
internal fun InflatedClockFace(slot: Int, palette: InflatedPalette, onOptions: () -> Unit) {
    val now by produceState(LocalDateTime.now()) {
        while (true) { value = LocalDateTime.now(); delay(AnalogClock.msToNextMinute(value.toLocalTime()) + 20L) }
    }
    GlassCard(onClick = onOptions, padding = 0.dp, modifier = Modifier.testTag("uno-analog-clock-$slot")) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val density = LocalDensity.current
            val side = min(maxWidth.value, maxHeight.value).dp
            val px = with(density) { side.roundToPx() }
            val lettering = LocalLettering.current
            val dial = if (px > 0) rememberInflated(InflatedArt.dialKey(px, palette, lettering)) { InflatedArt.dial(px, palette, lettering) } else null
            val image = remember(dial) { dial?.asImageBitmap() }
            Box(Modifier.size(side).inflatedPress()) {
                Canvas(Modifier.fillMaxSize()) {
                    image?.let { drawImage(it, dstSize = IntSize(size.width.toInt(), size.height.toInt())) }
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val r = size.minDimension / 2f
                    fun hand(angle: Float, length: Float, width: Float) {
                        val a = Math.toRadians(angle - 90.0)
                        val end = Offset(c.x + cos(a).toFloat() * r * length, c.y + sin(a).toFloat() * r * length)
                        // A dark edge under each hand, so a white hand still reads over the pale six.
                        drawLine(Color.Black.copy(alpha = .45f), c, end, strokeWidth = width + 2.dp.toPx(), cap = StrokeCap.Round)
                        drawLine(Color.White, c, end, strokeWidth = width, cap = StrokeCap.Round)
                    }
                    hand(AnalogClock.hourAngle(now.toLocalTime()), .46f, 2.6.dp.toPx())
                    hand(AnalogClock.minuteAngle(now.toLocalTime()), .7f, 1.8.dp.toPx())
                    drawCircle(Color.Black.copy(alpha = .5f), 4.5.dp.toPx(), c)
                    drawCircle(Color.White, 3.2.dp.toPx(), c)
                }
                // At 11 sp the full weekday no longer fits right of the six on a small dial, so it is shortened there ("WED") and capped
                // to the room left of the card's edge.
                Text(now.format(DateTimeFormatter.ofPattern(if (side >= 260.dp) "EEEE" else "EEE")).uppercase(), color = LocalGlassInk.current.soft(.92f), maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    style = TextStyle(fontSize = (side.value * .045f).coerceIn(11f, 12f).sp, fontWeight = FontWeight.SemiBold, letterSpacing = .12.sp),
                    modifier = Modifier.align(Alignment.TopStart).offset(side * .70f, side * .80f).widthIn(max = side * .27f))
            }
        }
    }
}

/** The Clock card, inflated: the time in big figures, and the day under it. */
@Composable
internal fun InflatedTimeFace(palette: InflatedPalette, onClick: () -> Unit) {
    val time = com.jake.duolauncher.currentTime()
    val is24 = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val format = if (is24) "HH:mm" else "h:mm"
    GlassCard(onClick = onClick, padding = 12.dp) {
        Box(Modifier.weight(1f).fillMaxWidth().inflatedPress()) {
            InflatedFigures(time.format(DateTimeFormatter.ofPattern(format)), palette, Modifier.fillMaxSize(), fit = if (is24) "00:00" else "12:00",
                description = "Clock, ${time.format(DateTimeFormatter.ofPattern(format))}")
        }
        InflatedCaption(time.format(DateTimeFormatter.ofPattern("EEE d MMM")), Modifier.align(Alignment.CenterHorizontally))
    }
}

/** The Date card, inflated: the weekday small in the palette's light, the day of the month huge, the month under it. */
@Composable
internal fun InflatedDateFace(palette: InflatedPalette, onClick: () -> Unit) {
    val date = com.jake.duolauncher.currentTime()
    GlassCard(onClick = onClick, padding = 12.dp) {
        InflatedCaption(date.format(DateTimeFormatter.ofPattern("EEEE")), Modifier.align(Alignment.CenterHorizontally),
            color = LocalGlassInk.current.primary.let { ink -> if (ink.luminance() > .5f) androidx.compose.ui.graphics.lerp(palette.glowColor, ink, .45f)
                else androidx.compose.ui.graphics.lerp(palette.deepColor, ink, .25f) })
        Box(Modifier.weight(1f).fillMaxWidth().inflatedPress()) {
            InflatedFigures(date.dayOfMonth.toString(), palette, Modifier.fillMaxSize(), fit = "00", description = date.dayOfMonth.toString())
        }
        InflatedCaption(date.format(DateTimeFormatter.ofPattern("MMMM")), Modifier.align(Alignment.CenterHorizontally))
    }
}
