package com.jake.duolauncher

import com.jake.duolauncher.island.*
import com.jake.duolauncher.folders.isFolderId
import com.jake.duolauncher.appearance.*

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned

/** An app or folder just dropped: its picture glides from where the finger let it go ([from], its centre in root px, drawn [sizePx] wide) to
 *  its new place, which keeps itself hidden until the picture arrives. [token] tells one drop from the next. */
internal data class DropLanding(val id: String, val from: Offset, val sizePx: Float, val token: Long = System.nanoTime())

internal data class DragRegion(val target: DropTarget, val bounds: Rect, val appId: String?, val page: Int?,
    val widgetId: Int? = null, val folderId: String? = null, val scope: String? = null) {
    val movable get() = appId != null || (widgetId != null && widgetId != EMPTY_WIDGET)
}

@Stable
internal class HomeDragState {
    val regions = mutableStateMapOf<DropTarget, DragRegion>()
    private val regionOwners = mutableMapOf<DropTarget, Any>()
    var source by mutableStateOf<DragRegion?>(null)
    var pointer by mutableStateOf(Offset.Zero)
    var origin by mutableStateOf(Offset.Zero)
    var rootBounds by mutableStateOf(Rect.Zero)
    val rootOrigin get() = rootBounds.topLeft
    /** An app in an open folder was held and let go without dragging: its folder cell opens its move menu (see FolderPanel). */
    var folderMenuRequest by mutableStateOf<String?>(null)
    /** The folder whose panel is open (or opening or closing): its tile on Home gives way to the panel that grows out of it, so the two read as one thing. */
    var openFolder by mutableStateOf<String?>(null)
    /** Where the open folder's card is (root px), or null with no folder open: an app dragged inside it re-orders the folder, and one
     *  carried off it leaves the folder for Home. */
    var folderPanelBounds by mutableStateOf<Rect?>(null)
    /** The order the open folder's apps are shown in while one of them is dragged inside its card: what a drop there keeps. */
    var folderOrder: List<String>? = null
    var originPage = 0
    var moved by mutableStateOf(false)
    var activeSourceScope by mutableStateOf<String?>(null)
    /** The app a drop would make a folder with right now, for a soft highlight behind it. */
    var folderIntentApp by mutableStateOf<String?>(null)
    /** The widget slot a dragged widget would stack onto if dropped now (held over its middle for a moment), for the ring around it. */
    var stackIntentSlot by mutableStateOf<Int?>(null)
    /** The app the last answer said a drop would make a folder with (see [folderDropTarget]'s held). A memory of the last answer only. */
    var folderHeld: String? = null
    /** The Home cell the finger was last over, kept while the finger is still near it (see [DragHysteresis]). Not a snapshot state: it is a
     *  memory of the last answer, read and written only by [destination]. */
    private var heldCell: DragRegion? = null
    /** The drop gliding into place (see [DropLanding]), and where its place is now (root px), reported by the place itself. */
    var landing by mutableStateOf<DropLanding?>(null)
    var landingTarget by mutableStateOf<Rect?>(null)
    val active get() = source != null
    fun hit(point: Offset, pages: Set<Int>) = regions.values
        .filter { (it.page == null || it.page in pages) && it.bounds.contains(point) &&
            (source != null || it.target !is DropTarget.Folder) && it.scope == activeSourceScope }
        .maxByOrNull(::dragRegionPriority)
    fun destination(point: Offset, pages: Set<Int>): DragRegion? {
        regions[DropTarget.Remove]?.takeIf { source?.target !is DropTarget.Library && it.bounds.contains(point) }?.let { return it }
        val found = direct(point, pages) ?: nearestHomeCell(point, pages)
        // The cell held must still be on screen, on a page the drag can reach: once the page has turned it no longer counts.
        val held = heldCell?.let { regions[it.target] }?.takeIf { (it.page == null || it.page in pages) && it.scope == activeSourceScope }
        val hit = DragHysteresis.keep(held, found, point)
        heldCell = hit?.takeIf { it.target is DropTarget.Home }
        return folderCellAsFolder(hit, point, source) ?: hit
    }

    /** A drop that just misses every cell (in a margin, or beside the grid) lands in the nearest Home cell instead of being lost. */
    private fun nearestHomeCell(point: Offset, pages: Set<Int>): DragRegion? {
        if (source?.appId == null && source?.target !is DropTarget.Widget) return null
        val cells = regions.values.filter { it.target is DropTarget.Home && (it.page == null || it.page in pages) && it.scope == activeSourceScope }
        val reach = cells.maxOfOrNull { it.bounds.height }?.times(.75f) ?: return null
        return HomeEditLogic.nearest(point, cells.map { it to it.bounds }, reach)
    }

