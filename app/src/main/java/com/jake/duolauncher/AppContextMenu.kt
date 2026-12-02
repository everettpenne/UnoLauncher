package com.jake.duolauncher

import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.jake.duolauncher.appearance.*
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import kotlin.math.roundToInt

/** What the menu can do for the held app. A null action is one that app does not have (a system app cannot be deleted; a folder app cannot be hidden). */
internal class AppMenuActions(
    val placed: Boolean,
    val shortcuts: List<AppShortcut>,
    val onShortcut: (AppShortcut) -> Unit,
    val onEditHome: () -> Unit,
    val onAddToHome: () -> Unit,
    val onInfo: () -> Unit,
    val onHide: (() -> Unit)?,
    val onMore: () -> Unit,
    val onRemoveFromHome: () -> Unit,
    val onDelete: (() -> Unit)?,
)

/**
 * The menu iOS shows when an app is held: the rest of Home dims, the app lifts a little, and a small frosted liquid-glass panel opens under it
 * (above it near the bottom of the screen), headed by the app's own shortcuts and followed by Edit Home Screen and the rest. "Remove App" asks
 * what to do (delete the app, or only take it off Home) in the same panel. It replaced a full-width sheet of a dozen rows for the same press;
 * the sheet is still behind "More".
 *
 * [anchor] is the held thing's bounds in root pixels (a Home cell, or a row of the App Library, where the icon sits at the start).
 */
@Composable
internal fun AppContextMenu(
    app: AppEntry, anchor: Rect, homeIconDp: Float, glass: PageGlass?, actions: AppMenuActions, onDismiss: () -> Unit, iconInsetDp: Float = 0f,
) {
    val density = LocalDensity.current
    var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var confirming by remember { mutableStateOf(false) }
    val appear = remember { Animatable(0f, .001f) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    // The menu opening is felt, as the press that opened it is on iOS. The spring is UnoMotion's open, shared with folders and search.
    LaunchedEffect(Unit) { UnoFeedback.play(Cue.LONG_PRESS, haptic); appear.animateTo(1f, spring(UnoMotion.OPEN_DAMPING, UnoMotion.OPEN_STIFFNESS, .001f)) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }.testTag("app-context-menu")) {
        // Everything else steps back; a tap anywhere on it closes the menu.
        // As on iOS 26 it is blurred as well as dimmed: a frosted veil over the wallpaper and the pages, not a grey sheet.
        // The blur reaches only as far as the backdrop it samples does; this plain dim under it reaches every edge of the window (the strips behind
        // the status and navigation bars included), so no part of the screen stays bright.
        if (glass != null) Box(Modifier.wholeWindow(origin).background(Color.Black.copy(alpha = .22f * appear.value)))
        Box(Modifier.wholeWindow(origin)
            .then(if (glass != null) Modifier.drawBackdrop(
                backdrop = glass.backdrop, shape = { androidx.compose.ui.graphics.RectangleShape },
                effects = { blur(9.dp.toPx() * appear.value) }, highlight = { null }, shadow = { null },
                onDrawSurface = { }, renderScale = com.jake.duolauncher.appearance.GlassKind.REGULAR.renderScale)
                else Modifier.background(Color.Black.copy(alpha = .30f * appear.value)))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } }.testTag("app-context-scrim"))
        // The icon sits at the middle top of a Home cell (its size on Home) and at the start of a library row (40 dp).
        val isRow = anchor.width > anchor.height * 2.2f
        val iconPx = with(density) { (if (isRow) 40f else homeIconDp).dp.toPx() }
        val iconLeft = if (isRow) anchor.left else anchor.center.x - iconPx / 2f
        val iconTop = if (isRow) anchor.center.y - iconPx / 2f else anchor.top + with(density) { (2f + iconInsetDp).dp.toPx() }
        val lift = 1f + .09f * appear.value
        Image(app.image, null, Modifier.offset { IntOffset((iconLeft - origin.x).roundToInt(), (iconTop - origin.y).roundToInt()) }
            .size(with(density) { iconPx.toDp() }).graphicsLayer { scaleX = lift; scaleY = lift }
            .shadow(14.dp, Corner.icon, clip = false, ambientColor = Color.Black.copy(alpha = .3f), spotColor = Color.Black.copy(alpha = .4f))
            .clip(Corner.icon).testTag("app-context-icon"))
        // The panel: its width is fixed so it can be placed before it is measured; its height is found when it is laid out.
        // 250 dp is iOS's context-menu width; the hold menu shares it (one menu width everywhere).
        val panelWidthPx = with(density) { 250.dp.toPx() }
        val screen = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
        val gap = with(density) { 10.dp.toPx() }
        val edge = with(density) { 10.dp.toPx() }
        var panelHeight by remember { mutableFloatStateOf(0f) }
        val iconBottom = iconTop + iconPx * lift
        val below = iconBottom + gap
        val flip = panelHeight > 0f && below + panelHeight > screen.height - edge && iconTop - gap - panelHeight >= edge
        val x = (if (isRow) iconLeft else iconLeft + iconPx / 2f - panelWidthPx / 2f).coerceIn(edge, (screen.width - panelWidthPx - edge).coerceAtLeast(edge))
        val y = if (flip) iconTop - gap - panelHeight else below.coerceAtMost((screen.height - panelHeight - edge).coerceAtLeast(edge))
        val pivotX = ((iconLeft + iconPx / 2f - x) / panelWidthPx).coerceIn(0f, 1f)
        val tint = MaterialTheme.colorScheme.surface.copy(alpha = .5f)
        val panel = Modifier.width(with(density) { panelWidthPx.toDp() })
            .offset { IntOffset((x - origin.x).roundToInt(), (y - origin.y).roundToInt()) }
            .onGloballyPositioned { panelHeight = it.size.height.toFloat() }
            .graphicsLayer {
                val grow = .8f + .2f * appear.value
                scaleX = grow; scaleY = grow; alpha = appear.value.coerceIn(0f, 1f)
                transformOrigin = TransformOrigin(pivotX, if (flip) 1f else 0f)
            }
            .then(if (glass != null) Modifier.liquidGlass(glass.backdrop, Corner.large, tint, GlassKind.REGULAR, glass.settings, hyper = true)
                else Modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = .97f), Corner.large))
            .padding(vertical = com.jake.duolauncher.appearance.Space.S.dp)
        Column(panel.testTag("app-context-panel")) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                if (!confirming) MainItems(app, actions, onDismiss) { confirming = true }
                else ConfirmItems(app, actions, onDismiss) { confirming = false }
            }
        }
    }
}

