package com.jake.duolauncher

import androidx.compose.ui.res.stringResource
import com.jake.duolauncher.island.*
import com.jake.duolauncher.feed.*
import com.jake.duolauncher.search.*
import com.jake.duolauncher.panel.*
import com.jake.duolauncher.appearance.*
import com.jake.duolauncher.folders.*
import com.jake.duolauncher.widgets.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.material.icons.Icons
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.composed
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.animation.togetherWith
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay

@Composable
internal fun WidgetSlot(id: Int, slot: Int, controller: WidgetController, modifier: Modifier, onAdd: () -> Unit,
    /** Whether the widget is as wide as it is tall: only then is it drawn in its Material shape, which is kept for when it is square again. */
    square: Boolean = true,
    /** Draws an app's widget in place of its live view: Customize's preview shows the provider's picture, since a second live view of a
     *  widget would take its updates from the one on Home. Null on Home. */
    appFace: (@Composable (android.appwidget.AppWidgetProviderInfo) -> Unit)? = null,
    /** Draws a built-in widget: its id and the slot that owns its saved data (a stacked widget keeps the slot it had). */
    fallback: @Composable (faceId: Int, faceSlot: Int) -> Unit) {
    val stacked = WidgetStacks.stacks[slot].orEmpty().isNotEmpty()
    // The widget's own style, else its default: Appearance › Widgets, or no tile for an app's widget or the Lock Screen clock on its own
    // (WidgetStyleRules.defaultFor). A card needs no glass behind it, a glass widget keeps today's.
    val style = WidgetStyleRules.resolve(WidgetStyles.own(slot),
        WidgetStyleRules.defaultFor(id, stacked, LocalPageGlass.current?.widgetStyle ?: WidgetStyle.CARD), LocalPageGlass.current != null,
        hyperAvailable = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU)
    // A small Uno widget can take one of Material's shapes (its options, with Appearance › Style at Balanced or Expressive).
    val shapeContext = androidx.compose.ui.platform.LocalContext.current
    remember { WidgetShapes.load(shapeContext); WidgetLooks.load(shapeContext); true }
    // Widget options › Look: an inflated widget sits on its own black plate, or on the tile it chose (any style, or none), kept apart from
    // its standard style. In a stack each page has its own look (provided page by page in WidgetSlotBody), and the stack's one tile is what
    // they all sit on: an inflated page's plate or tile choice never changes it, so the glass stays the same as the stack turns.
    val look = if (stacked) null else WidgetLooks.resolve(slot, id)
    val lobed = WidgetShapeRules.outline(WidgetShapeRules.resolve(WidgetShapes.own(slot), id, stacked, Expression.now.widgetShapes, square))
    val inflatedTile = if (look == null) null else com.jake.duolauncher.widgets.WidgetLookRules.tile(WidgetLooks.tile(slot), LocalPageGlass.current != null,
        hyperAvailable = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU)
    val onPlate = look != null && inflatedTile == null
    val drawnStyle = if (look == null) style else inflatedTile ?: WidgetStyle.CARD
    CompositionLocalProvider(LocalWidgetStyle provides drawnStyle, LocalSlotPaints provides true, LocalWidgetShape provides lobed, LocalWidgetLook provides look,
        com.jake.duolauncher.widgets.LocalOnPlate provides onPlate, com.jake.duolauncher.widgets.LocalLettering provides WidgetLooks.lettering(slot)) {
        WidgetSlotBody(id, slot, controller, modifier, onAdd, fallback, drawnStyle, square, appFace)
    }
}

