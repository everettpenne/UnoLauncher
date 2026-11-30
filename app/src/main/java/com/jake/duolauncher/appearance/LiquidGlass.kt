package com.jake.duolauncher.appearance

import com.jake.duolauncher.island.*

import com.jake.duolauncher.*
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetDefaults
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.util.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.palette.graphics.Palette
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.highlight.Highlight

/** Home's glass sources. A [LayerBackdrop] holds exactly one recorded layer and one set of
 * layer coordinates, so attaching the same instance to both the wallpaper and the pager
 * made the pager (drawn second) overwrite the wallpaper recording. The dock and status
 * rail sit beside the pager, outside its bounds, so they sampled empty pixels and the lens
 * had nothing to bend: only the tint and rim showed. Each layer now records into its own
 * backdrop, and glass surfaces sample [combined], which draws both in order.
 */
internal class HomeBackdrop(val wallpaper: LayerBackdrop, val pages: LayerBackdrop, val combined: Backdrop,
    /** The wallpaper as drawn, before it drifts with the pages: what the picture for clear glass is made from (see SharedWallpaper). */
    val art: LayerBackdrop)

@Composable
internal fun rememberHomeBackdrop(): HomeBackdrop {
    val wallpaper = rememberLayerBackdrop()
    val pages = rememberLayerBackdrop()
    val combined = rememberCombinedBackdrop(wallpaper, pages)
    val art = rememberLayerBackdrop()
    return remember(wallpaper, pages, combined, art) { HomeBackdrop(wallpaper, pages, combined, art) }
}

/** Records a subtree into [backdrop] without applying any glass of its own. */
@Composable
internal fun Modifier.recordBackdrop(backdrop: LayerBackdrop): Modifier = layerBackdrop(backdrop)

/** The three lens knobs, each 0..1 and independently persisted:
 * [height] is the rim band the lens bends, [amount] is the displacement it applies, and
 * [chromatic] engages the color fringe above a small threshold.
 */
/**
 * The lens every glass surface shares, tuned toward iOS 26's Liquid Glass: the bending is concentrated in a band about 24 dp in from the edge and
 * moves what is behind it about 40 dp (it was 28 dp and 80 dp, about twice what the backdrop library's own iOS-style glass uses, so the dock and
 * widgets warped the wallpaper far more than an iPhone's glass does), and the edge splits the light faintly into colour, as Liquid Glass's does.
 */
internal data class GlassSettings(
    val height: Float = .44f,
    val amount: Float = .21f,
    val chromatic: Float = .5f,
) {
    companion object { val Default = GlassSettings() }
}

/**
 * The lens a surface of a given size gets. The band and the bend are the knobs' values on a surface big enough to hold them, but on a
 * small one the knobs' 24 dp band met in the middle of a 40 dp pill, so the whole pill was edge: bent wallpaper and a colour fringe
 * from end to end, which read as a rainbow smear, not glass. iOS keeps the edge an edge at every size, so the band is held to
 * [BAND_SHARE] of the surface's short side and the bend shrinks with it (the same lens, smaller), and the colour split, which needs
 * room to read as the faint fringe it is on the dock, is kept for surfaces at least [CHROMATIC_MIN_DP] across.
 */
internal data class GlassLensSize(val heightDp: Float, val amountDp: Float, val chromatic: Boolean) {
    companion object {
        const val BAND_SHARE = .3f
        const val CHROMATIC_MIN_DP = 64f

        fun of(settings: GlassSettings, shortSideDp: Float): GlassLensSize {
            val band = lerp(8f, 44f, settings.height).coerceAtMost(72f)
            val amount = lerp(16f, 132f, settings.amount)
            val held = if (shortSideDp > 0f) band.coerceAtMost(shortSideDp * BAND_SHARE) else band
            return GlassLensSize(held, amount * (held / band),
                chromatic = settings.chromatic > 0.05f && shortSideDp >= CHROMATIC_MIN_DP)
        }
    }
}

