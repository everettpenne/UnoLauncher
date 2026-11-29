package com.jake.duolauncher

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.jake.duolauncher.appearance.GlassButton
import com.jake.duolauncher.appearance.Space
import com.jake.duolauncher.appearance.UnoType
import com.jake.duolauncher.island.IslandRuntime
import com.jake.duolauncher.island.PopupHandoff
import kotlinx.coroutines.delay

/**
 * Island settings › Notifications › Pop-ups, shown while Replace Android's Pop-ups is on: whether the island has the pop-ups now, and if not,
 * the one thing it is waiting for. The grant is made over adb, so its command is shown with a Copy button; the status is read again every
 * couple of seconds while the page is open, so a grant made from a computer shows up without leaving.
 */
@Composable
internal fun PopupHandoffGroup(islandEverywhere: Boolean) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(PopupHandoff.granted(context)) }
    LaunchedEffect(Unit) { while (true) { granted = PopupHandoff.granted(context); PopupHandoff.sync(context); delay(2_000) } }
    val status = PopupHandoff.status(granted, NotificationFeed.connected, islandEverywhere, IslandRuntime.overlayActive)
    val line = stringResource(when (status) {
        PopupHandoff.Status.NEEDS_GRANT -> R.string.popups_needs_grant
        PopupHandoff.Status.NEEDS_ACCESS -> R.string.popups_needs_access
        PopupHandoff.Status.NEEDS_EVERYWHERE -> R.string.popups_needs_everywhere
        PopupHandoff.Status.NEEDS_ISLAND_SHOWING -> R.string.popups_needs_showing
        PopupHandoff.Status.ACTIVE -> R.string.popups_active
    })
    SettingsGroup(header = stringResource(R.string.popups_header), footer = stringResource(R.string.popups_footer), tag = "popups-group") {
        row {
            Column(Modifier.fillMaxWidth().padding(vertical = Space.M.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(line, style = UnoType.subheadline, modifier = Modifier.testTag("popups-status"))
                if (status == PopupHandoff.Status.NEEDS_GRANT) {
                    val command = PopupHandoff.command(context)
                    Text(command, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.testTag("popups-command"))
                    GlassButton(stringResource(R.string.popups_copy), {
                        context.getSystemService(android.content.ClipboardManager::class.java)
                            ?.setPrimaryClip(android.content.ClipData.newPlainText("adb command", command))
                    }, Modifier.fillMaxWidth().heightIn(min = 48.dp), tag = "popups-copy")
                }
            }
        }
    }
}
