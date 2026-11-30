package com.jake.duolauncher.island

import com.jake.duolauncher.*
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.view.WindowInsets
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** An axis-aligned rectangle in pixels. The island works in *window* pixels, the space that
 * [android.view.DisplayCutout] reports in, and only converts at the last step.
 */
internal data class PxRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
    val centerX get() = (left + right) / 2f
    val centerY get() = (top + bottom) / 2f
}

/** Where the island sits, in window pixels, and where the camera hole falls inside it
 * ([hole] is in the island's own coordinates, origin at its top-left).
 */
internal data class IslandFrame(
    val left: Float, val top: Float, val width: Float, val height: Float, val hole: PxRect?,
    /** Which screen edge the camera is on. TOP is the usual portrait case; LEFT and RIGHT mean the phone is turned sideways. */
    val side: IslandSide = IslandSide.TOP,
)

/**
 * [frame] with the hand adjustment for the main island ([dwDp] wider, [dxDp] across, [dyDp] down) applied as far as it is collapsed
 * ([collapsed] is 1 at rest and 0 when open, so the open panel is not disturbed). The camera hole stays where it is on screen.
 */
internal fun withDebugAdjust(frame: IslandFrame, collapsed: Float, dwDp: Float, dxDp: Float, dyDp: Float, density: Float,
    screenWidth: Float = Float.MAX_VALUE): IslandFrame {
    val k = collapsed.coerceIn(0f, 1f)
    if (k == 0f || (dwDp == 0f && dxDp == 0f && dyDp == 0f)) return frame
    // Never wider than the screen (less an edge margin each side), so a wide adjustment cannot push the island off it.
    val margin = 8f * density
    val width = (frame.width + dwDp * density * k).coerceAtLeast(frame.height).coerceAtMost(maxOf(frame.width, screenWidth - 2f * margin))
    var left = frame.left - (width - frame.width) / 2f + dxDp * density * k
    if (screenWidth < Float.MAX_VALUE) left = left.coerceIn(margin, maxOf(margin, screenWidth - width - margin))
    val top = frame.top + dyDp * density * k
    val hole = frame.hole?.let { PxRect(it.left + frame.left - left, it.top + frame.top - top, it.right + frame.left - left, it.bottom + frame.top - top) }
    return frame.copy(left = left, top = top, width = width, hole = hole)
}

/** [frame] with its left edge moved [dLeft] px and its right edge [dRight] px, as far as it is collapsed ([collapsed] 1 at rest, 0 open); the
 * camera hole stays where it is on screen. This is how the island springs to the edges the status bar grid gives it. */
internal fun withEdgeShift(frame: IslandFrame, collapsed: Float, dLeft: Float, dRight: Float): IslandFrame {
    val k = collapsed.coerceIn(0f, 1f)
    if (k == 0f || (dLeft == 0f && dRight == 0f)) return frame
    val left = frame.left + dLeft * k
    val right = frame.left + frame.width + dRight * k
    val width = (right - left).coerceAtLeast(frame.height)
    val hole = frame.hole?.let { PxRect(it.left + frame.left - left, it.top, it.right + frame.left - left, it.bottom) }
    return frame.copy(left = left, width = width, hole = hole)
}

/**
 * The part of the screen the island's touch window covers: the island [frame] and each of its [capsules], each with a small [pad] round it,
 * and the smallest rectangle holding them all. It is exactly that and no more: this window takes every touch inside it, so anything bigger would
 * swallow touches meant for the app underneath (the top of the screen).
 */
internal fun touchArea(frame: IslandFrame, capsules: List<PxRect>, pad: Float): PxRect {
    var l = frame.left - pad; var t = frame.top - pad; var r = frame.left + frame.width + pad; var b = frame.top + frame.height + pad
    for (c in capsules) { l = minOf(l, c.left - pad); t = minOf(t, c.top - pad); r = maxOf(r, c.right + pad); b = maxOf(b, c.bottom + pad) }
    return PxRect(l, t, r, b)
}

/** Both frames are within a pixel or so of each other (the animation has settled). */
internal fun IslandFrame.nearly(other: IslandFrame): Boolean =
    kotlin.math.abs(left - other.left) < .75f && kotlin.math.abs(top - other.top) < .75f &&
        kotlin.math.abs(width - other.width) < .75f && kotlin.math.abs(height - other.height) < .75f