@Composable
private fun MainItems(app: AppEntry, actions: AppMenuActions, dismiss: () -> Unit, onRemove: () -> Unit) {
    val red = MaterialTheme.colorScheme.error   // the theme's iOS red (DuoTheme), light and dark
    if (actions.shortcuts.isNotEmpty()) {
        actions.shortcuts.forEach { shortcut ->
            GlassMenuItem(text = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(shortcut.label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val bitmap = shortcut.icon
                    if (bitmap != null) Image(bitmap.asImageBitmap(), null, Modifier.padding(start = 10.dp).size(26.dp).clip(Corner.icon))
                }
            }, onClick = { actions.onShortcut(shortcut) }, modifier = Modifier.testTag("app-shortcut-${shortcut.info.id}"))
        }
        // A heavier break between the app's own actions and the launcher's, as iOS draws it.
        Spacer(Modifier.height(5.dp).fillMaxWidth().background(LocalContentColor.current.copy(alpha = .10f)))
    }
    if (actions.placed) MenuRow(Icons.Rounded.Smartphone, stringResource(com.jake.duolauncher.R.string.edit_home_screen), "app-edit-home", actions.onEditHome)
    else MenuRow(Icons.Rounded.Add, stringResource(com.jake.duolauncher.R.string.add_to_home_screen), "app-add-home", actions.onAddToHome)
    MenuDivider()
    MenuRow(Icons.Rounded.Info, stringResource(com.jake.duolauncher.R.string.app_info), "app-info-${app.id}", actions.onInfo)
    actions.onHide?.let { MenuDivider(); MenuRow(Icons.Rounded.VisibilityOff, stringResource(com.jake.duolauncher.R.string.hide_app), "app-hide-${app.id}", it) }
    MenuDivider()
    MenuRow(Icons.Rounded.MoreHoriz, stringResource(com.jake.duolauncher.R.string.more_options), "app-more-${app.id}", actions.onMore)
    MenuDivider()
    // With nothing to take off Home (the App Library), deleting is the only removal; an app that cannot be deleted has no red row at all.
    if (actions.placed) MenuRow(Icons.Rounded.RemoveCircleOutline, stringResource(com.jake.duolauncher.R.string.remove_app), "app-remove-${app.id}", onRemove, red)
    else actions.onDelete?.let { MenuRow(Icons.Rounded.RemoveCircleOutline, stringResource(com.jake.duolauncher.R.string.delete_app), "app-uninstall-${app.id}", it, red) }
}

