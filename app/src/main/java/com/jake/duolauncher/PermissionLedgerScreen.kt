package com.jake.duolauncher

import androidx.compose.ui.res.stringResource
import com.jake.duolauncher.island.*
import com.jake.duolauncher.appearance.*

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/** The permission ledger: every permission the launcher uses, why, what it can see, and a way to turn it off. */
@Composable
internal fun PermissionLedgerSection(actions: ExtrasActions) {
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val note = MaterialTheme.typography.bodySmall
    // Re-read when the user comes back from Android's settings, so the ledger shows what they just changed.
    var refresh by remember { mutableIntStateOf(0) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh++ }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val inputs = remember(refresh, actions.store.state.islandEverywhere) { ledgerInputs(context, actions) }
    Text(stringResource(com.jake.duolauncher.R.string.permissions_privacy), style = MaterialTheme.typography.titleMedium)
    Text(PermissionLedger.islandSummary(inputs), style = note, color = muted, modifier = Modifier.testTag("ledger-summary"))
    PermissionLedger.rows(inputs).forEach { row ->
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("ledger-${row.id}")) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(row.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Text(row.status, color = if (row.on) MaterialTheme.colorScheme.primary else muted,
                    style = MaterialTheme.typography.labelLarge, modifier = Modifier.testTag("ledger-status-${row.id}"))
            }
            Text("Used for: ${row.usedFor}", style = note, color = muted)
            Text("Can see: ${row.canSee}", style = note, color = muted)
            if (row.change != LedgerAction.NONE) GlassButton(onClick = { openLedgerAction(context, row.change) },
                Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ledger-open-${row.id}")) { Text(stringResource(com.jake.duolauncher.R.string.change_in_android_s_settings)) }
        }
    }
}

private fun ledgerInputs(context: Context, actions: ExtrasActions): LedgerInputs {
    val service = ComponentName(context, SystemShadeAccessibilityService::class.java).flattenToString()
    val enabledList = runCatching {
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
    }.getOrNull().orEmpty()
    return LedgerInputs(
        overlayAllowed = Settings.canDrawOverlays(context),
        accessibilityEnabledInSettings = enabledList.split(':').any { it.equals(service, ignoreCase = true) },
        accessibilityRunning = SystemShadeAccessibilityService.isConnected(),
        notificationAccess = actions.hasNotificationAccess(),
        contactsAllowed = actions.hasContactsPermission(),
        bluetoothAllowed = actions.hasBluetoothPermission(),
        photosAllowed = com.jake.duolauncher.widgets.PhotoAlbums.hasAccess(context),
        usageAccess = com.jake.duolauncher.widgets.hasUsageAccess(context),
        islandEverywhere = actions.store.state.islandEverywhere,
        alignmentEnabled = StatusBarReaderService.isEnabled(context),
        alignmentRunning = StatusBarReaderService.isConnected(),
        sensorsAllowed = GrapheneSensors.allowed(context),
        localAssistant = actions.store.state.localAssistant.takeIf { com.jake.duolauncher.search.LocalAssistant.isAvailable(context) },
        calendarAllowed = actions.hasPermission(android.Manifest.permission.READ_CALENDAR),
        popupsGranted = com.jake.duolauncher.island.PopupHandoff.granted(context).takeIf { it || actions.store.state.islandReplacesPopups },
        hideOverApps = actions.store.state.let { it.islandEverywhere && ((it.islandHideOverOn && it.islandHideOver.isNotEmpty()) || it.islandHideInOwnApp) },
    )
}

private fun openLedgerAction(context: Context, action: LedgerAction) {
    val intent = when (action) {
        LedgerAction.OVERLAY_SETTINGS -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
        LedgerAction.ACCESSIBILITY_SETTINGS -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        LedgerAction.NOTIFICATION_ACCESS -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        LedgerAction.USAGE_ACCESS_SETTINGS -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        LedgerAction.APP_INFO -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        LedgerAction.NONE -> return
    }
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/**
 * GrapheneOS's Sensors permission (OTHER_SENSORS): the accelerometer, gyroscope, compass and the rest of the sensors no Android permission
 * covers. GrapheneOS gives it to every app and lets the person turn it off per app; a denied app gets no error, only readings that never
 * change, so asking about this launcher's own grant is the one way to tell. That needs no privilege. Whether Android's phone-wide "Sensors
 * off" tile is on is not readable without system privileges, so it is not shown.
 */
internal object GrapheneSensors {
    private const val PERMISSION = "android.permission.OTHER_SENSORS"

    /** True or false on GrapheneOS; null where the permission does not exist (stock Android), so nothing claims a toggle that is not there. */
    fun allowed(context: Context): Boolean? {
        val exists = runCatching { context.packageManager.getPermissionInfo(PERMISSION, 0) }.isSuccess
        return if (exists) context.checkSelfPermission(PERMISSION) == android.content.pm.PackageManager.PERMISSION_GRANTED else null
    }
}
