package com.jake.duolauncher.island

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * The island in place of Android's pop-up notifications (Island settings › Notifications › Replace Android's Pop-ups).
 *
 * Do Not Disturb hides the pop-ups too, but it also silences the notification: Android hides a pop-up only for what Do Not Disturb has
 * silenced. Android also has a switch for the pop-ups alone (the global `heads_up_notifications_enabled`), which leaves the sound, the
 * vibration, the status-bar icon and the shade as they are. With the person's say-so, Uno turns that switch off while the island can show
 * notifications in every app, and back on the moment it can't: the option or the island's notifications are turned off, notification access
 * is withdrawn, or the island stops showing over apps. The switch is a secure setting, so the person grants Uno the permission once over adb.
 *
 * Uno only ever turns back on what it turned off: someone who had pop-ups off before keeps them off.
 */
internal object PopupHandoff {
    const val SETTING = "heads_up_notifications_enabled"
    /** Set while the pop-ups are off because Uno turned them off. */
    const val TURNED_OFF_KEY = "popupsHandedOff"
    const val OPTION_KEY = "islandReplacesPopups"
    const val GRANT_COMMAND = "adb shell pm grant %s android.permission.WRITE_SECURE_SETTINGS"

    enum class Action { TURN_OFF, TURN_ON, NONE }

    /** Whether the island should have the pop-ups now: the person asked, and it can show a notification (and a call) whatever is in front. */
    fun wanted(option: Boolean, peekOn: Boolean, listenerConnected: Boolean, islandEverywhere: Boolean, overlayShowing: Boolean,
        homeReady: Boolean = true): Boolean =
        option && peekOn && listenerConnected && islandEverywhere && overlayShowing && homeReady

    /** What to do to the system's pop-ups, given what is wanted, whether they are on, and whether Uno is the one that turned them off. */
    fun next(wanted: Boolean, popupsOn: Boolean, turnedOffByUno: Boolean): Action = when {
        wanted && popupsOn -> Action.TURN_OFF
        !wanted && !popupsOn && turnedOffByUno -> Action.TURN_ON
        else -> Action.NONE
    }

    /** What the option is waiting for, first thing first, or [Status.ACTIVE] once the island has the pop-ups. */
    enum class Status { NEEDS_GRANT, NEEDS_ACCESS, NEEDS_EVERYWHERE, NEEDS_ISLAND_SHOWING, ACTIVE }

    fun status(granted: Boolean, listenerConnected: Boolean, islandEverywhere: Boolean, overlayShowing: Boolean): Status = when {
        !granted -> Status.NEEDS_GRANT
        !listenerConnected -> Status.NEEDS_ACCESS
        !islandEverywhere -> Status.NEEDS_EVERYWHERE
        !overlayShowing -> Status.NEEDS_ISLAND_SHOWING
        else -> Status.ACTIVE
    }

    /**
     * Whether to open a notification's full-screen alert (an alarm or a timer going off) ourselves. With pop-ups off, Android opens it only
     * over the lock screen, so while the phone is unlocked an alarm would ring with nothing on screen. A call has the island's own card
     * (IncomingCallSurface); anything else with a full-screen alert gets its screen opened, once, when it is first posted.
     */
    fun opensFullScreen(hasFullScreen: Boolean, isCall: Boolean, ownApp: Boolean, firstPost: Boolean, handedOff: Boolean, locked: Boolean): Boolean =
        hasFullScreen && !isCall && !ownApp && firstPost && handedOff && !locked

    fun granted(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    fun command(context: Context): String = GRANT_COMMAND.format(context.packageName)

    /** Whether the island has the pop-ups right now (so a call must be shown by the island, as nothing else will show it). */
    fun active(context: Context): Boolean = prefs(context).getBoolean(TURNED_OFF_KEY, false) && !popupsOn(context)

    private fun prefs(context: Context) = context.getSharedPreferences("extras", Context.MODE_PRIVATE)
    private fun popupsOn(context: Context): Boolean = Settings.Global.getInt(context.contentResolver, SETTING, 1) != 0

    /** Brings the system's pop-ups in line with [wanted] (see the class note). Safe to call often, from any thread. */
    @Synchronized
    fun sync(context: Context) {
        val app = context.applicationContext
        val prefs = prefs(app)
        val wanted = wanted(prefs.getBoolean(OPTION_KEY, false), prefs.getBoolean("notificationPeek", false),
            com.jake.duolauncher.NotificationFeed.connected, prefs.getBoolean("islandEverywhere", false), IslandRuntime.overlayActive,
            // Home hands new notifications to the island (NotificationFeed.onPeek); until it has started, nothing would show them.
            homeReady = com.jake.duolauncher.NotificationFeed.onPeek != null) && granted(app)
        val turnedOff = prefs.getBoolean(TURNED_OFF_KEY, false)
        val on = popupsOn(app)
        when (next(wanted, on, turnedOff)) {
            Action.TURN_OFF -> if (runCatching { Settings.Global.putInt(app.contentResolver, SETTING, 0) }.getOrDefault(false))
                prefs.edit().putBoolean(TURNED_OFF_KEY, true).apply()
            // Kept marked when Android refuses (the permission was taken back): the next chance to put them back on still knows to.
            Action.TURN_ON -> if (runCatching { Settings.Global.putInt(app.contentResolver, SETTING, 1) }.getOrDefault(false))
                prefs.edit().putBoolean(TURNED_OFF_KEY, false).apply()
            Action.NONE -> if (turnedOff && on) prefs.edit().putBoolean(TURNED_OFF_KEY, false).apply()
        }
    }
}
