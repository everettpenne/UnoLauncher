package com.jake.duolauncher

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.jake.duolauncher.folders.FolderEntry
import com.jake.duolauncher.folders.LargeFolder
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Resizing on Home by its corner, as the reference launcher does it: in Edit Home every widget and every folder carries a small arc at its
 * bottom-right corner. Dragging the arc grows or shrinks the thing a cell at a time, and Home re-flows round it as the finger moves (the
 * icons beside it step out of the way, its own face re-lays itself for the new size); letting go keeps the size. A folder grows out of its
 * one cell into a large folder (its apps laid out across the space), and a large folder dragged back down to one cell is a folder again,
 * with the same apps in the same order. The layout sums here are pure, so they are unit-tested.
 */
internal sealed interface ResizeSubject {
    val key: String
    data class Widget(val slot: Int) : ResizeSubject { override val key get() = "widget-$slot" }
    data class Folder(val id: String) : ResizeSubject { override val key get() = "folder-$id" }
}

/** A resize under way: what is being resized, the size the finger asks for now, and Home as it would be at that size. [shownSlot] or
 *  [shownFolderId] says what the subject is drawn as in [layout] (a large folder's widget slot, or a folder in a cell). */
internal data class LiveResize(val subject: ResizeSubject, val spanX: Int, val spanY: Int, val layout: HomeLayout,
    val shownSlot: Int?, val shownFolderId: String?)

/** What the grid asks of the screen while a corner is dragged: [drag] with the size the finger points at (the screen checks it fits and
 *  shows Home at that size), and [end] when the finger lifts ([keep]) or the gesture is cancelled. */
internal class HomeResizeActions(val live: LiveResize?, val canResize: (ResizeSubject) -> Boolean,
    val drag: (ResizeSubject, Int, Int) -> Unit, val end: (keep: Boolean) -> Unit,
    /** The key of the one thing whose arc shows outside Edit Home: the widget or folder whose hold menu is open. */
    val held: String? = null)
internal val LocalHomeResize = compositionLocalOf<HomeResizeActions?> { null }

/** The folders as Home shows them now (with a resize under way, a large folder being shrunk is already a folder). Null: the saved ones. */
internal val LocalPreviewFolders = compositionLocalOf<List<FolderEntry>?> { null }

/** An arc's resize, run in whichever pointer scope got the touch: [down] is the press, and the second argument turns that scope's positions
 *  into root coordinates. Returns when the finger lifts or the gesture is cancelled: true if the corner was dragged, false if the finger only
 *  tapped it (it never left the touch slop), which resizes nothing. */
internal typealias ArcGrab = suspend androidx.compose.ui.input.pointer.AwaitPointerEventScope.(androidx.compose.ui.input.pointer.PointerInputChange, (Offset) -> Offset) -> Boolean

/** Where the resize arcs are on screen (root coordinates), so the Home drag leaves a touch there to the arc. */
internal object ResizeArcBounds {
    private val bounds = mutableMapOf<String, androidx.compose.ui.geometry.Rect>()
    private val grabs = mutableMapOf<String, ArcGrab>()
    /** The arcs showing quietly on Home at rest (a folder's): they take no touch of their own, and Home's own gesture pulls them. */
    private val quiet = mutableSetOf<String>()
    fun set(key: String, rect: androidx.compose.ui.geometry.Rect?, grab: ArcGrab? = null, atRest: Boolean = false) {
        if (rect == null) { bounds.remove(key); grabs.remove(key); quiet.remove(key) }
        else { bounds[key] = rect; if (grab != null) grabs[key] = grab; if (atRest) quiet.add(key) else quiet.remove(key) }
    }
    /** The resize of the quiet arc at [point] (root px), or null where there is none. */
    fun restGrab(point: Offset): ArcGrab? = bounds.entries.firstOrNull { it.key in quiet && it.value.contains(point) }?.let { grabs[it.key] }
    fun contains(point: Offset) = bounds.values.any { it.contains(point) }
    /** The resize of the arc at [point] (root px), for a layer drawn over Home that got the touch instead (the hold menu's dim). */
    fun grab(point: Offset): ArcGrab? = bounds.entries.firstOrNull { it.value.contains(point) }?.let { grabs[it.key] }
}

