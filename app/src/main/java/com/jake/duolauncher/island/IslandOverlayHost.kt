package com.jake.duolauncher.island

import com.jake.duolauncher.*
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.jake.duolauncher.appearance.PageGlass
import com.jake.duolauncher.appearance.SharedWallpaperBackdrop
import com.jake.duolauncher.appearance.SharedWallpaperRuntime
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** The everywhere-overlay: the island above other apps. Hosted by [IslandOverlayService] (a plain application overlay, which
 * Android layers beneath the status bar) or by [SystemShadeAccessibilityService] (an accessibility overlay, which sits above the
 * status bar and so can be seen and tapped there).
 *
 * With the camera on top the island is drawn by two windows. The drawing window is a fixed size, big enough for the open
 * island, and is NOT_TOUCHABLE: it never resizes while the island animates, because a window that changes size shows its old,
 * smaller picture anchored at the new window's corner until the new one arrives (the island opened from the wrong corner and
 * collapsed through the wrong place). A second, transparent window follows the island's current bounds and takes the touches;
 * it draws nothing, so resizing it every frame is invisible, and it forwards touches to the drawing window's view. Touches
 * anywhere else, inside the big drawing window or not, pass straight through to the app below. With the camera on a side edge
 * (phone turned sideways) a single window sized to the island is used instead.
 *
 * Touch safety stays the design constraint: nothing here is focusable or full-screen, and nothing draws on the lock screen or
 * while the display is off (both windows shrink to 1x1 and stop taking touches).
 */
