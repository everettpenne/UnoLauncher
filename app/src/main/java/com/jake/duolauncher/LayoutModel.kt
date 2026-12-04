package com.jake.duolauncher

/** Jake's reference measures 76px dock artwork against 106px home artwork. */
fun dockIconSize(homeIconSize: Float) = homeIconSize * (76f / 106f)

data class LayoutPreset(
    val iconSize: Float = 66f,
    val rowGap: Float = 8f,
    val dockWidth: Float = 68f,
    val dockPosition: Float = 0.56f,
    val dockAlignToGrid: Boolean = true,
) {
    fun sanitized() = copy(
        iconSize = iconSize.coerceIn(40f, ICON_SIZE_MAX),
        rowGap = rowGap.coerceIn(0f, 28f),
        dockWidth = dockWidth.coerceIn(56f, 84f),
        dockPosition = dockPosition.coerceIn(0.25f, 0.75f),
    )
}

/** The Icon Size setting's top: 125 % of the default 66 (the most an icon may be drawn, inside the same grid). */
internal const val ICON_SIZE_MAX = 82.5f

data class HomeGeometry(
    val expanded: Boolean,
    val homeWidth: Float,
    val gridWidth: Float,
    val iconSize: Float,
    val rowHeight: Float,
    val widgetHeight: Float,
    val contentTop: Float,
    val dockTop: Float,
    val dockHeight: Float,
    val dockRowHeight: Float,
    /** Where the grid starts, from the page's left edge: the space for the long-press margin beside it on the side layout. */
    val gridStart: Float = 16f,
    /** The space between two widgets side by side, and one above another (a widget is its cells less these). */
    val widgetGapX: Float = 10f,
    val widgetGapY: Float = 18f,
    /** The iOS layout (see [HomeStyle]): a uniform grid, the dock along the bottom. */
    val ios: Boolean = false,
    /** iOS layout only: the bottom dock's height, its gap from the bottom of the safe area and from the screen's sides, and the
     * Search pill's height and its gap above the dock. */
    val dockBarHeight: Float = 0f,
    val dockBarBottom: Float = 0f,
    val dockBarSide: Float = 0f,
    val pillHeight: Float = 0f,
    val pillGap: Float = 0f,
    /** The icon box the grid and the widgets are aligned to: a widget's top and bottom are the top and bottom of the icons in its first and last rows.
     *  [iconSize] is the icon as drawn, which the Icon Size setting scales within that box without moving anything else; 0 means the same as [iconSize]. */
    val iconBox: Float = 0f,
) {
    /** The icon box (see [iconBox]). */
    val box: Float get() = if (iconBox > 0f) iconBox else iconSize
    /** How far the drawn icon is inset from the top of its cell, so a scaled icon stays centred on the box; negative for an icon larger than the box, which grows out of it evenly. */
    val iconInset: Float get() = (box - iconSize) / 2f
    /** iOS layout: the height at the bottom of the safe area the dock and the Search pill take, which pages leave free. */
    val bottomBarReserve: Float get() = dockBarBottom + dockBarHeight + pillGap + pillHeight + pillGap
}

/**
 * The iPhone's Home grid, scaled to a phone [width] x [height] dp (the safe area). Apple's 393 pt iPhone has a 4-column grid whose widgets
 * are 158 x 158 (small), 338 x 158 (medium) and 338 x 354 (large), 27.5 pt in from each side, 22 pt apart across and 38 pt apart down, with
 * 60 pt icons. From those: a column pitch of 90 and a row pitch of 98, so two rows less one gap is a square small widget, four columns
 * less a gap is the medium and large widgets' width, and a widget ends where the icons of its last row end (98 + 60 = 158).
 *
 * The whole grid is one scale of that: the phone's width over 393 (at most 1.15), or less when [GRID_ROWS] such rows would not fit above
 * the dock, as on a tall narrow phone (a Pixel's seven rows). It was scaled by the width alone and only the row pitch was squeezed to fit,
 * which kept the widgets square but left them ending some 6 dp below the icons beside them. Scaled as a whole, a widget's top and bottom
 * are its icons' on a phone-shaped screen, and the grid is centred with what width is left over as margin. The grid is never scaled more
 * than a tenth below the width's scale: on a screen shorter than that (a foldable's cover) the row pitch shrinks on its own as it used to,
 * the icon with it if the name no longer fits under it; the widgets then are a little wider than tall rather than running under the dock.
 *
 * It reuses [HomeGeometry]'s fields so the rest of Home needs no second layout: the widget band's pitch, (widgetHeight + widgetGapY) / 2, is made
 * equal to the row pitch, which turns the side layout's two-pitch grid into a uniform one everywhere it is measured.
 */