/**
 * The corner being dragged right now: which subject, the size it had when the finger went down, and how far (root px) the finger has taken
 * the corner since. The grid draws that subject's frame out to the finger (see [HomeResizeRules.give]), so the frame follows the finger the
 * whole way instead of standing still until the finger is half a cell on and then jumping. Null when no corner is held.
 */
internal data class ResizePull(val key: String, val startSpanX: Int, val startSpanY: Int, val travel: Offset)
internal object ResizeStretch { var pull by androidx.compose.runtime.mutableStateOf<ResizePull?>(null) }

/** One spring for everything that moves on Home while it is being arranged: icons, folders and widgets glide to their places together. */
internal object HomeMotion {
    private const val DAMPING = .82f
    private const val STIFFNESS = Spring.StiffnessMediumLow
    val offset = spring(DAMPING, STIFFNESS, IntOffset.VisibilityThreshold)
    val dp = spring(DAMPING, STIFFNESS, Dp.VisibilityThreshold)
    val float = spring<Float>(DAMPING, STIFFNESS)
}

internal object HomeResizeRules {
    /** The cell the folder in [folderId] sits in, as a Home cell index, or null when it is not on a Home page. */
    fun folderCell(layout: HomeLayout, folderId: String): Int? =
        layout.slots.indexOf(folderId).takeIf { it >= 0 }
            ?: layout.leadingSlots.indexOf(folderId).takeIf { it >= 0 }?.let { homeCellIndex(-1, it) }

    /** Home with the folder [folderId] grown into a large folder of [spanX] by [spanY] cells, placed as widget [slot] from the folder's own
     *  cell. The icons in the way step aside, as they do for a widget. Unchanged when it cannot (no such folder, or no room). */
    fun enlargeFolder(layout: HomeLayout, folderId: String, slot: Int, spanX: Int, spanY: Int): HomeLayout {
        if (spanX * spanY < 2) return layout
        val folder = layout.folder(folderId) ?: return layout
        if (!fitsLarge(folder)) return layout
        val index = folderCell(layout, folderId) ?: return layout
        val local = homeCellLocal(index)
        val column = local % GRID_COLUMNS; val row = local / GRID_COLUMNS
        if (column + spanX > GRID_COLUMNS || row + spanY > GRID_ROWS) return layout
        val without = layout.copy(
            slots = layout.slots.map { it?.takeUnless(folderId::equals) }.dropLastWhile { it == null },
            leadingSlots = layout.leadingSlots.map { it?.takeUnless(folderId::equals) },
            dock = layout.dock.map { it?.takeUnless(folderId::equals) },
            folders = layout.folders - folder)
        val placed = placePushing(without, WidgetPlacement(slot, FOLDER_WIDGET, homeCellPage(index), column, row, spanX, spanY))
        return if (placed.placement(slot) == null) layout else placed
    }

    /**
     * Home with [placement] put down (a widget moved or resized, a folder grown) even where other widgets or large folders are in its way: each
     * of those goes to the nearest place on the same page where it fits, as the reference launcher shoves a neighbouring folder down a row when
     * one grows into it, and icons step aside as they do for any widget. Unchanged when something in the way has nowhere to go.
     */
    fun placePushing(layout: HomeLayout, placement: WidgetPlacement): HomeLayout {
        val direct = placeWidget(layout, placement)
        if (direct.placement(placement.slot) == placement) return direct
        val blocking = layout.widgetPlacements.filter { it.slot != placement.slot && it.page == placement.page && framesOverlap(it, placement) }
        if (blocking.isEmpty()) return layout
        var next = placeWidget(layout.copy(widgetPlacements = layout.widgetPlacements - blocking.toSet()), placement)
        if (next.placement(placement.slot) != placement) return layout
        for (moved in blocking.sortedWith(compareBy({ it.row }, { it.column }))) {
            val spot = (0 until HOME_CELLS).filter { it % GRID_COLUMNS + moved.spanX <= GRID_COLUMNS && it / GRID_COLUMNS + moved.spanY <= GRID_ROWS }
                .filter { widgetCandidate(next, moved.slot, homeCellIndex(moved.page, it), moved.spanX, moved.spanY) != null }
                .minWithOrNull(compareBy({ cellsApart(it, moved.row * GRID_COLUMNS + moved.column) }, { it })) ?: return layout
            next = placeWidget(next, moved.copy(column = spot % GRID_COLUMNS, row = spot / GRID_COLUMNS))
            if (next.placement(moved.slot) == null) return layout
        }
        return next
    }