/** The smallest frame holding both. */
internal fun IslandFrame.union(other: IslandFrame): IslandFrame {
    val l = minOf(left, other.left); val t = minOf(top, other.top)
    return copy(left = l, top = t, width = maxOf(left + width, other.left + other.width) - l, height = maxOf(top + height, other.top + other.height) - t)
}

/** The screen edge the front camera sits on. */
internal enum class IslandSide { TOP, LEFT, RIGHT }

/** What the window reports about the camera and system bars. */
internal data class IslandEnvironment(
    val cutout: PxRect?, val screenWidth: Float, val statusBarHeight: Float,
    val dockWidthPx: Float = 0f,
    /** 0 when unknown, in which case a cutout is always treated as being on the top edge. */
    val screenHeight: Float = 0f,
)

/** Pure layout for the dynamic island: wraps the camera hole, whatever its position or size.
 * [scale] (0..1) sizes the collapsed capsule from compact to large; the midpoint matches
 * the original fixed constants.
 */
internal object IslandGeometry {
    /** Room either side of the hole for the collapsed face's content, in dp. */
    private const val SLOT_DP = 58f
    /** Clear space kept above the island, so a pill never runs to the very top of the screen. */
    private const val TOP_MARGIN_DP = 6f
    /** Island left around the hole at the smallest size setting, in dp. */
    private const val MIN_RING_DP = 3f
    /** Clearance between the hole and the island's edge that the island must keep at all times. */
    private const val WRAP_DP = 4f
    private const val EXPANDED_WIDTH_DP = 336f
    /**
     * A punch-hole camera, as on the Pixel 10a: a round hole below the screen's top edge, small beside the screen. This was a fixed size
     * (at most 28 dp across), but a cutout's outline is often drawn a little larger than the glass, so a phone whose outline came out just
     * over it was treated as a notch and its pill padded by half the room above the hole; 0.104.2's camera-height pill then never showed.
     * A notch (a wide cutout running down from the top edge) is still not one.
     */
    fun isPunchHole(hole: PxRect, screenWidth: Float): Boolean =
        hole.top > .5f && hole.width <= hole.height * 1.5f && hole.height <= hole.width * 1.5f && hole.width <= screenWidth * .15f
    /** On a punch-hole phone the island may sit this close to the top edge (a little closer than the 6 dp kept elsewhere). */
    private const val PUNCH_TOP_MARGIN_DP = 4f
    /**
     * On a punch-hole phone the collapsed island is as tall as the hole itself, with just this much island above and below it, as an
     * iPhone's island is its own cutout. 0.104.1 still sized it from the old size setting (the hole plus half the room above it, about
     * 8 dp a side), which on a Pixel 10a stood well proud of the camera above and below. The ring is half a dp so the hole's own
     * anti-aliased edge never shows past the pill.
     */
    const val PUNCH_REST_RING_DP = .5f
    /** The most island the height setting puts above and below the camera, in dp. */
    const val MAX_REST_RING_DP = 6f
    /** The open panel takes this share of the screen's width (as the iOS island does), between the old fixed width and [MAX_EXPANDED_DP]. It is wide enough
     * to cover the status bar's icons at both ends (the clock starts about 35 dp in and the battery ends about 35 dp from the other edge); at 92 % they showed
     * just past the panel's rounded top corners. */
    private const val EXPANDED_SHARE = .965f
    private const val MAX_EXPANDED_DP = 400f
    /** The widest the open panel gets under the equal-gap rule ([openSideGap]): every phone's width, a 4 dp gap included (a Pixel 10a is 411 dp
     *  wide), but not a foldable's or a tablet's, where it would be a slab across the whole top. */
    private const val MAX_EQUAL_GAP_DP = 440f
    /** The corner radius an open panel is capped at, in dp, where the phone does not report its display's corners: iOS's expanded island is 44 pt,
     * concentric with the display's 55 pt corners inside an 11 pt margin (it was 34 dp, which read tighter than the phone's own corners once the
     * panel was widened). */
    const val CORNER_CAP_DP = 44f
    private const val MIN_CAP_DP = 24f
    private const val MAX_CAP_DP = 72f