internal class IslandOverlayHost(
    private val context: Context,
    private val windowType: Int,
    /** True for the accessibility overlay, which needs no "display over other apps" permission. */
    private val needsOverlayPermission: Boolean,
    /** Called when the window manager refuses the window, so the owner can stop. */
    private val onRefused: () -> Unit,
) : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    private val savedStateController = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry
    override val viewModelStore: ViewModelStore = ViewModelStore()

    private var windowManager: WindowManager? = null
    private var composeView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var touchView: TouchProxy? = null
    private var touchParams: WindowManager.LayoutParams? = null
    private var started = false
    private var hud: IslandDebugHud? = null
    private var hudEnvironment: IslandEnvironment? = null
    private var hiddenForFullScreen = false
    /** Fades the island (and its notification card) out while the phone is being turned, so it is not in the picture Android spins. */
    private val turn = IslandTurnWatcher(context) { hidden ->
        listOfNotNull(composeView, noticeView).forEach { v ->
            v.animate().cancel()
            v.animate().alpha(if (hidden) 0f else 1f).setDuration(if (hidden) 50L else 160L).start()
        }
    }

    // What the island last asked for, and whether it may be shown at all.
    private var shown = true
    /** Not shown only because it has stepped aside for something opened on Home (search, a sheet): it is coming back in a moment. */
    private var steppedAside = false
    private var lastFrame: IslandFrame? = null
    private var lastWindow: PxRect? = null

    val isShowing: Boolean get() = composeView != null

    fun start() {
        IslandThemes.init(context)
        if (started) return
        started = true
        windowManager = context.getSystemService(WindowManager::class.java)
        savedStateController.performRestore(null)
        addWindow()
        turn.start()
    }

    /** Opens the launcher on [destination] (search, feed or customize) and closes the island. */
    private fun openUno(destination: String) {
        IslandRuntime.state.collapse()
        runCatching {
            context.startActivity(Intent(context, MainActivity::class.java).putExtra("duo_destination", destination)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
    }

    /**
     * The island's Search: search itself, as Home's island opens it. Over Home it is Home's search (a request to the surface, no activity in
     * between); over an app, search over that app. It used to open Home's App Library search from here, unlike Home's own island.
     */
    private fun openSearch() {
        IslandRuntime.state.collapse()
        when {
            IslandRuntime.launcherInFront -> IslandRuntime.state.surface.on(SurfaceGesture.OpenSearch)
            com.jake.duolauncher.search.AssistOverlay.canShow(context) -> com.jake.duolauncher.search.AssistOverlay.show(context, null)
            else -> openUno("spotlight")
        }
    }

    private fun collapseIfOpen() { if (IslandRuntime.state.expanded) IslandRuntime.state.collapse() }

    private fun addWindow() {
        val manager = windowManager ?: return
        // A tap anywhere outside the island, in another window, collapses it (ACTION_OUTSIDE is delivered because the
        // window asks to watch outside touches; it carries no position, so nothing about the other window leaks).
        val view = ComposeView(context)
        view.setOnTouchListener { _, ev ->
            if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) collapseIfOpen()
            false
        }
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
        view.setViewTreeViewModelStoreOwner(this)
        // Untouchable from the first moment. Until the island has composed and said where it is, this window wraps content as big as the whole
        // screen; added touchable (as it was) it took every touch on the screen for as long as the island took to start, which on a cold start
        // is seconds, and blocked whatever app was in front. The layout below keeps it untouchable; the small touch window takes the island's touches.
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            OverlayPolicy.WINDOW_FLAGS and outsideFlag.inv() or untouchable,
            PixelFormat.TRANSLUCENT).apply {
            // The island belongs to the camera, not to the screen: when the phone is turned it should stay where it is and not swing
            // round with the picture. Where Android turns the screen seamlessly (Home asks for that, see MainActivity), a window that
            // asks the same is carried across in place; otherwise it is faded out and back in.
            rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_SEAMLESS
            // Starts at the top centre, where the island nearly always belongs, rather than at the screen's top-left corner (a
            // flash on every start). Not parked off-screen: a window that is fully off-screen is not drawn, so the island never
            // composed and never reported where it should go.
            // At the top-left corner, where the island's window always is (it spans the screen's width from there), so it never moves. It
            // used to start at the top centre and then move into place, and Android animates a window's move: the island flew in from the middle
            // of the screen each time the launcher started or the phone woke.
            gravity = Gravity.TOP or Gravity.START
            x = 0; y = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            noMoveAnimation()
        }
        try {
            manager.addView(view, params)
        } catch (e: Exception) {
            // Permission missing or the window manager refuses overlays: never keep a dead window.
            started = false
            onRefused(); return
        }
        composeView = view
        layoutParams = params
        IslandRuntime.updateOverlay(true)

        // Overlay windows receive neither status-bar nor cutout insets reliably, so the
        // island's environment is built from the display itself: real metrics for the size,
        // Display.getCutout for the camera, and the system status-bar height for the fallback.
        // The display is read again each time, not once: turning the phone sideways swaps its width and height, and
        // the camera moves to a side edge, so a size captured at start would leave the island where it was.
        fun realMetrics() = android.util.DisplayMetrics().also {
            @Suppress("DEPRECATION")
            manager.defaultDisplay.getRealMetrics(it)
        }
        val statusBarPx = runCatching {
            context.resources.getDimensionPixelSize(context.resources.getIdentifier("status_bar_height", "dimen", "android"))
        }.getOrDefault(0)
        // Debuggable builds only: a "debugCutout" = "left,top,right,bottom" pixel string in the appearance preferences stands in
        // for the camera, so an emulator without a realistic cutout can be given one (a Pixel's centred punch hole). Release
        // builds are not debuggable, so this never applies to them.
        fun debugCutout(): PxRect? {
            if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) return null
            val raw = context.getSharedPreferences("appearance", Context.MODE_PRIVATE).getString("debugCutout", null) ?: return null
            val v = raw.split(',').mapNotNull { it.trim().toFloatOrNull() }
            return if (v.size == 4) PxRect(v[0], v[1], v[2], v[3]) else null
        }
        fun buildEnvironment(): IslandEnvironment {
            val m = realMetrics()
            return IslandEnvironment(
                cutout = debugCutout() ?: readDisplayCutout(context.getSystemService(android.hardware.display.DisplayManager::class.java).getDisplay(android.view.Display.DEFAULT_DISPLAY), m.widthPixels.toFloat(), m.heightPixels.toFloat()),
                screenWidth = m.widthPixels.toFloat(),
                statusBarHeight = statusBarPx.toFloat(),
                dockWidthPx = 0f,
                screenHeight = m.heightPixels.toFloat())
        }

        var environment by androidx.compose.runtime.mutableStateOf(buildEnvironment())
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        val power = context.getSystemService(PowerManager::class.java)
        view.setContent {
            val configuration = androidx.compose.ui.platform.LocalConfiguration.current
            androidx.compose.runtime.LaunchedEffect(configuration) {
                environment = buildEnvironment()
                // The island is the camera's cover, so it stays on it however the phone is turned. It used to hide in landscape, which an
                // overlay took for a video or a game (it cannot see the status bar: an accessibility overlay is given no system-bar insets),
                // and the camera then showed bare beside a sideways Home.
                IslandRuntime.statusBarVisible = true
            }
            // Whether the overlay may show at all (enabled, allowed, unlocked, awake), polled; and whether it shows everywhere or on Home alone.
            var allowed by androidx.compose.runtime.remember { mutableStateOf(true) }
            var everywhere by androidx.compose.runtime.remember { mutableStateOf(true) }
            val visible = allowed && (everywhere || IslandRuntime.launcherInFront)
            // Turned sideways, a notification is a card at the top of the screen (LandscapeNotice): over another app it needs a window of its
            // own, since this one is the island's size. Home draws its own while it is in front. Removed a moment after the card goes, so it
            // can slide away first.
            val wantNotice = IslandRuntime.landscapeCard != null && !IslandRuntime.launcherInFront && visible
            androidx.compose.runtime.LaunchedEffect(wantNotice) {
                if (wantNotice) showNoticeWindow(statusBarPx) else { kotlinx.coroutines.delay(320); hideNoticeWindow() }
            }
            // While the island may show over apps, its events run, even while it is hidden for a full-screen app.
            HoldIslandEvents("overlay", visible)
            var islandWideMode by androidx.compose.runtime.remember { mutableStateOf(readIslandWideMode(context)) }
            var cameraOnly by androidx.compose.runtime.remember { mutableStateOf(readIslandCameraOnly(context)) }
            var resumeWindowMs by androidx.compose.runtime.remember { androidx.compose.runtime.mutableLongStateOf(IslandPlayback.resumeWindowMs(context.getSharedPreferences("extras", Context.MODE_PRIVATE).getInt("mediaResumeMinutes", 2))) }
            var islandScale by androidx.compose.runtime.remember {
                androidx.compose.runtime.mutableFloatStateOf(context.getSharedPreferences("appearance", Context.MODE_PRIVATE).lenientFloat("islandHeight", 0f).coerceIn(0f, 1f))
            }
            // Out of the way of a full-screen app (see FullScreenPolicy): hidden once the status bar has been gone half a second.
            var fullScreen by androidx.compose.runtime.remember { mutableStateOf(false) }
            val barVisible = IslandRuntime.statusBarVisible
            LaunchedEffect(barVisible) {
                if (barVisible) fullScreen = false else { delay(FullScreenPolicy.HIDE_AFTER_MS); fullScreen = FullScreenPolicy.shouldHide(false, FullScreenPolicy.HIDE_AFTER_MS) }
            }
            // Over an app the person chose to hide it over (Island settings), the island goes; its events keep running (held above).
            var hideOverOn by androidx.compose.runtime.remember { mutableStateOf(false) }
            var hideOver by androidx.compose.runtime.remember { mutableStateOf(emptySet<String>()) }
            val hiddenOverApp = HideOverApps.hidden(hideOverOn, hideOver, IslandRuntime.foregroundPackage, IslandRuntime.launcherInFront)
            val fullScreenHidden = FullScreenPolicy.hidden(fullScreen, NotificationFeed.ongoingCall != null, IslandTools.ringing)
            // Home taken over by something the person opened (search, a settings sheet, the control panel, a drag): this window draws the Home
            // island above the launcher's, so it steps aside as Home's own island does, fading, and comes back after. Only a ringing timer stays.
            val yielded = IslandEventArbiter.overlayYields(IslandRuntime.homeCovered, IslandTools.ringing)
            LaunchedEffect(visible, fullScreenHidden, hiddenOverApp, yielded) {
                val show = visible && !fullScreenHidden && !hiddenOverApp && !yielded
                hiddenForFullScreen = fullScreenHidden
                IslandRuntime.hiddenOverApp = hiddenOverApp
                // Stepping aside, the window waits for the fade below before it shrinks away, so the island fades rather than vanishing.
                if (!show && yielded && shown) delay(YIELD_FADE_MS + 20L)
                steppedAside = !show && yielded && visible && !fullScreenHidden && !hiddenOverApp
                if (shown != show) { shown = show; applyLayout() } else updateHud()
                // An accessibility overlay draws above the status bar (an app overlay draws beneath it): Home then need not hide the bar
                // for the island, which made Home redraw behind it as the bar went and came back.
                IslandRuntime.overlayAboveStatusBar = show && !needsOverlayPermission
            }
            LaunchedEffect(Unit) {
                while (true) {
                    val enabled = context.getSharedPreferences("extras", Context.MODE_PRIVATE).getBoolean("islandEverywhere", false)
                    val homeIsland = context.getSharedPreferences("appearance", Context.MODE_PRIVATE).getBoolean("island", true) &&
                        context.getSharedPreferences("extras", Context.MODE_PRIVATE).getBoolean("homeIslandOverlay", false)
                    everywhere = enabled
                    allowed = OverlayPolicy.shouldShow(enabled, homeIsland, launcherInFront = true, (!needsOverlayPermission || Settings.canDrawOverlays(context)),
                        keyguard.isKeyguardLocked, power.isInteractive)
                    islandWideMode = readIslandWideMode(context)
                    cameraOnly = readIslandCameraOnly(context)
                    context.getSharedPreferences("extras", Context.MODE_PRIVATE).let {
                        hideOverOn = it.getBoolean("islandHideOverOn", false)
                        hideOver = IslandLinks.parse(it.getString("islandHideOver", null))
                    }
                    resumeWindowMs = IslandPlayback.resumeWindowMs(context.getSharedPreferences("extras", Context.MODE_PRIVATE).getInt("mediaResumeMinutes", 2))
                    islandScale = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
                        .lenientFloat("islandHeight", 0f).coerceIn(0f, 1f)
                    // The debug HUD (debug builds only) follows its switch while the overlay runs.
                    if (IslandDebugHud.enabled(context)) {
                        if (hud == null) hud = IslandDebugHud(context, windowType).also { it.start() }
                        hudEnvironment = environment; updateHud()
                    } else { hud?.stop(); hud = null }
                    delay(2_000L)
                }
            }
            if (visible && !fullScreenHidden) androidx.compose.animation.AnimatedVisibility(!yielded,
                enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(200, delayMillis = 60)),
                exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(YIELD_FADE_MS.toInt()))) {
                // Over Home, the open island's glass bends Home's wallpaper, from the picture Home already keeps; over other apps there is none, and it stays black.
                // Only once the picture is ready: a glass body with nothing behind it would be see-through.
                val shared = SharedWallpaperRuntime.current
                val overlayGlass = if (IslandRuntime.launcherInFront && shared?.image != null)
                    remember(shared, SharedWallpaperRuntime.settings) { PageGlass(SharedWallpaperBackdrop(shared, followDrift = { IslandRuntime.state.expanded || IslandRuntime.state.peeked }), androidx.compose.ui.graphics.Color.Black, SharedWallpaperRuntime.settings) } else null
                DynamicIsland(
                    state = IslandRuntime.state,
                    glass = overlayGlass,
                    deviceStatus = rememberBatteryStatus(),
                    feedHeadline = null,
                    sizeScale = islandScale,
                    // The resting island is always the iPhone-width pill (IslandGeometry.REST_WIDTH_MM), on Home and over other apps, on either
                    // layout. Bugfix (0.104.1): over other apps, and on the iOS layout, this window used to shrink the idle island to a ring
                    // round the camera (about 7 mm on a Pixel 10a), and the 13.5 mm width applies only to the pill, so it never showed. Once
                    // 0.104 made this window draw the Home island whenever the accessibility service is on, the ring showed on Home as well.
                    // ...unless the person chose to have it rest at the camera alone, when it is the ring and grows out of it as needed.
                    alwaysWide = !cameraOnly,
                    // On Home this window draws the Home island, so it follows Home's status bar and rail; over apps both are the system's.
                    statusBarShown = !(IslandRuntime.launcherInFront && IslandRuntime.homeStatusHidden),
                    statusRailShown = IslandRuntime.launcherInFront && IslandRuntime.homeRailShown,
                    wideFactor = islandWideMode.wideFactor,
                    belowStatusBar = needsOverlayPermission,
                    resumeWindowMs = resumeWindowMs,
                    dockWidthPx = 0f,
                    environmentOverride = environment,
                    anchoredToWindow = true,
                    showActions = true,
                    onFrameChanged = { frame, window ->
                        lastFrame = frame; lastWindow = window
                        applyLayout()
                    },
                    // The island here cannot take typing (it is never focused), so its buttons open Uno on the right screen instead.
                    onSearch = ::openSearch,
                    onOpenFeed = { openUno("feed") },
                    onCustomize = { openUno("customize") },
                )
            }
        }
    }

    private val outsideFlag = WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
    private val untouchable = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE

    /** Brings both windows to what the island last asked for. Each is only updated if something about it changed. */
    private fun updateHud() {
        val h = hud ?: return
        val frame = lastFrame; val win = lastWindow; val env = hudEnvironment
        val touch = touchParams
        fun box(w: Int, hgt: Int, x: Int, y: Int) = "${w}x$hgt @$x,$y"
        h.update(HudSnapshot(
            env?.screenWidth?.toInt() ?: 0, env?.screenHeight?.toInt() ?: 0,
            env?.cutout?.let { "${it.left.toInt()},${it.top.toInt()}-${it.right.toInt()},${it.bottom.toInt()}" } ?: "none",
            frame?.let { box(it.width.toInt(), it.height.toInt(), it.left.toInt(), it.top.toInt()) } ?: "-",
            win?.let { box(it.width.toInt(), it.height.toInt(), it.left.toInt(), it.top.toInt()) } ?: layoutParams?.let { box(it.width, it.height, it.x, it.y) } ?: "-",
            touch?.let { box(it.width, it.height, it.x, it.y) } ?: "-",
            IslandRuntime.state.expanded, IslandRuntime.statusBarVisible, hiddenForFullScreen, shown,
            NotificationFeed.liveUpdates.size + (if (NotificationFeed.nowPlaying != null) 1 else 0), IslandRuntime.state.queuedFlashCount,
            ""))
    }

    private fun applyLayout() {
        updateHud()
        val manager = windowManager ?: return
        val view = composeView ?: return
        val params = layoutParams ?: return
        val frame = lastFrame
        val window = lastWindow
        when {
            // Stepped aside for search or a sheet on Home: the faded-out window keeps its size and place, and the touch window stops taking
            // touches where it is. Shrinking both to 1x1 and growing them back resized two windows as search opened and again as it closed;
            // each resize stalled the process's main thread for 10 to 20 ms (on a Pixel 10a), dropping frames of search's own animation in Home.
            !shown && steppedAside && frame != null && window != null -> disarmTouchWindow(manager)
            !shown -> {
                setLayout(manager, view, params, flags = OverlayPolicy.WINDOW_FLAGS and outsideFlag.inv() or untouchable,
                    width = 1, height = 1, gravity = Gravity.TOP or Gravity.START, x = 0, y = 0)
                hideTouchWindow(manager)
            }
            frame != null && window != null -> {
                // Camera on top: a fixed-size drawing window, and a small touch window that follows the island.
                setLayout(manager, view, params, flags = OverlayPolicy.WINDOW_FLAGS and outsideFlag.inv() or untouchable,
                    width = window.width.roundToInt(), height = window.height.roundToInt(),
                    gravity = Gravity.TOP or Gravity.START, x = window.left.roundToInt(), y = window.top.roundToInt())
                val pad = 6f * context.resources.displayMetrics.density
                val touch = touchArea(frame, IslandRuntime.capsuleRectsPx, pad)
                showTouchWindow(manager, left = touch.left.roundToInt(), top = touch.top.roundToInt(),
                    width = touch.width.roundToInt(), height = touch.height.roundToInt())
            }
            frame != null -> {
                // Camera on a side edge: one window sized to the island, as the island moves it.
                setLayout(manager, view, params, flags = OverlayPolicy.WINDOW_FLAGS,
                    width = WindowManager.LayoutParams.WRAP_CONTENT, height = WindowManager.LayoutParams.WRAP_CONTENT,
                    gravity = Gravity.TOP or Gravity.START, x = frame.left.roundToInt(), y = frame.top.roundToInt())
                hideTouchWindow(manager)
            }
        }
    }

    private fun setLayout(manager: WindowManager, view: View, params: WindowManager.LayoutParams, flags: Int, width: Int,
        height: Int, gravity: Int, x: Int, y: Int) {
        if (params.flags == flags && params.width == width && params.height == height && params.gravity == gravity &&
            params.x == x && params.y == y) return
        params.flags = flags; params.width = width; params.height = height; params.gravity = gravity; params.x = x; params.y = y
        runCatching { manager.updateViewLayout(view, params) }
    }

    private fun showTouchWindow(manager: WindowManager, left: Int, top: Int, width: Int, height: Int) {
        val existing = touchView
        val flags = OverlayPolicy.WINDOW_FLAGS
        if (existing == null) {
            val v = TouchProxy(context, forward = ::forwardTouch, onOutside = ::collapseIfOpen)
            val p = WindowManager.LayoutParams(width, height, windowType, flags, PixelFormat.TRANSLUCENT).apply {
                gravity = Gravity.TOP or Gravity.START
                x = left; y = top
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_SEAMLESS
                // The touch window follows the island; an animated move would leave it behind the island for a moment, taking taps in the wrong place.
                noMoveAnimation()
            }
            if (runCatching { manager.addView(v, p) }.isSuccess) { touchView = v; touchParams = p }
        } else {
            val p = touchParams ?: return
            setLayout(manager, existing, p, flags, width, height, Gravity.TOP or Gravity.START, left, top)
        }
    }

    /** Takes the touch window out of the way: 1x1 and untouchable, so it can never catch anything. */
    private fun hideTouchWindow(manager: WindowManager) {
        val v = touchView ?: return
        val p = touchParams ?: return
        setLayout(manager, v, p, OverlayPolicy.WINDOW_FLAGS and outsideFlag.inv() or untouchable, 1, 1,
            Gravity.TOP or Gravity.START, 0, 0)
    }

    /** Makes the touch window untouchable where it is, without resizing it (see [applyLayout]). */
    private fun disarmTouchWindow(manager: WindowManager) {
        val v = touchView ?: return
        val p = touchParams ?: return
        setLayout(manager, v, p, OverlayPolicy.WINDOW_FLAGS and outsideFlag.inv() or untouchable, p.width, p.height, p.gravity, p.x, p.y)
    }

    /** Passes a touch the touch window received to the drawing window's view, shifted into that view's coordinates. */
    private fun forwardTouch(event: MotionEvent) {
        val draw = composeView ?: return
        val pd = layoutParams ?: return
        val pt = touchParams ?: return
        val copy = MotionEvent.obtain(event)
        copy.offsetLocation((pt.x - pd.x).toFloat(), (pt.y - pd.y).toFloat())
        draw.dispatchTouchEvent(copy)
        copy.recycle()
    }

    private var noticeView: ComposeView? = null

    /** The window for the sideways notification card: as big as the card, at the top centre just under the status bar, touchable only there. */
    private fun showNoticeWindow(statusBarPx: Int) {
        if (noticeView != null) return
        val manager = windowManager ?: return
        val view = ComposeView(context)
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
        view.setViewTreeViewModelStoreOwner(this)
        view.setContent { LandscapeNoticeLayer(onOpen = { sendTapAction(context, it.open) }) }
        val params = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            windowType, OverlayPolicy.WINDOW_FLAGS, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0; y = statusBarPx
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        if (runCatching { manager.addView(view, params) }.isSuccess) noticeView = view
    }

    private fun hideNoticeWindow() {
        val view = noticeView ?: return
        noticeView = null
        runCatching { windowManager?.removeView(view) }
    }

    fun stop() {
        turn.stop()
        hideNoticeWindow()
        started = false
        hud?.stop(); hud = null
        val view = composeView
        composeView = null
        layoutParams = null
        val touch = touchView
        touchView = null
        touchParams = null
        lastFrame = null; lastWindow = null
        if (touch != null) runCatching { windowManager?.removeView(touch) }
        if (view != null) runCatching { windowManager?.removeView(view) }
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
        IslandRuntime.updateOverlay(false)
    }
}

