package com.jake.duolauncher.widgets

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.jake.duolauncher.R
import com.jake.duolauncher.appearance.DisplayFace
import com.jake.duolauncher.appearance.DisplayFonts
import kotlin.math.roundToInt

/**
 * One adjustable axis of a variable font, as a slider in Customize offers it. [default] is the value a widget uses when nothing is stored:
 * chosen for big figures, so it is not always the font file's own default (Doto's file defaults to its heaviest, for one).
 */
internal data class FontAxis(val tag: String, val min: Float, val max: Float, val default: Float, @StringRes val label: Int, val step: Float) {
    /** [value] inside the axis's range and on its step, so a stored value from an older range or a nudged slider still draws. */
    fun clamp(value: Float): Float {
        if (!value.isFinite()) return default
        // Whole multiples of the step (Google Sans Flex's weight starts at 1, and 801 would be a strange weight to store).
        val stepped = if (step > 0f) (value / step).roundToInt() * step else value
        return stepped.coerceIn(min, max)
    }
}

/**
 * A typeface a widget can set its figures and headline in. [display] faces are the launcher's display faces (appearance/Expressive.kt),
 * which may read a font from /system/fonts and so may be missing on a phone; [res] faces are bundled variable fonts and always present.
 * [axes] lists every axis the bundled font file still has (the subsetting pinned the rest), so a drawn style always sets each one.
 */
internal class WidgetTypeface(
    /** Stable, saved in backups: never rename one. Lower case letters, digits and underscores. */
    val key: String,
    @StringRes val label: Int,
    val axes: List<FontAxis> = emptyList(),
    val res: Int? = null,
    val display: DisplayFace? = null,
    /** Tracking for big figures, in em. */
    val trackingEm: Float = 0f,
)

/**
 * The registry of widget typefaces. Pure data plus two builders: [family] for Compose text and [typeface] for Canvas drawing. Both memoise
 * by key and the axes as rounded to each axis's step, in a small LRU, so a slider being dragged (or an animated axis) does not build a new
 * font every frame forever.
 */
internal object WidgetTypefaces {
    private val weight = { lo: Float, hi: Float, def: Float -> FontAxis("wght", lo, hi, def, R.string.axis_weight, 10f) }

    /** The launcher's display faces, in their usual order, keyed by their enum name in lower case. Their settings are fixed (no sliders). */
    private val displayFaces = listOf(
        WidgetTypeface("classic", R.string.typeface_classic, display = DisplayFace.CLASSIC),
        WidgetTypeface("system", R.string.typeface_system, display = DisplayFace.SYSTEM),
        WidgetTypeface("script", R.string.typeface_script, display = DisplayFace.SCRIPT),
        WidgetTypeface("chunky", R.string.typeface_chunky, display = DisplayFace.CHUNKY),
        WidgetTypeface("tall", R.string.typeface_tall, display = DisplayFace.TALL),
        WidgetTypeface("editorial", R.string.typeface_editorial, display = DisplayFace.EDITORIAL),
        WidgetTypeface("marker", R.string.typeface_marker, display = DisplayFace.MARKER),
        WidgetTypeface("bagel", R.string.typeface_bagel, display = DisplayFace.BAGEL),
        WidgetTypeface("pixel", R.string.typeface_pixel, display = DisplayFace.PIXEL),
    )