    private fun direct(point: Offset, pages: Set<Int>): DragRegion? {
        return regions.values.filter {
            (it.page == null || it.page in pages) && it.bounds.contains(point) && when (it.target) {
                // A moving widget is rendered at its preview footprint and registers the
                // same Widget target again. Never let that preview shadow the Home cells
                // beneath it. Widgets always move through the cell grid.
                is DropTarget.Widget -> false
                is DropTarget.Home -> source?.appId != null || source?.target is DropTarget.Widget
                is DropTarget.Dock -> source?.appId != null
                is DropTarget.Folder -> source?.appId != null && source?.target !is DropTarget.Folder
                DropTarget.Remove -> source?.target !is DropTarget.Library
                is DropTarget.Library -> false
            }
        }.maxByOrNull(::dragRegionPriority)
    }
    fun clear() { source = null; moved = false; heldCell = null; folderHeld = null }

    fun register(owner: Any, region: DragRegion) {
        regionOwners[region.target] = owner
        regions[region.target] = region
    }

    fun update(owner: Any, target: DropTarget, appId: String?, page: Int?, widgetId: Int?, folderId: String?, scope: String?) {
        regions[target]?.takeIf { regionOwners[target] === owner }?.let {
            if (it.appId != appId || it.widgetId != widgetId || it.page != page || it.folderId != folderId || it.scope != scope) {
                regions[target] = it.copy(appId = appId, widgetId = widgetId, page = page, folderId = folderId, scope = scope)
            }
        }
    }

    fun unregister(owner: Any, target: DropTarget) {
        if (regionOwners[target] === owner) {
            regionOwners.remove(target)
            regions.remove(target)
        }
    }
}

/** Page turning follows the window edges, including the space beside the fixed dock. */
internal fun dragEdgeDirection(point: Offset, window: Rect, edgeWidth: Float): Int = when {
    window.isEmpty || !window.contains(point) -> 0
    point.x < window.left + edgeWidth -> -1
    point.x > window.right - edgeWidth -> 1
    else -> 0
}

@Composable
internal fun Modifier.dropRegion(drag: HomeDragState, target: DropTarget, appId: String? = null, page: Int? = null,
    widgetId: Int? = null, folderId: String? = null, scope: String? = null): Modifier {
    val owner = remember { Any() }
    DisposableEffect(drag, target, owner) { onDispose { drag.unregister(owner, target) } }
    SideEffect { drag.update(owner, target, appId, page, widgetId, folderId, scope) }
    return onGloballyPositioned { coordinates ->
        drag.register(owner, DragRegion(target, coordinates.boundsInRoot(), appId, page, widgetId, folderId, scope))
    }
}

internal fun dragRegionPriority(region: DragRegion): Int = when (region.target) {
    is DropTarget.Folder -> 3
    is DropTarget.Widget -> 2
    is DropTarget.Library -> if (region.scope != null) 2 else 0
    else -> 1
}

/** Keeps the grabbed point over the pointer while resolving the widget's top-left cell. */
internal fun adjustedWidgetDropIndex(
    rawIndex: Int,
    placement: WidgetPlacement,
    sourceBounds: Rect,
    grabPoint: Offset,
): Int {
    val columnOffset = (((grabPoint.x - sourceBounds.left) / sourceBounds.width.coerceAtLeast(1f)) * placement.spanX)
        .toInt().coerceIn(0, placement.spanX - 1)
    val rowOffset = (((grabPoint.y - sourceBounds.top) / sourceBounds.height.coerceAtLeast(1f)) * placement.spanY)
        .toInt().coerceIn(0, placement.spanY - 1)
    val page = homeCellPage(rawIndex)
    val rawLocal = homeCellLocal(rawIndex)
    val column = (rawLocal % GRID_COLUMNS - columnOffset).coerceIn(0, GRID_COLUMNS - placement.spanX)
    val row = (rawLocal / GRID_COLUMNS - rowOffset)
        .coerceIn(0, GRID_ROWS - placement.spanY.coerceAtMost(GRID_ROWS))
    return homeCellIndex(page, row * GRID_COLUMNS + column)
}

/**
 * A native collection widget consumes its own MOVE events even while the finger has only
 * jittered. Compose's stock long-press helper treats that consumption as cancellation, so a
 * Calendar-style widget could scroll but could no longer be picked up. The root observes the
 * Initial pass and arbitrates intent from geometry instead: jitter keeps waiting, while a real
 * move, release/cancel, or second pointer yields the stream to the provider.
 */