    /**
     * The open island's corner: the display's own corner radius [displayCornerDp] (on a Pixel 10a, its screen's), so every expanded state (the
     * open panel, a peek, a card dropping from the island, search grown out of it) rounds exactly as the phone does. It was Apple's concentric
     * rule (the display's corner less the island's margin from the top), which on the 10a left the panel noticeably squarer than the screen.
     * [CORNER_CAP_DP] when the display reports no corners; kept between 24 and 72 dp so an odd report never makes a slab or a blob.
     */
    fun displayCapDp(displayCornerDp: Float?): Float =
        if (displayCornerDp == null || !(displayCornerDp > 0f)) CORNER_CAP_DP
        else displayCornerDp.coerceIn(MIN_CAP_DP, MAX_CAP_DP)

    /** The open island's corner on this phone, [displayCapDp] of its display (set by the island when it is drawn). The body, search and the
     * open island's cards all read it, so they agree. Snapshot state, so a change redraws them. */
    var cornerCapDp by androidx.compose.runtime.mutableFloatStateOf(CORNER_CAP_DP)

    /** The open island's gap from each side of the screen: its gap from the top, [top] px (Apple's rule), when the camera is at the top; null
     *  without one (the panel then takes [expandedWidthDp]). */
    fun openSideGap(cutout: PxRect?, top: Float): Float? = if (cutout == null) null else top.coerceAtLeast(0f)

    /** How wide the open panel may be on a screen [screenDp] wide: 92 % of it, never narrower than it was and never wider than [MAX_EXPANDED_DP]. */
    fun expandedWidthDp(screenDp: Float): Float = (EXPANDED_SHARE * screenDp).coerceIn(EXPANDED_WIDTH_DP, MAX_EXPANDED_DP)
    private const val EDGE_MARGIN_DP = 8f
    private const val NO_CUTOUT_WIDTH_DP = 120f
    private const val NO_CUTOUT_HEIGHT_DP = 34f

    private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

    /** Extra collapsed width, in dp, for an event title of [titleChars] characters to fit beside the
     * hole: the text (about 6.4 dp a character at 12 sp semibold, plus padding) minus the slot the
     * capsule already has on that side at this size setting. Never less than a small, readable grow.
     * [fontScale] widens the estimate with the system font, so a larger font gets more room rather than
     * truncating a title like "Do Not Disturb"; a smaller font never narrows the pill below the base.
     */
    fun eventExtraWidthDp(titleChars: Int, scale: Float, fontScale: Float = 1f): Float {
        val slot = mix(44f, 80f, scale.coerceIn(0f, 1f))
        return max(24f, 2f * (6.4f * fontScale.coerceAtLeast(1f) * titleChars + 8f - slot)).coerceAtMost(140f)
    }

    /** The cutout that holds the front camera: a rectangle near the top of the screen, and the one
     * nearest the horizontal center when there are several (side waterfalls and rounded-corner
     * rectangles are ignored).
     */
    fun pickCutout(rects: List<PxRect>, screenWidth: Float, screenHeight: Float): PxRect? {
        val real = rects.filter { it.width > 1f && it.height > 1f }
        real.filter { it.centerY < screenHeight * .15f }.minByOrNull { abs(it.centerX - screenWidth / 2f) }?.let { return it }
        // Turned sideways the camera is on the left or right edge. Only a small rectangle counts: a waterfall edge or a
        // rounded-corner strip runs most of the way down the screen and is not the camera.
        return real.filter { (it.centerX < screenWidth * .15f || it.centerX > screenWidth * .85f) &&
                it.height < screenHeight * .35f && it.width < screenWidth * .35f }
            .minByOrNull { abs(it.centerY - screenHeight / 2f) }
    }

    /** Which edge [cutout] is on, given the screen. */
    fun sideOf(cutout: PxRect?, screenWidth: Float, screenHeight: Float): IslandSide = when {
        cutout == null || screenHeight <= 0f || cutout.centerY < screenHeight * .15f -> IslandSide.TOP
        cutout.centerX < screenWidth / 2f -> IslandSide.LEFT
        else -> IslandSide.RIGHT
    }