/** How far below the safe area's top every page's content starts: the iOS layout's Home grid, My feed and the App Library, so their tops line up. */
const val PAGE_TOP_DP = 16f

fun iosHomeGeometry(width: Float, height: Float, labels: Boolean, labelHeight: Float = 20f, iconScale: Float = 1f): HomeGeometry {
    // The grid starts where My feed and the App Library start (PAGE_TOP_DP), so the tops line up as the pages turn.
    val contentTop = PAGE_TOP_DP
    val pillHeight = 32f
    // What the bottom takes at scale s: the dock's gap below it (6 s), the dock (an icon and its padding, 90 s) and the Search pill with a
    // gap above and below (12 s each): 120 s + 32. The rows above need GRID_ROWS * 98 s.
    val fitScale = (height - contentTop - pillHeight) / (GRID_ROWS * 98f + 120f)
    // At most a tenth smaller than the width's scale: a screen shorter than that (a foldable's cover) squeezes its rows instead, as before,
    // rather than showing a small grid between wide margins.
    val widthScale = (width / 393f).coerceIn(.85f, 1.15f)
    val s = minOf(widthScale, fitScale).coerceAtLeast(maxOf(.85f, widthScale * .9f))
    val gapX = 22f * s
    val pitchX = 90f * s
    val gridWidth = pitchX * GRID_COLUMNS
    // Centred: on Apple's 393 pt this is 27.5 pt from each side to the widgets' edges.
    val gridStart = ((width - gridWidth) / 2f).coerceAtLeast(0f)
    val margin = gridStart + gapX / 2f
    var icon = 60f * s
    val dockBottom = 6f * s
    val dockHeight = icon + 30f * s
    val pillGap = 12f * s
    val reserve = dockBottom + dockHeight + pillGap + pillHeight + pillGap
    val fitPitch = (height - contentTop - reserve) / GRID_ROWS
    val pitchY = minOf(98f * s, fitPitch).coerceAtLeast(48f)
    // The name must fit under the icon in its row, with a little air.
    val nameRoom = if (labels) maxOf(20f, labelHeight) + 6f else 8f
    icon = minOf(icon, pitchY - nameRoom).coerceAtLeast(36f)
    val smallWidth = 2f * pitchX - gapX
    val gapY = maxOf(14f * s, 2f * pitchY - smallWidth)
    val widgetHeight = 2f * pitchY - gapY
    val box = icon
    icon = box * iconScale.coerceIn(.6f, 1.25f)
    // The dock's slab keeps Apple's distance outside the widgets' edges (27.5 less 10 on the 393 pt iPhone), so it narrows with the grid.
    val dockSide = (margin - 17.5f * s).coerceAtLeast(6f)
    return HomeGeometry(expanded = false, homeWidth = width, gridWidth = gridWidth, iconSize = icon, iconBox = box, rowHeight = pitchY,
        widgetHeight = widgetHeight, contentTop = contentTop, dockTop = 0f, dockHeight = dockHeight, dockRowHeight = dockHeight,
        gridStart = gridStart, widgetGapX = gapX, widgetGapY = gapY, ios = true, dockBarHeight = dockHeight, dockBarBottom = dockBottom,
        dockBarSide = dockSide, pillHeight = pillHeight, pillGap = pillGap)
}

/**
 * iOS widget sizes. Apple's Home takes widgets at three sizes only: small (2 x 2 cells), medium (4 x 2) and large (4 x 4). On the iOS layout a
 * widget is placed and resized at one of them. Pure, so it is unit-tested.
 */
object IosWidgetSizes {
    val SMALL = WidgetSpan(2, 2)
    val MEDIUM = WidgetSpan(4, 2)
    val LARGE = WidgetSpan(4, 4)
    val ALL = listOf(SMALL, MEDIUM, LARGE)

    fun label(span: WidgetSpan): String? = when (span) { SMALL -> "Small"; MEDIUM -> "Medium"; LARGE -> "Large"; else -> null }

    /** Whether [span] is within what the widget allows ([constraints]; null allows any). */
    fun fits(span: WidgetSpan, constraints: WidgetSpanConstraints?): Boolean = constraints == null ||
        (span.width in constraints.minimum.width..constraints.maximum.width && span.height in constraints.minimum.height..constraints.maximum.height)

    /** The iOS sizes the widget allows. */
    fun allowed(constraints: WidgetSpanConstraints?): List<WidgetSpan> = ALL.filter { fits(it, constraints) }

