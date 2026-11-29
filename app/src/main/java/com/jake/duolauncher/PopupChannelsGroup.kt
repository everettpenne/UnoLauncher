package com.jake.duolauncher

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.jake.duolauncher.appearance.Space
import com.jake.duolauncher.appearance.UnoType
import com.jake.duolauncher.island.PopupChannels
import com.jake.duolauncher.island.PopupGuard
import kotlinx.coroutines.delay

/**
 * Island settings › Notifications › Pop-ups to Hand to the Island: the channels whose notifications recently dropped down from Android
 * while the island would have shown them (PopupGuard). Each row opens that channel's page in Android's settings, where "Pop on screen" is
 * turned off; the sound and vibration stay, and the island shows the notification instead. The list is read again every few seconds while
 * the page is open, so a channel can leave it once its next notification doesn't pop up.
 */
@Composable
internal fun PopupChannelsGroup(apps: List<AppEntry>) {
    val context = LocalContext.current
    var entries by remember { mutableStateOf(PopupChannels.read(context)) }
    var headsUpOn by remember { mutableStateOf(PopupGuard.headsUpOn(context)) }
    LaunchedEffect(Unit) { while (true) { delay(3_000); entries = PopupChannels.read(context); headsUpOn = PopupGuard.headsUpOn(context) } }
    SettingsGroup(header = stringResource(R.string.popup_channels_header), footer = stringResource(R.string.popup_channels_footer), tag = "popup-channels") {
        // Android's pop-ups are off for every app (the adb option in docs/heads-up-adb-option.md, or 0.147's switch): nothing to hand over.
        if (!headsUpOn) row {
            Column(Modifier.fillMaxWidth().padding(vertical = Space.M.dp)) {
                Text(stringResource(R.string.popup_channels_all_off), style = UnoType.subheadline, modifier = Modifier.testTag("popup-channels-all-off"))
                Text(UNDO, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
            }
        }
        else if (entries.isEmpty()) row {
            Text(stringResource(R.string.popup_channels_none), Modifier.padding(vertical = Space.M.dp), style = UnoType.subheadline,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        else entries.forEach { e -> row {
            val app = apps.firstOrNull { it.packageName == e.packageName }?.label ?: e.packageName
            Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { open(context, e) }
                .padding(vertical = Space.S.dp).testTag("popup-channel-${e.packageName}-${e.channelId}")) {
                Text(app, color = SettingsAccentText)
                if (e.channelName.isNotBlank()) Text(e.channelName, style = UnoType.footnote, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } }
    }
}

private const val UNDO = "adb shell settings put global heads_up_notifications_enabled 1"

/** That channel's page in Android's settings ("Pop on screen" is there); the app's notification page if Android won't open the channel. */
private fun open(context: Context, e: PopupChannels.Entry) {
    val channel = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, e.packageName)
        .putExtra(Settings.EXTRA_CHANNEL_ID, e.channelId).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val app = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, e.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (runCatching { context.startActivity(channel) }.isFailure) runCatching { context.startActivity(app) }
}
