package com.jake.duolauncher

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.jake.duolauncher.appearance.AdaptiveInk
import com.jake.duolauncher.appearance.DuoAppearanceRuntime

/**
 * How a Home widget is drawn. [CARD] is a plain, softly translucent card like an iOS widget: it costs almost nothing to draw, so pages swipe
 * smoothly. [GLASS] is the live liquid glass that bends the wallpaper behind the widget; because that is redone every frame while the widget
 * moves, a page swipe with glass widgets missed about a quarter of its frames on a Pixel 10a (about 1% with no glass). [HYPER] is the hyper
 * glass of the feed and the App Library (appearance/HyperGlassCard.kt): the wallpaper's blurred picture, nearly bare, with film grain, an edge
 * that bends it as the hyper glass icons' does, and the split of colour; drawn from the picture Home already keeps. Its cost while pages
 * move has not been measured. It does not drift. Android 13 or later; below that it is [GLASS].
 * [FROSTED] is the frosted glass of a Home folder: the wallpaper's blurred picture Home already keeps, a soft tint and a fine rim, so it costs
 * about what a card does. [NONE] is no tile at all: the widget sits straight on the wallpaper, its ink following what is behind it.
 * The last two were added after the first three, whose saved names are kept.
 */
enum class WidgetStyle { CARD, GLASS, HYPER, FROSTED, NONE }

/** What decides a widget's style, pure so it is unit-tested. */
internal object WidgetStyleRules {
    /** The widget's own choice if it made one, else its default (see [defaultFor]), as [available] can draw it: with glass switched off everywhere a
     *  glass style is a card, but No tile stays No tile. */
    fun resolve(own: WidgetStyle?, default: WidgetStyle, glassAvailable: Boolean, hyperAvailable: Boolean = true): WidgetStyle =
        available(own ?: default, glassAvailable, hyperAvailable)

    /** [style] as it can be drawn: with glass switched off everywhere a glass style is a card (no tile needs no glass, so it stays), and
     *  hyper glass below Android 13 is glass. */
    fun available(style: WidgetStyle, glassAvailable: Boolean, hyperAvailable: Boolean = true): WidgetStyle = when {
        style == WidgetStyle.NONE || style == WidgetStyle.CARD -> style
        !glassAvailable -> WidgetStyle.CARD
        style == WidgetStyle.HYPER && !hyperAvailable -> WidgetStyle.GLASS
        else -> style
    }

    /** The styles Appearance › Widgets offers as every widget's default; No tile is only ever a widget's own choice. */
    val defaults = listOf(WidgetStyle.CARD, WidgetStyle.FROSTED, WidgetStyle.GLASS, WidgetStyle.HYPER)

    /** A style's name as the settings show it. */
    fun label(style: WidgetStyle): String = when (style) {
        WidgetStyle.CARD -> "Card"; WidgetStyle.GLASS -> "Glass"; WidgetStyle.HYPER -> "Hyper Glass"
        WidgetStyle.FROSTED -> "Frosted"; WidgetStyle.NONE -> "No tile"
    }

    const val PREFIX = "widgetStyle_"
    fun key(slot: Int) = "$PREFIX$slot"
    fun parse(value: String?): WidgetStyle? = WidgetStyle.entries.firstOrNull { it.name == value }

    /**
     * The style a widget with no style of its own follows. On its own, an app's widget (it draws its own background, so a tile behind it was a
     * second one) and the Lock Screen clock (made to sit on the wallpaper, as iOS's does) have no tile; either still takes a tile chosen for it
     * in Customize. Every other widget, and any stack, follows [launcherDefault] (Appearance › Widgets): a stack has one tile for all its pages.
     */
    fun defaultFor(id: Int, stacked: Boolean, launcherDefault: WidgetStyle): WidgetStyle =
        if (!stacked && (id >= 0 || id == com.jake.duolauncher.widgets.UnoWidgets.LOCK_CLOCK)) WidgetStyle.NONE else launcherDefault

    /**
     * Whether putting [newId] in a slot that held [oldId] is a replacement, after which the slot keeps its tile and shape but not the old
     * widget's look or saved data. Not the same widget set again, not a slot that was empty, and not a saved widget being reconnected.
     */
    fun replaced(oldId: Int?, newId: Int): Boolean =
        oldId != null && oldId != newId && oldId != EMPTY_WIDGET && oldId != NEEDS_BINDING_WIDGET && newId != EMPTY_WIDGET
}