    /** The camera hole from every cutout rectangle the display reports plus the bounds of the cutout path: the picked camera
     * rectangle, tightened to the visible hole. Both readers (Home's window insets and the overlay's display) must go through
     * this: the raw rectangle is often tall and starts at the very top, which leaves no room for the island's size setting.
     */
    fun holeFor(rects: List<PxRect>, pathBounds: PxRect?, screenWidth: Float, screenHeight: Float): PxRect? =
        pickCutout(rects, screenWidth, screenHeight)?.let { refine(it, pathBounds) }
            // Turned sideways, a hole's bounding rectangle can be a square running from the corner (a hole near a corner), too big to pass for
            // a camera, when the hole itself is small: then the hole's own outline is the camera.
            ?: pathBounds?.let { pickCutout(listOf(it), screenWidth, screenHeight) }

    /** The visible hole inside the cutout's bounding [rect]. Android reports the bounding
     * rectangle, which on many phones is much taller than the hole (often starting at y = 0);
     * the cutout *path* hugs the hole itself. Sizing the island from the rectangle made it run
     * to the top of the screen and made the size setting a no-op, so use the path's bounds when
     * they are a sensible part of the rectangle.
     */
    fun refine(rect: PxRect, pathBounds: PxRect?): PxRect {
        if (pathBounds == null) return rect
        val inside = PxRect(max(rect.left, pathBounds.left), max(rect.top, pathBounds.top),
            min(rect.right, pathBounds.right), min(rect.bottom, pathBounds.bottom))
        return if (inside.width >= 4f && inside.height >= 4f) inside else rect
    }

    /** [progress] is 0 for the collapsed capsule and 1 for the expanded panel. */
    /** [extraBodyDp] adds height to the expanded panel for optional rows (the playback controls);
     * [extraWidthDp] widens the collapsed capsule so an event's title fits, as iOS's island grows to show one.
     */
    /** [compactness] (0..1) narrows the collapsed capsule from its full width, with room beside the hole for content, to just a
     * ring around the hole. The overlay over other apps is compact while it has nothing to say, so it does not cover the system
     * status bar's own icons; it is 0 (full width) on Home and whenever there is content to show.
     */
    /** The idle pill's width on the phone, in millimetres: 16 mm (266 px on a Pixel 10a at 422.2 PPI), between the leaked widths of the
     * iPhone 18 Pro's island (13.5 to 15 mm); 13.5 mm read a little small on the 10a. A physical width, so it is the same size in the hand
     * on any phone. */
    const val REST_WIDTH_MM = 16f

    /** [mm] in dp on a screen whose real horizontal density is [xdpi] (dots per inch) and whose layout density is [density] (px per dp).
     * Some phones report an xdpi far from the truth; one more than 30 % off the layout's own dpi (160 x [density]) is not trusted. */
    fun mmToDp(mm: Float, xdpi: Float, density: Float): Float {
        val layoutDpi = 160f * density
        val dpi = if (xdpi > 0f && kotlin.math.abs(xdpi / layoutDpi - 1f) <= .3f) xdpi else layoutDpi
        return mm / 25.4f * dpi / density
    }

    /** How far past fully open a spring may carry the island: room for a bounce, a stretch or a splash. */
    const val MAX_OVERSHOOT = 1.35f

    /** The size the old size slider sat at by default; the pill's width with something on it and the open panel follow it, not the height. */
    private const val LEGACY_SIZE = .5f
    /** Where on the old size scale the content pill's side room sits (see the side room in [frame]). */
    private const val CONTENT_SIZE = .2f
    /** The size-slider position whose width the "Extra wide" pill takes. */
    const val EXTRA_WIDE_SIZE = .75f

    /** "Extra wide" is a touch wider than that 75% width, so it reads as its own setting. */
    const val EXTRA_WIDE_BOOST = 1.01f