    /**
     * The iOS size closest to [wanted] that the widget allows, preferring one at least as big (a widget is never squeezed below what it asked
     * for when a larger iOS size fits). A widget that allows none of them (a fixed 3 x 1, say) keeps [wanted]: it is better shown at its own
     * size than not at all.
     */
    fun snap(wanted: WidgetSpan, constraints: WidgetSpanConstraints? = null): WidgetSpan =
        allowed(constraints).minByOrNull { s ->
            val short = (if (s.width < wanted.width) 1 else 0) + (if (s.height < wanted.height) 1 else 0)
            short * 100 + kotlin.math.abs(s.width - wanted.width) + kotlin.math.abs(s.height - wanted.height) * 2
        } ?: wanted
}

/** Advance old defaults without changing individually tuned values. */
fun upgradePreset(preset: LayoutPreset, schema: Int, expanded: Boolean): LayoutPreset = when {
    schema < 2 -> preset.copy(
        iconSize = if (preset.iconSize == if (expanded) 58f else 54f) 66f else preset.iconSize,
        rowGap = if (preset.rowGap == 12f) 8f else preset.rowGap,
        dockWidth = if (preset.dockWidth == 64f) 68f else preset.dockWidth,
    )
    schema == 2 && preset.iconSize == 60f -> preset.copy(iconSize = 66f)
    else -> preset
}

fun homeGeometry(width: Float, height: Float, preset: LayoutPreset, labels: Boolean, statusHeight: Float = 0f, labelHeight: Float = 20f, inLibrary: Boolean = false, homeBottomSpace: Float = 44f): HomeGeometry {
    val expanded = width >= 650f
    val wideWidth = minOf(460f, width * 0.56f)
    val first = homeGeometryAt(if (expanded) wideWidth else width, expanded, height, preset, labels, statusHeight, labelHeight, inLibrary, homeBottomSpace, sideways = width > height)
    // A phone turned sideways is wide but short: the grid sized for a foldable's inner screen ran its app rows off the bottom, so Home showed its
    // widgets and none of its apps. The grid is narrowed until every row fits, keeping its proportions (a 2 x 2 widget square, icons and
    // names in each row), so it shrinks as a whole rather than squashing; the dock stays on the right.
    // Only sideways (wider than tall): a tall phone keeps its grid and scrolls in a window too short for it, as before.
    if (width <= height || fits(first, height, homeBottomSpace)) return first
    // It stops at icons that are still easy to read and tap (a 48 dp icon box: 248 dp of grid beside the dock). A phone held sideways is too
    // short for seven rows even then (about 54 dp each, against some 270 to 320 dp of height), so its page scrolls (HomeScrollRegistry)
    // rather than shrink further.
    val narrowest = minOf(SIDEWAYS_MIN_GRID_DP + preset.sanitized().dockWidth + 44f, first.homeWidth)
    var lo = narrowest; var hi = maxOf(narrowest, first.homeWidth)
    if (!fits(homeGeometryAt(lo, expanded, height, preset, labels, statusHeight, labelHeight, inLibrary, homeBottomSpace, sideways = width > height), height, homeBottomSpace))
        return homeGeometryAt(lo, expanded, height, preset, labels, statusHeight, labelHeight, inLibrary, homeBottomSpace, sideways = width > height)
    repeat(24) {
        val mid = (lo + hi) / 2f
        if (fits(homeGeometryAt(mid, expanded, height, preset, labels, statusHeight, labelHeight, inLibrary, homeBottomSpace, sideways = width > height), height, homeBottomSpace)) lo = mid else hi = mid
    }
    return homeGeometryAt(lo, expanded, height, preset, labels, statusHeight, labelHeight, inLibrary, homeBottomSpace, sideways = width > height)
}

/** The narrowest grid a sideways phone's Home is shrunk to (a 48 dp icon box); below it the page scrolls instead. */
internal const val SIDEWAYS_MIN_GRID_DP = 248f

/** Whether every row of [g] (the widget band and the app rows) fits above Home's bottom controls on a screen [height] tall. */
internal fun fits(g: HomeGeometry, height: Float, homeBottomSpace: Float): Boolean =
    g.contentTop + 2f * g.rowHeight + (GRID_ROWS - 2) * g.rowHeight <= height - homeBottomSpace