@Composable
private fun WidgetSlotBody(id: Int, slot: Int, controller: WidgetController, modifier: Modifier, onAdd: () -> Unit,
    fallback: @Composable (faceId: Int, faceSlot: Int) -> Unit, style: WidgetStyle, square: Boolean,
    appFace: (@Composable (android.appwidget.AppWidgetProviderInfo) -> Unit)?) {
    var restoreMessage by remember(slot) { mutableStateOf<String?>(null) }
    val glass = LocalPageGlass.current
    // A stack shows one widget at a time: the base widget, then each widget merged into it.
    val members = WidgetStacks.stacks[slot].orEmpty()
    var stackPage by rememberSaveable(slot) { mutableIntStateOf(0) }
    val shown = StackRules.clampPage(stackPage, members.size)
    // A stack set to Smart Rotate turns, as Home comes to the front, to the widget usually looked at about now (learned from the
    // turns made by hand, while Home is learning). A turn by hand always wins: it is not undone until Home next comes to the front.
    val smartStack = members.isNotEmpty() && slot in WidgetStacks.smart
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        if (smartStack) HomeHabits.stackPage(slot, listOf(id) + members)?.let { stackPage = it }
    }
    val turnedByHand: (Int) -> Unit = { page ->
        stackPage = page
        // Learned against the widget itself (the one on Home, or the member's own code), not its place in the stack.
        if (members.isNotEmpty()) (listOf(id) + members).getOrNull(page)?.let { HomeHabits.noteStackView(slot, it) }
    }
    val stackHaptic = LocalHapticFeedback.current
    val rootView = LocalView.current.rootView
    // What a screen reader says about a stack, and the actions it offers in place of the swipe and the rail's dots.
    val stackPosition = stringResource(com.jake.duolauncher.R.string.stack_position, shown + 1, members.size + 1,
        stackMemberLabel(if (shown == 0) id else members.getOrElse(shown - 1) { id }, controller))
    val nextInStack = stringResource(com.jake.duolauncher.R.string.stack_next_widget)
    val previousInStack = stringResource(com.jake.duolauncher.R.string.stack_previous_widget)
    var windowTopLeft by remember { mutableStateOf(Offset.Zero) }
    val bodyKey = remember { Any() }
    DisposableEffect(Unit) { onDispose { StackBodyRegistry.bounds.remove(bodyKey) } }
    SideEffect { if (members.isEmpty()) StackBodyRegistry.bounds.remove(bodyKey) }
    // Glass sits behind the provider's RemoteViews; it shows through transparent widgets
    // and is covered by widgets that paint their own opaque background.
    // A stack takes the shape of the widget it is showing, each widget its own (WidgetShapeRules.resolveInStack); a widget on its own, its own.
    val shapesAllowed = Expression.now.widgetShapes
    val pageLobed: (Int) -> com.jake.duolauncher.appearance.LobedShape? = { page ->
        WidgetShapeRules.outline(WidgetShapeRules.resolveInStack(WidgetShapes.own(WidgetShapeRules.stackKey(slot, page, members)), id, page, members, shapesAllowed, square)) }
    val restLobed = if (members.isEmpty()) LocalWidgetShape.current else pageLobed(shown)
    // When the shape changes (the stack turns to a widget of another shape, or a shape is chosen in Customize) the outline morphs from the
    // one to the other on a soft spring that overshoots a little, as Material's expressive shapes do. While it moves, the tile is drawn in
    // the in-between outline and glass does not bend along it (the bend is fitted to the finished shapes only).
    var lastLobed by remember { mutableStateOf(restLobed) }
    var morphPair by remember { mutableStateOf<Pair<com.jake.duolauncher.appearance.LobedShape?, com.jake.duolauncher.appearance.LobedShape?>?>(null) }
    val morph = remember { androidx.compose.animation.core.Animatable(1f) }
    // A resize that makes the widget square, or stops it being square, turns its shape on or off: that is a change of size, not of shape,
    // and the outline goes straight to the new one. Morphing there drew the widget as a centred square with plain glass for a second before
    // it jumped to its new size, each time a corner passed through a square size.
    var lastSquare by remember { mutableStateOf(square) }
    LaunchedEffect(restLobed, square) {
        if (square != lastSquare) { lastSquare = square; lastLobed = restLobed; morphPair = null; return@LaunchedEffect }
        if (restLobed === lastLobed) return@LaunchedEffect
        morphPair = lastLobed to restLobed
        lastLobed = restLobed
        morph.snapTo(0f)
        morph.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = .52f, stiffness = 170f))
        morphPair = null
    }
    val morphing = morphPair
    val lobed = if (morphing != null) null else restLobed
    val tileShape: Shape = if (morphing != null) com.jake.duolauncher.appearance.MorphingShape(morphing.first?.polygon, morphing.second?.polygon, morph.value, Corner.WIDGET_DP)
        else restLobed?.shape ?: Corner.widget
    val shaped = morphing != null || restLobed != null
    BoxWithConstraints(modifier.then(
        // In a Material shape: the card's own fill in that outline, or glass bent along it (the lobed lens), in place of the rounded square.
        // (The Lock Screen clock on its own has no tile by default, WidgetStyleRules.defaultFor, but takes one chosen for it; on a tile its
        // white takes the tile's ink.)
        // A large folder draws its own tile (folderSurface), in the same material: a second one under it would double the glass.
        if (id == FOLDER_WIDGET && members.isEmpty()) Modifier
        else if (com.jake.duolauncher.widgets.LocalOnPlate.current) Modifier.inflatedPlate(tileShape, LocalWidgetLook.current!!)
        // No tile: the widget straight on the wallpaper (still clipped to its shape, below, so what paints to its edge keeps the outline).
        else if (style == WidgetStyle.NONE) Modifier
        // Frosted, as a Home folder is: the blurred wallpaper picture Home keeps, in any outline; frosted live glass until that picture is ready.
        else if (style == WidgetStyle.FROSTED && glass != null) Modifier.frostedWidget(tileShape.takeIf { shaped }, lobed, glass)
        else if (shaped && style == WidgetStyle.CARD) Modifier.widgetCard(tileShape)
        // Hyper glass in a Material shape: bent, grained and lit along that outline; its plain glass until the wallpaper's picture is ready.
        else if (shaped && style == WidgetStyle.HYPER && glass != null) Modifier.hyperWidget(tileShape, glass.tint) {
            shapedGlass(glass, tileShape, lobed?.takeIf { it.bends }, surface = GlassFinish.tint(glass.tint.copy(alpha = GlassKind.CLEAR.tintAlpha)), widget = true) }
        // Glass in a Material shape: finished as the rounded square's glass is (its edge, shadow and wash), which is the reference.
        else if (shaped && glass != null) Modifier.shapedGlass(glass, tileShape, lobed?.takeIf { it.bends },
            surface = GlassFinish.tint(glass.tint.copy(alpha = GlassKind.CLEAR.tintAlpha)), widget = true)
        else if (style == WidgetStyle.CARD) Modifier.widgetCard(Corner.widget)
        // Hyper glass, as the feed and the App Library are drawn with Hyper Glass Cards on; the live glass until the wallpaper's picture is ready.
        else if (style == WidgetStyle.HYPER && glass != null) Modifier.hyperWidget(Corner.widget, glass.tint) {
            liquidGlass(glass.backdrop, Corner.widget, glass.tint, kind = GlassKind.CLEAR, settings = glass.settings, fixed = true) }
        else if (glass != null) Modifier.liquidGlass(glass.backdrop, Corner.widget,
            glass.tint, kind = GlassKind.CLEAR, settings = glass.settings, fixed = true)
        // No glass (Reduce Transparency): every tile but No tile is the card, never bare.
        else Modifier.widgetCard(tileShape))
        // A large folder has its own outline (its corner follows the icon size): the widget corner here cut its rim and its glass shadow.
        .then(if (id == FOLDER_WIDGET && members.isEmpty()) Modifier else Modifier.clip(tileShape))
        .onGloballyPositioned {
            windowTopLeft = it.boundsInWindow().topLeft
            if (members.isNotEmpty()) StackBodyRegistry.bounds[bodyKey] = it.boundsInRoot()
        }
        // Swiping up or down on a stack moves through its widgets, as on iOS. Sideways swipes are left to the pager, and a
        // provider's own vertical scrolling (a list widget) keeps its touches: the dots still switch those.
        .stackSwipe(members.isNotEmpty(), { shown }, members.size + 1, turnedByHand,
            blockedByProvider = { down ->
                val onScreen = IntArray(2).also(rootView::getLocationOnScreen)
                val pageId = if (shown == 0) id else members.getOrElse(shown - 1) { 0 }
                pageId >= 0 && nativeWidgetConsumesVerticalGesture(rootView, down + windowTopLeft + Offset(onScreen[0].toFloat(), onScreen[1].toFloat()))
            }, onSwitched = { UnoFeedback.play(Cue.TICK, stackHaptic) })
        .then(if (members.isEmpty()) Modifier else Modifier.semantics {
            stateDescription = stackPosition
            liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite
            customActions = buildList {
                if (shown < members.size) add(CustomAccessibilityAction(nextInStack) { stackPage = shown + 1; true })
                if (shown > 0) add(CustomAccessibilityAction(previousInStack) { stackPage = shown - 1; true })
            }
        })
        .testTag("widget-slot-$slot")) {
        val displayedContentSize = WidgetContentSize(maxWidth.value, maxHeight.value)
        if (id == NEEDS_BINDING_WIDGET) {
            val restore = controller.restoreDescriptor(slot)
            Surface(Modifier.fillMaxSize().testTag("widget-restore-$slot"), color = Glass.copy(alpha = .88f),
                shape = Corner.widget, border = androidx.compose.foundation.BorderStroke(2.dp, Color.White.copy(alpha = .7f))) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(restore?.title ?: "Saved widget", color = Ink, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    Text(restore?.profileLabel ?: "Unavailable profile", color = Ink.copy(alpha = .72f),
                        style = MaterialTheme.typography.bodySmall)
                    restoreMessage?.let { Text(it, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center) }
                    // Buttons inside a widget are flat, in the panel's own ink, with no glass of their own (as GlassCard's are).
                    Row { CompositionLocalProvider(LocalWidgetControlsFlat provides true, LocalKitInk provides Ink) {
                        GlassButton(onClick = {
                            if (!controller.rebindRestoredWidget(slot, contentSize = displayedContentSize))
                                restoreMessage = "That provider or profile isn’t available. Choose a replacement."
                        },
                            modifier = Modifier.testTag("widget-restore-reconnect-$slot")) { Text(stringResource(com.jake.duolauncher.R.string.reconnect)) }
                        GlassButton(onClick = onAdd, modifier = Modifier.testTag("widget-restore-replace-$slot")) { Text(stringResource(com.jake.duolauncher.R.string.replace)) }
                    } }
                }
            }
            return@BoxWithConstraints
        }
        val shownId = if (shown == 0) id else members[shown - 1]
        // What a page draws is decided by the widget's id, not by its position: AnimatedContent keeps the content it first made for a
        // state, so keying it by position meant that after a widget was removed from the stack the page at that position went on
        // drawing the removed widget (it left the list but was still in the stack). Keyed by id, a removed widget's page is torn down.
        val pageContentFor: @Composable (Int, Boolean) -> Unit = { pageId, isBase ->
            // Each widget of a stack keeps its content inside its own shape, whichever the stack is morphing to or from.
            val pageIndex = (listOf(id) + members).indexOf(pageId).coerceAtLeast(0)
            val ownLobed = if (members.isEmpty()) LocalWidgetShape.current else pageLobed(pageIndex)
            // In a stack each widget keeps its own Look, kept under the same key as its shape; its figures are drawn on the stack's tile,
            // never on a plate of their own (an app's widget has no look: WidgetLookRules.eligible).
            val lookKey = WidgetShapeRules.stackKey(slot, pageIndex, members)
            val ownLook = if (members.isEmpty()) LocalWidgetLook.current
                else WidgetLooks.resolve(lookKey, WidgetShapeRules.stackWidgetId(id, pageIndex, members))
            // Its persona (typeface, colour, title, lively figures) is kept with its data: the slot, or an Uno member's own old slot.
            val persona = com.jake.duolauncher.widgets.rememberWidgetPersona(if (StackRules.isUno(pageId)) StackRules.unoSlot(pageId) else slot)
            CompositionLocalProvider(LocalWidgetShape provides ownLobed, LocalWidgetLook provides ownLook, com.jake.duolauncher.widgets.LocalWidgetPersona provides persona,
                com.jake.duolauncher.widgets.LocalOnPlate provides (if (members.isEmpty()) com.jake.duolauncher.widgets.LocalOnPlate.current else false),
                com.jake.duolauncher.widgets.LocalLettering provides (if (members.isEmpty()) com.jake.duolauncher.widgets.LocalLettering.current else WidgetLooks.lettering(lookKey))) {
            val info = remember(pageId) { if (pageId >= 0) controller.manager.getAppWidgetInfo(pageId) else null }
            if (StackRules.isUno(pageId)) key(pageId) { fallback(StackRules.unoWidgetId(pageId), StackRules.unoSlot(pageId)) }
            else if (info == null) { if (isBase) fallback(id, slot) }
            else if (appFace != null) key(pageId) { appFace(info) }
            else {
                key(pageId) {
                    AndroidView(factory = { context -> controller.host.createView(context, pageId, info) },
                        modifier = Modifier.fillMaxSize())
                }
            }
            }
        }
        val order by rememberUpdatedState(listOf(id) + members)
        if (members.isEmpty()) pageContentFor(id, true)
        else androidx.compose.animation.AnimatedContent(targetState = shownId, modifier = Modifier.fillMaxSize(), label = "stack page",
            transitionSpec = {
                // The next widget rises in from below, the previous one comes down from above.
                val up = order.indexOf(targetState) > order.indexOf(initialState)
                (androidx.compose.animation.slideInVertically(UnoMotion.glide()) { if (up) it / 3 else -it / 3 } + androidx.compose.animation.fadeIn(UnoMotion.glide())) togetherWith
                    (androidx.compose.animation.slideOutVertically(UnoMotion.glide()) { if (up) -it / 3 else it / 3 } + androidx.compose.animation.fadeOut(UnoMotion.glide()))
            }) { pageId -> pageContentFor(pageId, pageId == id) }
        var nameVisible by remember { mutableStateOf(false) }
        LaunchedEffect(shown) { if (members.isNotEmpty()) { nameVisible = true; delay(1100); nameVisible = false } }
        androidx.compose.animation.AnimatedVisibility(nameVisible && members.isNotEmpty(), Modifier.align(Alignment.TopCenter).padding(top = 6.dp),
            enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
            Text(stackMemberLabel(shownId, controller), color = Color.White, fontSize = 11.sp, maxLines = 1,
                modifier = Modifier.background(Color.Black.copy(alpha = .45f), Corner.pill).padding(horizontal = 12.dp, vertical = 3.dp)
                    .testTag("stack-widget-name"))
        }
        // As iOS's stacks: the dots show for a moment when the widget changes (and at first), then fade, so they never sit over the widget's
        // content. They were a dark pill always on top of the widget's right edge, over its text or picture. While shown they can be tapped or
        // dragged; hidden, they take no touches.
        var railVisible by remember { mutableStateOf(false) }
        LaunchedEffect(shown, members.size) { if (members.isNotEmpty()) { railVisible = true; delay(STACK_DOTS_SHOWN_MS); railVisible = false } }
        androidx.compose.animation.AnimatedVisibility(railVisible && members.isNotEmpty(), Modifier.align(Alignment.CenterEnd).padding(end = 5.dp),
            enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(400))) {
            StackRail(shown, members.size + 1, { turnedByHand(it); railVisible = true })
        }
    }
}