    /**
     * The island's frame. [progress] is how open its width is (0 = the pill, 1 = the panel) and [heightProgress] how open its height is;
     * they are separate so a motion can stretch and squash. Either may run a little past 1 (up to [MAX_OVERSHOOT]) for a bounce; the
     * width never leaves the screen. A camera on a side edge ignores the overshoot.
     *
     * [wideFactor] above 1f (the "Extra wide" setting) gives the collapsed pill the width it would have with the size slider at 75% (see
     * [EXTRA_WIDE_SIZE]), 1% wider (see [EXTRA_WIDE_BOOST]), and leaves its height alone. It never narrows, and the result is clamped so the pill still fits the screen with
     * its own margins and the expanded panel still clears the dock/rail strip.
     */
    fun frame(env: IslandEnvironment, density: Float, progress: Float, scale: Float = 0f,
        extraBodyDp: Float = 0f, extraWidthDp: Float = 0f, compactness: Float = 0f,
        wideFactor: Float = 1f, heightProgress: Float = progress,
        /** The open panel reaches the screen's edge margins even where a dock or rail strip is, for a card whose controls want the room (the music player). */
        fullWidth: Boolean = false): IslandFrame {
        val d = density
        val pw = progress.coerceIn(0f, MAX_OVERSHOOT)
        val ph = heightProgress.coerceIn(0f, MAX_OVERSHOOT)
        val p = pw.coerceAtMost(1f)
        // [scale] is the island's height setting (0 = the camera's height). Everything else that once followed the old size slider (the
        // width of a pill with something on it, the open panel's height, the pill with no camera) keeps the value it had at the default.
        val heightSetting = scale.coerceIn(0f, 1f)
        val size = LEGACY_SIZE
        val margin = EDGE_MARGIN_DP * d
        val cutout = env.cutout
        val side = sideOf(cutout, env.screenWidth, env.screenHeight)
        if (cutout != null && side != IslandSide.TOP)
            return sideFrame(env, cutout, side, d, p, heightSetting, extraBodyDp, extraWidthDp)
        val centerX: Float
        val top: Float
        var collapsedWidth: Float
        val collapsedHeight: Float
        if (cutout != null) {
            centerX = cutout.centerX
            // Symmetric about the hole. The size setting spans the whole range that fits: from a
            // few dp of island around the hole up to the most the screen allows while keeping
            // TOP_MARGIN_DP clear above it, so the slider always has an effect and the pill never
            // runs to the top edge. A hole already close to the top simply gets the least ring.
            val holeHalf = cutout.height / 2f
            val punch = isPunchHole(cutout, env.screenWidth)
            val room = max(0f, (cutout.centerY - (if (punch) PUNCH_TOP_MARGIN_DP else TOP_MARGIN_DP) * d) - holeHalf)
            // The height setting: from the camera's own height (a half-dp ring on a punch hole, a few dp round a notch) up to the most
            // that keeps the top margin clear, evenly above and below the camera.
            val least = if (punch) min(PUNCH_REST_RING_DP * d, max(room, 0f)) else min(MIN_RING_DP * d, room)
            // At most [MAX_REST_RING_DP] a side: an iPhone's island is about 3.4 times as wide as it is tall, which at the island's 16 mm is
            // about the camera's own height, so more than this reads as a slab rather than a pill (all the room, on a Pixel 10a, was 56 dp tall).
            val ring = mix(least, max(min(room, MAX_REST_RING_DP * d), least), heightSetting)
            val half = holeHalf + ring
            top = cutout.centerY - half
            collapsedHeight = half * 2f
            val c = compactness.coerceIn(0f, 1f)
            // "Extra wide" (wideFactor > 1) gives the pill the width it has at the 75% size setting, whatever the slider says, while the
            // height still follows the slider. It never narrows: above 75% the slider's own width already is wider.
            // Room beside the camera for a glyph on one side and a short detail on the other: about 1.45 times the resting pill, as compact
            // as iOS's and the other Android islands' content pills (it was 62 dp a side, a 448 px pill on a Pixel 10a).
            val sideRoom = (1f - c) * 2f * mix(44f, 80f, if (wideFactor > 1f) max(size, EXTRA_WIDE_SIZE) else CONTENT_SIZE) * d
            // The compact width is the hole plus a ring each side, never less than the wrap clearance used below: a pill
            // narrower than hole + 2 * wrap makes that clamp's range empty (min above max) and throws.
            collapsedWidth = cutout.width + sideRoom + c * 2f * max(ring, WRAP_DP * d) + extraWidthDp * d
            if (wideFactor > 1f) collapsedWidth *= EXTRA_WIDE_BOOST
        } else {
            centerX = env.screenWidth / 2f
            top = env.statusBarHeight + 8f * d
            collapsedHeight = mix(28f, 44f, size) * d
            collapsedWidth = (mix(96f, 152f, size) + extraWidthDp) * d
        }
        // The expanded panel hangs below the hole; its body starts under it.
        val holeBottom = cutout?.bottom ?: (top + collapsedHeight)
        val expandedHeight = (holeBottom - top) + (mix(96f, 128f, size) + extraBodyDp) * d
        // The expanded panel must clear the dock/rail strip: cap its width so it can never
        // reach the glass column on the right, whatever the dock-width preset.
        // Clear of the dock or rail when there is one; with none, only the island's own edge margin, so the open panel can reach the 8 dp that covers
        // the status bar's icons (its rounded top corners cut in far enough that, at 16 dp, the clock and battery showed just outside them).
        // Apple's open island is as far from each side of the screen as it is from the top ([openSideGap]), and rounds as the screen does
        // (its corner is the display's own: see [displayCapDp]). Without a camera at the top it keeps the old share.
        val sideGap = openSideGap(cutout, top)
        // The edge margin never pushes the open panel narrower than the equal gap asks for (a camera close to the top gives a gap under 8 dp).
        val edge = if (sideGap != null) min(margin, sideGap) else margin
        val dockClearance = if (env.dockWidthPx > 0f && !fullWidth) env.dockWidthPx + 16f * d else edge
        // Extra wide (wideFactor > 1) makes the pill as wide as the 75% size setting, but never wider than the phone allows: it must still clear the
        // dock/rail strip (so the expanded panel can too, below) and keep the screen's own edge margins.
        collapsedWidth = collapsedWidth.coerceAtMost(env.screenWidth - 2f * dockClearance)
        val expandedWidth = min(
            sideGap?.let { min(env.screenWidth - 2f * it, MAX_EQUAL_GAP_DP * d) } ?: (expandedWidthDp(env.screenWidth / d) * d),
            max(collapsedWidth, env.screenWidth - 2f * dockClearance))
        val width = (collapsedWidth + (expandedWidth - collapsedWidth) * pw)
            .coerceAtMost(max(collapsedWidth, env.screenWidth - 2f * edge))
        val height = collapsedHeight + (expandedHeight - collapsedHeight) * ph
        // The pill is centred on the camera; the open panel on the screen, so its two side gaps are equal even where the camera is a little off
        // centre (the camera stays inside it: see the wrap below).
        val center = if (sideGap != null) mix(centerX, env.screenWidth / 2f, p) else centerX
        // Keep the island off the screen edges, but never at the cost of the hole: it must always
        // wrap the camera, so a hole near (or touching) an edge pulls the island over it.
        var left = (center - width / 2f).coerceIn(edge, max(edge, env.screenWidth - width - edge))
        if (cutout != null) {
            val wrap = WRAP_DP * d
            // The range is empty if the island is narrower than the hole plus its clearance; then keep it over the hole.
            val hi = cutout.left - wrap
            val lo = min(cutout.right + wrap - width, hi)
            left = left.coerceIn(lo, hi)
        }
        left = left.coerceIn(0f, max(0f, env.screenWidth - width))
        return IslandFrame(left, top, width, height,
            cutout?.let { PxRect(it.left - left, it.top - top, it.right - left, it.bottom - top) })
    }

