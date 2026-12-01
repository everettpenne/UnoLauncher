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
    val drag: (ResizeSubject, Int, Int) -> Unit, val end: (keep: Boolean) -> Unit)
internal val LocalHomeResize = compositionLocalOf<HomeResizeActions?> { null }

/** The folders as Home shows them now (with a resize under way, a large folder being shrunk is already a folder). Null: the saved ones. */
internal val LocalPreviewFolders = compositionLocalOf<List<FolderEntry>?> { null }

/** Where the resize arcs are on screen (root coordinates), so the Home drag leaves a touch there to the arc. */
internal object ResizeArcBounds {
    private val bounds = mutableMapOf<String, androidx.compose.ui.geometry.Rect>()
    fun set(key: String, rect: androidx.compose.ui.geometry.Rect?) { if (rect == null) bounds.remove(key) else bounds[key] = rect }
    fun contains(point: Offset) = bounds.values.any { it.contains(point) }
}

/** One spring for everything that moves on Home while it is being arranged: icons, folders and widgets glide to their places together. */
internal object HomeMotion {
    private const val DAMPING = .82f
    private const val STIFFNESS = Spring.StiffnessMediumLow
    val offset = spring(DAMPING, STIFFNESS, IntOffset.VisibilityThreshold)
    val dp = spring(DAMPING, STIFFNESS, Dp.VisibilityThreshold)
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
        val placed = placeWidget(without, WidgetPlacement(slot, FOLDER_WIDGET, homeCellPage(index), column, row, spanX, spanY))
        return if (placed.placement(slot) == null) layout else placed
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

    /** The width in cells the corner asks for: the frame's own width plus the finger's travel, to the nearest cell, kept on the grid. */
    fun spanAcross(startSpan: Int, column: Int, travel: Float, pitch: Float): Int =
        (startSpan + (travel / pitch).roundToInt()).coerceIn(1, GRID_COLUMNS - column)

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
    startSpanX: Int, startSpanY: Int, column: Int, row: Int, cellWidthPx: Float, rowTopPx: (Int) -> Float, actions: HomeResizeActions) {
    val touch = 44.dp
    val active = actions.live?.subject == subject
    val lift by animateFloatAsState(if (active) 1f else 0f, spring(.7f, Spring.StiffnessMedium), label = "resize arc")
    val origin = remember { floatArrayOf(0f, 0f) }
    val latest = rememberUpdatedState(Triple(startSpanX, startSpanY, column to row))
    val rows = rememberUpdatedState(rowTopPx)
    val pitch = rememberUpdatedState(cellWidthPx)
    val act = rememberUpdatedState(actions)
    androidx.compose.runtime.DisposableEffect(subject.key) { onDispose { ResizeArcBounds.set(subject.key, null) } }
    Box(Modifier
        .offset(x = frameX + width - touch / 2 - cornerRadius * .29f, y = frameY + height - touch / 2 - cornerRadius * .29f)
        .size(touch)
        .onGloballyPositioned { val p = it.positionInRoot(); origin[0] = p.x; origin[1] = p.y
            ResizeArcBounds.set(subject.key, androidx.compose.ui.geometry.Rect(p, Size(it.size.width.toFloat(), it.size.height.toFloat()))) }
        .semantics { contentDescription = "Resize $label" }
        .testTag("resize-arc-${subject.key}")
        .pointerInput(subject) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                val (sx, sy, cr) = latest.value
                val (c, r) = cr
                val start = Offset(origin[0] + down.position.x, origin[1] + down.position.y)
                var last = sx to sy
                var ended = false
                while (!ended) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) { act.value.end(true); ended = true; break }
                    if (change.positionChange() != Offset.Zero) change.consume()
                    val now = Offset(origin[0] + change.position.x, origin[1] + change.position.y)
                    val w = HomeResizeRules.spanAcross(sx, c, now.x - start.x, pitch.value)
                    val h = HomeResizeRules.spanDown(sy, r, now.y - start.y, rows.value)
                    if (w to h != last) { last = w to h; act.value.drag(subject, w, h) }
                }
                if (!ended) act.value.end(false)
            }
        }) {
        Canvas(Modifier.size(touch).graphicsLayer { val s = 1f + .18f * lift; scaleX = s; scaleY = s }) {
            // A quarter of a circle following the corner: from the right edge round to the bottom edge, just outside the frame.
            // The corner's own circle is centred .71 of its radius up and left of the arc's middle (the corner's 45° point); the arc is drawn
            // round the same centre a little wider, so it hugs the corner from outside.
            val corner = cornerRadius.toPx().coerceIn(12.dp.toPx(), 30.dp.toPx())
            val r = corner + 5.dp.toPx()
            val centre = Offset(size.width / 2 - corner * .71f, size.height / 2 - corner * .71f)
            drawArc(Color.Black.copy(alpha = .22f), 5f, 80f, false, Offset(centre.x - r, centre.y - r), Size(r * 2, r * 2),
                style = Stroke(6.dp.toPx(), cap = StrokeCap.Round))
            drawArc(Color.White.copy(alpha = .78f + .22f * lift), 5f, 80f, false, Offset(centre.x - r, centre.y - r), Size(r * 2, r * 2),
                style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}