/**
 * Up or down on a stack steps through its widgets (up for the next, down for the previous), one step for each [STACK_SWIPE_STEP_DP]
 * travelled. The touch is watched in the Initial pass and only claimed once it is clearly vertical, so a sideways swipe still turns the
 * page and a tap or long press is untouched. [blockedByProvider] leaves a provider's own vertical scrolling alone.
 */
internal fun Modifier.stackSwipe(enabled: Boolean, shown: () -> Int, count: Int, onPage: (Int) -> Unit,
    blockedByProvider: (Offset) -> Boolean, onSwitched: () -> Unit): Modifier = composed {
    val currentShown by rememberUpdatedState(shown)
    val currentBlocked by rememberUpdatedState(blockedByProvider)
    val currentSwitched by rememberUpdatedState(onSwitched)
    val currentOnPage by rememberUpdatedState(onPage)
    pointerInput(enabled, count) {
        if (!enabled) return@pointerInput
        val step = STACK_SWIPE_STEP_DP.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (currentBlocked(down.position)) return@awaitEachGesture
            var claimed = false
            var anchorY = down.position.y
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed || event.changes.any { it.id != down.id && it.pressed }) break
                val delta = change.position - down.position
                if (!claimed) {
                    if (kotlin.math.abs(delta.x) > viewConfiguration.touchSlop && kotlin.math.abs(delta.x) >= kotlin.math.abs(delta.y)) break
                    if (kotlin.math.abs(delta.y) > viewConfiguration.touchSlop && kotlin.math.abs(delta.y) > kotlin.math.abs(delta.x)) {
                        claimed = true; anchorY = down.position.y
                    }
                }
                if (claimed) {
                    change.consume()
                    val travelled = change.position.y - anchorY
                    if (kotlin.math.abs(travelled) >= step) {
                        val next = (currentShown() + if (travelled < 0) 1 else -1).coerceIn(0, count - 1)
                        if (next != currentShown()) { currentOnPage(next); currentSwitched() }
                        anchorY = change.position.y
                    }
                }
            }
        }
    }
}