/** A transparent window that only takes touches and hands them on. It draws nothing, so resizing it is invisible. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
private class TouchProxy(context: Context, private val forward: (MotionEvent) -> Unit, private val onOutside: () -> Unit) :
    View(context) {
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) { onOutside(); return false }
        return super.dispatchTouchEvent(event)
    }
    override fun onTouchEvent(event: MotionEvent): Boolean { forward(event); return true }

    // Turned sideways the island sits on a side edge, where a swipe inward is the system's Back gesture; over the island the swipe pulls the
    // island out instead (the island is at most the pill's 16 mm along the edge there, well inside the 200 dp Android allows per edge).
    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        systemGestureExclusionRects = if (IslandRuntime.cameraOnSide) listOf(android.graphics.Rect(0, 0, right - left, bottom - top)) else emptyList()
    }
}

/** Reads the island-wide choice the way [ExtrasStore] does: the new int pref, falling back to the old boolean. */
private fun readIslandWideMode(context: Context): IslandWideMode {
    val prefs = context.getSharedPreferences("extras", Context.MODE_PRIVATE)
    return IslandWideMode.read(
        prefs.getInt("islandWideMode", 0).takeIf { prefs.contains("islandWideMode") },
        prefs.getBoolean("islandWide", false))
}

private fun readIslandCameraOnly(context: Context): Boolean =
    context.getSharedPreferences("extras", Context.MODE_PRIVATE).getBoolean(com.jake.duolauncher.ISLAND_CAMERA_ONLY, false)

/** Asks Android not to animate this window's moves (it slides a window that changes position, unless told not to). Android 14 and later; earlier
 * the window keeps its fixed corner, which is what stops the island's own window from flying in. */
private fun WindowManager.LayoutParams.noMoveAnimation() {
    if (android.os.Build.VERSION.SDK_INT >= 34) setCanPlayMoveAnimation(false)
}

/** How long the overlay island takes to fade when it steps aside for what has taken Home over (as Home's own island does). */
private const val YIELD_FADE_MS = 160L