/** Glass settings for surfaces drawn inside the Home pager (widgets, the feed).
 * Those surfaces must sample the wallpaper-only backdrop: the pager itself records into
 * the pages backdrop, so sampling that from inside it would draw the layer into itself.
 * Null when liquid glass is off, and outside the pager.
 */
internal class PageGlass(val backdrop: Backdrop, val tint: Color, val settings: GlassSettings,
    /** The default look of a widget on these pages (Appearance › Widgets); a widget may choose its own. */
    val widgetStyle: WidgetStyle = WidgetStyle.CARD)

internal val LocalPageGlass = compositionLocalOf<PageGlass?> { null }

/**
 * The glass a panel hands its controls, or none when the panel is a plain card (the Standard look, see [Aesthetic]): a card has nothing
 * behind it to bend, so its buttons, chips and switches are Android's flat ones, as they are with glass off.
 */
internal fun panelGlassUnlessCard(glass: PageGlass?): PageGlass? =
    if (UnoAesthetic.material(GlassKind.REGULAR) == SurfaceMaterial.CARD) null else glass

/** The rim light every glass surface shares. A uniform rim ([Highlight.Plain]) reads as an outline; this one is a
 * directional specular highlight, brightest where the edge faces the light (upper left) and fading to a faint
 * rim opposite, which is what makes the glass read as having thickness. One definition, so the dock, widgets,
 * panels, sheets, lens and island always agree on where the light is.
 */
internal object GlassRim {
    /** Light direction in degrees (45 is the upper left). Moved by [TiltHighlight] when tilt-following is on; it is
     * snapshot state, so only the drawing of glass surfaces re-runs when it changes, not their composition.
     */
    private val angleState = androidx.compose.runtime.mutableFloatStateOf(TiltMath.BASE_ANGLE)
    var angle: Float
        get() = angleState.floatValue
        set(value) { angleState.floatValue = value }

    /** 0..1: how much stronger and thicker the rim is made while tilt-following is on, so the movement is easy to
     * see. 0 leaves the stock rim. Set from the tilt strength setting.
     */
    private val boostState = androidx.compose.runtime.mutableFloatStateOf(0f)
    var boost: Float
        get() = boostState.floatValue
        set(value) { boostState.floatValue = value }

    /** Motion readings received since tilt-following started; the settings page uses it to say whether the sensor
     * is reaching the launcher at all. Kept apart from [angle] so counting never redraws the glass.
     */
    val samples = androidx.compose.runtime.mutableIntStateOf(0)

    /** The Edge Highlight setting. Off, [Light] and [GlassFinish.Edge] are null, so glass surfaces draw no rim light at all. Snapshot state,
     *  so turning it redraws the glass without recomposing it. */
    private val enabledState = androidx.compose.runtime.mutableStateOf(true)
    var enabled: Boolean
        get() = enabledState.value
        set(value) { enabledState.value = value }

    val Light: Highlight?
        get() {
            if (!enabled) return null
            val b = boost
            // More tilt strength sharpens the falloff rather than brightening the whole rim: a rim that is bright on
            // every edge hides which way the light is, so the lit edge gets brighter while the others fade out.
            return Highlight.Default.copy(
                width = (0.5f + 0.6f * b).dp,
                style = com.kyant.backdrop.highlight.HighlightStyle.Default(
                    intensity = 0.5f + 0.4f * b, angle = angle, falloff = 1f + 8f * b))
        }
}

/**
 * Home's glass finish (see [AppearanceState.clearGlass]). Clear glass is iOS's Liquid Glass: the surface takes almost no tint, so the wallpaper
 * shows through bent but uncoloured, and its edge catches the light, brighter and a little wider than the frosted rim, with a soft sheen
 * along the top. Only light surfaces (a tint of [LIGHT_TINT_MAX] alpha or less: the dock, the rail, widgets, page dots, the search pill)
 * turn clear; a sheet or panel with text on a heavier tint keeps it. Snapshot state, so a change redraws glass without recomposing it.
 */