internal const val STACK_SWIPE_STEP_DP = 44

/** Where each visible stack rail is, in root coordinates, so the page gestures can step aside for a touch that starts on one. */
internal object StackRailRegistry { val bounds = mutableMapOf<Any, androidx.compose.ui.geometry.Rect>() }

/** Where each widget stack is, so a vertical swipe that starts on one switches its widget instead of opening the shade, panel or settings. */
internal object StackBodyRegistry { val bounds = mutableMapOf<Any, androidx.compose.ui.geometry.Rect>() }

/** The dots down the right edge of a widget stack. Tapping a dot, or dragging along the rail, switches widgets. It is a
 * rail and not a swipe on the widget itself because vertical swipes on Home already open the panel and notifications.
 */
@Composable
internal fun StackRail(selected: Int, count: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    var heightPx by remember { mutableIntStateOf(1) }
    fun pick(y: Float) {
        val index = ((y / heightPx.coerceAtLeast(1)) * count).toInt().coerceIn(0, count - 1)
        if (index != selected) { UnoFeedback.play(Cue.TICK, haptic); onSelect(index) }
    }
    val registryKey = remember { Any() }
    DisposableEffect(Unit) { onDispose { StackRailRegistry.bounds.remove(registryKey) } }
    // Small dots with a soft shadow and no plate, as iOS draws a stack's: legible on any widget without covering it.
    Column(modifier.width(14.dp).padding(vertical = 4.dp)
        .onSizeChanged { heightPx = it.height }
        // The pager above must leave a touch that starts on the rail alone, or its swipe-up (settings) and swipe-down (panels)
        // take the rail's own vertical drag.
        .onGloballyPositioned { StackRailRegistry.bounds[registryKey] = it.boundsInRoot() }
        .pointerInput(count, selected) {
            detectTapGestures { pick(it.y) }
        }.pointerInput(count, selected) {
            detectDragGestures { change, _ -> change.consume(); pick(change.position.y) }
        }.semantics { hideFromAccessibility() }.testTag("stack-rail"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(count) { index ->
            Box(Modifier.size(if (index == selected) 6.dp else 5.dp)
                .shadow(1.5.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
                .background(Color.White.copy(alpha = if (index == selected) .95f else .45f), CircleShape)
                .testTag("stack-dot-$index"))
        }
    }
}

/** How long a stack's dots stay after the widget changes before they fade. */
internal const val STACK_DOTS_SHOWN_MS = 1_600L

/** A large folder may be as small as 2 x 1 or 1 x 2 (never 1 x 1), up to the whole grid. */
internal val FOLDER_SPAN_CONSTRAINTS = WidgetSpanConstraints(WidgetSpan(2, 2), WidgetSpan(1, 1), WidgetSpan(GRID_COLUMNS, GRID_ROWS), true, true)

/** How long a dragged widget must rest over another's middle before it will stack onto it. */
internal const val STACK_DWELL_MS = 450L
/** How long an app is held over another before the drop makes a folder; a quicker drop moves it instead. */
internal const val FOLDER_DWELL_MS = 400L

/** The middle of a widget: only a drag held there stacks, so passing over an edge still just moves the widget. */
internal fun widgetCentre(bounds: androidx.compose.ui.geometry.Rect) = bounds.deflate(minOf(bounds.width, bounds.height) * .2f)

/** Whether [source] may be dropped onto [base]: both can stack, the source is not itself a stack, and the base has room. */
internal fun canStackWidget(source: WidgetPlacement?, base: WidgetPlacement?, controller: WidgetController): Boolean {
    if (source == null || base == null || source.slot == base.slot) return false
    return stackable(source, controller) && stackable(base, controller) &&
        WidgetStacks.members(source.slot).isEmpty() && WidgetStacks.members(base.slot).size < StackRules.MAX_MEMBERS
}

/** Whether a placed widget can join a stack: an Android widget that is bound, or an Uno one (Clock, Date, or from the Uno library). */
internal fun stackable(placement: WidgetPlacement, controller: WidgetController) =
    (placement.id >= 0 && controller.manager.getAppWidgetInfo(placement.id) != null) ||
        placement.id == CLOCK_WIDGET || placement.id == DATE_WIDGET || UnoWidgets.byId(placement.id) != null

/** A widget's name for a list of widgets (Home Screen settings): Uno's own by id, an app's widget by the label its provider gives. */
internal object WidgetNames {
    /** The name of one of Uno's own widgets, or null for an app's widget. Pure, so it is unit-tested. */
    // A face of a family (the Analog Clock, the Moon) is named by its family ("Clock", "Sky") wherever a widget is named: to the person
    // it is one widget drawn another way. Its face's name is the second line where there is room for one ([face], [withFace]).
    fun builtIn(id: Int): String? = WidgetFamilies.of(id)?.name ?: when (id) {
        INFO_WIDGET -> "Widget Panel"
        FOLDER_WIDGET -> "Large Folder"
        NEEDS_BINDING_WIDGET -> "Saved widget"
        else -> if (id < 0) com.jake.duolauncher.widgets.UnoWidgets.byId(id)?.label else null
    }

    /** The name of the face [id] is ("Analog"), or null for a widget in no family. */
    fun face(id: Int): String? = WidgetFamilies.face(id)?.name

    /** The name and the face on one line ("Clock · Analog"), for a list where two faces of one family can sit side by side (a stack's
     *  widgets); the name alone for a widget in no family. */
    fun withFace(id: Int): String? = builtIn(id)?.let { name -> face(id)?.let { "$name · $it" } ?: name }

    fun of(context: android.content.Context, id: Int): String = builtIn(id)
        ?: runCatching { android.appwidget.AppWidgetManager.getInstance(context).getAppWidgetInfo(id)?.loadLabel(context.packageManager) }.getOrNull()
        ?: "Widget"
}

/** A stack member's name, with its face, since a stack may hold two faces of one family ("Clock · Card" and "Clock · Analog"). */
internal fun stackMemberLabel(code: Int, controller: WidgetController) = if (StackRules.isUno(code))
    WidgetNames.withFace(StackRules.unoWidgetId(code)) ?: widgetLabel(StackRules.unoWidgetId(code), controller) else widgetLabel(code, controller)

internal fun widgetLabel(id: Int, controller: WidgetController) = when (id) {
    EMPTY_WIDGET -> "Add widget"
    NEEDS_BINDING_WIDGET -> controller.label(id)
    else -> WidgetNames.builtIn(id) ?: controller.label(id)
}

@Composable
internal fun MovableWidget(id: Int, slot: Int, controller: WidgetController, drag: HomeDragState,
    target: DropTarget?, modifier: Modifier, page: Int, square: Boolean = true, onAdd: () -> Unit) {
    val cell = DropTarget.Widget(slot)
    // Where the widget is in the window, for the window that grows out of it when a tap opens its app.
    val bounds = remember { android.graphics.Rect() }
    val openContext = androidx.compose.ui.platform.LocalContext.current
    val openView = LocalView.current
    // A tap on one of Uno's widgets opens what it is about (its app), as on Pixel; one with nothing to open opens Customize.
    // In Edit Home a tap is for editing: it opens Customize, never the app.
    val editingHome = LocalHomeEditing.current
    val open: (Int) -> () -> Unit = { faceId -> { if (editingHome || !com.jake.duolauncher.widgets.WidgetOpen.launch(openContext, openView, faceId, bounds)) onAdd() } }
    // The widget as last drawn, kept for the picture that follows the finger when it is dragged (as Pixel lifts the widget itself).
    val ghost = androidx.compose.ui.graphics.rememberGraphicsLayer()
    DisposableEffect(slot, ghost) { WidgetGhosts.layers[slot] = ghost; onDispose { if (WidgetGhosts.layers[slot] === ghost) WidgetGhosts.layers.remove(slot) } }
    // A widget about to take another into its stack grows a little and takes a ring and a soft plate, as a folder target does on iOS.
    val stackIntent = drag.stackIntentSlot == slot
    val intent by animateFloatAsState(if (stackIntent) 1f else 0f, label = "stack intent")
    // A widget just added springs in, as one dropped on Pixel's Home does.
    val landing = remember { androidx.compose.animation.core.Animatable(1f) }
    val landingHere = WidgetLanding.slot == slot
    LaunchedEffect(landingHere) {
        if (!landingHere) return@LaunchedEffect
        landing.snapTo(.82f)
        WidgetLanding.slot = null
        landing.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = .55f, stiffness = 380f))
    }
    WidgetSlot(id, slot, controller, modifier.dropRegion(drag, cell, page = page, widgetId = id)
        .onGloballyPositioned { it.boundsInWindow().let { r -> bounds.set(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt()) } }
        .graphicsLayer { val scale = (1f + .05f * intent) * landing.value; scaleX = scale; scaleY = scale }
        .drawWithContent {
            drawContent()
            if (intent > 0f) {
                drawRect(Color.White.copy(alpha = .16f * intent))
                // The ring follows the widget's own corner, drawn inside its edge.
                val w = 3.dp.toPx()
                translate(w / 2f, w / 2f) {
                    drawOutline(Corner.inside(Corner.WIDGET_DP.dp, 1.5.dp).createOutline(androidx.compose.ui.geometry.Size(size.width - w, size.height - w), layoutDirection, this),
                        Color.White.copy(alpha = .9f * intent), style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                }
            }
        }
        .alpha(if (drag.source?.target == cell) .3f else 1f)
        .border(if (drag.active && target == cell) 2.dp else 0.dp,
            if (drag.active && target == cell) Color.White else Color.Transparent, Corner.widget)
        .semantics { onLongClick("Move or replace widget") { onAdd(); true } }
        // Inside the dimming above, so the picture is the widget at full strength; recorded only while it is being dragged, so at rest the
        // widget draws straight to the screen as it always did.
        .drawWithContent { if (drag.source?.target == cell) { ghost.record { this@drawWithContent.drawContent() }; drawLayer(ghost) } else drawContent() }, onAdd, square) { faceId, faceSlot ->
        UnoWidgetFace(faceId, faceSlot, onAdd, open)
    }
}


/** One of Uno's own widgets (or the stand-in for one that is missing), drawn by [faceId] for the data in [faceSlot]. A tap opens what it is
 *  about ([open]), or [onOptions] where it has nothing to open. */
@Composable
internal fun UnoWidgetFace(faceId: Int, faceSlot: Int, onAdd: () -> Unit, open: (Int) -> () -> Unit) {
    when (faceId) {
        CLOCK_WIDGET -> ClockCard(open(faceId))
        DATE_WIDGET -> DateCard(faceSlot, open(faceId))
        FOLDER_WIDGET -> LargeFolderFace(faceSlot)
        INFO_WIDGET -> if (faceSlot % 3 == 2) ExpandedCard(onAdd) else GlassCard(onClick = onAdd) {
            val ink = LocalGlassInk.current
            Icon(Icons.Rounded.Widgets, null, tint = ink.primary, modifier = Modifier.size(28.dp))
            Text(stringResource(com.jake.duolauncher.R.string.your_widgets), color = ink.primary, fontSize = 15.sp, maxLines = 1)
            Text(stringResource(com.jake.duolauncher.R.string.tap_to_choose), color = ink.soft(), fontSize = 12.sp)
        }
        else -> {
            val library = UnoWidgets.byId(faceId)
            if (library != null) library.face(faceSlot, open(faceId))
            // On the slot's own tile and in its ink, as every widget is: it was white over a pale surface of its own, whatever the tile.
            else GlassCard(padding = 12.dp, onClick = onAdd) {
                val ink = LocalGlassInk.current
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.Add, null, tint = ink.primary)
                    Text(stringResource(if (faceId >= 0) com.jake.duolauncher.R.string.widget_unavailable else com.jake.duolauncher.R.string.add_widget),
                        color = ink.primary, fontSize = 12.sp)
                }
            }
        }
    }
}

