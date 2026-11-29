package com.jake.duolauncher.island

import com.jake.duolauncher.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.awaitCancellation

/** Process-wide island state, shared by Home and the everywhere-overlay so the two surfaces can
 * never show two islands with different state. Owned by nobody in particular: whoever renders
 * the island reads this.
 */
internal object IslandRuntime {
    val state = IslandState()
    var overlayActive by mutableStateOf(false)
        private set

    /** Whether the system status bar is showing, approximated: false while the display is landscape (see FullScreenPolicy). */
    /** Where the capsules beside the island are, in screen pixels, as the island last laid them out. The touch window covers the island and
     * these and nothing else (see [touchArea]): one record of what is drawn, not a reserve on each side worked out separately. */
    @Volatile var capsuleRectsPx: List<PxRect> = emptyList()
    var statusBarVisible by mutableStateOf(true)
    /** True while the launcher's Home is the screen in front. With the island on Home only (not everywhere), the overlay shows it just then, so
     * it sits still at the camera instead of moving with Android's animations of the launcher's own window (an unlock, an app closing). */
    var launcherInFront by mutableStateOf(false)
    /** Home hides Android's status bar (the side dock's status column shows instead) and shows the rail, as last set by Home. The overlay
     * draws the Home island too, so it needs to know: no status bar means no icon gaps to snap to, and the rail owns the battery level. */
    var homeStatusHidden by mutableStateOf(false)
    var homeRailShown by mutableStateOf(false)
    /** The package of the app in front, only while the person has chosen apps to hide the island over (the accessibility service reports it
     * then and only then); null otherwise. Nothing else about the app or its window is kept. */
    var foregroundPackage by mutableStateOf<String?>(null)
    /** Step Aside in Its App (Island settings), as the accessibility service last read it: the one who reports [foregroundPackage]. */
    var stepAsideInOwnApp by mutableStateOf(false)
    /** The live updates the island shows now: all of them, less those of the app in front when activities step aside in their own app. */
    val shownUpdates: List<LiveUpdate> get() =
        IslandOwnApp.updates(com.jake.duolauncher.NotificationFeed.liveUpdates, foregroundPackage, stepAsideInOwnApp, launcherInFront)
    /** When the launcher last opened the notification shade (0 if never), so the island does not re-announce a
     * notification the shade has just presented (see [IslandEventArbiter.notificationSurface]). */
    @Volatile var shadeOpenedAtMs = 0L
    /** True while something the person opened on Home has taken it over: Spotlight (the search grown out of the island), a settings sheet,
     *  the control panel, a drag or first run. Set by Home. While Home is in front and taken over, the island steps aside for it (see
     *  [homeCovered] and IslandEventArbiter.overlayYields); it was only the Home window's island that did, so the overlay's (which draws the
     *  Home island when the accessibility service is on) stayed on top of the search with its music pill. */
    var homeTakeover by mutableStateOf(false)
    /** The overlay is showing the island above the status bar (it is the accessibility service's window), so Home need not hide the bar for it. */
    var overlayAboveStatusBar by mutableStateOf(false)
    /** Search over another app has the island's place (search.AssistOverlay): from its opening until it is nearly back in the pill. */
    var searchOverApp by mutableStateOf(false)
    /** Home is in front and taken over (see [homeTakeover]), or search is open over an app: the island yields, so the two are never on
     *  screen together, and a notification does not drop a card under it. */
    val homeCovered: Boolean get() = (launcherInFront && homeTakeover) || searchOverApp

    /** The everywhere island is off screen over an app the person chose to hide it over (HideOverApps), as the overlay last decided. */
    @Volatile var hiddenOverApp = false

    /** The camera is on a side edge (the phone turned sideways), as the island last measured: notifications then go to [landscapeCard]. */
    var cameraOnSide by mutableStateOf(false)
    /** The notification card at the top of a sideways screen (see LandscapeNotice), and a key bumped by each new one so its timer restarts. */
    var landscapeCard by mutableStateOf<PeekNotification?>(null)
        private set
    var landscapeCardKey by mutableIntStateOf(0)
        private set
    fun showLandscapeCard(peek: PeekNotification) { landscapeCard = peek; landscapeCardKey++ }
    fun dismissLandscapeCard() { landscapeCard = null }

    fun updateOverlay(active: Boolean) {
        overlayActive = active
        if (!active) { state.collapse(); state.dismissFlash(); overlayAboveStatusBar = false }
    }
}

/** When to get out of the way of an app that has taken the whole screen (a full-screen video, a game). The island cannot see other
 * apps' windows, but it can see whether the status bar is showing: an app that goes full screen hides it. The island waits a
 * moment after the bar disappears before hiding, so a bar that is only briefly away (an app swapping screens, the keyboard
 * opening, a swipe that reveals it) does not make it flicker, and comes back at once when the bar returns.
 */
internal object FullScreenPolicy {
    const val HIDE_AFTER_MS = 500L

    /** True once the status bar has been gone for [HIDE_AFTER_MS]; false whenever it is showing. */
    fun shouldHide(statusBarVisible: Boolean, goneForMs: Long): Boolean = !statusBarVisible && goneForMs >= HIDE_AFTER_MS