    private fun framesOverlap(a: WidgetPlacement, b: WidgetPlacement) = a.page == b.page &&
        a.column < b.column + b.spanX && b.column < a.column + a.spanX && a.row < b.row + b.spanY && b.row < a.row + a.spanY

    /** Squared distance in cells between two cells of a page (local indices). */
    private fun cellsApart(a: Int, b: Int): Int {
        val dc = a % GRID_COLUMNS - b % GRID_COLUMNS; val dr = a / GRID_COLUMNS - b / GRID_COLUMNS
        return dc * dc + dr * dr
    }

    /**
     * What a corner drag gets for the widget in [slot] when the finger asks for [spanX] by [spanY]: that size if it can be had (things in the
     * way pushed aside, see [placePushing]), or else the size nearest it, between it and [fromX] by [fromY] (the size shown a moment ago), that
     * can. So a folder pulled down and to the right into a wall still grows down. [allowed] limits the sizes tried (an iPhone widget's own). The
     * layout and the size it has, or null when nothing in that range works.
     */
    fun reframeNearest(layout: HomeLayout, slot: Int, spanX: Int, spanY: Int, fromX: Int, fromY: Int,
        allowed: (Int, Int) -> Boolean = { _, _ -> true }): Triple<HomeLayout, Int, Int>? {
        val old = layout.placement(slot) ?: return null
        val widths = if (spanX >= fromX) fromX..spanX else spanX..fromX
        val heights = if (spanY >= fromY) fromY..spanY else spanY..fromY
        val sizes = widths.flatMap { w -> heights.map { h -> w to h } }
            .filter { (w, h) -> w >= 1 && h >= 1 && old.column + w <= GRID_COLUMNS && old.row + h <= GRID_ROWS && (old.id != FOLDER_WIDGET || w * h >= 2) }
            .sortedWith(compareBy({ (w, h) -> abs(w - spanX) + abs(h - spanY) }, { (w, _) -> abs(w - spanX) }))
        for ((w, h) in sizes) {
            if (w == old.spanX && h == old.spanY) return Triple(layout, w, h)
            if (!allowed(w, h)) continue
            val next = placePushing(layout, old.copy(spanX = w, spanY = h))
            if (next.placement(slot)?.let { it.spanX == w && it.spanY == h } == true) return Triple(next, w, h)
        }
        return null
    }