/**
 * A placed widget as Customize shows it at the top: one of Uno's drawn as its slot draws it on Home (its style, shape and look, changing as they
 * are chosen), an app's as its provider's preview (a second live view of it would take its updates from the one on Home). It takes no touches.
 */
@Composable
internal fun WidgetCustomizePreview(placement: WidgetPlacement, controller: WidgetController, modifier: Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Box(modifier) {
        // Always as the slot draws it, so the tile chosen for an app's widget is drawn behind it here too, and a stack shows its Uno base
        // even when an app's widget is stacked on it (that drew nothing). An app's widget is its provider's picture, never a live view.
        WidgetSlot(placement.id, placement.slot, controller, Modifier.fillMaxSize(), onAdd = {}, square = placement.spanX == placement.spanY,
            appFace = { info -> WidgetProviderPreview(WidgetCatalogEntry(info, info.loadLabel(context.packageManager).toString(), "", ""),
                WidgetSpan(placement.spanX, placement.spanY), Modifier.fillMaxSize()) }) { faceId, faceSlot -> UnoWidgetFace(faceId, faceSlot, {}, { {} }) }
        Box(Modifier.matchParentSize().pointerInput(Unit) {
            awaitPointerEventScope { while (true) awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.forEach { it.consume() } }
        }.then(Modifier.clearAndSetSemantics { }))
    }
}