    /** Out of the way of a full-screen app, except for what cannot wait: a call, or a timer ringing. Everything else (music, a Live
     * Update, notifications) stays away until the app leaves full screen; before, a call or a ringing timer vanished with the rest. */
    fun hidden(fullScreen: Boolean, callActive: Boolean, timerRinging: Boolean): Boolean = fullScreen && !callActive && !timerRinging
}

/** Pure gate for the everywhere-overlay: enabled, permission held, screen awake, and keyguard
 * unlocked. The overlay never draws on the lock screen or while the display is off.
 */
internal object OverlayPolicy {
    /** Window flags for the island overlay.
     *
     * FLAG_LAYOUT_IN_SCREEN and FLAG_LAYOUT_NO_LIMITS are what make the window's x and y absolute screen pixels. Without
     * them the window's parent frame starts below the status bar, so the island (positioned from Display.getCutout, which is in
     * screen pixels) landed a status-bar height below the camera. It stays NOT_FOCUSABLE and NOT_TOUCH_MODAL so touches
     * outside the island's own bounds pass through, and is never FLAG_FULLSCREEN or touchable beyond its size.
     * WATCH_OUTSIDE_TOUCH tells the window (without a position) that a touch landed elsewhere, so an expanded island can
     * tuck itself away when the user taps outside it.
     */
    const val WINDOW_FLAGS: Int = android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
        android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
        android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
        android.view.WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH

    fun shouldShow(islandEverywhere: Boolean, canDrawOverlays: Boolean, keyguardLocked: Boolean,
        interactive: Boolean): Boolean = islandEverywhere && canDrawOverlays && !keyguardLocked && interactive

    /** As [shouldShow], and also on Home alone when the island is on but not everywhere: the overlay then draws the Home island too. */
    fun shouldShow(islandEverywhere: Boolean, homeIsland: Boolean, launcherInFront: Boolean, canDrawOverlays: Boolean, keyguardLocked: Boolean,
        interactive: Boolean): Boolean = (islandEverywhere || (homeIsland && launcherInFront)) && canDrawOverlays && !keyguardLocked && interactive
}

/** Battery state for the overlay window, read from the sticky broadcast; the overlay has no
 * activity lifecycle, so it observes this directly instead of a DeviceStatusMonitor.
 */
@Composable
internal fun rememberBatteryStatus(): DeviceStatus {
    val context = LocalContext.current
    val status by produceState(DeviceStatus()) {
        fun read(intent: Intent): DeviceStatus {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val charge = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            return DeviceStatus(
                battery = if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else null,
                charging = charge == BatteryManager.BATTERY_STATUS_CHARGING || charge == BatteryManager.BATTERY_STATUS_FULL)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_BATTERY_CHANGED) value = read(intent)
            }
        }
        val sticky = ContextCompat.registerReceiver(context, receiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        if (sticky != null) value = read(sticky)
        try { awaitCancellation() } finally { runCatching { context.unregisterReceiver(receiver) } }
    }
    return status
}

/** Hiding the island over chosen apps (Island settings): which apps' windows count as "the app in front". */
internal object HideOverApps {
    /** Windows that open over an app without replacing it (the shade, a keyboard) leave the app in front as it was. */
    fun ignored(packageName: String, keyboardPackage: String?): Boolean =
        packageName == "com.android.systemui" || packageName == keyboardPackage || packageName == "android"

    /** Whether the island stays off screen now: over a chosen app, never on Home. */
    fun hidden(on: Boolean, chosen: Set<String>, foreground: String?, launcherInFront: Boolean): Boolean =
        on && !launcherInFront && foreground != null && foreground in chosen
}

/** An activity steps off the pill while its own app is in front (Island settings, Step Aside in Its App), as iOS does. */
internal object IslandOwnApp {
    /** [kinds] less those whose app ([packageOf]) is [foreground]; all of them when the setting is off or Home is in front. */
    fun visible(kinds: List<LiveKind>, packageOf: (LiveKind) -> String?, foreground: String?, on: Boolean, launcherInFront: Boolean): List<LiveKind> =
        if (!on || launcherInFront || foreground == null) kinds else kinds.filter { packageOf(it) != foreground }

    /** [all] less the updates of the app in [foreground]: directions while the map is open, a ride while its app is. Each update is judged
     *  by its own app, so another app's update still shows; all of them when the setting is off or Home is in front. */
    fun updates(all: List<LiveUpdate>, foreground: String?, on: Boolean, launcherInFront: Boolean): List<LiveUpdate> =
        if (!on || launcherInFront || foreground == null) all else all.filter { it.packageName != foreground }

    const val PREF = "islandHideInOwnApp"
    /** On unless turned off. It was off unless turned on until 0.141, and every save wrote it, so it is turned on once for those who have it. */
    fun migrate(context: android.content.Context) {
        val prefs = context.getSharedPreferences("extras", android.content.Context.MODE_PRIVATE)
        if (prefs.getBoolean("islandOwnAppOnByDefault", false)) return
        prefs.edit().putBoolean(PREF, true).putBoolean("islandOwnAppOnByDefault", true).apply()
    }
}