private fun homeGeometryAt(homeWidth: Float, expanded: Boolean, height: Float, preset: LayoutPreset, labels: Boolean, statusHeight: Float,
    labelHeight: Float, inLibrary: Boolean, homeBottomSpace: Float, sideways: Boolean = false): HomeGeometry {
    val p = preset.sanitized()
    val gridWidth = (homeWidth - p.dockWidth - 44f).coerceAtLeast(192f)
    val cellWidth = gridWidth / 4f
    // A widget is its columns less the gap between widgets, and its height runs from the top of the icons in its first row to the bottom of the
    // icons in its last (not to the bottom of the names under them), as on iOS. The icon box is what the grid is built on; the Icon Size setting
    // draws the icon smaller or larger inside it without moving the grid or the widgets.
    val gapX = 8f
    val box = minOf(66f, (cellWidth - 14f).coerceAtLeast(32f))
    val icon = minOf(box * (p.iconSize / 66f).coerceIn(.6f, 1.25f), cellWidth - 4f)
    // The row is as tall as the icon and its name need, or as tall as makes a 2 x 2 widget exactly square (two columns less the gap, against a
    // row plus an icon), whichever is more. Row Spacing adds to it above its default of 8 dp.
    val labelRoom = if (labels) maxOf(20f, labelHeight) else 20f
    val row = maxOf(box + labelRoom, 2f * cellWidth - gapX - box) + (p.rowGap - 8f).coerceAtLeast(0f)
    // A 2 x 2 widget is square (the width of two columns less the gap), and it starts at the top of its first icons. On a wide grid it also ends at the bottom
    // of its last icons (row + box is then the width); on a narrow one the names under the icons make the row taller than that, and the widget stops short of
    // the last icons' bottom rather than become a tall rectangle (it ran 24 dp taller than wide on a 411 dp phone with names on, which also shrank the large
    // folder's face to fewer apps).
    val widget = 2f * cellWidth - gapX
    val gapY = 2f * row - widget
    // Below the widget band are the app rows: the grid's rows less the band's two.
    val appRows = GRID_ROWS - 2
    // The grid starts a short way under the status bar, as iOS's does (about 30 dp), and what is left over goes below it. It used to be centred in
    // the leftover room, up to 72 dp down, which left a dead band between the status bar and the first widgets.
    val contentTop = ((height - 2f * row - appRows * row - homeBottomSpace) / 4f).coerceIn(16f, 30f)
    // Search reclaims the redundant bottom controls' space for all four dock apps.
    // Extremely short windows still scroll rather than reduce touch targets below 48dp.
    val topLimit = maxOf(8f, statusHeight)
    // What the dock keeps clear under it: the search button and the page strip upright; sideways only the search button is under it (the
    // strip is in the middle), and 124 dp there cut the dock's fourth app off on a phone.
    val controlsBelow = if (sideways) 72f else 124f
    val bottomReserve = if (inLibrary) 12f else controlsBelow
    // Outer dock edges span the first through third icon images, excluding the last label.
    // Never shorter than four whole touch targets: aligned to a grid shrunk for a sideways phone, it clipped its last app.
    val desiredHeight = maxOf(if (p.dockAlignToGrid) 2f * row + box else 256f, 4f * 48f + 16f)
    val dockHeight = minOf(desiredHeight, (height - topLimit - bottomReserve).coerceAtLeast(76f))
    val dockRowHeight = ((dockHeight - 16f) / 4f).coerceAtLeast(48f)
    // Use the home position as the anchor, so removing library buttons does not
    // move a low-positioned dock on ordinary page swipes. Move up only to fit.
    val homeDockHeight = minOf(desiredHeight, (height - topLimit - controlsBelow).coerceAtLeast(76f))
    val homeDockTop = (if (p.dockAlignToGrid) contentTop + 2f * row else height * p.dockPosition - homeDockHeight / 2f)
        .coerceIn(topLimit, maxOf(topLimit, height - homeDockHeight - controlsBelow))
    val dockTop = homeDockTop.coerceIn(topLimit, maxOf(topLimit, height - dockHeight - bottomReserve))
    return HomeGeometry(expanded, homeWidth, gridWidth, icon, row, widget, contentTop, dockTop, dockHeight, dockRowHeight,
        widgetGapX = gapX, widgetGapY = gapY, iconBox = box)
}

/** Keep stored order stable across installs, removals and configuration changes. */
fun reconcileOrder(saved: List<String>, installed: List<String>): List<String> {
    val present = installed.toSet()
    return (saved.filter { it in present } + installed).distinct()
}

/** Installing an app must never create a home-screen pin. */
fun reconcilePins(saved: List<String>, installed: List<String>): List<String> {
    val available = installed.toSet()
    return saved.filter { it in available }.distinct()
}

fun migrateHomePins(legacy: List<String>, installed: List<String>, suggested: List<String>): List<String> {
    val surviving = reconcilePins(legacy, installed)
    val oldSet = surviving.toSet()
    val wasReordered = surviving.isNotEmpty() && surviving != installed.filter { it in oldSet }
    return if (wasReordered) surviving.take(16) else reconcilePins(suggested, installed).take(16)
}

fun homePageCount(cellCount: Int) = maxOf(1, (cellCount + HOME_CELLS - 1) / HOME_CELLS)

fun moveApp(order: List<String>, id: String, offset: Int): List<String> {
    val from = order.indexOf(id)
    if (from < 0) return order
    val to = (from + offset).coerceIn(0, order.lastIndex)
    return order.toMutableList().apply { add(to, removeAt(from)) }
}
