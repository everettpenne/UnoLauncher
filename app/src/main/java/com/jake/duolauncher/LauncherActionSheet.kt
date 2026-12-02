package com.jake.duolauncher

import androidx.compose.ui.res.stringResource
import com.jake.duolauncher.island.*
import com.jake.duolauncher.appearance.*

import androidx.activity.OnBackPressedCallback
import androidx.activity.findViewTreeOnBackPressedDispatcherOwner
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Handles Back on the ComponentDialog which owns a Material modal sheet. A regular Compose
 * BackHandler sees the activity owner inherited by the sheet composition, while platform Back is
 * dispatched to the dialog first.
 */
@Composable
internal fun ModalDialogBackHandler(onBack: () -> Unit) {
    val localView = androidx.compose.ui.platform.LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnBack by rememberUpdatedState(onBack)
    val dispatcherOwner = remember(localView) {
        val dialogWindow = (localView.parent as? DialogWindowProvider)?.window
        dialogWindow?.decorView?.findViewTreeOnBackPressedDispatcherOwner()
    }
    DisposableEffect(dispatcherOwner, lifecycleOwner) {
        val callback = object : OnBackPressedCallback(dispatcherOwner != null) {
            override fun handleOnBackPressed() = currentOnBack()
        }
        dispatcherOwner?.onBackPressedDispatcher?.addCallback(lifecycleOwner, callback)
        onDispose { callback.remove() }
    }
}

