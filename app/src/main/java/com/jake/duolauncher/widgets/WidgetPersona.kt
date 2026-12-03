package com.jake.duolauncher.widgets

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.jake.duolauncher.R
import com.jake.duolauncher.appearance.DuoAppearanceRuntime
import com.jake.duolauncher.appearance.LocalWallpaperAccent
import com.jake.duolauncher.appearance.rememberWallpaperAccent

/**
 * Where a widget's one splash of colour comes from. [Default] is what the widget did before personas: the wallpaper's accent when
 * "Color from wallpaper" is on, else the widget's own colour.
 */
internal sealed class AccentChoice {
    object Default : AccentChoice()
    /** The wallpaper's accent, whether or not "Color from wallpaper" is on for the rest of the launcher. */
    object Wallpaper : AccentChoice()
    /** One of the phone's three Material You accents (system_accent1..3, tone 500). */
    data class MaterialYou(val tone: Int) : AccentChoice()
    /** A fixed colour from [PersonaPalette]. */
    data class Swatch(val key: String) : AccentChoice()
}

/** The fixed colours a widget can take, each with a stable key (saved) and a name. Bright enough to read on dark glass; on pale glass
 *  [WidgetType.legibleAccent] deepens them as it does every accent. */
internal object PersonaPalette {
    class Entry(val key: String, val color: Color, @StringRes val label: Int)
    val entries = listOf(
        Entry("tangerine", Color(0xFFFF9F0A), R.string.swatch_tangerine),
        Entry("sunflower", Color(0xFFFFD60A), R.string.swatch_sunflower),
        Entry("lime", Color(0xFFA6E22E), R.string.swatch_lime),
        Entry("mint", Color(0xFF34C759), R.string.swatch_mint),
        Entry("teal", Color(0xFF30D5C8), R.string.swatch_teal),
        Entry("sky", Color(0xFF5AC8FA), R.string.swatch_sky),
        Entry("cobalt", Color(0xFF3A6BFF), R.string.swatch_cobalt),
        Entry("violet", Color(0xFF7D7AFF), R.string.swatch_violet),
        Entry("orchid", Color(0xFFDA70F0), R.string.swatch_orchid),
        Entry("rose", Color(0xFFFF5E8A), R.string.swatch_rose),
        Entry("coral", Color(0xFFFF6B4A), R.string.swatch_coral),
        Entry("graphite", Color(0xFF8E8E93), R.string.swatch_graphite),
    )
    fun of(key: String): Entry? = entries.firstOrNull { it.key == key }
}

/**
 * A widget's persona: how one widget page chooses to look, on top of the launcher's look. Every field's default is the behaviour before
 * personas existed, so a widget with nothing saved draws exactly as it did. The shared helpers read it from [LocalWidgetPersona]
 * ([WidgetType.number], [WidgetTime], [CardTitle], [widgetAccent], [LivelyFigures]), so a widget that uses them follows it with no code of
 * its own.
 */
@Immutable
internal data class WidgetPersona(
    /** A [WidgetTypefaces] key for the big figures; null keeps the launcher's own (Expression's display numerals, or Inter). */
    val typeface: String? = null,
    /** The typeface's axes that differ from its defaults, by tag ("wght" to 650). Clamped when drawn, not when read. */
    val axes: Map<String, Float> = emptyMap(),
    val accent: AccentChoice = AccentChoice.Default,
    /** Whether the small title row at the top shows. Hidden, it keeps its space (see [CardTitle]). */
    val showTitle: Boolean = true,
    /** Whether figures drawn with [LivelyFigures] may hop on a touch and when they change. */
    val lively: Boolean = true,
) {
    val isDefault: Boolean get() = this == DEFAULT

    /** This persona with [tag] set to [value] for [face]; a value at the axis's default is dropped, so defaults are never stored. */
    fun withAxis(face: WidgetTypeface, tag: String, value: Float): WidgetPersona {
        val axis = face.axes.firstOrNull { it.tag == tag } ?: return this
        val v = axis.clamp(value)
        return copy(axes = if (kotlin.math.abs(v - axis.default) < axis.step / 2f) axes - tag else axes + (tag to v))
    }

    companion object { val DEFAULT = WidgetPersona() }
}

/**
 * The persona as saved: one WidgetData field per widget (`<slot>_persona`), so a phone full of personalised widgets stays well inside a
 * settings backup's 200 keys per section. The value is short fields joined by ';': f=typeface, a=TAG:value,TAG:value, c=colour, t=0 (title
 * hidden), l=0 (still figures). A field at its default is left out, and a default persona is no value at all. Pure, so it is unit-tested.
 */
internal object WidgetPersonaCodec {
    private val KEY = Regex("[a-z0-9_]{1,24}")
    private val TAG = Regex("[A-Za-z]{4}")