/**
 * Each widget's own style, kept in the "appearance" preferences under `widgetStyle_<slot>` so a layout backup carries it with the other
 * appearance settings. A widget with no entry follows its default (WidgetStyleRules.defaultFor: Appearance › Widgets, or no tile).
 */
internal object WidgetStyles {
    private val overrides = mutableStateMapOf<Int, WidgetStyle>()

    fun load(context: Context) {
        val all = context.getSharedPreferences("appearance", Context.MODE_PRIVATE).all
        val next = all.mapNotNull { (key, value) ->
            if (!key.startsWith(WidgetStyleRules.PREFIX)) return@mapNotNull null
            val slot = key.removePrefix(WidgetStyleRules.PREFIX).toIntOrNull() ?: return@mapNotNull null
            val style = WidgetStyleRules.parse(value as? String) ?: return@mapNotNull null
            slot to style
        }.toMap()
        overrides.keys.toList().filter { it !in next }.forEach { overrides.remove(it) }
        overrides.putAll(next)
    }

    fun own(slot: Int): WidgetStyle? = overrides[slot]

    /** Sets a widget's style, or clears its own choice with null so it follows the default again. */
    fun set(context: Context, slot: Int, style: WidgetStyle?) {
        val edit = context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit()
        if (style == null) { edit.remove(WidgetStyleRules.key(slot)); overrides.remove(slot) }
        else { edit.putString(WidgetStyleRules.key(slot), style.name); overrides[slot] = style }
        edit.apply()
    }
}

/**
 * A one-cell folder's own Style (the tile it is drawn on), for a folder that does not follow the launcher-wide tile. A large folder is placed
 * as a widget and keeps its Style with the widgets' ([WidgetStyles]); when a folder grows or shrinks its Style is carried across. Kept in the
 * appearance settings under a key made from the folder's id, so a backup carries it.
 */
internal object FolderStyles {
    const val PREFIX = "fs_"
    private val overrides = mutableStateMapOf<String, WidgetStyle>()

    /** The settings key for [folderId] ("folder:" and a UUID): letters and digits only, as a backup's keys must be. */
    fun key(folderId: String) = PREFIX + folderId.substringAfter(':').filter { it.isLetterOrDigit() }.take(40)

    fun load(context: Context) {
        val next = context.getSharedPreferences("appearance", Context.MODE_PRIVATE).all.mapNotNull { (key, value) ->
            if (!key.startsWith(PREFIX)) return@mapNotNull null
            key to (WidgetStyleRules.parse(value as? String) ?: return@mapNotNull null)
        }.toMap()
        overrides.keys.toList().filter { it !in next }.forEach { overrides.remove(it) }
        overrides.putAll(next)
    }

    fun own(folderId: String): WidgetStyle? = overrides[key(folderId)]

    /** While a folder is pulled between one cell and large, what is drawn is a stand-in (a large folder in a slot not yet placed, or a
     *  one-cell folder under an id not yet saved) with no style of its own: these give it the style of the folder being resized, so a
     *  folder on a Card stays a card under the finger. The slot or id, and its style (null: the launcher-wide tile). */
    var previewSlot by mutableStateOf<Pair<Int, WidgetStyle?>?>(null)
    var previewFolder by mutableStateOf<Pair<String, WidgetStyle?>?>(null)

    /** The style a one-cell folder is drawn in: the resize stand-in's, else its own. */
    fun shown(folderId: String): WidgetStyle? {
        val preview = previewFolder
        return if (preview != null && preview.first == folderId) preview.second else own(folderId)
    }
    /** The style the large folder in [slot] is drawn in: the resize stand-in's, else its own (kept with the widgets'). */
    fun shownLarge(slot: Int): WidgetStyle? {
        val preview = previewSlot
        return if (preview != null && preview.first == slot) preview.second else WidgetStyles.own(slot)
    }

    /** Sets the folder's style, or clears its own choice with null so it follows the launcher-wide tile again. No tile is not kept: a
     *  folder needs a container. */
    fun set(context: Context, folderId: String, style: WidgetStyle?) {
        val edit = context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit()
        val kept = style?.takeIf { it != WidgetStyle.NONE }
        if (kept == null) { edit.remove(key(folderId)); overrides.remove(key(folderId)) }
        else { edit.putString(key(folderId), kept.name); overrides[key(folderId)] = kept }
        edit.apply()
    }
}

/** The style the widget being drawn has: its slot's, or in a preview (the widgets sheet, the placement bar) the style it is previewed in.
 *  Null only outside both, where a widget draws as it always did. */
