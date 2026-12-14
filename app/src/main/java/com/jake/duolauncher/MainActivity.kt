package com.jake.duolauncher

import com.jake.duolauncher.island.*
import com.jake.duolauncher.feed.*
import com.jake.duolauncher.appearance.*
import com.jake.duolauncher.folders.*

import com.jake.duolauncher.widgets.*

import android.app.role.RoleManager
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.LauncherApps
import android.net.Uri
import android.os.Bundle
import android.os.UserManager
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.viewModels
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.activity.result.contract.ActivityResultContracts
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter

class MainActivity : ComponentActivity() {
    private val model: LauncherModel by lazy { LauncherModels.of(application) }
    private lateinit var widgets: WidgetController
    internal lateinit var backups: BackupController
        private set
    internal lateinit var backgrounds: LauncherBackgroundController
        private set
    private val homeRequests = mutableIntStateOf(0)
    private val searchRequests = mutableIntStateOf(0)
    /** Opens Spotlight itself (not just Home with a search field focused): the island's assistant card uses it. */
    private val spotlightRequests = mutableIntStateOf(0)
    /** What was on the screen when Uno Lab, as the system assistant, handed a question over. Only good for that one search. */
    private val assistText = mutableStateOf<String?>(null)
    /** Device tests: a query to open search with, and whether to press Ask Qwen on it. */
    private val testQuery = mutableStateOf<String?>(null)
    private val testAsk = mutableStateOf(false)
    /** The island's feed button over other apps (and anything else) asked for My feed. */
    private val feedRequests = mutableIntStateOf(0)
    private val feedSetupRequests = mutableIntStateOf(0)
    private val customizeRequests = mutableIntStateOf(0)
    /** Uno Keyboard's settings button asks for its own page of the Customize sheet. */
    private val keyboardSettingsRequests = mutableIntStateOf(0)
    private val defaultHome = mutableStateOf(false)
    private val showFirstRun = mutableStateOf(false)
    private val showWhatsNew = mutableStateOf(false)
    private lateinit var setupExperience: SetupExperience
    private lateinit var status: DeviceStatusMonitor
    private lateinit var appearance: AppearanceStore
    internal lateinit var feeds: FeedStore
        private set
    internal val island get() = IslandRuntime.state
    internal val extrasStore by lazy { ExtrasStore(applicationContext) }
    private val notificationAccess = mutableStateOf(false)
    /** True when notification access was on and is now off: an update (or a restricted-settings reset) takes it away silently, and the island then loses titles and artwork without a word. */
    private val accessLost = mutableStateOf(false)
    private val contactsPermission = activityResultRegistry.register("duo.extras.contacts", this,
        ActivityResultContracts.RequestPermission()) { granted -> if (!granted) extrasStore.setContactSearch(false) }
    private val bluetoothPermission = activityResultRegistry.register("duo.extras.bluetooth", this,
        ActivityResultContracts.RequestPermission()) { granted -> if (!granted) extrasStore.setBluetoothAlerts(false) }
    private val anyPermission = activityResultRegistry.register("duo.extras.permission", this, ActivityResultContracts.RequestPermission()) { }
    private val extrasActions by lazy {
        ExtrasActions(extrasStore,
            requestContacts = { contactsPermission.launch(android.Manifest.permission.READ_CONTACTS) },
            hasContactsPermission = { checkSelfPermission(android.Manifest.permission.READ_CONTACTS) == android.content.pm.PackageManager.PERMISSION_GRANTED },
            requestBluetooth = { bluetoothPermission.launch(android.Manifest.permission.BLUETOOTH_CONNECT) },
            hasBluetoothPermission = { checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) == android.content.pm.PackageManager.PERMISSION_GRANTED },
            openNotificationAccess = { startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
            hasNotificationAccess = { notificationAccess.value },
            toggleFocus = ::toggleFocus, islandWidget = islandWidget,
            requestPermission = { anyPermission.launch(it) },
            hasPermission = { checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED },
            openUsageAccess = { runCatching { startActivity(Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)) } })
    }
    // Registered when the activity is created: a result launcher cannot be registered once the activity has started.
    private val islandWidget = IslandWidgetController(this)
    private fun toggleFocus() {
        val next = !extrasStore.state.focusOn
        extrasStore.setFocusOn(next)
        FocusMode.applyRinger(this, next, extrasStore.state.focusVibrate)
        island.showEvent(IslandEvent(if (next) "Focus on" else "Focus off", IslandSymbol.FOCUS))
    }
    /**
     * Focus with Do Not Disturb: Focus follows the phone's Do Not Disturb (and its schedules and modes). Focus only changes Home, so this is
     * checked when Home comes to the front and on each change while it is there. The island already flashes Do Not Disturb, so no second
     * "Focus" flash is shown, and the ringer is left to Do Not Disturb.
     */
    private fun syncFocusWithDnd() {
        if (!extrasStore.state.focusWithDnd) return
        val filter = getSystemService(android.app.NotificationManager::class.java)?.currentInterruptionFilter ?: return
        val on = FocusMode.dndOn(filter)
        if (on != extrasStore.state.focusOn) extrasStore.setFocusOn(on)
    }
    private val dndReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { syncFocusWithDnd() }
    }
    internal lateinit var updates: UpdateStore
        private set
    /** Uno Lab's updates: Lab has no network permission, so the launcher fetches them for it. */
    internal lateinit var labUpdates: UpdateStore
        private set
    /** Counted up when Uno Lab's own Update button sends the person here: settings open on the page with the updates. */
    private val labUpdateRequests = mutableIntStateOf(0)
    private var appearanceLocationGeneration = 0
    private var appearancePermissionGeneration = -1
    private var appearanceLocationCancellation: CancellationSignal? = null
    private var timeReceiverRegistered = false
    private val timeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { appearance.refresh(systemDark()) }
    }
    private val locationPermission = activityResultRegistry.register("duo.appearance.location", this,
        ActivityResultContracts.RequestMultiplePermissions(), permissionResult@{ grants ->
        if (appearancePermissionGeneration != appearanceLocationGeneration || isDestroyed) return@permissionResult
        appearancePermissionGeneration = -1
        // Either grant will do: approximate answers from the network or fused provider where there is one, precise lets the phone's
        // own GPS answer where there is not (Google-free systems), and the place kept is rounded in both cases.
        if (grants.values.any { it }) requestAppearanceLocation(keepPending = true)
        else finishAppearanceLocation("Location permission wasn’t granted. Using the system theme until you set a place.")
    })
    /** The two activity-level dialogs are glass cards in the Compose tree (LauncherScreen); these are their visibility. */
    internal val shadeSetupVisible = mutableStateOf(false)
    internal val islandEverywherePromptVisible = mutableStateOf(false)
    private var returningFromShadeSettings = false
    private var shadePromptDismissedThisRun = false
    private val shadePrefs by lazy { getSharedPreferences("shade", MODE_PRIVATE) }
    private fun shadePromptDeclined() = shadePromptDismissedThisRun ||
        runCatching { shadePrefs.getBoolean("declined", false) }.getOrDefault(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        RunningLauncher.activity = java.lang.ref.WeakReference(this)
        // Before anything can prune widget ids: stacked widgets are not on the grid but must stay bound.
        UpdateSecurity.appVersion = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "unknown"
        WidgetStacks.init(this)
        HomeHabits.init(this)
        LargeFolders.init(this)
        WidgetData.init(this)
        IslandThemes.init(this)
        super.onCreate(savedInstanceState)
        IslandThemeController.current = IslandThemeController(this)
        setupExperience = SetupExperience(this)
        showWhatsNew.value = WhatsNew.shouldShowAtStart(this, UpdateSecurity.appVersion, freshInstall = !SetupExperience.hadLauncherState(this))
        showFirstRun.value = setupExperience.entryDecision(SetupExperience.hadLauncherState(this)) ==
            SetupEntryDecision.SHOW
        returningFromShadeSettings = savedInstanceState?.getBoolean(SHADE_SETTINGS_PENDING) == true
        val restoreShadeDialog = savedInstanceState?.getBoolean(SHADE_DIALOG_VISIBLE) == true
        appearance = AppearanceStore(this)
        feeds = FeedStore(this, lifecycleScope)
        updates = UpdateStore(this, lifecycleScope) { release -> promptInstall(updates, release) }
        labUpdates = UpdateStore(this, lifecycleScope, UpdateTarget.LAB) { release -> promptInstall(labUpdates, release) }
        // Turning the phone with Home in front: Android's usual animation spins a picture of the whole screen, island and all, so the
        // island swung round with it and then jumped back to the camera. Asked to turn seamlessly, Android lays Home out afresh with no
        // spin, and the island stays on the camera. (Over another app that app's own choice applies; Uno cannot change it.)
        window.attributes = window.attributes.apply { rotationAnimation = android.view.WindowManager.LayoutParams.ROTATION_ANIMATION_SEAMLESS }
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        // The manifest's `adjustNothing` stops the system from animating the IME insets into this
        // window, so WindowInsets.ime only ever snaps between its start and end values (that is the
        // jump the bottom glass showed). With edge-to-edge on API 30+, `adjustResize` restores the
        // frame-by-frame IME inset animation WITHOUT resizing the window: only composables that
        // consume the IME insets move, so the pager/dock/rail stay put while the floating bottom
        // glass tracks the keyboard's top edge.
        @Suppress("DEPRECATION") window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        widgets = WidgetController(this, model).also { it.restore(savedInstanceState) }
        backups = BackupController(this, model, widgets, onSettingsApplied = { extrasStore.reload(); appearance.reloadFromPreferences(); LargeFolders.reload(); WidgetData.reload(); IslandThemes.reload() },
            feedSources = { feeds.state.value.sources }, onFeedsRestored = { feeds.restoreFeeds(it) }).also { it.restore() }
        backgrounds = LauncherBackgroundController(this)
        status = DeviceStatusMonitor(this).also { lifecycle.addObserver(it) }
        IslandTools.load(this)
        NotificationFeed.onPeek = { peek ->
            // One owner per event (docs/design.md): the card when the user opted into one, else a name-only
            // pill flash — and neither while a card is already down or the shade just presented it.
            val app = model.state.value.apps.firstOrNull { it.packageName == peek.packageName }
            runOnUiThread {
                val surface = IslandEventArbiter.notificationSurface(
                    hasTitleOrText = peek.title != null || peek.text != null,
                    cardAlreadyDown = island.peekCard != null,
                    shadeOpenedAtMs = IslandRuntime.shadeOpenedAtMs,
                    nowMs = System.currentTimeMillis(),
                    homeCovered = IslandRuntime.homeCovered,
                )
                // Turned sideways, the island stays the camera's cover: a notification, whatever it shows (the app's name alone too), is the
                // card that drops from the top of the screen (LandscapeNotice).
                if (surface != IslandEventArbiter.NotificationSurface.NONE &&
                    com.jake.duolauncher.island.LandscapeNoticeRules.toTopCard(IslandRuntime.cameraOnSide, peek)) {
                    island.rememberRecent(peek); IslandRuntime.showLandscapeCard(peek); return@runOnUiThread
                }
                when (IslandEventArbiter.notificationSurface(
                    hasTitleOrText = peek.title != null || peek.text != null,
                    cardAlreadyDown = island.peekCard != null,
                    shadeOpenedAtMs = IslandRuntime.shadeOpenedAtMs,
                    nowMs = System.currentTimeMillis(),
                    homeCovered = IslandRuntime.homeCovered,
                )) {
                    IslandEventArbiter.NotificationSurface.CARD -> island.showPeekCard(peek)
                    IslandEventArbiter.NotificationSurface.PILL ->
                        if (app != null) island.showPeek(app, peek.appLabel, peek.open)
                        else island.showEvent(IslandEvent(peek.appLabel, IslandSymbol.NOTIFICATION))
                    // Held off while Home is taken over (search, a sheet): not shown, but kept as the island's recent notification, so it is
                    // one tap away once the person is back. Not when the shade has just shown it: they have seen it.
                    IslandEventArbiter.NotificationSurface.NONE ->
                        if (IslandRuntime.homeCovered && (peek.title != null || peek.text != null)) island.rememberRecent(peek)
                }
            }
        }
        updateDefaultHome()
        if (savedInstanceState == null) assistText.value = intent.getStringExtra("uno_assist_text")
        if (savedInstanceState == null) takeTestHook(intent)
        if (savedInstanceState == null) openDestination(intent.getStringExtra("duo_destination"))
        intent.removeExtra("duo_destination"); intent.removeExtra("uno_assist_text")
        setContent {
            SideEffect { UnoFeedback.configure(this@MainActivity, extrasStore.state.haptics, extrasStore.state.sounds) }
            TiltHighlight(enabled = appearance.state.tiltHighlight && appearance.state.edgeHighlight && appearance.state.liquidGlass,
                strength = appearance.state.tiltStrength)
            val rawState = model.state.collectAsStateWithLifecycle().value
            val extrasState = extrasStore.state
            LaunchedEffect(extrasState.focusWithDnd) { syncFocusWithDnd() }
            // Focus hides apps at the last moment, so the saved layout and the model never change.
            val state = remember(rawState, extrasState.focusOn, extrasState.focusHidden) {
                rawState.copy(apps = Focus.filter(rawState.apps, { it.id }, extrasState.focusOn, extrasState.focusHidden))
            }
            val deviceStatus = status.state.collectAsStateWithLifecycle().value
            DuoTheme(appearance.state.dark) {
                androidx.compose.runtime.CompositionLocalProvider(LocalFeedFollow provides feeds::addFeed,
                    LocalWallpaperLuma provides rememberWallpaperLuma(appearance.state.dark),
                    LocalWallpaperAccent provides rememberWallpaperAccent(appearance.state.wallpaperColor, appearance.state.dark)) {
                KeepWallpaperPalette(appearance.state.dark)
                // The wave of split colour that crosses the screen as the assistant finishes (AnswerAberration); nothing at rest.
                com.jake.duolauncher.search.AnswerAberration {
                LauncherScreen(state, model, widgets, homeRequests.intValue,
                    onLaunch = { launchApp(it) }, onMakeDefault = ::makeDefault, onAppInfo = ::appInfo,
                    isDefaultHome = defaultHome.value, deviceStatus = deviceStatus, onStatusMode = ::setStatusMode, onWallpaperPreview = ::previewWallpaper,
                    feedRequests = feedRequests.intValue, searchRequests = searchRequests.intValue, spotlightRequests = spotlightRequests.intValue,
                    assistText = assistText.value, onAssistTextTaken = { assistText.value = null; testQuery.value = null; testAsk.value = false },
                    spotlightQuery = testQuery.value, spotlightAsk = testAsk.value,
                    onLaunchFrom = ::launchApp, onGoogleSearch = ::openGoogleSearch,
                    appearance = appearance.state,
                    onAppearanceMode = { cancelAppearanceLocation(); appearance.setMode(it, systemDark()) },
                    onAppearanceManual = { place, lat, lon -> cancelAppearanceLocation(); appearance.setManual(place, lat, lon, systemDark()) },
                    onAppearanceDeviceLocation = ::useAppearanceLocation,
                    onAppearanceCancelLocation = ::cancelAppearanceLocation,
                    onAppearanceClear = { cancelAppearanceLocation(); appearance.clearLocation(systemDark()) },
                    accessLost = accessLost.value,
                    onAccessLostDone = { accessLost.value = false; NotificationAccessWatch.acknowledge(getSharedPreferences("access_watch", MODE_PRIVATE)) },
                    onFixAccess = { accessLost.value = false; startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                    showFirstRun = showFirstRun.value,
                    showWhatsNew = showWhatsNew.value,
                    onWhatsNewDone = { showWhatsNew.value = false; WhatsNew.markSeen(this, UpdateSecurity.appVersion) },
                    onFinishFirstRun = ::finishFirstRun,
                    onShadeSetup = ::showShadeSetup,
                    extras = extrasActions,
                    feed = feeds.state.collectAsStateWithLifecycle().value,
                    feedSetupRequests = feedSetupRequests.intValue,
                    customizeRequests = customizeRequests.intValue,
                    keyboardSettingsRequests = keyboardSettingsRequests.intValue,
                    onFeedRefresh = feeds::refresh,
                    onFeedOpenEntry = ::openFeedEntry,
                    onFeedToggleSave = feeds::toggleSaved,
                    onFeedVisible = { feeds.refreshIfStale() },
                    onAddFeed = feeds::addFeed,
                    onRemoveFeed = feeds::removeFeed,
                    onSourceEnabled = feeds::setSourceEnabled,
                    onImportOpml = feeds::importOpml,
                    onKeepPerFeed = feeds::setKeepPerFeed,
                    onGlass = appearance::setGlass,
                    onWallpaperColor = appearance::setWallpaperColor,
                    onWallpaperDepth = appearance::setWallpaperDepth,
                    onWidgetStyle = appearance::setWidgetStyle,
                    onHomeStyle = appearance::setHomeStyle,
                    onStatusIconsDark = ::setStatusIconsDark,
                    onTiltHighlight = appearance::setTiltHighlight,
                    onEdgeHighlight = appearance::setEdgeHighlight,
                    // A look sets the glass, cards and widget tiles (AppearanceStore.setAesthetic) and moves icons in or out of Hyper Glass.
                    onAesthetic = { look ->
                        appearance.setAesthetic(look)
                        extrasStore.setIconStyle(com.jake.duolauncher.appearance.AestheticRules.iconStyle(look, extrasStore.state.iconStyle))
                    },
                    island = island,
                    onIsland = appearance::setIsland,
                    onIslandHeight = appearance::setIslandHeight,
                    islandEverywhere = extrasStore.state.islandEverywhere,
                    onIslandEverywhere = ::setIslandEverywhere,
                    updates = updates.state.collectAsStateWithLifecycle().value,
                    onCheckUpdates = updates::checkNow,
                    onInstallRelease = updates::installRelease,
                    onAutoUpdate = updates::setAutoUpdate,
                    labUpdates = labUpdates.state.collectAsStateWithLifecycle().value,
                    onCheckLabUpdates = labUpdates::checkNow,
                    onInstallLabRelease = labUpdates::installRelease,
                    labUpdateRequests = labUpdateRequests.intValue)
                }
                }
            }
        }
        FoldRenderExperiment.attach(this)
        if (restoreShadeDialog) window.decorView.post { if (!isFinishing && !isDestroyed) showShadeSetup() }
    }

    override fun onStart() {
        super.onStart(); widgets.host.startListening()
        if (!timeReceiverRegistered) {
            ContextCompat.registerReceiver(this, timeReceiver, IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK); addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED); addAction(Intent.ACTION_DATE_CHANGED)
            }, ContextCompat.RECEIVER_NOT_EXPORTED)
            timeReceiverRegistered = true
            ContextCompat.registerReceiver(this, dndReceiver, IntentFilter(android.app.NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        syncFocusWithDnd()
        appearance.refresh(systemDark())
        com.jake.duolauncher.appearance.SystemWallpaperSync.check(this, systemDark())
    }
    override fun onPause() {
        com.jake.duolauncher.island.IslandRuntime.launcherInFront = false
        super.onPause()
    }
    override fun onStop() {
        // The first app of a split is now in front; give it a beat to settle, then open the second beside it.
        if (pendingSplitSecond != null) { splitLauncherStopped = true; splitHandler.removeCallbacks(openSplitSecond); splitHandler.postDelayed(openSplitSecond, SPLIT_SETTLE_MS) }
        if (timeReceiverRegistered) { unregisterReceiver(timeReceiver); runCatching { unregisterReceiver(dndReceiver) }; timeReceiverRegistered = false }
        widgets.host.stopListening(); super.onStop()
    }
    override fun onDestroy() {
        cancelAppearanceLocation()
        if (!isChangingConfigurations) IslandThemeController.current?.let { it.dispose(); IslandThemeController.current = null }
        super.onDestroy()
    }
    override fun onResume() {
        super.onResume()
        com.jake.duolauncher.island.IslandRuntime.launcherInFront = true
        // Back on Home before the second app opened: the user left the first app, so don't open anything now.
        if (splitLauncherStopped && pendingSplitSecond != null) {
            pendingSplitSecond = null; splitLauncherStopped = false
            splitHandler.removeCallbacks(openSplitSecond); splitHandler.removeCallbacks(abandonSplit)
        }
        returningFromShadeSettings = false
        notificationAccess.value = androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        accessLost.value = NotificationAccessWatch.lost(getSharedPreferences("access_watch", MODE_PRIVATE), notificationAccess.value)
        model.refresh(); appearance.refresh(systemDark()); updateDefaultHome(); feeds.refreshIfStale(); updates.checkIfStale(); labUpdates.refreshInstalled(); syncIslandOverlay()
    }

    internal fun openSystemShade(panel: ShadePanel) {
        when (SystemShadeAccessibilityService.open(this, panel)) {
            ShadeOpenResult.OPENED -> if (panel == ShadePanel.NOTIFICATIONS)
                IslandRuntime.shadeOpenedAtMs = System.currentTimeMillis()
            // The service is optional and denial must stick: a declined or dismissed prompt is
            // never shown again by the gesture itself (Help & setup still offers it on request),
            // so a swipe on Home is simply a no-op until the user opts in.
            ShadeOpenResult.SERVICE_DISABLED -> if (!shadePromptDeclined()) showShadeSetup()
            ShadeOpenResult.SERVICE_STARTING -> Toast.makeText(this,
                "Shade gestures are starting. Swipe down again.", Toast.LENGTH_SHORT).show()
            ShadeOpenResult.ACTION_REJECTED -> Toast.makeText(this,
                "Android couldn’t open the system panel.", Toast.LENGTH_SHORT).show()
        }
    }

    internal fun showShadeSetup() {
        if (shadeSetupVisible.value) return
        shadeSetupVisible.value = true
    }

    /** "No thanks", a tap outside, or Back: all are a no, remembered so the prompt does not return on every swipe.
     *  "Set up shade gestures" in Help and setup still offers it. */
    internal fun shadeSetupDeclined() {
        shadePromptDismissedThisRun = true
        runCatching { shadePrefs.edit().putBoolean("declined", true).apply() }
        shadeSetupVisible.value = false
    }

    internal fun shadeSetupOpenSettings() {
        try {
            returningFromShadeSettings = true
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            shadeSetupVisible.value = false
        } catch (_: android.content.ActivityNotFoundException) {
            returningFromShadeSettings = false
            shadeSetupVisible.value = false
            Toast.makeText(this, "Accessibility settings are unavailable.", Toast.LENGTH_LONG).show()
        }
    }

    private fun finishFirstRun() {
        setupExperience.finish()
        showFirstRun.value = false
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Re-applies what Home last asked for (the rail, or jiggle mode on the iOS layout, hides the status bar). A popup (the Edit menu)
        // takes focus for a moment, and re-applying the rail rule alone brought the status bar back in the middle of editing.
        if (hasFocus) WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = statusIconsDark
        if (hasFocus) setStatusMode(lastStatusHidden ?: run {
            val iosPhone = appearance.state.homeStyle == HomeStyle.IOS && resources.configuration.screenWidthDp < 650
            !iosPhone && model.state.value.verticalStatus
        })
    }
    override fun onSaveInstanceState(outState: Bundle) {
        widgets.save(outState)
        outState.putBoolean(SHADE_DIALOG_VISIBLE, shadeSetupVisible.value && !returningFromShadeSettings)
        outState.putBoolean(SHADE_SETTINGS_PENDING, returningFromShadeSettings)
        super.onSaveInstanceState(outState)
    }
    /** Where an island button or a shortcut asked the launcher to go. */
    private fun openDestination(destination: String?) {
        when (destination) {
            "search" -> searchRequests.intValue++
            "spotlight" -> spotlightRequests.intValue++
            "customize" -> customizeRequests.intValue++
            "keyboard" -> keyboardSettingsRequests.intValue++
            "feed" -> feedRequests.intValue++
            // Uno Lab's Update button: opens the page with the updates and asks GitHub once for Lab's releases, as the button says.
            // Nothing else the caller sends is read, and nothing is downloaded until Download is tapped here.
            "lab_update" -> { labUpdateRequests.intValue++; labUpdates.refreshInstalled(); labUpdates.checkNow() }
        }
    }

    /**
     * The scripted device-test hook: `--es uno_query "…" --ez uno_ask true [--ez uno_plan_only true]` opens search with a question and
     * asks it. Only in a test build (Uno Dev, or a debuggable build): this activity is exported, so in a release build any app could
     * otherwise make the assistant ask, and act on, a question of its choosing. Read on a fresh start and on a new intent, so a test
     * needs no force-stop between runs.
     */
    private fun takeTestHook(intent: Intent) {
        val testBuild = packageName.endsWith(".dev") || (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val query = intent.getStringExtra("uno_query")
        if (testBuild && query != null) {
            testQuery.value = query
            testAsk.value = intent.getBooleanExtra("uno_ask", false)
            com.jake.duolauncher.search.agent.AgentRouting.planOnly = intent.getBooleanExtra("uno_plan_only", false)
        }
        if (testBuild) com.jake.duolauncher.search.AssistantTestHook.take(this, intent)
        intent.removeExtra("uno_query"); intent.removeExtra("uno_ask"); intent.removeExtra("uno_plan_only")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        FoldRenderExperiment.onNewIntent(this, intent)
        intent.getStringExtra("uno_assist_text")?.let { assistText.value = it }
        takeTestHook(intent)
        if (intent.getStringExtra("duo_destination") in setOf("search", "spotlight", "feed", "customize", "keyboard", "lab_update")) openDestination(intent.getStringExtra("duo_destination"))
        else if (intent.hasCategory(Intent.CATEGORY_HOME) || intent.getStringExtra("duo_destination") == "home") homeRequests.intValue++
        intent.removeExtra("duo_destination"); intent.removeExtra("uno_assist_text")
    }

    @Deprecated("Widget configuration uses the platform host request-code API")
    // AppWidgetHost.startAppWidgetConfigureActivityForResult reports only here: there is no Activity Result contract for widget configuration.
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!widgets.onActivityResult(requestCode, resultCode) && !islandWidget.onActivityResult(requestCode, resultCode)) super.onActivityResult(requestCode, resultCode, data)
    }

    private fun launchApp(app: AppEntry, bounds: android.graphics.Rect? = null) {
        UnoFeedback.play(Cue.LAUNCH, window.decorView)
        // Which app, at which hour: kept only while Home is learning (Home Screen settings), for the Suggested apps widget.
        HomeHabits.noteLaunch(this, app.id)
        island.showLaunch(app)
        try {
            val user = getSystemService(UserManager::class.java).getUserForSerialNumber(app.userSerial)
                ?: throw IllegalStateException("Profile is unavailable")
            getSystemService(LauncherApps::class.java).startMainActivity(app.component, user, screenBounds(bounds), launchOptions(bounds))
        } catch (_: Exception) { Toast.makeText(this, "${app.label} is unavailable.", Toast.LENGTH_SHORT).show(); model.refresh() }
    }

    private var pendingSplitSecond: AppEntry? = null
    private val splitHandler by lazy { android.os.Handler(mainLooper) }
    private val openSplitSecond = Runnable { openPendingSplitSecond() }
    private var splitLauncherStopped = false
    private val abandonSplit = Runnable {
        val waiting = pendingSplitSecond
        pendingSplitSecond = null
        if (waiting != null) Toast.makeText(this, "The first app didn't open in time, so split screen was cancelled.", Toast.LENGTH_LONG).show()
    }

    /** Opens [first], then [second] beside it, stacked top and bottom on a phone (Android picks the arrangement).
     * No accessibility service is involved: the second launch carries `FLAG_ACTIVITY_LAUNCH_ADJACENT`, which asks
     * the system to place it next to the app already in front. That only works once [first] is actually in
     * front, and launching both in one call does not (the first lands hidden behind), so the second waits
     * until this launcher has left the screen, with a timeout in case it never does.
     *
     * Work-profile apps cannot be the second app: only the launcher-apps service can start them, and it cannot
     * set launch flags. They can still be the first.
     */
    internal fun launchSplit(first: AppEntry, second: AppEntry) {
        if (second.userSerial != personalUserSerial()) {
            Toast.makeText(this, "${second.label} is a work app, which can't be the second app in split screen yet.",
                Toast.LENGTH_LONG).show()
            return
        }
        pendingSplitSecond = second
        splitLauncherStopped = false
        launchApp(first)
        // If the first app never comes to the front (a slow cold start, or it failed), give up instead of launching the
        // second one beside whatever Android was last showing, which is what pairs it with an unrelated app.
        splitHandler.removeCallbacks(openSplitSecond); splitHandler.removeCallbacks(abandonSplit)
        splitHandler.postDelayed(abandonSplit, SPLIT_GIVE_UP_MS)
    }

    private fun personalUserSerial() = getSystemService(UserManager::class.java).getSerialNumberForUser(android.os.Process.myUserHandle())

    private fun openPendingSplitSecond() {
        val second = pendingSplitSecond ?: return
        pendingSplitSecond = null
        splitHandler.removeCallbacks(openSplitSecond); splitHandler.removeCallbacks(abandonSplit)
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(second.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        runCatching { startActivity(intent) }.onFailure {
            Toast.makeText(this, "${second.label} couldn't open beside it.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun screenBounds(bounds: android.graphics.Rect?): android.graphics.Rect? = bounds?.takeUnless { it.isEmpty }?.let {
        val location = IntArray(2); window.decorView.getLocationOnScreen(location)
        android.graphics.Rect(it).apply { offset(location[0], location[1]) }
    }
    private fun launchOptions(bounds: android.graphics.Rect?): Bundle? = bounds?.takeUnless { it.isEmpty }?.let {
        android.app.ActivityOptions.makeScaleUpAnimation(window.decorView, it.left, it.top, it.width(), it.height()).toBundle()
    }
    private fun openGoogleSearch(bounds: android.graphics.Rect?): Boolean = try {
        startActivity(googleSearchIntent().apply { sourceBounds = screenBounds(bounds) }, launchOptions(bounds))
        true
    } catch (_: android.content.ActivityNotFoundException) { false }
      catch (_: SecurityException) { false }

    private var overlaySettingsReturned = false

    /** Opt-in overlay: never starts without the permission, and explains itself first. */
    private fun setIslandEverywhere(value: Boolean) {
        if (!value) {
            extrasStore.setIslandEverywhere(false)
            stopService(Intent(this, IslandOverlayService::class.java))
            IslandRuntime.updateOverlay(false)
            return
        }
        if (SystemShadeAccessibilityService.hostsIsland()) {
            // The accessibility overlay draws the island above the status bar and needs no overlay permission.
            extrasStore.setIslandEverywhere(true)
            return
        }
        if (Settings.canDrawOverlays(this)) {
            extrasStore.setIslandEverywhere(true)
            startService(Intent(this, IslandOverlayService::class.java))
            return
        }
        extrasStore.setIslandEverywhere(true)
        islandEverywherePromptVisible.value = true
    }

    internal fun islandEverywhereOpenSettings() {
        islandEverywherePromptVisible.value = false
        overlaySettingsReturned = true
        runCatching {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")))
        }
    }

    /** The accessibility overlay sits above the status bar, so the island can be tapped there. */
    internal fun islandEverywhereTappable() {
        islandEverywherePromptVisible.value = false
        runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
    }

    internal fun islandEverywhereNotNow() {
        islandEverywherePromptVisible.value = false
        extrasStore.setIslandEverywhere(false)
    }

    /** A tap outside or Back only closes the explainer; the switch stays as the user left it. */
    internal fun islandEverywhereDismiss() { islandEverywherePromptVisible.value = false }

    /** After the overlay settings trip: start the overlay if granted, or explain restricted settings. */
    private fun syncIslandOverlay() {
        val wanted = extrasStore.state.islandEverywhere
        if (!wanted) return
        if (SystemShadeAccessibilityService.hostsIsland()) return
        if (Settings.canDrawOverlays(this)) {
            startService(Intent(this, IslandOverlayService::class.java))
            return
        }
        if (overlaySettingsReturned) {
            overlaySettingsReturned = false
            Toast.makeText(this,
                "If the \"display over other apps\" switch didn't appear, open Uno Launcher's app info and allow restricted settings, then try again.",
                Toast.LENGTH_LONG).show()
        }
    }

    private fun promptInstall(store: UpdateStore, release: UnoRelease) {
        val file = store.readyApk(release.tag) ?: return
        val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.onFailure {
            Toast.makeText(this, "Android couldn't open the installer.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openFeedEntry(link: String) {
        if (!FeedParser.isWebLink(link)) return
        feeds.markRead(link)
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(this, "No browser app is available to open this story.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun makeDefault() {
        // Samsung may immediately cancel a role request; its Home settings is reliable.
        try { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
        catch (_: android.content.ActivityNotFoundException) {
            val role = getSystemService(RoleManager::class.java)
            if (role.isRoleAvailable(RoleManager.ROLE_HOME)) startActivity(role.createRequestRoleIntent(RoleManager.ROLE_HOME))
            else startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        }
    }

    private fun updateDefaultHome() {
        defaultHome.value = getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
    }

    private fun systemDark() = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
        android.content.res.Configuration.UI_MODE_NIGHT_YES

    private fun hasCoarseLocation() = ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    private fun hasFineLocation() = ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun useAppearanceLocation() {
        cancelAppearanceLocation()
        appearance.locationStatus("Waiting for device location…")
        if (hasCoarseLocation() || hasFineLocation())
            requestAppearanceLocation(keepPending = true)
        else {
            appearancePermissionGeneration = appearanceLocationGeneration
            runCatching { locationPermission.launch(arrayOf(android.Manifest.permission.ACCESS_COARSE_LOCATION, android.Manifest.permission.ACCESS_FINE_LOCATION)) }
                .onFailure { finishAppearanceLocation("Location permission couldn’t be requested. Using the system theme.") }
        }
    }

    // Permission is checked at the top and every call is inside runCatching, which absorbs a revoked grant.
    @android.annotation.SuppressLint("MissingPermission")
    private fun requestAppearanceLocation(keepPending: Boolean = false) {
        val generation = ++appearanceLocationGeneration
        val manager = getSystemService(LocationManager::class.java)
        if (!hasCoarseLocation() && !hasFineLocation()) {
            finishAppearanceLocation("Location permission isn’t available. Using the system theme."); return
        }
        val precise = hasFineLocation()
        fun keep(latitude: Double, longitude: Double) {
            // Rounded to a tenth of a degree before it is kept: sunrise and sunset need no more, and nothing more exact is stored.
            appearance.setDeviceLocation(LocationChoice.coarsen(latitude), LocationChoice.coarsen(longitude), systemDark())
        }
        val enabled = runCatching { manager.getProviders(true).toSet() }.getOrDefault(emptySet())
        // A recent fix from any provider that is on, passive included, answers at once.
        val cached = runCatching { enabled.mapNotNull { manager.getLastKnownLocation(it) }
            .maxByOrNull { it.time }?.takeIf { System.currentTimeMillis() - it.time <= LocationChoice.CACHE_MAX_AGE_MS } }.getOrNull()
        if (cached != null) {
            if (generation == appearanceLocationGeneration) keep(cached.latitude, cached.longitude)
            finishAppearanceLocation(null); return
        }
        val providers = LocationChoice.providers(enabled, precise)
        if (providers.isEmpty()) {
            finishAppearanceLocation(if (!precise) "This phone has no approximate location source. Allow precise location, or enter a place by hand."
                else "Location is switched off. Turn it on in Android’s settings, or enter a place by hand.")
            return
        }
        tryAppearanceProvider(manager, providers, 0, generation, ::keep)
    }

    /** Asks one provider and, if it gives no answer in time, the next. */
    @android.annotation.SuppressLint("MissingPermission")
    private fun tryAppearanceProvider(manager: LocationManager, providers: List<String>, index: Int, generation: Int, keep: (Double, Double) -> Unit) {
        if (index >= providers.size) {
            if (generation != appearanceLocationGeneration) return
            // Root cause of "Use device location never completes": a one-off request gives up on a cold GPS (indoors, or with no
            // assistance data) and nothing else was tried. A place does not go stale, so the last fix the phone knows, of any age,
            // is a better answer than none; and the wait is now stated and can be cancelled.
            val last = runCatching { manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.time } }.getOrNull()
            if (last != null) {
                keep(last.latitude, last.longitude)
                finishAppearanceLocation("No fresh fix arrived, so Uno used the last place the phone knew. Try outdoors for a new one, or enter a place by hand.")
            } else finishAppearanceLocation("No location answer arrived (tried ${providers.joinToString { providerName(it) }}). Try outdoors with a clear sky, or enter a place by hand.")
            return
        }
        val provider = providers[index]
        appearance.locationStatus("Waiting for device location (${providerName(provider)})… this can take a minute outdoors.")
        val cancellation = CancellationSignal()
        appearanceLocationCancellation = cancellation
        window.decorView.postDelayed({
            if (generation == appearanceLocationGeneration && appearanceLocationCancellation === cancellation) {
                cancellation.cancel(); tryAppearanceProvider(manager, providers, index + 1, generation, keep)
            }
        }, LocationChoice.timeoutMs(provider))
        runCatching { manager.getCurrentLocation(provider, cancellation, ContextCompat.getMainExecutor(this)) { location ->
            if (generation != appearanceLocationGeneration || isDestroyed || appearanceLocationCancellation !== cancellation) return@getCurrentLocation
            if (location != null) { keep(location.latitude, location.longitude); finishAppearanceLocation(null) }
            else tryAppearanceProvider(manager, providers, index + 1, generation, keep)
        } }.onFailure { if (generation == appearanceLocationGeneration) tryAppearanceProvider(manager, providers, index + 1, generation, keep) }
    }

    private fun providerName(provider: String) = when (provider) {
        LocationManager.GPS_PROVIDER -> "GPS"; LocationManager.NETWORK_PROVIDER -> "network"; LocationManager.FUSED_PROVIDER -> "fused"; else -> provider
    }

    private fun cancelAppearanceLocation() {
        appearanceLocationGeneration++
        appearancePermissionGeneration = -1
        appearanceLocationCancellation?.cancel(); appearanceLocationCancellation = null
        if (::appearance.isInitialized) appearance.locationStatus(null)
    }

    private fun finishAppearanceLocation(message: String?) {
        appearanceLocationGeneration++
        appearancePermissionGeneration = -1
        appearanceLocationCancellation = null
        appearance.locationStatus(message)
    }

    /** Whether Home last asked for dark status bar icons (a light wallpaper under them). */
    private var statusIconsDark = false

    private fun setStatusIconsDark(dark: Boolean) {
        statusIconsDark = dark
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = dark
    }

    /** What Home last asked of the status bar (hidden or not); null until it has asked. */
    private var lastStatusHidden: Boolean? = null

    private fun setStatusMode(vertical: Boolean) {
        lastStatusHidden = vertical
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (vertical) controller.hide(WindowInsetsCompat.Type.statusBars()) else controller.show(WindowInsetsCompat.Type.statusBars())
    }

    private fun previewWallpaper() {
        try {
            startActivity(Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(this, DuneWallpaperService::class.java)))
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(this, "The system wallpaper preview is unavailable.", Toast.LENGTH_LONG).show()
        }
    }

    private fun appInfo(app: AppEntry) {
        try {
            val user = getSystemService(UserManager::class.java).getUserForSerialNumber(app.userSerial)
                ?: throw IllegalStateException("Profile is unavailable")
            getSystemService(LauncherApps::class.java).startAppDetailsActivity(app.component, user, null, null)
        } catch (_: Exception) {
            Toast.makeText(this, "${app.label} is unavailable.", Toast.LENGTH_SHORT).show()
            model.refresh()
        }
    }

    private companion object {
        const val SHADE_DIALOG_VISIBLE = "duo.shade.dialog_visible"
        const val SHADE_SETTINGS_PENDING = "duo.shade.settings_pending"
        const val SPLIT_GIVE_UP_MS = 12_000L
        const val SPLIT_SETTLE_MS = 700L
    }
}

/** The launcher activity now running. Instrumented tests that drive Home through intents (and so have no scenario holding it) reach it here. */
internal object RunningLauncher {
    var activity = java.lang.ref.WeakReference<MainActivity>(null)
}