    /** The extra width the island is asked for beside a camera on a side edge while something is live: the sign that it has content.
     *  A flash's own extra width comes on top of it. */
    const val SIDE_LIVE_DP = 60f

    /** The island when the camera is on the left or right edge (phone turned sideways). It stays where the camera is and as it is held
     * upright, turned with the phone: a vertical pill hugging the hole, longer along the edge when something is live. Only the full panel
     * grows inward from the edge, centred on the camera.
     */
    private fun sideFrame(env: IslandEnvironment, cutout: PxRect, side: IslandSide, d: Float, p: Float, height: Float,
        extraBodyDp: Float, extraWidthDp: Float): IslandFrame {
        val size = LEGACY_SIZE
        // At rest it is the portrait pill turned with the phone: the island is the camera's cover, so it keeps its place and its shape on the
        // glass. Across, the camera and a fine ring (as the portrait pill's height); along the edge, the island's physical width (REST_WIDTH_MM,
        // nominal dp: 160 to the inch). Nothing is written in it: there is no room to read across a pill turned on its side.
        val restRing = mix(PUNCH_REST_RING_DP * d, MAX_REST_RING_DP * d, height)
        val restThick = cutout.width + 2f * restRing
        val restLength = max(cutout.height + 2f * restRing, REST_WIDTH_MM / 25.4f * 160f * d)
        // With something to show (a live activity, an event) it is the upright content pill turned with the phone: longer along the edge, with
        // room either side of the camera for a glyph and a detail (drawn turned too: see CollapsedFace), and no wider across. It used to pull
        // out sideways from the edge with its glyphs upright, which looked like the island had turned with the screen. Eased in with the
        // extra, so it does not jump when the animation starts.
        val ring = mix(MIN_RING_DP * d, 10f * d, height)
        val outerEdge = if (side == IslandSide.LEFT) max(0f, cutout.left - ring) else min(env.screenWidth, cutout.right + ring)
        val pull = (extraWidthDp / SIDE_LIVE_DP).coerceIn(0f, 1f)
        val contentLength = cutout.height + 2f * mix(44f, 80f, CONTENT_SIZE) * d + max(0f, extraWidthDp - SIDE_LIVE_DP) * d
        val restLeft = cutout.centerX - restThick / 2f
        val collapsedWidth = restThick
        val collapsedHeight = mix(restLength, max(restLength, contentLength), pull)
        val collapsedLeft = restLeft
        // Open, it is a panel pulled out from the edge, centred on the camera.
        val dockClearance = env.dockWidthPx + 16f * d
        val expandedWidth = min(expandedWidthDp(env.screenWidth / d) * d, max(collapsedWidth, env.screenWidth - 2f * dockClearance))
        val expandedHeight = max(collapsedHeight, (mix(96f, 128f, size) + extraBodyDp + 24f) * d)
        val expandedLeft = if (side == IslandSide.LEFT) outerEdge else outerEdge - expandedWidth
        val width = collapsedWidth + (expandedWidth - collapsedWidth) * p
        val height = collapsedHeight + (expandedHeight - collapsedHeight) * p
        val left = collapsedLeft + (expandedLeft - collapsedLeft) * p
        var top = cutout.centerY - height / 2f
        if (env.screenHeight > 0f) top = top.coerceIn(0f, max(0f, env.screenHeight - height))
        val clampedLeft = left.coerceIn(0f, max(0f, env.screenWidth - width))
        return IslandFrame(clampedLeft, top, width, height,
            PxRect(cutout.left - clampedLeft, cutout.top - top, cutout.right - clampedLeft, cutout.bottom - top), side)
    }
}