internal object GlassFinish {
    private val clearState = androidx.compose.runtime.mutableStateOf(true)
    var clear: Boolean
        get() = clearState.value
        set(value) { clearState.value = value }

    /** The heaviest tint that still counts as a light surface. */
    const val LIGHT_TINT_MAX = .2f
    /** What is left of a light surface's tint when the glass is clear: enough to hold its ink, not enough to colour it. */
    const val CLEAR_TINT_SHARE = .25f

    /** The tint [tint] is drawn with under the current finish. Pure, so it is unit-tested. */
    fun tint(tint: Color, clear: Boolean = this.clear): Color =
        if (clear && tint.alpha <= LIGHT_TINT_MAX) tint.copy(alpha = tint.alpha * CLEAR_TINT_SHARE) else tint

    /** Whether a surface tinted [tint] gets the clear edge. */
    fun clearEdge(tint: Color, clear: Boolean = this.clear) = clear && tint.alpha <= LIGHT_TINT_MAX

    /** The edge of clear glass: a fine line of light, bright where it faces the light and fading quickly away from it, as Liquid Glass's
     * is. It was 1.1 dp at full strength with a slow fall-off, which read as a drawn outline round the dock and the search pill. */
    val Edge: Highlight?
        get() {
            if (!GlassRim.enabled) return null
            val b = GlassRim.boost
            return Highlight.Default.copy(width = (.75f + .4f * b).dp,
                style = com.kyant.backdrop.highlight.HighlightStyle.Default(intensity = .8f, angle = GlassRim.angle, falloff = 2.5f + 8f * b))
        }

    /** The light along the top of a panel of regular glass (the feed, the App Library): fainter and longer than clear glass's sheen, the
     *  same on every panel so the pages either side of Home read as one material. */
    val PanelSheen = androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.White.copy(alpha = .09f), .25f to Color.Transparent)

    /** The sheen along the top of clear glass: white fading out over the top 40 % of the surface. */
    val Sheen = androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.White.copy(alpha = .10f), .35f to Color.Transparent)
}

/**
 * The depth every glass surface shares: the library's own default shadow (a soft 24 dp shadow, nudged down), which is what its catalog
 * uses under its panels, so the surface sits on the page as a thick piece of glass and not a flat tinted pane. The library draws an
 * inner shadow only on a held control (see the switch and slider thumbs), never on a resting panel, so this adds none. One definition,
 * so panels, docks and widgets agree; change it here to retune them all.
 */
internal object GlassDepth {
    fun shadow() = com.kyant.backdrop.shadow.Shadow.Default
}

/** How much a glass surface lifts or dims, and flattens, the picture behind it so its ink stays readable. */
internal data class GlassTone(val brightness: Float, val contrast: Float) {
    companion object { val Neutral = GlassTone(0f, 1f) }
}

/**
 * Adapts glass to the wallpaper, as the Backdrop library's adaptive-luminance example does. Our glass text is dark in the light theme and
 * light in the dark theme, so glass only needs help when the picture behind it is the wrong way round: a dark wallpaper under dark ink
 * (light theme), or a bright one under light ink (dark theme). Then the picture under the glass is lifted or dimmed and its contrast
 * eased, a frosted look that holds the text up; on a wallpaper that already suits the theme nothing changes. Pure, so it is unit-tested.
 */
internal object BackdropTone {
    private const val SIDE = 5

    /** [luminance] is the wallpaper's average relative luminance, 0 (black) to 1 (white). */
    fun tone(luminance: Float, darkTheme: Boolean): GlassTone {
        val wrongWay = (if (darkTheme) luminance - .45f else .55f - luminance).coerceAtLeast(0f)
        val strength = (wrongWay / .45f).coerceIn(0f, 1f)
        return GlassTone(brightness = (if (darkTheme) -1f else 1f) * .20f * strength + 0f, contrast = 1f - .15f * strength)
    }