@Composable
private fun ConfirmItems(app: AppEntry, actions: AppMenuActions, dismiss: () -> Unit, back: () -> Unit) {
    val red = MaterialTheme.colorScheme.error
    Text(stringResource(com.jake.duolauncher.R.string.remove_app_title, app.label), Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        style = MaterialTheme.typography.labelLarge, color = LocalContentColor.current.copy(alpha = .65f), maxLines = 2, overflow = TextOverflow.Ellipsis)
    MenuDivider()
    actions.onDelete?.let { MenuRow(Icons.Rounded.Delete, stringResource(com.jake.duolauncher.R.string.delete_app), "app-uninstall-${app.id}", it, red); MenuDivider() }
    MenuRow(Icons.Rounded.GridView, stringResource(com.jake.duolauncher.R.string.remove_from_home_screen), "app-remove-home-${app.id}", actions.onRemoveFromHome)
    MenuDivider()
    MenuRow(Icons.Rounded.Close, stringResource(com.jake.duolauncher.R.string.cancel), "app-remove-cancel", back)
}

@Composable
private fun MenuRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tag: String, onClick: () -> Unit, tint: Color? = null) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    GlassMenuItem(text = {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), color = tint ?: LocalContentColor.current, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // At Expressive an action's glyph sits on the cookie that means "something to do", as it does in search. One that removes
            // something keeps its plain red glyph: a warning is not decorated.
            if (tint == null && com.jake.duolauncher.appearance.Expression.now.shapedMarks)
                com.jake.duolauncher.appearance.ShapedMark(icon, com.jake.duolauncher.appearance.MarkKind.DO, Modifier.padding(start = 10.dp), size = 30.dp, iconSize = 17.dp)
            else Icon(icon, null, tint = tint ?: LocalContentColor.current.copy(alpha = .85f), modifier = Modifier.padding(start = 10.dp).size(22.dp))
        }
    }, onClick = { UnoFeedback.play(Cue.TICK, haptic); onClick() }, modifier = Modifier.testTag(tag))
}

@Composable
private fun MenuDivider() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = LocalContentColor.current.copy(alpha = .12f), thickness = .5.dp)

/** One row of [HoldMenu]. */
internal class HoldMenuItem(val icon: androidx.compose.ui.graphics.vector.ImageVector, val label: String, val tag: String, val tint: Color? = null, val onClick: () -> Unit)

/**
 * The menu iOS shows when a widget or a folder is held: the rest of Home dims, the held thing stays clear in a window cut out of the dim, and a
 * small frosted panel opens under it (above it near the bottom of the screen). [anchor] is the held thing's bounds in root pixels. The same panel
 * as the app menu, without the lifted icon, since a widget or a folder is drawn by Home itself and stays where it is.
 */