    /** The seven bundled variable fonts (res/font, OFL; see THIRD_PARTY_NOTICES.md). */
    private val bundled = listOf(
        WidgetTypeface("gsflex", R.string.typeface_google_sans_flex, res = R.font.google_sans_flex, trackingEm = -.02f, axes = listOf(
            weight(1f, 1000f, 600f),
            FontAxis("wdth", 25f, 151f, 100f, R.string.axis_width, 1f),
            FontAxis("ROND", 0f, 100f, 0f, R.string.axis_roundness, 1f))),
        WidgetTypeface("recursive", R.string.typeface_recursive, res = R.font.recursive, trackingEm = -.01f, axes = listOf(
            weight(300f, 1000f, 700f),
            FontAxis("CASL", 0f, 1f, 1f, R.string.axis_casual, .01f))),
        WidgetTypeface("fraunces", R.string.typeface_fraunces, res = R.font.fraunces, trackingEm = -.01f, axes = listOf(
            weight(100f, 900f, 600f),
            FontAxis("SOFT", 0f, 100f, 50f, R.string.axis_soft, 1f),
            FontAxis("WONK", 0f, 1f, 1f, R.string.axis_wonk, 1f))),
        WidgetTypeface("shantell", R.string.typeface_shantell_sans, res = R.font.shantell_sans, axes = listOf(
            weight(300f, 800f, 600f),
            FontAxis("BNCE", -100f, 100f, 0f, R.string.axis_bounce, 1f))),
        WidgetTypeface("doto", R.string.typeface_doto, res = R.font.doto, axes = listOf(
            weight(100f, 900f, 700f),
            FontAxis("ROND", 0f, 100f, 100f, R.string.axis_roundness, 1f))),
        WidgetTypeface("handjet", R.string.typeface_handjet, res = R.font.handjet, axes = listOf(
            weight(100f, 900f, 500f),
            FontAxis("ELSH", 0f, 16f, 2f, R.string.axis_shape, .1f),
            FontAxis("ELGR", 1f, 2f, 1f, R.string.axis_grid, .01f))),
        WidgetTypeface("kablammo", R.string.typeface_kablammo, res = R.font.kablammo, axes = listOf(
            FontAxis("MORF", 0f, 60f, 0f, R.string.axis_morph, 1f))),
    )

    /** Every typeface, available or not, for tests and for reading saved keys. */
    val all: List<WidgetTypeface> = displayFaces + bundled

    /** What a widget falls back to when its saved key is unknown or its font is not on this phone. */
    val DEFAULT: WidgetTypeface = displayFaces.first()

    /** Overridden in unit tests, where there is no /system/fonts: whether this phone can draw [face]. */
    internal var displayAvailable: (DisplayFace) -> Boolean = { DisplayFonts.resolve(it) == it }

    private fun isAvailable(t: WidgetTypeface) = t.display == null || displayAvailable(t.display)

    /** The typefaces this phone can draw, in the order Customize shows them: a display face read from /system/fonts only if it is there. */
    fun available(): List<WidgetTypeface> = all.filter(::isAvailable)

    /** The typeface for [key] if it exists and this phone can draw it; null otherwise (the caller keeps the launcher's own look). */
    fun find(key: String?): WidgetTypeface? = all.firstOrNull { it.key == key }?.takeIf(::isAvailable)

    /** The typeface for [key], or [DEFAULT] when the key is unknown or the font is missing. */
    fun resolve(key: String?): WidgetTypeface = find(key) ?: DEFAULT

    /**
     * The value of every axis of [face], from [stored] where it names one (clamped to the axis and its step), else the axis's default. An
     * axis [stored] has that the face does not is ignored. Every axis is always set, so the drawn font never falls back to the file's own
     * defaults, which differ from the ones chosen here. Pure; the order is the face's own.
     */
    fun axisValues(face: WidgetTypeface, stored: Map<String, Float>): LinkedHashMap<String, Float> =
        face.axes.associateTo(LinkedHashMap()) { axis -> axis.tag to (stored[axis.tag]?.let(axis::clamp) ?: axis.default) }

    /** [axisValues] as Android's font variation string ("'wght' 600, 'wdth' 100"), for [android.graphics.Typeface.Builder]. */
    fun variationString(face: WidgetTypeface, stored: Map<String, Float>): String =
        axisValues(face, stored).entries.joinToString(", ") { (tag, value) -> "'$tag' ${format(value)}" }

    /** The weight a style built from [axisValues] should declare: the wght axis, so text never asks for a synthetic bold on top. */
    fun declaredWeight(face: WidgetTypeface, values: Map<String, Float>): FontWeight = when {
        face.display != null -> DisplayFonts.style(face.display).weight
        else -> values["wght"]?.let { FontWeight(it.roundToInt().coerceIn(1, 1000)) } ?: FontWeight.Normal
    }

