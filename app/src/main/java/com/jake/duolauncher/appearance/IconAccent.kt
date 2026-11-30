package com.jake.duolauncher.appearance

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.min

/**
 * The colour behind app icons where an icon style has one to choose (White on Accent's card, and the tint of Themed and Tinted icons):
 * Automatic (the launcher's accent, as before), one of the wallpaper's own colours, a preset, or any hue and tone. Kept as one ARGB number,
 * [AUTOMATIC] for none. Pure, so it is unit-tested.
 */
internal object IconAccentRules {
    const val AUTOMATIC = 0

    /** Sixteen colours round the wheel, then four quiet ones, each dark enough for a white picture. */
    val presets: List<Int> = listOf(
        0xFFFF3B30, 0xFFFF6B2C, 0xFFFF9500, 0xFFE6A700, 0xFF8DB600, 0xFF34C759, 0xFF00B894, 0xFF00A7B5,
        0xFF0A84FF, 0xFF3D5AFE, 0xFF5E5CE6, 0xFF8E44EC, 0xFFBF5AF2, 0xFFE84393, 0xFFFF2D55, 0xFFB5651D,
        0xFF6B7A8F, 0xFF4A5A4C, 0xFF7A5C61, 0xFF2C2C2E).map { it.toInt() }

    /** A colour from a hue (0..360) and a tone (0 pastel, 0.5 vivid, 1 deep). */
    fun custom(hue: Float, tone: Float): Int {
        val t = tone.coerceIn(0f, 1f)
        return AccentMath.fromHsl(((hue % 360f) + 360f) % 360f, .55f + .35f * (1f - abs(2f * t - 1f)), .78f - .56f * t)
    }

    fun hueOf(argb: Int): Float = AccentMath.toHsl(argb)[0]
    /** The tone [custom] would need to give a colour as light as [argb]. */
    fun toneOf(argb: Int): Float = ((.78f - AccentMath.toHsl(argb)[2]) / .56f).coerceIn(0f, 1f)

    /** The card under a white picture: [argb], darkened only as far as the picture needs to stay readable on it. */
    fun card(argb: Int): Int {
        val hsl = AccentMath.toHsl(argb)
        var l = hsl[2]
        while (l > .05f && AccentMath.contrast(Color.White, Color(AccentMath.fromHsl(hsl[0], hsl[1], l))) < MIN_WHITE_CONTRAST) l -= .02f
        return if (l == hsl[2]) argb or (0xFF shl 24) else AccentMath.fromHsl(hsl[0], hsl[1], l)
    }
    const val MIN_WHITE_CONTRAST = 2.0f

    /** What the icon painter is handed for a chosen colour: the card itself for hyper glass, and glass and ink of the same hue for themed icons. */
    fun accent(argb: Int, dark: Boolean): WallpaperAccent {
        val derived = AccentMath.derive(argb, dark)
        return WallpaperAccent(Color(card(argb)), derived.glass, derived.ink)
    }

    /**
     * Up to [max] choices from the wallpaper's colours (most present first): greys are skipped, each is brought to a usable strength,
     * and a hue within [apart] degrees of one already taken is left out, so the row offers different colours and not five of one.
     */
    fun fromWallpaper(swatches: List<Int>, max: Int = 6, apart: Float = 28f): List<Int> {
        val out = ArrayList<Int>()
        val hues = ArrayList<Float>()
        for (swatch in swatches) {
            val hsl = AccentMath.toHsl(swatch)
            if (hsl[1] < .12f) continue
            if (hues.any { hueDistance(it, hsl[0]) < apart }) continue
            hues += hsl[0]
            out += card(AccentMath.fromHsl(hsl[0], hsl[1].coerceIn(.45f, .85f), hsl[2].coerceIn(.34f, .62f)))
            if (out.size == max) break
        }
        return out
    }

    /** How many colours are suggested at most, Automatic aside: a row to choose from at a glance, not a palette to study. */
    const val MAX_SUGGESTED = 8
    const val MAX_FROM_WALLPAPER = 5

    /**
     * The suggestions: up to [MAX_FROM_WALLPAPER] of the wallpaper's colours, then Android's own accent colours ([system], the phone's
     * Material You palette) where they are not a hue already offered, [MAX_SUGGESTED] in all.
     */
    fun suggested(wallpaper: List<Int>, system: List<Int>, apart: Float = 28f): List<Int> {
        val out = ArrayList(fromWallpaper(wallpaper, MAX_FROM_WALLPAPER, apart))
        for (colour in system) {
            if (out.size >= MAX_SUGGESTED) break
            val hsl = AccentMath.toHsl(colour)
            if (hsl[1] < .12f || out.any { hueDistance(hueOf(it), hsl[0]) < apart }) continue
            out += card(colour or (0xFF shl 24))
        }
        return out
    }

    /** A colour as it is written: #RRGGBB. */
    fun hex(argb: Int): String = "#%06X".format(argb and 0xFFFFFF)

    fun hueDistance(a: Float, b: Float): Float = abs(a - b).let { min(it, 360f - it) }

    /** Whether an icon style has a colour to choose. */
    fun applies(style: com.jake.duolauncher.IconStyle): Boolean = style == com.jake.duolauncher.IconStyle.HYPER_ACCENT || style.recolours
}