@Composable
internal fun HoldMenu(anchor: Rect, glass: PageGlass?, items: List<HoldMenuItem>, spotlightShape: androidx.compose.ui.graphics.Shape = Corner.large,
    onResized: (() -> Unit)? = null,
    /** The held thing's resize arc, when it has one: its frame (root px) and corner. Home draws the arc under the veil, which blurs it, so
     *  the menu draws it again on top, where the finger finds it. */
    arcFrame: Rect? = null, arcCorner: androidx.compose.ui.unit.Dp = 24.dp, onDismiss: () -> Unit) {
    val density = LocalDensity.current
    var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val appear = remember { Animatable(0f, .001f) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    // The menu opening is felt, as the press that opened it is on iOS.
    LaunchedEffect(Unit) { UnoFeedback.play(Cue.LONG_PRESS, haptic); appear.animateTo(1f, spring(UnoMotion.OPEN_DAMPING, UnoMotion.OPEN_STIFFNESS, .001f)) }
    // The held thing's resize arc is drawn by Home, under the dim. A touch on it resizes at once (see ResizeArcBounds.grab): the menu and the
    // dim get out of the way while the corner is dragged, and [onResized] is told when the finger lifts.
    var resizing by remember { mutableStateOf(false) }
    val scrimOrigin = remember { floatArrayOf(0f, 0f) }
    val resized = rememberUpdatedState(onResized)
    val dismiss = rememberUpdatedState(onDismiss)
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }.testTag("hold-menu")) {
        // The dim has a window over the held thing, so it stays sharp and bright, as the held thing does on iOS.
        // The same veil as an app's menu (see AppContextMenu): Home blurred and dimmed, not a grey sheet, so holding an app, a widget or a
        // folder steps the rest of Home back the same way. It goes while the corner is dragged, so the resize is seen sharp.
        Box(Modifier.wholeWindow(origin).graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .then(if (glass != null && !resizing) Modifier.drawBackdrop(
                backdrop = glass.backdrop, shape = { androidx.compose.ui.graphics.RectangleShape },
                effects = { blur(9.dp.toPx() * appear.value) }, highlight = { null }, shadow = { null },
                onDrawSurface = { }, renderScale = com.jake.duolauncher.appearance.GlassKind.REGULAR.renderScale) else Modifier)
            .drawWithContent {
                drawContent()
                drawRect(Color.Black.copy(alpha = if (resizing) 0f else (if (glass != null) .22f else .30f) * appear.value))
                // The window has the held thing's own outline.
                translate(anchor.left, anchor.top) {
                    drawOutline(spotlightShape.createOutline(anchor.size, layoutDirection, this), Color.Black,
                        blendMode = androidx.compose.ui.graphics.BlendMode.Clear)
                }
            }
            .onGloballyPositioned { val p = it.positionInRoot(); scrimOrigin[0] = p.x; scrimOrigin[1] = p.y }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val root = androidx.compose.ui.geometry.Offset(scrimOrigin[0] + down.position.x, scrimOrigin[1] + down.position.y)
                    val grab = if (resized.value != null) ResizeArcBounds.grab(root) else null
                    if (grab != null) {
                        down.consume(); resizing = true
                        // A tap on the arc that drags nothing closes the menu, as a tap on the dim does.
                        if (grab(down) { androidx.compose.ui.geometry.Offset(scrimOrigin[0] + it.x, scrimOrigin[1] + it.y) }) resized.value?.invoke()
                        else { resizing = false; dismiss.value() }
                    } else {
                        // A touch on the dim only ever closes the menu: nothing under it is pressed or picked up.
                        down.consume()
                        waitForUpOrCancellation()?.let { it.consume(); dismiss.value() }
                    }
                }
            }.testTag("hold-menu-scrim"))
        if (arcFrame != null && !resizing) {
            val at = with(density) { resizeArcOrigin(arcFrame.right.toDp(), arcFrame.bottom.toDp(), arcCorner) }
            androidx.compose.foundation.Canvas(Modifier
                .offset { IntOffset((at.x.toPx() - origin.x).roundToInt(), (at.y.toPx() - origin.y).roundToInt()) }
                .size(ResizeArcBox).graphicsLayer { alpha = appear.value.coerceIn(0f, 1f) }) { drawResizeArc(arcCorner) }
        }
        val panelWidthPx = with(density) { 250.dp.toPx() }   // one menu width, shared with the app menu above
        val screen = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
        val gap = with(density) { 10.dp.toPx() }
        val edge = with(density) { 10.dp.toPx() }
        var panelHeight by remember { mutableFloatStateOf(0f) }
        val below = anchor.bottom + gap
        val flip = panelHeight > 0f && below + panelHeight > screen.height - edge && anchor.top - gap - panelHeight >= edge
        val x = (anchor.center.x - panelWidthPx / 2f).coerceIn(edge, (screen.width - panelWidthPx - edge).coerceAtLeast(edge))
        val y = if (flip) anchor.top - gap - panelHeight else below.coerceAtMost((screen.height - panelHeight - edge).coerceAtLeast(edge))
        val pivotX = ((anchor.center.x - x) / panelWidthPx).coerceIn(0f, 1f)
        val tint = MaterialTheme.colorScheme.surface.copy(alpha = .5f)
        val panel = Modifier.width(with(density) { panelWidthPx.toDp() })
            .offset { IntOffset((x - origin.x).roundToInt(), (y - origin.y).roundToInt()) }
            .onGloballyPositioned { panelHeight = it.size.height.toFloat() }
            .graphicsLayer {
                val grow = .8f + .2f * appear.value
                scaleX = grow; scaleY = grow; alpha = if (resizing) 0f else appear.value.coerceIn(0f, 1f)
                transformOrigin = TransformOrigin(pivotX, if (flip) 1f else 0f)
            }
            .then(if (glass != null) Modifier.liquidGlass(glass.backdrop, Corner.large, tint, GlassKind.REGULAR, glass.settings, hyper = true)
                else Modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = .97f), Corner.large))
            .padding(vertical = com.jake.duolauncher.appearance.Space.S.dp)
        Column(panel.testTag("hold-menu-panel")) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                items.forEachIndexed { i, item ->
                    if (i > 0) MenuDivider()
                    MenuRow(item.icon, item.label, item.tag, item.onClick, item.tint)
                }
            }
        }
    }
}

/** The whole window, status and navigation bars included, whatever room the screen padding gave the menu: the dim and blur reach every edge, as on iOS. */
@Composable
private fun Modifier.wholeWindow(origin: androidx.compose.ui.geometry.Offset): Modifier {
    val density = LocalDensity.current
    val window = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    // Anchored at the top start: a required size bigger than the room it is given is otherwise centred on it, which put the dim (and the
    // window over the held thing) half the insets too high wherever the menu sits inside them (the iOS layout).
    return this.wrapContentSize(androidx.compose.ui.Alignment.TopStart, unbounded = true)
        .requiredSize(with(density) { window.width.toDp() }, with(density) { window.height.toDp() })
        .offset { IntOffset((-origin.x).roundToInt(), (-origin.y).roundToInt()) }
}