    /** Home with the large folder in [slot] made back into a one-cell folder ([folder], carrying the large folder's apps in order) at its
     *  top-left cell. Its apps leave anywhere else on Home they were, since an app in a folder is not also on Home. Unchanged when it cannot. */
    fun shrinkLargeFolder(layout: HomeLayout, slot: Int, folder: FolderEntry): HomeLayout {
        val placement = layout.placement(slot)?.takeIf { it.id == FOLDER_WIDGET } ?: return layout
        // An app already in another folder stays there (an app is in one folder at most).
        val kept = folder.appIds.distinct().filter { id -> layout.folders.none { id in it.appIds } }
        if (kept.size < 2 || layout.folder(folder.id) != null) return layout
        val members = kept.toSet()
        val index = homeCellIndex(placement.page, placement.row * GRID_COLUMNS + placement.column)
        val cleared = layout.copy(
            widgetPlacements = layout.widgetPlacements.filterNot { it.slot == slot },
            slots = layout.slots.map { it?.takeUnless(members::contains) },
            leadingSlots = layout.leadingSlots.map { it?.takeUnless(members::contains) },
            dock = layout.dock.map { it?.takeUnless(members::contains) },
            folders = layout.folders)
        return if (placement.page == -1) {
            val cells = cleared.leadingSlots.toMutableList()
            val local = homeCellLocal(index)
            while (cells.size <= local) cells.add(null)
            if (cells[local] != null) return layout
            cells[local] = folder.id
            cleared.copy(leadingSlots = cells, folders = cleared.folders + folder.copy(appIds = kept))
        } else {
            val cells = cleared.slots.toMutableList()
            while (cells.size <= index) cells.add(null)
            if (cells[index] != null) return layout
            cells[index] = folder.id
            cleared.copy(slots = cells.dropLastWhile { it == null }, folders = cleared.folders + folder.copy(appIds = kept))
        }
    }

    /** Home with [apps] put back on it one per free cell, from [start] on: the rest of its page first, then the start of that page, then the
     *  pages after. Cells under a widget are skipped. An app already on Home or in a folder is left where it is. */
    fun spill(layout: HomeLayout, apps: List<String>, start: Int): HomeLayout {
        val covered = layout.widgetPlacements.flatMapTo(mutableSetOf()) { it.coveredIndices() }
        var next = layout
        val page = homeCellPage(start).coerceAtLeast(-1)
        val order = sequence {
            val first = homeCellIndex(page, 0)
            yieldAll(start until first + HOME_CELLS); yieldAll(first until start)
            for (p in maxOf(page + 1, 0) until MAX_HOME_PAGES) yieldAll(homeCellIndex(p, 0) until homeCellIndex(p, 0) + HOME_CELLS)
        }.iterator()
        for (id in apps.distinct()) {
            if (next.indexOfShortcut(id) != null || next.folders.any { id in it.appIds }) continue
            while (order.hasNext()) {
                val cell = order.next()
                if (cell !in covered && next.slotAt(cell) == null) { next = next.withSlot(cell, id); break }
            }
        }
        return next
    }

    /** "Ungroup apps": the folder goes and its apps take its cell and the free cells after it. */
    fun ungroupFolder(layout: HomeLayout, folderId: String): HomeLayout {
        val folder = layout.folder(folderId) ?: return layout
        val cell = folderCell(layout, folderId) ?: return layout
        val without = layout.withSlot(cell, null).copy(folders = layout.folders - folder)
        return spill(without, folder.appIds, cell)
    }

    /** "Ungroup apps" for a large folder: it goes and its apps take its top-left cell and the free cells after it. */
    fun ungroupLargeFolder(layout: HomeLayout, slot: Int, apps: List<String>): HomeLayout {
        val placement = layout.placement(slot)?.takeIf { it.id == FOLDER_WIDGET } ?: return layout
        val without = layout.copy(widgetPlacements = layout.widgetPlacements.filterNot { it.slot == slot })
        return spill(without, apps, homeCellIndex(placement.page, placement.row * GRID_COLUMNS + placement.column))
    }

    /** "Remove folder": the folder leaves Home; its apps stay in the App Library. */
    fun removeFolder(layout: HomeLayout, folderId: String): HomeLayout {
        val folder = layout.folder(folderId) ?: return layout
        val cell = folderCell(layout, folderId)
        return (if (cell != null) layout.withSlot(cell, null) else layout).copy(folders = layout.folders - folder,
            dock = layout.dock.map { it?.takeUnless(folderId::equals) })
    }

    /** Whether a folder can become a large folder without losing anything: a large folder keeps at most [LargeFolderRules.MAX_APPS] apps
     *  and a name of [LargeFolderRules.MAX_TITLE] letters, where an ordinary folder has no such limits. */
    fun fitsLarge(folder: FolderEntry) = folder.appIds.size <= com.jake.duolauncher.folders.LargeFolderRules.MAX_APPS &&
        folder.title.length <= com.jake.duolauncher.folders.LargeFolderRules.MAX_TITLE