internal val LocalWidgetStyle = compositionLocalOf<WidgetStyle?> { null }
/** True inside a [WidgetSlot], which paints the widget's background itself, so the card inside it need not. */
internal val LocalSlotPaints = compositionLocalOf { false }

/**
 * The card behind a widget, as an iOS 26 Home Screen widget is: near-white in light mode and deep graphite in dark, almost opaque (the
 * wallpaper only just shows through), a hairline edge and no shadow, no blur and no shader. Content sits 16 dp in (see [GlassCard]).
 */
@Composable
internal fun Modifier.widgetCard(shape: Shape): Modifier {
    val dark = DuoAppearanceRuntime.dark
    val fill = if (dark) Color(0xFF1E1E20).copy(alpha = .94f) else Color(0xFFFFFFFF).copy(alpha = .95f)
    val edge = if (dark) Color.White.copy(alpha = .09f) else Color.Black.copy(alpha = .05f)
    return this.background(fill, shape).border(.5.dp, edge, shape)
}

/** The ink on a card: it never depends on the wallpaper, only on light or dark. */
@Composable
internal fun cardInk(): AdaptiveInk = AdaptiveInk(
    if (DuoAppearanceRuntime.dark) Color.White else Color(0xFF0B0B0D), Modifier)

/** A Material shape a small Uno widget can take in place of its rounded square (Appearance › Style set to Balanced or Expressive). */
enum class WidgetShape(val label: String) {
    DEFAULT("Default"), COOKIE("Cookie"), SUNNY("Sunny"),
    // Added after the first two, whose saved names are kept: a layout that names one of these on an older Uno reads as Default there.
    CLOVER("Clover"), FLOWER("Flower"), BURST("Burst"), PENTAGON("Pentagon")
}

/** Which widgets may take a shape, and how far in their content must sit to stay inside it. Pure, so it is unit-tested. */
internal object WidgetShapeRules {
    const val PREFIX = "widgetShape_"
    fun key(slot: Int) = "$PREFIX$slot"
    fun parse(value: String?): WidgetShape? = WidgetShape.entries.firstOrNull { it.name == value }

    /** Widgets that paint to their very edge (the liquid battery's liquid, the media player's artwork wash) or sit bare on the wallpaper:
     *  drawn smaller inside a shape they would be a rectangle floating in it, so they keep their rounded square. The Photos widget also
     *  paints to its edge, and is let in: its picture fills the shape (see GlassCard's `bleed`), which is what a photo in a cookie is on Pixel. */
    private val edgeToEdge = setOf(com.jake.duolauncher.widgets.UnoWidgets.LIQUID_BATTERY, com.jake.duolauncher.widgets.UnoWidgets.LOCK_CLOCK,
        com.jake.duolauncher.widgets.UnoWidgets.MEDIA_PLAYER)

    /** The outline for a shape, or null for the usual rounded square. */
    fun outline(shape: WidgetShape): com.jake.duolauncher.appearance.LobedShape? = when (shape) {
        WidgetShape.DEFAULT -> null
        WidgetShape.COOKIE -> com.jake.duolauncher.appearance.LobedShapes.cookie12
        WidgetShape.SUNNY -> com.jake.duolauncher.appearance.LobedShapes.sunny
        WidgetShape.CLOVER -> com.jake.duolauncher.appearance.LobedShapes.clover
        WidgetShape.FLOWER -> com.jake.duolauncher.appearance.LobedShapes.flower
        WidgetShape.BURST -> com.jake.duolauncher.appearance.LobedShapes.burst
        WidgetShape.PENTAGON -> com.jake.duolauncher.appearance.LobedShapes.pentagon
    }

    /** Uno's own widgets only (an app's widget draws its own background), and not the folder, a widget waiting to be restored, or one in
     *  [edgeToEdge]. (Photos paints to its edge too, but is let in: its picture fills the shape.) */
    fun eligible(id: Int): Boolean = id <= CLOCK_WIDGET && id != NEEDS_BINDING_WIDGET && id != FOLDER_WIDGET && id !in edgeToEdge

    /** The shape a widget is drawn in: its own choice, when the style allows shapes, it is eligible, it is not a stack and it is [square] (as the
     *  options sheet offers shapes only then; a shaped widget resized to a wide size is its rounded rectangle until it is square again). */
    fun resolve(own: WidgetShape?, id: Int, stacked: Boolean, shapesAllowed: Boolean, square: Boolean = true): WidgetShape =
        if (own == null || !shapesAllowed || stacked || !square || !eligible(id)) WidgetShape.DEFAULT else own