    /** The average luminance of [bitmap], from a 5 x 5 shrink of it. */
    fun luminance(bitmap: Bitmap): Float {
        val small = Bitmap.createScaledBitmap(bitmap, SIDE, SIDE, true)
        var sum = 0.0
        for (y in 0 until SIDE) for (x in 0 until SIDE) {
            val c = small.getPixel(x, y)
            sum += .2126 * android.graphics.Color.red(c) / 255.0 + .7152 * android.graphics.Color.green(c) / 255.0 +
                .0722 * android.graphics.Color.blue(c) / 255.0
        }
        if (small !== bitmap) small.recycle()
        return (sum / (SIDE * SIDE)).toFloat()
    }

    /** The built-in scenes are sky and sand by day and deep blue by night; this is how bright each reads on average. */
    fun builtinLuminance(dark: Boolean): Float = if (dark) .22f else .62f

    private var cachedIdentity: String? = null
    private var cachedLuminance = .5f
    fun photoLuminance(bitmap: Bitmap, identity: String?): Float {
        if (identity != null && identity == cachedIdentity) return cachedLuminance
        return luminance(bitmap).also { cachedIdentity = identity; cachedLuminance = it }
    }
}

/** The tone glass should take now, from the wallpaper (the photo, or the built-in scene) and the theme. Recomputed only when either changes. */
@Composable
internal fun rememberGlassTone(): GlassTone {
    val context = LocalContext.current
    val revision = LauncherBackgroundCache.revision.intValue
    val dark = DuoAppearanceRuntime.dark
    return remember(revision, dark) {
        val photo = cachedLauncherBackground(context)
        val luminance = if (photo != null) BackdropTone.photoLuminance(photo, LauncherBackgroundCache.identity)
            else BackdropTone.builtinLuminance(dark)
        BackdropTone.tone(luminance, dark)
    }
}

/** Vibrancy (the library's 1.5 saturation) together with the wallpaper-adaptive [tone]. */
internal fun BackdropEffectScope.glassColor(tone: GlassTone) =
    colorControls(brightness = tone.brightness, contrast = tone.contrast, saturation = 1.5f)

/**
 * The two materials of Uno's glass, after iOS 26's. Every glass surface is one or the other; what makes it glass (vibrancy, the lens from the
 * glass settings, the directional rim, the shared shadow) is the same for both, and only these differ. Interactive controls (buttons, chips,
 * the switch and slider thumbs) are a third kind with their own press behaviour (GlassUi, LiquidControls), built on the same rim.
 *
 * Before this, each surface set its own blur (0.75 to 12 dp) and tint (0.12 to 0.62), so the dock, a folder, search results and the widget
 * picker were four different glasses.
 */
internal enum class GlassKind(val blurDp: Float, val tintAlpha: Float,
    /** The fraction of full size the surface is blurred and bent at. Frosted glass has no fine detail left, so it can be half; clear glass does. */
    val renderScale: Float) {
    /** Floating over the wallpaper with little or no text of its own: the dock, the status rail, the page dots, pills, widgets, round
     *  controls. Nearly clear; with Clear glass on (see [GlassFinish]) clearer still, with a fine bright edge. iOS 26's clear glass still
     *  softens what is behind it a little, so it has a light 2 dp blur (it was .75 dp, which left the wallpaper's detail sharp under it). */
    CLEAR(2f, .12f, 1f),
    /** Holding text and controls: sheets, dialogs, menus, the control panel, folders, the feed, All apps, the widget picker. Frosted enough
     *  to read on any wallpaper, the way iOS 26's regular glass is: by blurring what is behind it more and painting over it less (14 dp and
     *  44 %; it was 8 dp and 56 %, a tinted pane more than glass). The wallpaper-adaptive tone (BackdropTone) holds the ink up. */
    REGULAR(14f, .44f, .5f),
    /** Home's chrome under the Frosted Glass look (see [Aesthetic]): frosted as the panels are, a little lighter, since it holds no text. */
    CHROME_FROSTED(10f, .30f, .5f),
}