    private fun format(v: Float): String = if (v == v.toInt().toFloat()) v.toInt().toString() else "%.2f".format(java.util.Locale.ROOT, v)

    /** The memo key: the face and each axis as rounded to its step, so nearby slider positions share one font. */
    internal fun memoKey(face: WidgetTypeface, stored: Map<String, Float>): String =
        face.key + "|" + axisValues(face, stored).entries.joinToString(",") { (tag, v) -> "$tag=${format(v)}" }

    private class Lru<V>(private val capacity: Int) : LinkedHashMap<String, V>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, V>?) = size > capacity
    }
    private val families = Lru<FontFamily>(24)
    private val typefaces = Lru<android.graphics.Typeface>(12)

    /**
     * The Compose family for [key] with [axes] applied (every axis set; see [axisValues]). A display face returns its usual family with its
     * fixed settings. An unknown or missing key gives [DEFAULT]'s family.
     */
    @OptIn(ExperimentalTextApi::class)
    fun family(key: String?, axes: Map<String, Float> = emptyMap()): FontFamily {
        val face = resolve(key)
        face.display?.let { return DisplayFonts.style(it).family }
        val memo = memoKey(face, axes)
        synchronized(families) { families[memo]?.let { return it } }
        val values = axisValues(face, axes)
        val built = FontFamily(Font(face.res!!, declaredWeight(face, values),
            variationSettings = FontVariation.Settings(*values.map { (tag, v) -> FontVariation.Setting(tag, v) }.toTypedArray())))
        synchronized(families) { families[memo] = built }
        return built
    }

    /**
     * The same face for drawing on a Canvas (a dial's numerals, a ring's label). Variable fonts need Android 8; the app's minimum is 12. A
     * display face read from the phone is built from its file with the settings it is drawn with in Compose.
     */
    fun typeface(context: Context, key: String?, axes: Map<String, Float> = emptyMap()): android.graphics.Typeface {
        val face = resolve(key)
        val memo = memoKey(face, axes)
        synchronized(typefaces) { typefaces[memo]?.let { return it } }
        val built = runCatching {
            when {
                face.res != null -> fromResource(context, face.res, variationString(face, axes))
                face.display == DisplayFace.BAGEL -> context.resources.getFont(R.font.bagel_fat_one)
                face.display == DisplayFace.PIXEL -> context.resources.getFont(R.font.uno_pixel)
                face.display == DisplayFace.CLASSIC -> fromResource(context, R.font.inter_variable, "'wght' 600")
                else -> DisplayFonts.fileFor(face.display!!)?.let { path ->
                    android.graphics.Typeface.Builder(java.io.File(path)).setFontVariationSettings(displayVariation(face.display)).build()
                } ?: android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, 600, false)
            }
        }.getOrElse { android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, 600, false) }
        synchronized(typefaces) { typefaces[memo] = built }
        return built
    }

    /** A bundled variable font with [variation] applied (Android 10's font builders; the app needs 12). */
    private fun fromResource(context: Context, res: Int, variation: String): android.graphics.Typeface {
        val font = android.graphics.fonts.Font.Builder(context.resources, res).setFontVariationSettings(variation).build()
        return android.graphics.Typeface.CustomFallbackBuilder(android.graphics.fonts.FontFamily.Builder(font).build()).build()
    }

    /** A system display face's fixed settings, matching DisplayFonts.style. */
    private fun displayVariation(face: DisplayFace): String = when (face) {
        DisplayFace.SCRIPT -> "'wght' 700"
        DisplayFace.CHUNKY -> "'wght' 1000, 'wdth' 151, 'opsz' 144"
        DisplayFace.TALL -> "'wght' 640, 'wdth' 25, 'opsz' 144, 'YTUC' 760, 'YTFI' 788"
        else -> ""
    }
}