    /** Where a stack keeps the shape of the widget on its [page]: the stack's own slot for its first widget, and for each widget stacked on
     *  it that widget's own code (below every slot, so the two never meet). Each widget of a stack so has a shape of its own. */
    fun stackKey(slot: Int, page: Int, members: List<Int>): Int = if (page <= 0) slot else members.getOrElse(page - 1) { slot }

    /** The widget on a stack's [page], as [eligible] knows widgets: the base's id, an Uno member's own id, or an app widget's (never eligible). */
    fun stackWidgetId(id: Int, page: Int, members: List<Int>): Int {
        val code = if (page <= 0) return id else members.getOrElse(page - 1) { return id }
        return if (StackRules.isUno(code)) StackRules.unoWidgetId(code) else code
    }

    /** The shape of the widget on a stack's [page]: that widget's own, by the rules every widget's shape follows. An app's widget in the
     *  stack has none, so turning to it morphs the stack back to the rounded square. */
    fun resolveInStack(own: WidgetShape?, id: Int, page: Int, members: List<Int>, shapesAllowed: Boolean, square: Boolean): WidgetShape =
        resolve(own, stackWidgetId(id, page, members), stacked = false, shapesAllowed = shapesAllowed, square = square)

    /** The content's box is exactly the square inside the dips' circle. (At 1.1 a corner of it, where a widget's first and last lines start, crossed a dip.) */
    const val ROOM = 1f

    /**
     * How much smaller a widget's content is drawn to sit inside a lobed shape in a [side]-wide box: its usual area is the box less [padding]
     * on each side; the shape's is the square that fits the circle its dips touch ([outer] × [inner] of the side), times [ROOM]. Never enlarged.
     */
    fun contentScale(side: Float, outer: Float, inner: Float, padding: Float): Float {
        val natural = side - 2f * padding
        if (natural <= 0f) return 1f
        val inside = side * outer * inner * 1.41421356f * ROOM
        return (inside / natural).coerceIn(.4f, 1f)
    }
}

/** Each widget's own shape, kept beside its style in the "appearance" preferences under `widgetShape_<slot>`. */
internal object WidgetShapes {
    private val shapes = mutableStateMapOf<Int, WidgetShape>()
    private var loaded = false

    fun load(context: Context) { if (!loaded) reload(context) }

    /** Reads the saved shapes again (after a settings backup is restored). */
    fun reload(context: Context) {
        loaded = true
        shapes.clear()
        context.getSharedPreferences("appearance", Context.MODE_PRIVATE).all.forEach { (key, value) ->
            if (!key.startsWith(WidgetShapeRules.PREFIX)) return@forEach
            val slot = key.removePrefix(WidgetShapeRules.PREFIX).toIntOrNull() ?: return@forEach
            WidgetShapeRules.parse(value as? String)?.takeIf { it != WidgetShape.DEFAULT }?.let { shapes[slot] = it }
        }
    }

    fun own(slot: Int): WidgetShape? = shapes[slot]

    /** The outline a placed widget is drawn in just now (as its slot resolves it), for what has to follow it: the hold menu's window. */
    fun outlineOf(placement: WidgetPlacement): androidx.compose.ui.graphics.Shape =
        WidgetShapeRules.outline(WidgetShapeRules.resolve(own(placement.slot), placement.id, WidgetStacks.stacks[placement.slot].orEmpty().isNotEmpty(),
            com.jake.duolauncher.appearance.Expression.now.widgetShapes, placement.spanX == placement.spanY))?.shape ?: com.jake.duolauncher.appearance.Corner.widget

    /** Sets a widget's shape; Default (or null) clears it. */
    fun set(context: Context, slot: Int, shape: WidgetShape?) {
        val edit = context.getSharedPreferences("appearance", Context.MODE_PRIVATE).edit()
        if (shape == null || shape == WidgetShape.DEFAULT) { edit.remove(WidgetShapeRules.key(slot)); shapes.remove(slot) }
        else { edit.putString(WidgetShapeRules.key(slot), shape.name); shapes[slot] = shape }
        edit.apply()
    }
}

/** The lobed shape the widget being drawn has, or null for the usual rounded square. Its slot paints and clips it; the card inside only keeps its content in. */
internal val LocalWidgetShape = compositionLocalOf<com.jake.duolauncher.appearance.LobedShape?> { null }