/** Liquid-glass surface of [kind]: vibrancy, blur and lens refraction over the recorded backdrop, tuned by the [GlassSettings] knobs so every
 * surface reads as one family. [tint]'s colour is the surface's own; how strong it is comes from [kind].
 */
@Composable
internal fun Modifier.liquidGlass(
    backdrop: Backdrop,
    shape: Shape,
    tint: Color = Glass,
    kind: GlassKind = GlassKind.CLEAR,
    settings: GlassSettings = GlassSettings.Default,
    /** The shared shadow (see [GlassDepth]); off for tiny controls that draw their own. */
    depth: Boolean = true,
    /** A backdrop this surface records itself into, for controls on it to bend (a panel's switches and sliders). */
    exportedBackdrop: LayerBackdrop? = null,
    /** Kept for its callers: every surface now follows the look (see [Aesthetic]), so this no longer changes anything. */
    @Suppress("UNUSED_PARAMETER") hyper: Boolean = false,
    /** A material chosen for this one surface (a widget whose own tile is Glass or Frosted), not the look's. */
    fixed: Boolean = false,
): Modifier {
    // The look decides the material: a plain card, frosted glass, clear glass or hyper glass (see AestheticRules.material).
    val material = if (fixed) (if (kind == GlassKind.CLEAR) SurfaceMaterial.CLEAR_GLASS else SurfaceMaterial.FROSTED_GLASS) else UnoAesthetic.material(kind)
    if (material == SurfaceMaterial.HYPER && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU)
        return hyperLiveCard(backdrop, shape, tint.copy(alpha = kind.tintAlpha * HyperGlassCards.LIVE_SHADE_SHARE), depth, exportedBackdrop,
            // Home's chrome (icons on it) splits into colour; a panel of text keeps its words clean.
            split = kind == GlassKind.CLEAR)
    if (material == SurfaceMaterial.CARD) return cardSurface(shape, tint, depth)
    @Suppress("NAME_SHADOWING") val kind = if (material == SurfaceMaterial.FROSTED_GLASS && kind == GlassKind.CLEAR) GlassKind.CHROME_FROSTED else kind
    val tone = rememberGlassTone()
    val surface = tint.copy(alpha = kind.tintAlpha)
    val clear = kind == GlassKind.CLEAR
    // Home's chrome on the plain wallpaper (clear glass, or the Frosted look's frosted chrome) is one draw from the shared picture (see
    // SharedWallpaper, which is already blurred) once that is ready; the rest is live. Frosted chrome drawn live cost smooth page swipes.
    val shared = SharedWallpaperRuntime.current?.takeIf { (clear || kind == GlassKind.CHROME_FROSTED) && it.source === backdrop }
    val sharedImage = shared?.image
    if (shared != null && sharedImage != null && exportedBackdrop == null) {
        var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
        val corners = remember { GlassCorners() }
        val colorFilter = remember(tone) { com.kyant.backdrop.effects.colorControlsColorFilter(tone.brightness, tone.contrast, 1.5f) }
        return onGloballyPositioned { origin = it.positionInWindow() }.drawBackdrop(
            backdrop = com.kyant.backdrop.backdrops.emptyBackdrop(),
            shape = { shape },
            effects = { },
            highlight = { if (GlassFinish.clear) GlassFinish.Edge else GlassRim.Light },
            shadow = { if (depth) GlassDepth.shadow() else null },
            direct = true,
            onDrawBehind = {
                val radii = corners.of(shape, size, this, layoutDirection)
                // The picture is read here, as it is drawn, not taken from the composition above: the backdrop modifier keeps the first
                // draw block it is given, so a block that held the picture went on drawing the old wallpaper after a new one was set
                // (the dock and widgets kept the previous wallpaper's colours until Uno was restarted).
                val picture = shared.image
                if (radii != null && picture != null) with(shared) {
                    val lens = GlassLensSize.of(settings, size.minDimension / density)
                    drawLens(picture, origin.x, origin.y, radii,
                        refractionHeight = lens.heightDp.dp.toPx(),
                        refractionAmount = lens.amountDp.dp.toPx(),
                        chromatic = lens.chromatic, colorFilter = colorFilter)
                }
            },
            onDrawSurface = {
                drawRect(GlassFinish.tint(surface))
                if (GlassFinish.clear) drawRect(GlassFinish.Sheen)
            },
        )
    }
    return drawBackdrop(
    backdrop = backdrop,
    shape = { shape },
    effects = {
        glassColor(tone)
        blur(kind.blurDp.dp.toPx())
        val lens = GlassLensSize.of(settings, size.minDimension / density)
        lens(
            refractionHeight = lens.heightDp.dp.toPx(),
            refractionAmount = lens.amountDp.dp.toPx(),
            depthEffect = true,
            chromaticAberration = lens.chromatic,
        )
    },
    highlight = { if (clear && GlassFinish.clear) GlassFinish.Edge else GlassRim.Light },
    shadow = { if (depth) GlassDepth.shadow() else null },
    exportedBackdrop = exportedBackdrop,
    onDrawSurface = {
        drawRect(if (clear) GlassFinish.tint(surface) else surface)
        if (clear && GlassFinish.clear) drawRect(GlassFinish.Sheen)
    },
    renderScale = kind.renderScale,
    )
}