private suspend fun AwaitPointerEventScope.awaitWidgetLongPressOrCancellation(
    down: PointerInputChange,
): PointerInputChange? {
    var current = down
    var canceled = false
    withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        while (!canceled) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id }
            canceled = change == null || !change.pressed ||
                event.changes.any { it.id != down.id && it.pressed } ||
                (change.position - down.position).getDistance() > viewConfiguration.touchSlop
            if (!canceled) current = change!!
        }
    }
    return current.takeUnless { canceled }
}

/**
 * While editing Home: waits (in the Initial pass, ahead of the pager and of any icon) for the finger to move past the touch slop and
 * claims the gesture then. Null if it lifts or a second finger arrives first. The Main pass would be too late, because the pager takes a
 * sideways move before the root sees it.
 */
private suspend fun AwaitPointerEventScope.awaitInstantDragStart(down: PointerInputChange): PointerInputChange? {
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val change = event.changes.firstOrNull { it.id == down.id } ?: return null
        if (!change.pressed || event.changes.any { it.id != down.id && it.pressed }) return null
        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
            change.consume()
            return change
        }
    }
}

/** The root owns the pointer so paging cannot dispose the active gesture. */
@Composable
internal fun Modifier.homeDragInput(
    drag: HomeDragState, enabled: Boolean, page: Int, eligiblePages: Set<Int> = setOf(page),
    instant: Boolean = false, onStart: () -> Unit, onFinish: (Boolean) -> Unit,
): Modifier {
    val currentInstant by rememberUpdatedState(instant)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentPage by rememberUpdatedState(page)
    val currentEligiblePages by rememberUpdatedState(eligiblePages)
    val start by rememberUpdatedState(onStart)
    val finish by rememberUpdatedState(onFinish)
    return onGloballyPositioned { drag.rootBounds = it.boundsInRoot() }.pointerInput(drag) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!currentEnabled) return@awaitEachGesture
            val point = down.position + drag.rootOrigin
            // A resize arc's corner belongs to the arc: the thing under it is resized, not carried.
            if (currentInstant) {
                // Edit Home: an arc is pulled as soon as the finger moves from it; a tap there is left to what is under it.
                val arc = ResizeArcBounds.grab(point)
                if (arc != null) { awaitInstantDragStart(down)?.let { from -> arc(from) { it + drag.rootOrigin } }; return@awaitEachGesture }
            } else if (ResizeArcBounds.contains(point) && ResizeArcBounds.restGrab(point) == null) return@awaitEachGesture   // a held thing's arc: its menu's
            // A folder's quiet arc, on Home at rest: a finger that moves from it pulls the corner (claimed here, before the pager can take a
            // sideways move); one that only taps is left to what is under it; one that stays put goes on to the long press below.
            val restArc = if (currentInstant) null else ResizeArcBounds.restGrab(point)
            var heldOnArc = false
            if (restArc != null) {
                var pulled: PointerInputChange? = null
                val lifted = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { pulled = awaitInstantDragStart(down); true } ?: false
                val from = pulled
                if (from != null) { restArc(from) { it + drag.rootOrigin }; return@awaitEachGesture }
                if (lifted) return@awaitEachGesture
                heldOnArc = true
            }
            val region = drag.hit(point, currentEligiblePages)?.takeIf { it.movable } ?: return@awaitEachGesture
            // While editing Home a drag starts as soon as the finger moves, as in iOS's jiggle mode; otherwise it takes a long press.
            val started = if (currentInstant) {
                awaitInstantDragStart(down)
            } else if (region.target is DropTarget.Widget && (region.widgetId ?: EMPTY_WIDGET) >= 0) {
                awaitWidgetLongPressOrCancellation(down)
            } else if (heldOnArc) {
                down   // the long press has already been waited for, on the arc
            } else {
                awaitLongPressOrCancellation(down.id)
            }
            started ?: return@awaitEachGesture
            drag.source = region
            drag.pointer = point
            drag.origin = point
            drag.originPage = currentPage
            drag.moved = false
            start()
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null || event.changes.any { it.id != down.id && it.pressed }) {
                        event.changes.forEach { it.consume() }
                        finish(true)
                        break
                    }
                    drag.pointer = change.position + drag.rootOrigin
                    if ((drag.pointer - drag.origin).getDistance() > viewConfiguration.touchSlop) drag.moved = true
                    change.consume()
                    if (!change.pressed) {
                        finish(false)
                        break
                    }
                    if (!drag.active) break
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                drag.clear()
                throw cancel
            }
        }
    }
}