    fun encode(p: WidgetPersona): String = buildList {
        p.typeface?.takeIf { KEY.matches(it) }?.let { face ->
            add("f=$face")
            val axes = p.axes.filter { (tag, v) -> TAG.matches(tag) && v.isFinite() }.toSortedMap()
            if (axes.isNotEmpty()) add("a=" + axes.entries.joinToString(",") { (tag, v) -> "$tag:${number(v)}" })
        }
        accentCode(p.accent)?.let { add("c=$it") }
        if (!p.showTitle) add("t=0")
        if (!p.lively) add("l=0")
    }.joinToString(";")

    /** Reads [raw] leniently: an unknown or damaged field is ignored and that part stays at its default, so a bad value never breaks a widget. */
    fun decode(raw: String?): WidgetPersona {
        if (raw.isNullOrBlank()) return WidgetPersona.DEFAULT
        var p = WidgetPersona.DEFAULT
        raw.split(';').forEach { part ->
            val name = part.substringBefore('=', ""); val value = part.substringAfter('=', "")
            when (name) {
                "f" -> if (KEY.matches(value)) p = p.copy(typeface = value)
                "a" -> p = p.copy(axes = value.split(',').mapNotNull { pair ->
                    val tag = pair.substringBefore(':', ""); val v = pair.substringAfter(':', "").toFloatOrNull()
                    if (TAG.matches(tag) && v != null && v.isFinite()) tag to v else null
                }.toMap())
                "c" -> p = p.copy(accent = accentOf(value))
                "t" -> p = p.copy(showTitle = value != "0")
                "l" -> p = p.copy(lively = value != "0")
            }
        }
        // Axes mean nothing without a typeface.
        return if (p.typeface == null && p.axes.isNotEmpty()) p.copy(axes = emptyMap()) else p
    }

    fun accentCode(a: AccentChoice): String? = when (a) {
        AccentChoice.Default -> null
        AccentChoice.Wallpaper -> "wall"
        is AccentChoice.MaterialYou -> "my${a.tone}"
        is AccentChoice.Swatch -> a.key
    }

    fun accentOf(code: String): AccentChoice = when {
        code == "wall" -> AccentChoice.Wallpaper
        code.length == 3 && code.startsWith("my") && code[2] in '1'..'3' -> AccentChoice.MaterialYou(code[2] - '0')
        PersonaPalette.of(code) != null -> AccentChoice.Swatch(code)
        else -> AccentChoice.Default
    }

    private fun number(v: Float): String = if (v == v.toInt().toFloat()) v.toInt().toString() else "%.2f".format(java.util.Locale.ROOT, v).trimEnd('0').trimEnd('.')
}

/** Reading and writing a widget page's persona in [WidgetData], under the slot that owns the page's data. */
internal object WidgetPersonas {
    const val FIELD = "persona"
    private val parsed = object : LinkedHashMap<String, WidgetPersona>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, WidgetPersona>?) = size > 64
    }

    fun of(slot: Int): WidgetPersona {
        val raw = WidgetData.get(slot, FIELD)
        if (raw.isEmpty()) return WidgetPersona.DEFAULT
        return synchronized(parsed) { parsed.getOrPut(raw) { WidgetPersonaCodec.decode(raw) } }
    }

    fun set(slot: Int, persona: WidgetPersona) {
        val raw = WidgetPersonaCodec.encode(persona)
        if (raw.isEmpty()) WidgetData.remove(slot, FIELD) else WidgetData.set(slot, FIELD, raw)
    }

    fun clear(slot: Int) = WidgetData.remove(slot, FIELD)

    /**
     * Whether the widget [id] keeps WidgetData (and so a persona): Uno's library widgets and the Clock and Date widgets, which are drawn
     * by the launcher but are outside the library. Not the large folder, the empty slot, or a widget waiting to be reconnected.
     */
    fun keepsData(id: Int): Boolean = UnoWidgets.byId(id) != null || id == com.jake.duolauncher.CLOCK_WIDGET || id == com.jake.duolauncher.DATE_WIDGET
}

/** The persona of the widget page being drawn. Provided per page by WidgetSlot; outside a slot (a picker preview) it is the default. */
internal val LocalWidgetPersona = compositionLocalOf { WidgetPersona.DEFAULT }

/** [slot]'s persona, observed: this recomposes only when the persona itself changes, not when the widget saves something else. */
@Composable
internal fun rememberWidgetPersona(slot: Int): WidgetPersona {
    val persona by remember(slot) { derivedStateOf { WidgetPersonas.of(slot) } }
    return persona
}

/** The colour [choice] stands for, or null for [AccentChoice.Default] (the caller keeps its own rule). */
@Composable
internal fun personaAccent(choice: AccentChoice): Color? = when (choice) {
    AccentChoice.Default -> null
    AccentChoice.Wallpaper -> LocalWallpaperAccent.current?.accent ?: rememberWallpaperAccent(true, DuoAppearanceRuntime.dark)?.accent
    is AccentChoice.MaterialYou -> {
        val context = LocalContext.current
        val res = when (choice.tone) { 2 -> android.R.color.system_accent2_500; 3 -> android.R.color.system_accent3_500; else -> android.R.color.system_accent1_500 }
        Color(context.getColor(res))
    }
    is AccentChoice.Swatch -> PersonaPalette.of(choice.key)?.color
}