/**
 * A panel as a plain card (the Standard look, or any look with Reduce Transparency on): opaque, in the widget card's colours, a hairline
 * edge, and a soft shadow when it floats ([depth]). Nothing behind it is read, so it costs nothing while Home moves.
 */
@Composable
internal fun Modifier.cardSurface(shape: Shape, tint: Color, depth: Boolean = true): Modifier {
    val dark = DuoAppearanceRuntime.dark
    return this.then(if (depth) Modifier.shadow(10.dp, shape, ambientColor = Color.Black.copy(alpha = .16f), spotColor = Color.Black.copy(alpha = .16f)) else Modifier)
        .background(AestheticRules.cardFill(tint, dark), shape)
        .border(.5.dp, AestheticRules.cardEdge(dark), shape)
}

/** A glass tint derived from the committed launcher background: the photo's muted
 * palette color blended into the theme glass, or the theme glass itself for the
 * drawn dunes. Recomputes only when the background changes.
 */
@Composable
internal fun rememberGlassTint(base: Color): Color {
    val context = LocalContext.current
    val revision = LauncherBackgroundCache.revision.intValue
    // Glass is neutral, as iOS's is, unless the accent is taken from the wallpaper (Customize › Accent › From Wallpaper). Tinting every
    // surface with the photo's own muted colour made the launcher a different colour on every wallpaper: a green dock, folders and search
    // pill on a meadow, purple ones on a dusk sky, beside icons and widgets that kept their own colours. How light or dark the glass reads
    // over the photo is still adapted, by the backdrop tone (BackdropTone), which needs no hue.
    val fromWallpaper = remember(revision) {
        context.getSharedPreferences("appearance", android.content.Context.MODE_PRIVATE).let {
            it.getBoolean("wallpaperColor", false) || it.getBoolean("materialYou", false)
        }
    }
    val photo = remember(revision, fromWallpaper) { if (fromWallpaper) cachedLauncherBackground(context) else null }
    return remember(revision, base, fromWallpaper) {
        if (photo == null) base
        else runCatching {
            val scale = 64f / maxOf(photo.width, photo.height)
            val scaled = Bitmap.createScaledBitmap(photo,
                (photo.width * scale).toInt().coerceAtLeast(1),
                (photo.height * scale).toInt().coerceAtLeast(1), true)
            val palette = Palette.from(scaled).generate()
            val argb: Int = palette.getMutedColor(palette.getDominantColor(base.toArgb()))
            lerp(base, Color(argb), .5f)
        }.getOrElse { base }
    }
}