    /** The large folder a folder becomes, and back. */
    fun asLarge(folder: FolderEntry) = LargeFolder(folder.title, folder.appIds)
    fun asFolder(id: String, large: LargeFolder) = FolderEntry(id, large.title, large.appIds)

    /**
     * How far a frame is drawn past its snapped size along one axis, for a corner held [residual] px past the snapped corner, with cells
     * [pitch] px apart. Within half a cell it is the finger's own distance, so the frame's edge is under the finger and stays continuous where
     * the size steps (the snapped size grows a cell exactly as the residual drops by one). Past half a cell the size could not follow (a
     * limit, or no room): the edge gives less and less, a rubber band that never goes a whole cell further, so the frame says "no further"
     * instead of ignoring the finger.
     */
    fun give(residual: Float, pitch: Float): Float {
        if (pitch <= 0f) return 0f
        val half = pitch / 2f
        val size = abs(residual)
        if (size <= half) return residual
        val over = size - half
        return kotlin.math.sign(residual) * (half + half * over / (over + pitch))
    }

    /** The width in cells the corner asks for: the frame's own width plus the finger's travel, to the nearest cell, kept on the grid. */
    fun spanAcross(startSpan: Int, column: Int, travel: Float, pitch: Float): Int =
        (startSpan + (travel / pitch).roundToInt()).coerceIn(1, GRID_COLUMNS - column)

    /** How far past the halfway line between two sizes the finger must be before the size steps: [STEADY] of a cell. */
    const val STEADY = .18f
    /** How long a new size must be asked for before Home re-flows for it, so a finger passing through sizes does not set the icons off. */
    const val SETTLE_MS = 110L

    /** The width the corner asks for, not yet rounded to a cell: the frame's own width plus the finger's travel, in cells. */
    fun exactAcross(startSpan: Int, travel: Float, pitch: Float): Float = if (pitch <= 0f) startSpan.toFloat() else startSpan + travel / pitch

    /** The height the corner asks for, not yet rounded: where its new height falls between the row lines (rows differ in height). */
    fun exactDown(startSpan: Int, row: Int, travel: Float, rowTop: (Int) -> Float): Float {
        val wanted = rowTop(row + startSpan) + travel
        if (wanted <= rowTop(row)) return 0f
        for (line in row until GRID_ROWS) {
            val top = rowTop(line); val bottom = rowTop(line + 1)
            if (wanted <= bottom) return (line - row) + if (bottom > top) (wanted - top) / (bottom - top) else 0f
        }
        return (GRID_ROWS - row).toFloat()
    }

    /**
     * The size to hold, given the one held now ([last]) and what the finger asks for ([exact], in cells): it steps only once the finger is
     * [STEADY] of a cell past the halfway line, so a finger resting on that line (or trembling across it) keeps the size it has. Without
     * this the size flicked between two cells with each tiny movement, and the icons round it swapped places back and forth as fast.
     */
    fun steady(last: Int, exact: Float, min: Int, max: Int): Int {
        val next = if (abs(exact - last) > .5f + STEADY) exact.roundToInt() else last
        return next.coerceIn(min, max.coerceAtLeast(min))
    }

    /** The height in cells: the row line nearest the corner's new height (rows differ in height, so it is found by [rowTop]). */
    fun spanDown(startSpan: Int, row: Int, travel: Float, rowTop: (Int) -> Float): Int {
        val wanted = rowTop(row + startSpan) + travel
        val line = (row + 1..GRID_ROWS).minByOrNull { abs(rowTop(it) - wanted) } ?: (row + startSpan)
        return line - row
    }
}

/**
 * The arc at a resizable thing's bottom-right corner in Edit Home, drawn along its corner's curve, and the drag that resizes it. Positions are
 * taken in root coordinates, so the arc moving with the size it sets does not throw the finger's travel off. [width] and [height] are the
 * frame the arc sits on; [cornerRadius] its corner's radius.
 */