/** A frosted widget: the blurred wallpaper picture with a soft tint and a fine rim (as a Home folder's tile), in [lobed]'s outline or the rounded
 *  square. Until the picture is ready, frosted live glass: bent along a rounded square, or unbent glass in a Material shape. */
@Composable
private fun Modifier.frostedWidget(outline: Shape?, lobed: com.jake.duolauncher.appearance.LobedShape?, glass: PageGlass): Modifier {
    val shape = outline ?: Corner.widget
    val dark = com.jake.duolauncher.appearance.DuoAppearanceRuntime.dark
    return frostedGlass(shape, if (dark) Color.Black.copy(alpha = .22f) else Color.White.copy(alpha = .26f), elevated = false, card = false) {
        if (outline != null) shapedGlass(glass, outline, lobed?.takeIf { it.bends }, surface = GlassFinish.tint(glass.tint.copy(alpha = GlassKind.REGULAR.tintAlpha)))
        else liquidGlass(glass.backdrop, Corner.widget, glass.tint, kind = GlassKind.REGULAR, settings = glass.settings, fixed = true)
    }
}

/** Each placed widget's last drawing, by slot, for the drag ghost (see MovableWidget). */
internal object WidgetGhosts { val layers = mutableMapOf<Int, androidx.compose.ui.graphics.layer.GraphicsLayer>() }

/** The slot of a widget just added (from the widgets sheet, or dropped from it), which springs in when it first appears on Home. */
internal object WidgetLanding { var slot by mutableStateOf<Int?>(null) }