/**
 * Dropping one app onto the middle of another makes a folder of the two, as on iOS; dropping nearer a cell's edge just
 * moves the app there. Returns the app being dropped onto, or null when the drop is an ordinary move.
 *
 * Only a plain app (not a folder, not a widget) dropped on a Home cell holding a different plain app qualifies, and only
 * when the pointer is in the middle of the cell: within 35% of its width and 42% of its height of the centre.
 */
internal fun folderDropTarget(region: DragRegion?, point: Offset, source: DragRegion?, isFolder: (String) -> Boolean,
    /** The app a drop would already make a folder with: its middle reaches further out, so a finger on the edge of the middle does not
     *  flick in and out of it (each flick used to send the app under it away and back). */
    held: String? = null): String? {
    if (region == null || source == null || region.target !is DropTarget.Home) return null
    val dragged = source.appId ?: return null
    if (source.target is DropTarget.Widget || isFolder(dragged)) return null
    val occupant = region.appId ?: return null
    if (occupant == dragged || isFolder(occupant)) return null
    val b = region.bounds
    if (b.isEmpty) return null
    val dx = kotlin.math.abs(point.x - b.center.x) / b.width
    val dy = kotlin.math.abs(point.y - b.center.y) / b.height
    val keep = occupant == held
    return occupant.takeIf { dx <= (if (keep) .42f else .30f) && dy <= (if (keep) .48f else .38f) }
}

/**
 * A plain app held over the middle of a Home cell that holds a folder is held over the folder, wherever in the cell it is: the drop
 * adds it to the folder. Only the folder's small icon plate is registered as a folder target, so a finger on its label or just beside
 * the plate resolved to the plain cell instead, which made the layout open a gap there and slide the folder out from under the finger
 * while the app was being dragged to it (the symptom: apps could not be dropped into a folder). Null when [region] is not a folder's
 * cell, when the dragged thing is a widget or a folder (folders do not nest), or when the pointer is near the cell's edge, where the
 * drop is an ordinary move.
 */
internal fun folderCellAsFolder(region: DragRegion?, point: Offset, source: DragRegion?): DragRegion? {
    if (region == null || source == null || region.target !is DropTarget.Home) return null
    val occupant = region.appId?.takeIf(::isFolderId) ?: return null
    val dragged = source.appId ?: return null
    if (source.target is DropTarget.Widget || isFolderId(dragged) || source.folderId == occupant) return null
    val b = region.bounds
    if (b.isEmpty) return null
    if (kotlin.math.abs(point.x - b.center.x) / b.width > .4f || kotlin.math.abs(point.y - b.center.y) / b.height > .45f) return null
    return DragRegion(DropTarget.Folder(occupant), b, occupant, region.page, region.widgetId, occupant, region.scope)
}

/**
 * Which Home cell a drag is over, with a little stickiness. The cell under the finger changes only once the finger is well inside the new
 * one: while it is still within [MARGIN] of a cell's size of the cell it was over, that cell is kept. Without it, a finger resting on the
 * line between two cells flicked from one to the other with each tiny movement, and the icons beside it slid back and forth to match.
 * Pure, so it is unit-tested.
 */
internal object DragHysteresis {
    const val MARGIN = .18f

    fun keep(previous: DragRegion?, found: DragRegion?, point: Offset): DragRegion? {
        if (previous == null || found == null || found.target == previous.target) return found
        // Only one Home cell against another: a folder, the dock, Remove or a widget always answers at once.
        if (previous.target !is DropTarget.Home || found.target !is DropTarget.Home || previous.scope != found.scope || previous.page != found.page) return found
        val b = previous.bounds
        if (b.isEmpty) return found
        val grown = Rect(b.left - b.width * MARGIN, b.top - b.height * MARGIN, b.right + b.width * MARGIN, b.bottom + b.height * MARGIN)
        return if (grown.contains(point)) previous else found
    }
}

/** Whether the finger has slowed enough over a cell for the icons to make room there: it moved [movedPx] in [ms], at [density] px a dp. */
internal object ReflowPace {
    const val SAMPLE_MS = 40L
    /** Slower than this (dp a millisecond, about a fifth of a cell in a tenth of a second) is a finger looking for its place. */
    const val SLOW_DP_PER_MS = .18f
    fun slow(movedPx: Float, ms: Long, density: Float): Boolean = ms > 0 && density > 0f && movedPx / density / ms <= SLOW_DP_PER_MS
}

/** How long a finger rests over a Home cell before the icons move to make room there. */
internal const val REFLOW_DWELL_MS = 100L
/** The rest before the icons make room when the finger is over a cell that holds another app (see where it is used): long enough to reach the app's middle. */
internal const val REFLOW_OVER_APP_MS = 320L

/** How long a dragged thing rests at a screen edge before the page turns. */
internal const val EDGE_TURN_MS = 520L