@Composable
internal fun ResizeArc(subject: ResizeSubject, label: String, frameX: Dp, frameY: Dp, width: Dp, height: Dp, cornerRadius: Dp,
    startSpanX: Int, startSpanY: Int, column: Int, row: Int, cellWidthPx: Float, rowTopPx: (Int) -> Float, actions: HomeResizeActions,
    /** On Home at rest (a folder's arc, outside Edit Home): drawn fainter. An arc never takes a touch itself, so a tap there reaches what
     *  is under it (the folder opens, a neighbour launches): Home's own gesture pulls it once the finger moves (see homeDragInput), with
     *  the finger read in the screen's own coordinates. Read from the arc's own box, which moves as the size changes, the finger seemed
     *  to jump a cell with each step, and the size flicked back. */
    atRest: Boolean = false) {
    val touch = ResizeArcBox
    // The touch area sits mostly outside the corner: centred on the arc it reached almost to the middle of a one-cell folder, and took the
    // taps meant to open it.
    val outward = 12.dp
    val active = actions.live?.subject == subject
    val lift by animateFloatAsState(if (active) 1f else 0f, spring(.7f, Spring.StiffnessMedium), label = "resize arc")
    val origin = remember { floatArrayOf(0f, 0f) }
    val latest = rememberUpdatedState(Triple(startSpanX, startSpanY, column to row))
    val rows = rememberUpdatedState(rowTopPx)
    val pitch = rememberUpdatedState(cellWidthPx)
    val act = rememberUpdatedState(actions)
    val grab: ArcGrab = remember(subject) { { down, toRoot ->
        down.consume()
        val (sx, sy, cr) = latest.value
        val (c, r) = cr
        val start = toRoot(down.position)
        var last = sx to sy
        var ended = false
        var dragged = false
        // The size the finger asks for now, and since when: Home re-flows for it only once it has been asked for a moment (SETTLE_MS).
        var asked = last
        var askedAt = 0L
        fun settle(force: Boolean) {
            if (asked != last && (force || android.os.SystemClock.uptimeMillis() - askedAt >= HomeResizeRules.SETTLE_MS)) {
                last = asked; act.value.drag(subject, last.first, last.second)
            }
        }
        ResizeStretch.pull = ResizePull(subject.key, sx, sy, Offset.Zero)
        while (!ended) {
            // A finger that has stopped sends nothing: the wait ends by itself so a size asked for is still taken up.
            val event = withTimeoutOrNull(40L) { awaitPointerEvent(PointerEventPass.Initial) }
            if (event == null) { settle(false); continue }
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) { change.consume(); if (dragged) settle(true); ResizeStretch.pull = null; act.value.end(dragged); ended = true; break }
            if (change.positionChange() != Offset.Zero) change.consume()
            val now = toRoot(change.position)
            if (!dragged && (now - start).getDistance() > viewConfiguration.touchSlop) dragged = true
            if (!dragged) continue
            ResizeStretch.pull = ResizePull(subject.key, sx, sy, now - start)
            val w = HomeResizeRules.steady(asked.first, HomeResizeRules.exactAcross(sx, now.x - start.x, pitch.value), 1, GRID_COLUMNS - c)
            val h = HomeResizeRules.steady(asked.second, HomeResizeRules.exactDown(sy, r, now.y - start.y, rows.value), 1, GRID_ROWS - r)
            if (w to h != asked) { asked = w to h; askedAt = android.os.SystemClock.uptimeMillis() }
            settle(false)
        }
        if (!ended) { ResizeStretch.pull = null; act.value.end(false) }
        dragged
    } }
    // A screen reader resizes a step at a time, in place of the drag.
    val wider = androidx.compose.ui.res.stringResource(R.string.resize_wider); val narrower = androidx.compose.ui.res.stringResource(R.string.resize_narrower)
    val taller = androidx.compose.ui.res.stringResource(R.string.resize_taller); val shorter = androidx.compose.ui.res.stringResource(R.string.resize_shorter)
    fun step(dw: Int, dh: Int): Boolean {
        val (sx, sy, cr) = latest.value
        val w = (sx + dw).coerceIn(1, GRID_COLUMNS - cr.first); val h = (sy + dh).coerceIn(1, GRID_ROWS - cr.second)
        if (w == sx && h == sy) return false
        act.value.drag(subject, w, h); act.value.end(true); return true
    }
    androidx.compose.runtime.DisposableEffect(subject.key) { onDispose { ResizeArcBounds.set(subject.key, null) } }
    val arcAt = resizeArcOrigin(frameX + width, frameY + height, cornerRadius)
    val arcX = arcAt.x; val arcY = arcAt.y
    Box(Modifier
        .offset(x = arcX + outward, y = arcY + outward)
        .size(touch)
        .onGloballyPositioned { val p = it.positionInRoot(); origin[0] = p.x; origin[1] = p.y
            ResizeArcBounds.set(subject.key, androidx.compose.ui.geometry.Rect(p, Size(it.size.width.toFloat(), it.size.height.toFloat())), grab, atRest) }
        .semantics {
            contentDescription = "Resize $label"
            customActions = listOf(
                androidx.compose.ui.semantics.CustomAccessibilityAction(wider) { step(1, 0) }, androidx.compose.ui.semantics.CustomAccessibilityAction(narrower) { step(-1, 0) },
                androidx.compose.ui.semantics.CustomAccessibilityAction(taller) { step(0, 1) }, androidx.compose.ui.semantics.CustomAccessibilityAction(shorter) { step(0, -1) })
        }
        .testTag("resize-arc-${subject.key}"))
    Box(Modifier.offset(x = arcX, y = arcY).size(touch)) {
        Canvas(Modifier.size(touch).graphicsLayer { val s = 1f + .18f * lift; scaleX = s; scaleY = s }) { drawResizeArc(cornerRadius, quiet = atRest && !active) }
    }
}