/** A Material modal sheet that floats as an inset liquid-glass card when glass is on, and
 * is the stock opaque sheet otherwise. The sheet's dialog window is full-screen like the
 * launcher's, so window coordinates line up and the glass samples Home through the dialog.
 * The tint follows the theme surface so sheet text keeps its contrast in light and dark.
 * Controls inside the sheet sample [LocalPageGlass], which is set to the sheet's own
 * exported backdrop so sliders and switches refract the panel they sit on.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GlassModalSheet(
    glass: PageGlass?,
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    modifier: Modifier = Modifier,
    properties: ModalBottomSheetProperties = ModalBottomSheetDefaults.properties,
    containerColor: Color = BottomSheetDefaults.ContainerColor,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (glass == null) {
        ModalBottomSheet(onDismissRequest, modifier, sheetState, containerColor = containerColor,
            properties = properties, content = content)
        return
    }
    // Floats 8 dp in from the sides and bottom (the Column's padding below), so its bottom corners follow the display's.
    val shape = Corner.floatingSheet(8.dp)
    val sheetBackdrop = rememberLayerBackdrop()
    val accent = LocalWallpaperAccent.current
    val sheetSurface = MaterialTheme.colorScheme.surface.let { base ->
        if (accent != null) androidx.compose.ui.graphics.lerp(base, accent.glass, .5f) else base
    }.copy(alpha = .58f)
    val sheetGlass = panelGlassUnlessCard(PageGlass(sheetBackdrop, sheetSurface, glass.settings))
    ModalBottomSheet(onDismissRequest, modifier, sheetState, shape = shape,
        containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp, scrimColor = Color.Black.copy(alpha = .22f), dragHandle = null,
        properties = properties) {
        Column(Modifier.padding(horizontal = 8.dp).padding(bottom = 8.dp).fillMaxWidth()
            .liquidGlass(glass.backdrop, shape, sheetSurface, GlassKind.REGULAR, glass.settings, exportedBackdrop = sheetBackdrop)
            ) {
            CompositionLocalProvider(LocalPageGlass provides sheetGlass) {
                BottomSheetDefaults.DragHandle(Modifier.align(Alignment.CenterHorizontally))
                content()
            }
        }
    }
}

/**
 * Keeps a sheet's content from closing the sheet. A modal bottom sheet takes whatever downward scroll its content has left over and
 * drags itself down with it, so scrolling a settings page up past its top (or flinging it) closed the sheet, and it was easy to do by
 * accident. This connection, placed around the content, consumes that leftover downward scroll and fling, so only the sheet's handle,
 * the Back gesture, a tap outside or a Done/Close button dismiss it. Scrolling the content itself is untouched.
 *
 * The one exception is a decisive downward *flick* (at least [flingDismissVelocity], px/s): that still dismisses the sheet, matching
 * iOS's "a downward flick with sufficient velocity dismisses even from a small drag". Slow leftover scroll stays absorbed.
 */
internal class SheetDismissGuard(private val flingDismissVelocity: Float) : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
    override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset,
        source: androidx.compose.ui.input.nestedscroll.NestedScrollSource) =
        if (available.y > 0f) androidx.compose.ui.geometry.Offset(0f, available.y) else androidx.compose.ui.geometry.Offset.Zero

    override suspend fun onPostFling(consumed: androidx.compose.ui.unit.Velocity, available: androidx.compose.ui.unit.Velocity) =
        if (available.y > 0f && available.y < flingDismissVelocity)
            androidx.compose.ui.unit.Velocity(0f, available.y) else androidx.compose.ui.unit.Velocity.Zero
}