/** Reads the camera cutout from a display directly: authoritative for overlay windows, which
 * do not reliably receive the cutout in their own window insets.
 */
internal fun readDisplayCutout(display: android.view.Display, screenWidth: Float, screenHeight: Float): PxRect? {
    val cutout = runCatching { display.cutout }.getOrNull()
    val rects = cutout?.boundingRects.orEmpty()
        .map { PxRect(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat()) }
    // The path hugs the hole itself; without it the island is sized from the (often much taller) bounding rectangle.
    val pathBounds = runCatching {
        cutout?.cutoutPath?.let { path -> android.graphics.RectF().also { path.computeBounds(it, true) } }
    }.getOrNull()?.let { PxRect(it.left, it.top, it.right, it.bottom) }
    return IslandGeometry.holeFor(rects, pathBounds, screenWidth, screenHeight)
}

/** Reads the camera cutout and bars from the live window. Cheap enough to call on layout. */
internal fun readIslandEnvironment(view: View, dockWidthPx: Float = 0f,
    screenWidth: Int = view.rootView.width, screenHeight: Int = view.rootView.height,
    statusBarHeightPx: Int = -1): IslandEnvironment {
    val insets = view.rootWindowInsets
    val width = screenWidth.toFloat()
    val height = screenHeight.toFloat()
    val displayCutout = insets?.displayCutout
    val rects = displayCutout?.boundingRects.orEmpty()
        .map { PxRect(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat()) }
    val picked = IslandGeometry.pickCutout(rects, width, height)
    // Tighten the reported rectangle to the visible hole using the cutout's own outline.
    val hole = picked?.let { rect ->
        val bounds = android.graphics.RectF()
        val path = displayCutout?.cutoutPath
        if (path == null) rect else {
            path.computeBounds(bounds, true)
            IslandGeometry.refine(rect, PxRect(bounds.left, bounds.top, bounds.right, bounds.bottom))
        }
    }
    return IslandEnvironment(
        cutout = hole,
        screenWidth = width,
        statusBarHeight = (if (statusBarHeightPx >= 0) statusBarHeightPx
            else insets?.getInsets(WindowInsets.Type.statusBars())?.top ?: 0).toFloat(),
        dockWidthPx = dockWidthPx,
        screenHeight = height,
    )
}
