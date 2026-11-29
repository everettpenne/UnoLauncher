package com.jake.duolauncher.appearance

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.jake.duolauncher.IconStyle
import com.jake.duolauncher.WidgetStyle

/**
 * The launcher's look in one choice (Appearance › Look). Every surface takes its material from it, through [AestheticRules], so a dock, a
 * folder, a sheet, a menu, a widget and an icon never come from three different looks at once.
 *
 *  - [STANDARD]: Android's. Panels that hold text (sheets, menus, folders, the feed, the App Library) are plain cards, and Home's own
 *    chrome (the dock, the page dots, the search pill) is clear glass over the wallpaper. Widgets are cards; icons are the apps' own.
 *  - [FROSTED]: iOS's frosted glass everywhere: panels and chrome alike are the wallpaper blurred under a soft white (or, dark, grey) tint,
 *    and widgets are frosted tiles.
 *  - [HYPER]: Uno's hyper glass: nearly clear panes with grain and a little split colour toward their edges, hyper glass widget tiles, and
 *    hyper glass icons.
 *
 * Style (Calm, Balanced, Expressive) is separate: it is type, shape and motion, not material. Reduce Transparency (glass off) turns every
 * material into a card, for slower phones, whatever the look.
 */
enum class Aesthetic(val label: String) { STANDARD("Standard"), FROSTED("Frosted Glass"), HYPER("Hyper Glass") }

/** What a surface is drawn with. */
internal enum class SurfaceMaterial {
    /** iOS's clear Liquid Glass: the wallpaper bent and nearly untinted, with a bright edge. */
    CLEAR_GLASS,
    /** Frosted glass: the wallpaper well blurred under a soft tint. */
    FROSTED_GLASS,
    /** A plain, opaque card (Android's surface colour), with a hairline edge and the shared shadow. */
    CARD,
    /** Hyper glass: nearly clear, grain, split colour toward the edge. */
    HYPER,
}

/** Pure rules, unit-tested. */
internal object AestheticRules {
    /**
     * The material of a surface of [kind] (CLEAR: Home's chrome and other things with little text of their own; REGULAR: panels that hold
     * text) under [aesthetic]. [glass] is whether glass is drawn at all (Reduce Transparency off); [hyperAvailable] whether hyper glass can
     * be (it needs Android 13's runtime shaders: below that, Hyper is drawn frosted).
     */
    fun material(aesthetic: Aesthetic, kind: GlassKind, glass: Boolean, hyperAvailable: Boolean): SurfaceMaterial = when {
        !glass -> SurfaceMaterial.CARD
        aesthetic == Aesthetic.HYPER && hyperAvailable -> SurfaceMaterial.HYPER
        aesthetic == Aesthetic.HYPER -> SurfaceMaterial.FROSTED_GLASS
        aesthetic == Aesthetic.FROSTED -> SurfaceMaterial.FROSTED_GLASS
        kind == GlassKind.REGULAR -> SurfaceMaterial.CARD
        else -> SurfaceMaterial.CLEAR_GLASS
    }

    /** The widget tile Home's widgets take under [aesthetic], unless a widget chose its own. */
    fun widgetStyle(aesthetic: Aesthetic, hyperAvailable: Boolean): WidgetStyle = when (aesthetic) {
        Aesthetic.STANDARD -> WidgetStyle.CARD
        Aesthetic.FROSTED -> WidgetStyle.FROSTED
        Aesthetic.HYPER -> if (hyperAvailable) WidgetStyle.HYPER else WidgetStyle.FROSTED
    }

    /**
     * The icon style after choosing [aesthetic], from [current]: Hyper Glass turns icons to hyper glass (keeping a hyper look already chosen,
     * else the apps' colours on black); leaving it turns hyper icons back to the apps' own. Any other style (Themed, Tinted, Dark) is kept.
     */
    fun iconStyle(aesthetic: Aesthetic, current: IconStyle): IconStyle = when {
        aesthetic == Aesthetic.HYPER && current.hyper -> current
        aesthetic == Aesthetic.HYPER -> IconStyle.HYPER_COLOR
        current.hyper -> IconStyle.ORIGINAL
        else -> current
    }

    /**
     * The look closest to what someone had before there was one choice, from the switches it replaces. Hyper cards → Hyper Glass, Frosted →
     * Frosted Glass, otherwise Standard. Standard's panels are plain cards, where they were frosted glass, so someone on the defaults sees
     * their sheets, menus and folders change on updating; that is what Standard is (see [Aesthetic]).
     */
    fun migrate(saved: String?, hyperCards: Boolean, clearGlass: Boolean): Aesthetic =
        Aesthetic.entries.firstOrNull { it.name == saved } ?: when {
            hyperCards -> Aesthetic.HYPER
            !clearGlass -> Aesthetic.FROSTED
            else -> Aesthetic.STANDARD
        }

    /** A panel card's fill: Android's grouped-list grey in light (white plates sit on it), a raised graphite in dark; the widget card's
     *  family (Modifier.widgetCard), opaque, since a panel's text must read whatever is behind it. */
    fun cardColor(dark: Boolean): Color = if (dark) Color(0xFF1C1C1F) else Color(0xFFF2F2F6)
    /** The hairline round a card: the widget card's. */
    fun cardEdge(dark: Boolean): Color = if (dark) Color.White.copy(alpha = .09f) else Color.Black.copy(alpha = .05f)

    /** A panel card's fill for a surface tinted [tint]: a panel that is dark by design (a folder, with white ink on it, even in light mode)
     *  keeps its own colour, made opaque; any other takes [cardColor]. */
    fun cardFill(tint: Color, dark: Boolean): Color =
        if (!dark && tint.luminanceOf() < .3f) tint.copy(alpha = 1f) else cardColor(dark)

    private fun Color.luminanceOf(): Float = .2126f * red + .7152f * green + .0722f * blue

    /** A settings group's plate on a panel of [material]: white on a light card, as Android's and iOS's grouped lists are; a paler wash on
     *  glass so the glass still shows; on hyper glass barely there, with the grain and wallpaper through it. */
    fun plateColor(material: SurfaceMaterial, dark: Boolean): Color = when (material) {
        SurfaceMaterial.CARD -> if (dark) Color(0xFF2E2F34) else Color.White
        SurfaceMaterial.HYPER -> if (dark) Color.White.copy(alpha = .07f) else Color.White.copy(alpha = .28f)
        else -> if (dark) com.jake.duolauncher.AccentText.DARK_PLATE.copy(alpha = .62f) else Color.White.copy(alpha = .62f)
    }
}

/** The look in use, as Home last set it. Snapshot state, so surfaces redraw when it changes. */
internal object UnoAesthetic {
    var current by mutableStateOf(Aesthetic.STANDARD)
    /** Reduce Transparency is off (glass is drawn). */
    var glass by mutableStateOf(true)
    val hyperAvailable: Boolean get() = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU

    fun material(kind: GlassKind): SurfaceMaterial = AestheticRules.material(current, kind, glass, hyperAvailable)
}