@Composable
internal fun LauncherAppActionSheet(app: AppEntry, placed: Boolean, homePages: Int,
    moving: Boolean, onMoving: (Boolean) -> Unit,
    onAddOrRemove: () -> Unit, onMoveFirst: () -> Unit, onMoveEarlier: () -> Unit, onMoveLater: () -> Unit,
    onMovePage: (Int) -> Unit, onInfo: () -> Unit, onWidgets: (() -> Unit)?, onCreateFolder: () -> Unit,
    onClose: () -> Unit, onSplit: (() -> Unit)? = null,
    shortcuts: List<AppShortcut> = emptyList(), onShortcut: (AppShortcut) -> Unit = {}, onEditHome: (() -> Unit)? = null,
    onHide: (() -> Unit)? = null, onUninstall: (() -> Unit)? = null,
    /** Null when badges are off in settings; otherwise whether this app's badges are muted. */
    badgesMuted: Boolean? = null, onToggleBadges: () -> Unit = {}) {
    ModalDialogBackHandler { if (moving) onMoving(false) else onClose() }
    val maxHeight = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height * .88f).toDp() }
    Column(Modifier.fillMaxWidth().heightIn(max = maxHeight).verticalScroll(rememberScrollState())
        .padding(horizontal = 24.dp).padding(bottom = 16.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
            if (moving) IconButton(onClick = { onMoving(false) }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(com.jake.duolauncher.R.string.app_options_back)) }
            Image(app.image, null, Modifier.size(48.dp).clip(Corner.icon))
            Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) {
                Text(if (moving) stringResource(com.jake.duolauncher.R.string.app_options_move_title, app.label) else app.label, style = com.jake.duolauncher.appearance.Heads.title)
                Text(stringResource(com.jake.duolauncher.R.string.app_options_profile, app.profileLabel), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, stringResource(com.jake.duolauncher.R.string.close_app_options)) }
        }
        if (moving) {
            ActionRow(Icons.Rounded.ArrowUpward, stringResource(com.jake.duolauncher.R.string.move_to_first_position), onMoveFirst)
            ActionRow(Icons.Rounded.KeyboardArrowUp, stringResource(com.jake.duolauncher.R.string.move_earlier), onMoveEarlier)
            ActionRow(Icons.Rounded.KeyboardArrowDown, stringResource(com.jake.duolauncher.R.string.move_later), onMoveLater)
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            repeat(homePages) { page -> ActionRow(Icons.Rounded.GridView, stringResource(com.jake.duolauncher.R.string.move_to_page, page + 1),
                { onMovePage(page) }, Modifier.testTag("app-move-${app.id}-page-$page")) }
        } else {
            // The app's own quick actions come first, as on every other launcher.
            if (shortcuts.isNotEmpty()) {
                shortcuts.forEach { shortcut ->
                    Surface(onClick = { onShortcut(shortcut) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        .testTag("app-shortcut-${shortcut.info.id}"), color = androidx.compose.ui.graphics.Color.Transparent, shape = Corner.medium) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            val bitmap = shortcut.icon
                            if (bitmap != null) Image(bitmap.asImageBitmap(), null, Modifier.size(34.dp).clip(Corner.icon))
                            else Box(Modifier.size(34.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = .12f), Corner.icon))
                            Spacer(Modifier.width(14.dp))
                            Text(shortcut.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
            }
            if (placed && onEditHome != null) ActionRow(Icons.Rounded.DragIndicator, stringResource(com.jake.duolauncher.R.string.edit_home_screen), onEditHome, Modifier.testTag("app-edit-home"))
            if (placed) ActionRow(Icons.Rounded.DragIndicator, stringResource(com.jake.duolauncher.R.string.move_on_home), { onMoving(true) })
            else ActionRow(Icons.Rounded.Home, stringResource(com.jake.duolauncher.R.string.add_to_home_screen), onAddOrRemove)
            onWidgets?.let { ActionRow(Icons.Rounded.Widgets, stringResource(com.jake.duolauncher.R.string.widgets), it) }
            onSplit?.let { ActionRow(Icons.Rounded.VerticalSplit, stringResource(com.jake.duolauncher.R.string.open_in_split_screen), it, Modifier.testTag("app-split-${app.id}")) }
            ActionRow(Icons.Rounded.CreateNewFolder, stringResource(com.jake.duolauncher.R.string.create_folder), onCreateFolder)
            ActionRow(Icons.Rounded.Info, stringResource(com.jake.duolauncher.R.string.app_info), onInfo)
            if (badgesMuted != null) ActionRow(if (badgesMuted) Icons.Rounded.Notifications else Icons.Rounded.NotificationsOff,
                stringResource(if (badgesMuted) com.jake.duolauncher.R.string.badges_on_for_app else com.jake.duolauncher.R.string.badges_off_for_app),
                onToggleBadges, Modifier.testTag("app-toggle-badges"))
            onHide?.let { ActionRow(Icons.Rounded.VisibilityOff, stringResource(com.jake.duolauncher.R.string.hide_app), it, Modifier.testTag("app-hide-${app.id}")) }
            onUninstall?.let { ActionRow(Icons.Rounded.Delete, stringResource(com.jake.duolauncher.R.string.uninstall), it,
                Modifier.testTag("app-uninstall-${app.id}"), tint = MaterialTheme.colorScheme.error) }
            if (placed) {
                Spacer(Modifier.height(10.dp)); HorizontalDivider(); Spacer(Modifier.height(4.dp))
                ActionRow(Icons.Rounded.RemoveCircleOutline, stringResource(com.jake.duolauncher.R.string.remove_from_home_screen), onAddOrRemove,
                    tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
internal fun ActionRow(icon: ImageVector, label: String, onClick: () -> Unit,
    modifier: Modifier = Modifier, tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary) {
    Surface(onClick = onClick, modifier = modifier.fillMaxWidth().heightIn(min = 52.dp), color = androidx.compose.ui.graphics.Color.Transparent,
        shape = Corner.medium) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).background(tint.copy(alpha = .12f), Corner.icon), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(20.dp), tint = tint)
            }
            Spacer(Modifier.width(14.dp)); Text(label, style = MaterialTheme.typography.bodyLarge, color = if (tint == MaterialTheme.colorScheme.error) tint else MaterialTheme.colorScheme.onSurface)
        }
    }
}