/** The side of the square a resize arc is drawn in (and of its touch area): the arc's middle is at the square's centre. */
internal val ResizeArcBox = 44.dp

/** Where the square of a resize arc goes for a frame whose bottom-right corner is at ([right], [bottom]) with [cornerRadius]: its top left. */
internal fun resizeArcOrigin(right: Dp, bottom: Dp, cornerRadius: Dp) =
    androidx.compose.ui.unit.DpOffset(right - ResizeArcBox / 2 - cornerRadius * .29f, bottom - ResizeArcBox / 2 - cornerRadius * .29f)

/** The resize arc itself, in a [ResizeArcBox] square: Home draws it at a thing's corner, and the hold menu draws it again over its veil. */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawResizeArc(cornerRadius: Dp, quiet: Boolean = false) {
    // A quarter of a circle following the corner: from the right edge round to the bottom edge, just outside the frame.
    // The corner's own circle is centred .71 of its radius up and left of the arc's middle (the corner's 45° point); the arc is drawn
    // round the same centre a little wider, so it hugs the corner from outside.
    val corner = cornerRadius.toPx().coerceIn(12.dp.toPx(), 30.dp.toPx())
    val r = corner + 5.dp.toPx()
    val centre = Offset(size.width / 2 - corner * .71f, size.height / 2 - corner * .71f)
    // White, with a thin dark edge under it on the same path, so it reads on any wallpaper: a translucent white went grey on a pale one.
    // At rest it is a hint, not a control in use: thinner and half as strong, so a page of folders is not a page of handles.
    drawArc(Color.Black.copy(alpha = if (quiet) .18f else .35f), 5f, 80f, false, Offset(centre.x - r, centre.y - r), Size(r * 2, r * 2),
        style = Stroke((if (quiet) 4.5f else 6f).dp.toPx(), cap = StrokeCap.Round))
    drawArc(Color.White.copy(alpha = if (quiet) .6f else 1f), 5f, 80f, false, Offset(centre.x - r, centre.y - r), Size(r * 2, r * 2),
        style = Stroke((if (quiet) 3f else 4f).dp.toPx(), cap = StrokeCap.Round))
}
