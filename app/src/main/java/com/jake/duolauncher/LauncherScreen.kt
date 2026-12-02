@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.jake.duolauncher

import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.ui.res.stringResource
import com.jake.duolauncher.island.*
import com.jake.duolauncher.feed.*
import com.jake.duolauncher.search.*
import com.jake.duolauncher.search.AssistantSession
import com.jake.duolauncher.panel.*
import com.jake.duolauncher.appearance.*
import com.jake.duolauncher.folders.*
import com.jake.duolauncher.widgets.*
import android.appwidget.AppWidgetProviderInfo
import android.os.UserManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val Ink: Color
    @Composable get() = LocalDuoPalette.current.ink
internal val Glass: Color
    @Composable get() = LocalDuoPalette.current.glass

/**
 * How far (in px, negative = up) the floating bottom glass must translate so its bottom edge rests
 * just above the keyboard's top edge, while still clearing the navigation bar when the keyboard is
 * closed. The glass already sits above the navigation bar (the screen content is padded for the
 * system bars), so only the part of the IME inset that exceeds the navigation bar lifts it. On
 * API 30+ the IME inset is measured from the very bottom of the window, so it already includes the
 * navigation bar region; subtracting it avoids double-counting.
 */
internal fun imeLiftPx(imeBottom: Int, navBarBottom: Int): Int =
    -(imeBottom - navBarBottom).coerceAtLeast(0)

private fun findFreeWidgetIndex(layout: HomeLayout, page: Int, spanX: Int, spanY: Int): Int? {
    val blocked = layout.widgetPlacements.flatMapTo(mutableSetOf()) { it.coveredIndices() }
    for (row in 0..GRID_ROWS - spanY) for (column in 0..GRID_COLUMNS - spanX) {
        val cells = buildList {
            repeat(spanY) { y -> repeat(spanX) { x -> add(homeCellIndex(page, (row + y) * GRID_COLUMNS + column + x)) } }
        }
        if (cells.none { it in blocked || layout.slotAt(it) != null }) return cells.first()
    }
    return null
}

@Composable
internal fun LauncherScreen(
    state: LauncherState, model: LauncherModel, widgets: WidgetController, homeRequests: Int,
    onLaunch: (AppEntry) -> Unit, onMakeDefault: () -> Unit, onAppInfo: (AppEntry) -> Unit,
    isDefaultHome: Boolean, deviceStatus: DeviceStatus, onStatusMode: (Boolean) -> Unit, onWallpaperPreview: () -> Unit,
    feedRequests: Int = 0, searchRequests: Int = 0, customizeRequests: Int = 0, keyboardSettingsRequests: Int = 0, spotlightRequests: Int = 0,
    assistText: String? = null, onAssistTextTaken: () -> Unit = {},
    spotlightQuery: String? = null, spotlightAsk: Boolean = false,
    onLaunchFrom: (AppEntry, android.graphics.Rect?) -> Unit = { app, _ -> onLaunch(app) },
    onGoogleSearch: (android.graphics.Rect?) -> Boolean = { false },
    appearance: AppearanceState = AppearanceState(),
    onAppearanceMode: (AppearanceMode) -> Unit = {},
    onAppearanceManual: (String, Double, Double) -> Unit = { _, _, _ -> },
    onAppearanceDeviceLocation: () -> Unit = {},
    onAppearanceCancelLocation: () -> Unit = {},
    onAppearanceClear: () -> Unit = {},
    accessLost: Boolean = false,
    onAccessLostDone: () -> Unit = {},
    onFixAccess: () -> Unit = {},
    showFirstRun: Boolean = false,
    showWhatsNew: Boolean = false,
    onWhatsNewDone: () -> Unit = {},
    onFinishFirstRun: () -> Unit = {},
    onShadeSetup: () -> Unit = {},
    extras: ExtrasActions? = null,
    feed: FeedState = FeedState(),
    feedSetupRequests: Int = 0,
    onFeedRefresh: () -> Unit = {},
    onFeedOpenEntry: (String) -> Unit = {},
    onFeedToggleSave: (String) -> Unit = {},
    onFeedVisible: () -> Unit = {},
    onAddFeed: (String, (FeedAddResult) -> Unit) -> Unit = { _, _ -> },
    onRemoveFeed: (String) -> Unit = {},
    onSourceEnabled: (String, Boolean) -> Unit = { _, _ -> },
    onImportOpml: (String) -> FeedOpmlResult = { _ -> FeedOpmlResult(0, 0) },
    onKeepPerFeed: (Int) -> Unit = {},
    onGlass: (GlassChoice) -> Unit = {},
    onWallpaperColor: (Boolean) -> Unit = {},
    onWallpaperDepth: (Boolean) -> Unit = {},
    onWidgetStyle: (WidgetStyle) -> Unit = {},
    onHomeStyle: (HomeStyle) -> Unit = {},
    onStatusIconsDark: (Boolean) -> Unit = {},
    onTiltHighlight: (Boolean) -> Unit = {},
    onEdgeHighlight: (Boolean) -> Unit = {},
    onAesthetic: (com.jake.duolauncher.appearance.Aesthetic) -> Unit = {},
    island: IslandState = IslandState(),
    onIsland: (Boolean) -> Unit = {},
    onIslandHeight: (Float) -> Unit = {},
    islandEverywhere: Boolean = false,
    onIslandEverywhere: (Boolean) -> Unit = {},
    updates: UpdateState = UpdateState(),
    onCheckUpdates: () -> Unit = {},
    onInstallRelease: (String) -> Unit = {},
    onAutoUpdate: (Boolean) -> Unit = {},
) {
    var sheet by rememberSaveable { mutableStateOf("") }
    var dockSlot by rememberSaveable { mutableIntStateOf(0) }
    var widgetSlot by rememberSaveable { mutableIntStateOf(0) }
    var widgetTargetIndex by rememberSaveable { mutableIntStateOf(Int.MIN_VALUE) }
    var widgetExactTarget by rememberSaveable { mutableStateOf(false) }
    var widgetPackage by rememberSaveable { mutableStateOf<String?>(null) }
    var widgetProfileSerial by rememberSaveable { mutableStateOf<Long?>(null) }
    var widgetSession by remember { mutableStateOf<WidgetPickerSession?>(null) }
    var widgetPlacementMessage by remember { mutableStateOf<String?>(null) }
    // The widget just added from the sheet, which Undo takes off Home again for a few seconds.
    var undoWidgetSlot by remember { mutableStateOf<Int?>(null) }
    // An app's widget is on Home only after Android lets it be bound and its setup is done: Undo shows from then, for five seconds, and is
    // forgotten if that never happens (the binding or the setup was cancelled).
    val undoShown = undoWidgetSlot?.takeIf { slot -> state.widgetPlacements.any { it.slot == slot } }
    // The layout as the widget landed: Undo reverts the Add only if nothing on Home has changed since, else it just takes the widget away.
    var undoRevision by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(undoWidgetSlot, undoShown) {
        if (undoShown != null) { undoRevision = state.editRevision; delay(UNDO_WINDOW_MS); undoWidgetSlot = null }
        else if (undoWidgetSlot != null) { delay(120_000L); undoWidgetSlot = null }
    }
    var emptyCellIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var resizeSlot by remember { mutableStateOf<Int?>(null) }
    // A widget's or folder's corner being dragged in Edit Home (see HomeResize): Home is shown at the size the finger points at until it lifts.
    var liveResize by remember { mutableStateOf<LiveResize?>(null) }
    // The layout's revision just after two widgets were stacked (see the Edit Home Undo button).
    var stackedAtRevision by remember { mutableStateOf<Int?>(null) }
    var resizeWidth by rememberSaveable { mutableIntStateOf(1) }
    var resizeHeight by rememberSaveable { mutableIntStateOf(1) }
    var resizeConstraints by remember { mutableStateOf<WidgetSpanConstraints?>(null) }
    var resizePitchX by remember { mutableFloatStateOf(1f) }
    var resizePitchY by remember { mutableFloatStateOf(1f) }
    var resizeTopPitch by remember { mutableFloatStateOf(1f) }
    var resizeAppPitch by remember { mutableFloatStateOf(1f) }
    var resizeGapY by remember { mutableFloatStateOf(1f) }
    // The iOS layout: resizing a widget steps through the iOS sizes only (see IosWidgetSizes).
    var resizeIos by remember { mutableStateOf(false) }
    // The frame's top-left cell (its left and top handles move it, as Pixel's frame does) and the grid's sizing, for an app widget's limits.
    var resizeColumn by rememberSaveable { mutableIntStateOf(0) }
    var resizeRow by rememberSaveable { mutableIntStateOf(0) }
    var gridSizingNow by remember { mutableStateOf<WidgetGridSizing?>(null) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var appMoveMenu by rememberSaveable { mutableStateOf(false) }
    // Edit Home: icons wiggle and can be dragged at once, removed with their badge, and an + adds apps or a widget.
    var homeEditing by rememberSaveable { mutableStateOf(false) }
    var customizationPage by rememberSaveable { mutableStateOf(CustomizationPage.OVERVIEW) }
    // The iOS-style menu under a held app (see AppContextMenu): where the held thing is, and whether "More" has opened the full sheet instead.
    var menuAnchor by remember { mutableStateOf<Rect?>(null) }
    var menuMore by remember { mutableStateOf(false) }
    var menuFromHold by remember { mutableStateOf(false) }
    // The same menu under a held widget or folder (HoldMenu): which one, and where it is.
    var holdMenu by remember { mutableStateOf<HoldTarget?>(null) }
    LaunchedEffect(selectedId) { if (selectedId == null) { appMoveMenu = false; menuAnchor = null; menuMore = false } }
    // The settings page is deliberately kept when the sheet closes: swiping up again reopens the page you were on.
    var openFolderId by rememberSaveable { mutableStateOf<String?>(null) }
    // The app a split screen is being set up for; the picker then chooses the one beside it.
    var splitFirstId by rememberSaveable { mutableStateOf<String?>(null) }
    var createFolderFirstId by rememberSaveable { mutableStateOf<String?>(null) }
    /** The folder that was only just made, opened with its title ready to type over (iOS opens a new folder the same way). */
    var newFolderId by rememberSaveable { mutableStateOf<String?>(null) }
    var savedPage by rememberSaveable { mutableIntStateOf(0) }
    var lastHomePage by rememberSaveable { mutableIntStateOf(0) }
    var libraryQuery by rememberSaveable { mutableStateOf("") }
    val contactsOn = extras?.store?.state?.contactSearch == true
    var contactResults by remember { mutableStateOf(emptyList<ContactResult>()) }
    val handoffResolver = rememberHandoffResolver(extras?.store?.state ?: ExtrasState())
    var pinQuery by rememberSaveable { mutableStateOf("") }
    val launcherActivity = androidx.activity.compose.LocalActivity.current as MainActivity
    val launcherRootView = LocalView.current.rootView
    LaunchedEffect(libraryQuery, contactsOn) {
        if (!contactsOn || libraryQuery.trim().length < ContactMatch.MIN_QUERY) { contactResults = emptyList(); return@LaunchedEffect }
        delay(180)
        contactResults = withContext(Dispatchers.IO) { ContactsSearch.search(launcherActivity, libraryQuery) }
    }
    val appsById = remember(state.apps) { state.apps.associateBy { it.id } }
    SideEffect { HomeAppsBridge.apps = appsById; HomeAppsBridge.launch = onLaunchFrom }
    // A large folder whose Home widget is gone takes its contents with it.
    LaunchedEffect(state.widgetPlacements, WidgetStacks.stacks) {
        val placedSlots = state.widgetPlacements.map { it.slot }.toSet()
        WidgetData.prune(state.widgetPlacements.filter { UnoWidgets.byId(it.id) != null }.map { it.slot }.toSet() +
            WidgetStacks.unoMemberSlots(placedSlots))
        LargeFolders.prune(state.widgetPlacements.filter { it.id == FOLDER_WIDGET }
            .associate { it.slot to "${it.page}:${it.column}:${it.row}:${it.spanX}:${it.spanY}" }) }
    val drag = remember { HomeDragState() }
    val haptic = LocalHapticFeedback.current
    val homePages = state.homePages
    val pendingNewPage = widgets.pendingPlacement?.page == homePages
    val visibleHomePages = homePages + if (drag.active || widgetSession != null || pendingNewPage) 1 else 0
    var expandedWorkspace by remember { mutableStateOf(false) }
    // The leading page is always My feed, Uno's own RSS page (with nothing configured, its one-tap, opt-in suggestion page).
    val context = LocalContext.current
    val firstHome = 1
    val pageCount = visibleHomePages + 1
    val nativePager = rememberPagerState(initialPage = savedPage.coerceIn(-firstHome, pageCount - 1) + firstHome, pageCount = { pageCount + firstHome })
    val pager = remember(nativePager, firstHome) { LauncherPager(nativePager, firstHome) }
    LaunchedEffect(feed.configured) {
        // The leading page no longer appears when the first feed is added, so there is no page
        // shift to compensate for: following a suggestion leaves the user on the feed page.
        if (pager.settledPage == -1) onFeedVisible()
    }
    LaunchedEffect(feedSetupRequests) {
        if (feedSetupRequests > 0) { customizationPage = CustomizationPage.FEED; sheet = "settings" }
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { if (it == -1) onFeedVisible() }
    }
    fun leaveTemporaryWidgetPage() {
        val persistedPages = model.state.value.homePages
        if (pager.currentPage >= persistedPages)
            pager.requestScrollToPage((persistedPages - 1).coerceAtLeast(0))
    }
    var priorPendingPlacement by remember { mutableStateOf<WidgetPlacement?>(null) }
    LaunchedEffect(widgets.pendingPlacement, state.layout) {
        val pending = widgets.pendingPlacement
        if (pending != null) priorPendingPlacement = pending
        else priorPendingPlacement?.let { prior ->
            if (model.placement(prior.slot) == null && prior.page >= homePages) leaveTemporaryWidgetPage()
            priorPendingPlacement = null
        }
    }
    val pageGestures = remember(nativePager) { PageGestureLimits(nativePager) }
    SideEffect { pageGestures.editing = drag.active || widgetSession != null || resizeSlot != null || liveResize != null }
    val pageFling = androidx.compose.foundation.pager.PagerDefaults.flingBehavior(nativePager, pagerSnapDistance = pageGestures)
    val scope = rememberCoroutineScope()
    var previousHomePages by remember { mutableIntStateOf(homePages) }
    var previousEditRevision by remember { mutableIntStateOf(state.editRevision) }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(pager, homePages) {
        snapshotFlow { pager.settledPage to drag.active }.distinctUntilChanged().collect { (page, moving) ->
            if (!moving) { savedPage = page; if (page in 0 until homePages) lastHomePage = page }
        }
    }
    LaunchedEffect(homePages, state.editRevision) {
        if (homePages != previousHomePages && !drag.active) {
            // Pin edits in the library keep the library selected; a completed drop stays on home.
            if (state.editRevision == previousEditRevision) {
                if (pager.currentPage == previousHomePages) pager.scrollToPage(homePages)
                else if (pager.currentPage >= pageCount) pager.scrollToPage(homePages - 1)
            } else if (pager.currentPage >= homePages) pager.scrollToPage(homePages - 1)
        }
        previousHomePages = homePages
        previousEditRevision = state.editRevision
    }
    LaunchedEffect(pager.settledPage) { if (pager.settledPage != homePages) focus.clearFocus() }
    // The iOS layout (on a phone-sized screen) has no status rail: the system status bar shows instead, as on an iPhone.
    val iosLayout = appearance.homeStyle == HomeStyle.IOS && androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 650
    val railShown = state.verticalStatus && !iosLayout
    SideEffect { GlassFinish.clear = appearance.clearGlass; GlassRim.enabled = appearance.edgeHighlight; IconFinish.on = extras?.store?.state?.iconLighting ?: true }
    // Hyper glass cards (Appearance › Glass): the drift's clock, and the kick as Home changes page.
    // The look (Appearance › Look) every surface reads its material from, and Reduce Transparency.
    SideEffect { com.jake.duolauncher.appearance.UnoAesthetic.current = appearance.aesthetic; com.jake.duolauncher.appearance.UnoAesthetic.glass = appearance.liquidGlass }
    SideEffect { com.jake.duolauncher.appearance.HyperGlassCards.on = appearance.aesthetic == com.jake.duolauncher.appearance.Aesthetic.HYPER && appearance.liquidGlass && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU }
    com.jake.duolauncher.appearance.HyperGlassCardClock()
    LaunchedEffect(nativePager) { snapshotFlow { nativePager.isScrollInProgress }.collect { moving -> launch { com.jake.duolauncher.appearance.HyperGlassCards.kicked(moving) } } }
    // The status bar's icons follow the wallpaper under them: dark on a light top strip, light on a dark one (they were always light, and
    // faded out over a pale sky beside the black island). The same contrast rule and dead band as the glass ink, so it never flickers.
    val wallpaperLuma = LocalWallpaperLuma.current
    var statusIconsDark by remember { mutableStateOf(false) }
    LaunchedEffect(wallpaperLuma) {
        statusIconsDark = StatusIcons.dark(wallpaperLuma?.mean(0f, 0f, 1f, StatusIcons.STRIP), statusIconsDark)
    }
    LaunchedEffect(statusIconsDark) { onStatusIconsDark(statusIconsDark) }
    LaunchedEffect(homeRequests) { if (homeRequests > 0) {
        // An app can pause Home after the destination is visible but before its settle completes.
        val page = pager.currentPage.takeIf { it in 0 until homePages }
            ?: lastHomePage.coerceIn(0, homePages - 1)
        drag.clear(); widgetSession = null; resizeSlot = null; sheet = ""; widgetPackage = null
        HomeScrollRegistry.toTop()
        widgetExactTarget = false; widgetPlacementMessage = null; selectedId = null; appMoveMenu = false
        openFolderId = null; createFolderFirstId = null; emptyCellIndex = null
        focus.clearFocus(); keyboard?.hide()
        pager.animateScrollToPage(page)
    } }
    LaunchedEffect(customizeRequests) { if (customizeRequests > 0) { island.collapse(); customizationPage = CustomizationPage.OVERVIEW; sheet = "settings" } }
    LaunchedEffect(keyboardSettingsRequests) { if (keyboardSettingsRequests > 0) { island.collapse(); customizationPage = CustomizationPage.KEYBOARD; sheet = "settings" } }
    LaunchedEffect(feedRequests) { if (feedRequests > 0) {
        drag.clear(); widgetSession = null; resizeSlot = null; sheet = ""; widgetPackage = null; widgetExactTarget = false; selectedId = null
        island.collapse(); pager.animateScrollToPage(-1)
    } }
    LaunchedEffect(searchRequests) { if (searchRequests > 0) { drag.clear(); widgetSession = null; resizeSlot = null; sheet = ""; widgetPackage = null; widgetExactTarget = false; selectedId = null
        if (!state.googleSearch || !onGoogleSearch(null)) pager.animateScrollToPage(homePages)
    } }
    val widgetPickerBack = {
        if (widgetSession != null) {
            leaveTemporaryWidgetPage(); widgetSession = null; widgetPlacementMessage = null
        } else {
            sheet = ""; widgetPackage = null; widgetExactTarget = false; widgetPlacementMessage = null
        }
    }
    var controlPanelOpen by remember { mutableStateOf(false) }
    // Home's search is one mode of the assistant surface (island.surface), not a flag of its own: opening it shuts the island, and search
    // over an app (AssistOverlay) and Home's can never both be open.
    var spotlightOpen by island.surface.homeSearch
    // Search is still on screen, closing into the island, after spotlightOpen goes false (see where Spotlight is drawn below).
    var spotlightLanding by remember { mutableStateOf(false) }
    /** The island's assistant card opens search itself, not just Home. */
    LaunchedEffect(spotlightRequests) { if (spotlightRequests > 0) spotlightOpen = true }
    // What the screen said is only good for the search it opened: once that closes, it is dropped rather than reused.
    LaunchedEffect(spotlightOpen) { if (!spotlightOpen && (assistText != null || spotlightQuery != null)) onAssistTextTaken() }
    // Once the answer has been read (search was open and is now closed), the island's card for it goes away. Only after it was open,
    // so an answer that arrives while search is closed is not thrown away before it has been seen.
    var assistantWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(spotlightOpen) {
        if (spotlightOpen) assistantWasOpen = true
        else if (assistantWasOpen) {
            assistantWasOpen = false
            AssistantSession.seen()
            // A task's result too: it has been seen, so its card and the island's line for it go.
            com.jake.duolauncher.search.agent.AgentSessionHolder.current()?.seen()
        }
    }
    // Jiggle mode on the iOS layout hides the status bar too: its Edit and Done capsules take that row, as on an iPhone.
    //
    // So does anything grown out of the island on the iOS layout (the island open, peeking or being pulled down, and search growing out of
    // it). The Home island is drawn in the launcher's window, under SystemUI's status bar window, so the clock and icons were drawn on top of
    // the open island; an iPhone's expanded island covers its status bar, so here the bar steps aside while the island is out. Home keeps the
    // bar's room while it is hidden (homeInsets), so nothing moves. It comes back a moment after the island has gone back in, not while it is
    // still shrinking over that row.
    // An event flash (a VPN change, the ringer, an app's name) counts too: it widens the pill past the icons' gaps for its few seconds.
    // A flash waiting for the island to come back (it steps aside while something has Home: see homeTakeover) does not hold the bar off.
    val islandOut by remember(island) { derivedStateOf { island.expanded || island.peeked || island.pullFraction != null ||
        (island.flashTitle != null && !IslandRuntime.homeTakeover) } }
    // When the overlay draws the island above the status bar (the accessibility service's window) the bar can stay: the island already covers
    // it. Hiding it anyway made Home redraw behind the island on every frame the bar animated, which was most of the island's dropped frames.
    // Search is drawn in Home's own window, under the bar, so it still hides it.
    val islandCoversBar = iosLayout && ((islandOut && !IslandRuntime.overlayAboveStatusBar) || spotlightOpen)
    var barHeldForIsland by remember { mutableStateOf(false) }
    LaunchedEffect(islandCoversBar) { if (islandCoversBar) barHeldForIsland = true else { delay(380); barHeldForIsland = false } }
    // In jiggle mode the status bar gives its row to the Edit bar's two buttons on every layout, as an iPhone's does.
    val statusHidden = railShown || homeEditing || (iosLayout && (islandCoversBar || barHeldForIsland))
    LaunchedEffect(statusHidden) { onStatusMode(statusHidden) }
    // The overlay's island (drawn over Home when the accessibility service is on) follows Home's bar and rail too.
    SideEffect { IslandRuntime.homeStatusHidden = statusHidden; IslandRuntime.homeRailShown = railShown }
    // A ringing timer wins over search and the control panel: Home's island is drawn under both, so they close and the alarm is seen and
    // can be stopped (IslandEventArbiter.overlayYields). A settings sheet stays open.
    LaunchedEffect(IslandTools.ringing) { if (IslandTools.ringing) { spotlightOpen = false; controlPanelOpen = false } }
    // Home's island is fed while the launcher is in front, whether or not a sheet or search is covering the island.
    val lifecycleState by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    HoldIslandEvents("home", appearance.island && lifecycleState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED))
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) {
        spotlightOpen = false
        // Leaving for an app from My feed or the App Library (opening one, or picking one in Recents): Home is put back on its own page now,
        // while it cannot be seen, so going home lands there directly. It used to come back on the feed or the Library and then swipe across
        // to Home as the app closed. Not when the screen is only turning off: waking up keeps the page.
        val page = pager.currentPage
        val awake = context.getSystemService(android.os.PowerManager::class.java)?.isInteractive != false
        if (awake && (page < 0 || page >= homePages)) scope.launch { pager.scrollToPage(lastHomePage.coerceIn(0, homePages - 1)) }
    }
    // A soft tick as each page settles (not on the first composition).
    LaunchedEffect(Unit) { snapshotFlow { pager.settledPage }.drop(1).collect { UnoFeedback.play(Cue.PAGE, haptic) } }
    // Themed icons are baked into bitmaps, so a style change (or, while themed, a light/dark flip) rebuilds them.
    val iconStyleNow = extras?.store?.state?.iconStyle ?: IconStyle.ORIGINAL
    val themedDarkNow = (iconStyleNow.recolours || iconStyleNow == IconStyle.AUTOMATIC) && appearance.dark
    var iconsSeeded by remember { mutableStateOf(false) }
    val accentKey = if (iconStyleNow.usesWallpaper(appearance.wallpaperColor)) LauncherBackgroundCache.revision.intValue else -1
    val iconPackNow = extras?.store?.state?.iconPack.orEmpty()
    val iconLightingNow = extras?.store?.state?.iconLighting ?: true
    val iconShapeNow = extras?.store?.state?.iconShape ?: AppIconShape.SQUIRCLE
    val iconAccentNow = extras?.store?.state?.iconAccent ?: 0
    // What a widget that offers apps may show and how it opens one: never a hidden app, nor one Focus is hiding while it is on.
    val focusHides = extras?.store?.state?.let { if (it.focusOn) it.focusHidden else emptySet() }.orEmpty()
    val homeApps = remember(state.visibleApps, focusHides) {
        HomeApps(state.visibleApps.filter { it.id !in focusHides }, { app -> onLaunch(app) }, { customizationPage = CustomizationPage.HOME; sheet = "settings" })
    }
    // The shadow under an icon follows whether icons are shaped (it is drawn live, outside the icon's bitmap).
    androidx.compose.runtime.SideEffect {
        com.jake.duolauncher.appearance.IconFinish.shaped = iconShapeNow != AppIconShape.SQUIRCLE && iconPackNow.isEmpty()
        // Clear hyper glass: Home draws the wallpaper behind each icon, and an icon you can see through has no shadow under it.
        com.jake.duolauncher.appearance.HyperGlassHome.on = iconStyleNow.clear && iconPackNow.isEmpty()
        com.jake.duolauncher.appearance.HyperGlassHome.shape = iconShapeNow
        com.jake.duolauncher.appearance.HyperGlassHome.moving = { nativePager.isScrollInProgress }
    }
    LaunchedEffect(iconStyleNow, themedDarkNow, accentKey, iconPackNow, iconLightingNow, iconShapeNow, iconAccentNow) { if (iconsSeeded) model.refresh() else iconsSeeded = true }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { controlPanelOpen = false }
    BackHandler(enabled = controlPanelOpen) { controlPanelOpen = false }
    BackHandler(enabled = sheet == "widgets") { widgetPickerBack() }
    BackHandler(enabled = sheet.isEmpty()) { if (resizeSlot != null) { resizeSlot = null; holdMenu = null } else if (drag.active) {
        val destination = if (drag.source?.target is DropTarget.Library) homePages else drag.originPage.coerceAtMost(homePages - 1)
        drag.clear(); scope.launch { pager.scrollToPage(destination) }
    } else if (holdMenu != null) holdMenu = null else if (emptyCellIndex != null) emptyCellIndex = null else if (selectedId != null) selectedId = null else { focus.clearFocus(); scope.launch { pager.animateScrollToPage(0) } } }
    // In jiggle mode an app's badge takes it off Home, and a widget's removes the widget, as on iOS.
    // A removed widget's own style, shape and look are forgotten with it, however it was removed: its slot number is used again by the next one.
    val forgetWidgetLook: (Int) -> Unit = { slot ->
        WidgetStyles.set(launcherActivity, slot, null); WidgetShapes.set(launcherActivity, slot, null); WidgetLooks.clear(launcherActivity, slot)
    }
    // A widget just removed, and the layout's revision just after: "Widget removed · Undo" for five seconds. Its look is kept until then, so
    // Undo brings it back as it was; Undo only reverts the removal if nothing else on Home has changed since.
    var removedWidget by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(removedWidget) {
        val (slot, _) = removedWidget ?: return@LaunchedEffect
        delay(UNDO_WINDOW_MS)
        if (model.placement(slot) == null) forgetWidgetLook(slot)
        removedWidget = null
    }
    val noteWidgetRemoved: (Int) -> Unit = { slot ->
        removedWidget?.let { (earlier, _) -> if (model.placement(earlier) == null) forgetWidgetLook(earlier) }
        removedWidget = slot to model.state.value.editRevision
    }
    val removeWidgetWithUndo: (Int) -> Unit = { slot -> widgets.remove(slot); noteWidgetRemoved(slot) }
    val editActions = remember(model, widgets) { HomeEditActions({ app -> model.setPinned(app.id, false) }, { slot -> removeWidgetWithUndo(slot) }) }
    BackHandler(enabled = homeEditing && sheet.isEmpty() && !drag.active && selectedId == null && resizeSlot == null) { homeEditing = false }
    // Search is on top of all of the above, so its Back comes last: the handler registered last is asked first. Where it used to be, before
    // Home's own catch-all, that one took Back while search was open and search stayed.
    // The gesture is followed as it is made (Android 14 and later): search eases back toward the pill with the finger, and closes when
    // it is let go or springs out again when it is taken back. With something typed, Back only clears it, so nothing moves.
    androidx.activity.compose.PredictiveBackHandler(enabled = spotlightOpen) { events ->
        val closes = !island.surface.searchTyped
        try {
            events.collect { if (closes) island.surface.backPull = it.progress }
            island.surface.back()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            scope.launch { androidx.compose.animation.core.Animatable(island.surface.backPull).animateTo(0f, UnoMotion.settle()) { island.surface.backPull = value } }
            throw cancelled
        }
    }
    val openFeed = { scope.launch { pager.animateScrollToPage(-1) }; Unit }
    val openLibrary = { scope.launch { pager.animateScrollToPage(homePages) }; Unit }

    val dragWindowPage = if (expandedWorkspace && (drag.active || widgetSession != null)) pager.settledPage else pager.currentPage
    val eligibleDragPages = remember(expandedWorkspace, dragWindowPage, visibleHomePages) {
        if (expandedWorkspace && dragWindowPage in 0 until visibleHomePages) {
            setOfNotNull((dragWindowPage - 1).takeIf { it >= -1 }, dragWindowPage)
        } else setOf(dragWindowPage)
    }
    // Everything that follows the finger. The pointer moves on every touch event, and reading it directly here made this whole screen
    // recompose for each one while an app was being dragged. Reading it inside derivedStateOf means the screen is recomposed only when
    // the answer (what is under the finger, and whether a drop would make a folder) changes.
    val eligiblePagesNow = rememberUpdatedState(eligibleDragPages)
    val dragTargets by remember { derivedStateOf {
        val active = drag.active
        val region = if (active) drag.destination(drag.pointer, eligiblePagesNow.value) else null
        val raw = region?.target
        val adjusted = if (raw is DropTarget.Home && drag.source?.target is DropTarget.Widget) {
            val slot = (drag.source!!.target as DropTarget.Widget).index
            model.placement(slot)?.let {
                DropTarget.Home(adjustedWidgetDropIndex(raw.index, it, drag.source!!.bounds, drag.origin))
            } ?: raw
        } else if (raw is DropTarget.Home && drag.source?.category != null) DropTarget.Home(categoryDropIndex(raw.index, drag.source!!, drag.origin))
        else raw
        val folderApp = (if (active && drag.moved) folderDropTarget(region, drag.pointer, drag.source, ::isFolderId, drag.folderHeld) else null)
            .also { drag.folderHeld = it }
        // A widget held over the middle of another widget would stack onto it.
        val stackSlot = if (active && drag.moved) (drag.source?.target as? DropTarget.Widget)?.let { src ->
            drag.regions.values.firstOrNull { r ->
                val t = r.target as? DropTarget.Widget
                t != null && t.index != src.index && r.page in eligiblePagesNow.value && widgetCentre(r.bounds).contains(drag.pointer) &&
                    canStackWidget(model.placement(src.index), model.placement(t.index), widgets)
            }?.let { (it.target as DropTarget.Widget).index }
        } else null
        DragTargets(raw, adjusted, folderApp, stackSlot)
    } }
    val rawTarget = dragTargets.raw
    val target = dragTargets.target
    // A tick each time the dragged icon crosses into a different Home cell, the reorder feel of iOS. The drag must
    // actually be moving (not the initial placement), and only a Home-cell change fires, so a drag within one cell stays quiet.
    val dragCell = (target as? DropTarget.Home)?.index
    LaunchedEffect(dragCell) {
        if (drag.active && drag.moved && dragCell != null) UnoFeedback.play(Cue.DETENT, haptic)
    }
    val blockedDock = drag.moved && target is DropTarget.Dock &&
        if (drag.source?.folderId != null) state.dock.none { it == null }
        else drag.source?.appId?.let { !canPlaceInDock(state.layout, it) } == true
    // Over the middle of another app nothing reflows out of the way; held there a moment, the app grows and the drop makes a folder, as on
    // Pixel. A drop there before that is an ordinary move: the app under it steps aside. (Every drop on an icon used to make a folder, so an
    // icon could hardly be put where another was.)
    val folderTargetApp = dragTargets.folderApp
    var folderIntent by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(folderTargetApp) {
        folderIntent = null
        if (folderTargetApp != null) {
            delay(FOLDER_DWELL_MS)
            folderIntent = folderTargetApp
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    SideEffect { drag.folderIntentApp = folderIntent }
    // Held there for a moment, the widget will stack (as on iOS): a quick pass over a widget just moves it as before.
    var stackIntent by remember { mutableStateOf<Int?>(null) }
    val stackCandidate = dragTargets.stackSlot
    LaunchedEffect(stackCandidate) {
        stackIntent = null
        if (stackCandidate != null) {
            delay(STACK_DWELL_MS)
            stackIntent = stackCandidate
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    SideEffect { drag.stackIntentSlot = stackIntent }
    // The icons make room only once the finger has rested over a cell for a moment, as on iOS: a finger passing over a row on its way
    // somewhere does not send every icon in it sliding, and one heading for an app's middle (to make a folder) does not push that app away
    // first. Anything but a Home cell (the dock, Remove) answers at once.
    var settledTarget by remember { mutableStateOf<DropTarget?>(null) }
    LaunchedEffect(drag.active) { if (!drag.active) settledTarget = null }
    val reflowDensity = LocalDensity.current.density
    LaunchedEffect(target, drag.moved) {
        if (target is DropTarget.Home && drag.moved && settledTarget != null) {
            delay(REFLOW_DWELL_MS)
            // A finger still travelling (on its way past this cell to another) leaves the icons it passes where they are: they make room once
            // it slows over a cell, so a drag across a row no longer sends each icon aside and back as it goes by.
            var last = drag.pointer
            while (true) {
                delay(ReflowPace.SAMPLE_MS)
                val now = drag.pointer
                if (ReflowPace.slow((now - last).getDistance(), ReflowPace.SAMPLE_MS, reflowDensity)) break
                last = now
            }
        }
        settledTarget = target
    }
    val insertionTarget = settledTarget.takeIf { drag.moved && it == target && !blockedDock && folderTargetApp == null && stackIntent == null }
        // While the finger is between settling points the layout keeps the last arrangement, rather than snapping back to the saved one.
        ?: settledTarget.takeIf { drag.moved && it is DropTarget.Home && target is DropTarget.Home && folderTargetApp == null && stackIntent == null }
    val widgetRawTarget = widgetSession?.let { session -> drag.regions.values.firstOrNull {
        it.target is DropTarget.Home && it.page in eligibleDragPages && it.bounds.contains(session.pointer)
    }?.target as? DropTarget.Home }
    val widgetDraft = widgetSession?.let { session -> session.candidate ?: widgetRawTarget?.let { cell ->
        widgetCandidate(state.layout, session.slot, session.targetIndex ?: cell.index, session.span.width, session.span.height)
    } ?: session.targetIndex?.let { widgetCandidate(state.layout, session.slot, it, session.span.width, session.span.height) } }
    val dropHomePage = if (pager.currentPage >= visibleHomePages)
        lastHomePage.coerceIn(0, homePages - 1) else pager.currentPage.coerceIn(0, homePages)
    val categorySlot = remember(drag.source?.category) { model.nextWidgetSlot() }
    SideEffect { drag.roomOnlySlot = categorySlot.takeIf { drag.active && drag.source?.category != null } }
    val previewLayout = remember(state.layout, drag.source, insertionTarget, drag.moved, liveResize) {
        val id = drag.source?.appId
        when {
            liveResize != null -> liveResize!!.layout
            id != null && insertionTarget is DropTarget.Home -> dropApp(state.layout, id, insertionTarget)
            id != null && insertionTarget is DropTarget.Dock -> dropApp(state.layout, id, insertionTarget)
            drag.source?.target is DropTarget.Widget && insertionTarget is DropTarget.Home ->
                moveWidget(state.layout, (drag.source!!.target as DropTarget.Widget).index, insertionTarget.index)
            // A category tile over Home: the icons make room for the large folder it will become.
            drag.source?.category != null && insertionTarget is DropTarget.Home ->
                HomeResizeRules.placeLargeFolderAt(state.layout, categorySlot, insertionTarget.index) ?: state.layout
            else -> state.layout
        }
    }
    val edgeWidthNow = rememberUpdatedState(with(LocalDensity.current) { 30.dp.toPx() })
    val edgeActive = (drag.active && drag.moved) || widgetSession?.dragging == true
    // Which screen edge the finger is on (turns the page after a hold); derived for the same reason as dragTargets above.
    val edgeNow by remember { derivedStateOf {
        val session = widgetSession
        val active = (drag.active && drag.moved) || session?.dragging == true
        if (!active) 0 else dragEdgeDirection(session?.takeIf { it.dragging }?.pointer ?: drag.pointer, drag.rootBounds, edgeWidthNow.value)
    } }
    val edge = edgeNow
    LaunchedEffect(edgeActive, edge) {
        if (edge != 0) while (drag.active || widgetSession?.dragging == true) {
            delay(EDGE_TURN_MS)
            // A category tile leaving the App Library goes to the Home page last shown, as an app taken from the library does.
            val next = if (edge < 0 && drag.source?.category != null && pager.currentPage >= homePages) lastHomePage.coerceIn(0, homePages - 1)
                else (pager.currentPage + edge).coerceIn(0, homePages)
            if ((!drag.active && widgetSession?.dragging != true) || next == pager.currentPage) break
            // Do not key this effect on currentPage: it changes halfway through the
            // animation and would cancel the turn before the inner grid is visible.
            // Once the hold commits a turn, finish its animation while the finger moves
            // into the incoming page. Leaving the edge cancels only the next hold timer.
            scope.launch { pager.animateScrollToPage(next) }.join()
        }
    }
    // Folds the widget in [otherSlot] into the stack behind [baseSlot]. An Android widget is remembered as a member before its grid spot is
    // removed (so it is not unbound); an Uno widget joins under a code that keeps its slot, so its saved data goes with it.
    fun mergeWidgetIntoStack(baseSlot: Int, otherSlot: Int): Boolean {
        val other = model.placement(otherSlot) ?: return false
        return (if (other.id >= 0) WidgetStacks.add(baseSlot, other.id).also { if (it) widgets.remove(other.slot) }
        else WidgetStacks.add(baseSlot, StackRules.unoCode(other.id, other.slot)).also { if (it) model.removePlacement(DropTarget.Widget(other.slot)) })
            .also { if (it) stackedAtRevision = model.state.value.editRevision }
    }
    /** The sizes a placed widget can take: a large folder's own, an app widget's from its provider, none for Uno's (any size that fits). */
    fun constraintsFor(placement: WidgetPlacement): WidgetSpanConstraints? = if (placement.id == FOLDER_WIDGET) FOLDER_SPAN_CONSTRAINTS
        else gridSizingNow?.let { sizing -> widgets.manager.getAppWidgetInfo(placement.id)?.let { widgets.sizing(it, sizing) } }
    /** Puts the resize frame round the widget in [slot], as Pixel does when a held widget is let go. */
    fun startResize(slot: Int) {
        val placement = model.placement(slot) ?: return
        resizeSlot = slot; resizeColumn = placement.column; resizeRow = placement.row
        resizeWidth = placement.spanX; resizeHeight = placement.spanY; resizeConstraints = constraintsFor(placement)
    }
    // Resizing by the corner (HomeResize). The id the folder will have if a large folder is dragged down to one cell, and the slot a folder
    // will take as a large folder: both fixed for one gesture, so the preview does not change identity under the finger.
    val resizeFolderId = remember { mutableStateOf(newFolderId()) }
    // Everything the corner resize decides is read from the model as it is now, never from this composition's copy of it: the gesture's
    // callbacks outlive the composition that made them, and a copy taken a few drops ago put apps back on Home and lost a folder's apps.
    fun installedOnly(ids: List<String>): List<String> { val installed = model.state.value.apps.mapTo(HashSet()) { it.id }; return ids.filter { it in installed } }
    /** The smallest and largest size [subject] can take, or null when it cannot be resized here. */
    fun resizeLimits(subject: ResizeSubject): Pair<WidgetSpan, WidgetSpan>? = when (subject) {
        // The model's layout, not this composition's copy: a folder made a moment ago is drawn (and asked about) before this screen recomposes.
        is ResizeSubject.Folder -> model.folder(subject.id)?.takeIf(HomeResizeRules::fitsLarge)?.let { WidgetSpan(1, 1) to WidgetSpan(GRID_COLUMNS, GRID_ROWS) }
        is ResizeSubject.Widget -> model.placement(subject.slot)?.takeIf { it.page >= -1 && it.row in 0 until GRID_ROWS }?.let { p ->
            if (p.id == FOLDER_WIDGET) WidgetSpan(1, 1) to WidgetSpan(GRID_COLUMNS, GRID_ROWS)
            else {
                val c = constraintsFor(p)
                when {
                    c == null && p.id >= 0 -> null
                    c == null -> WidgetSpan(2, 2) to WidgetSpan(GRID_COLUMNS, GRID_ROWS)
                    else -> WidgetSpan(if (c.canResizeHorizontally) c.minimum.width else p.spanX, if (c.canResizeVertically) c.minimum.height else p.spanY) to
                        WidgetSpan(if (c.canResizeHorizontally) c.maximum.width else p.spanX, if (c.canResizeVertically) c.maximum.height else p.spanY)
                }
            }
        }
    }
    fun resizeTo(subject: ResizeSubject, askedW: Int, askedH: Int) {
        val (min, max) = resizeLimits(subject) ?: return
        var w = askedW.coerceIn(min.width, maxOf(min.width, max.width)); var h = askedH.coerceIn(min.height, maxOf(min.height, max.height))
        val base = model.state.value.layout
        val next: LiveResize? = when (subject) {
            is ResizeSubject.Folder -> {
                val folder = base.folder(subject.id) ?: return
                if (w * h == 1) LiveResize(subject, 1, 1, base, null, subject.id)
                else {
                    val slot = liveResize?.shownSlot?.takeIf { liveResize?.subject == subject } ?: model.nextWidgetSlot()
                    HomeResizeRules.enlargeFolder(base, subject.id, slot, w, h).takeIf { it != base }?.let {
                        LargeFolders.previewing = mapOf(slot to HomeResizeRules.asLarge(folder.copy(appIds = installedOnly(folder.appIds))))
                        LiveResize(subject, w, h, it, slot, null)
                    }
                }
            }
            is ResizeSubject.Widget -> {
                val p = model.placement(subject.slot) ?: return
                if (p.id != FOLDER_WIDGET && iosLayout) {
                    val c = constraintsFor(p) ?: WidgetSpanConstraints(min, min, max, true, true)
                    val room = c.copy(maximum = WidgetSpan(minOf(c.maximum.width, GRID_COLUMNS - p.column), minOf(c.maximum.height, GRID_ROWS - p.row)))
                    IosWidgetSizes.snap(WidgetSpan(w, h), room).let { w = it.width; h = it.height }
                }
                val large = if (p.id == FOLDER_WIDGET) LargeFolders.of(subject.slot) else null
                when {
                    large != null && w * h == 1 -> {
                        val folder = HomeResizeRules.asFolder(resizeFolderId.value, large.copy(appIds = installedOnly(large.appIds)))
                        HomeResizeRules.shrinkLargeFolder(base, subject.slot, folder).takeIf { it != base }?.let { LiveResize(subject, 1, 1, it, null, folder.id) }
                    }
                    w == p.spanX && h == p.spanY -> LiveResize(subject, w, h, base, subject.slot, null)
                    // Things in the way are pushed aside; where they cannot be, the nearest size that fits (the frame's rubber band shows the rest).
                    else -> {
                        val shown = liveResize?.takeIf { it.subject == subject }
                        val asked = w to h
                        HomeResizeRules.reframeNearest(base, subject.slot, w, h, shown?.spanX ?: p.spanX, shown?.spanY ?: p.spanY,
                            allowed = if (p.id != FOLDER_WIDGET && iosLayout) { a, b -> (a to b) == asked } else { _, _ -> true })
                            ?.let { (layout, nw, nh) -> LiveResize(subject, nw, nh, layout, subject.slot, null) }
                    }
                }
            }
        }
        if (next == null) return
        if (next.subject != liveResize?.subject || next.spanX != liveResize?.spanX || next.spanY != liveResize?.spanY) UnoFeedback.play(Cue.DETENT, haptic)
        if (!(subject is ResizeSubject.Folder && next.shownSlot != null)) LargeFolders.previewing = emptyMap()
        liveResize = next
    }
    fun endResize(keep: Boolean) {
        val live = liveResize ?: return
        liveResize = null
        ResizeStretch.pull = null
        LargeFolders.previewing = emptyMap()
        resizeFolderId.value = newFolderId()
        if (!keep) return
        val changed = when (val subject = live.subject) {
            is ResizeSubject.Folder -> live.spanX * live.spanY > 1 && model.enlargeFolder(subject.id, live.spanX, live.spanY) != null
            is ResizeSubject.Widget -> {
                val p = model.placement(subject.slot)
                when {
                    p == null -> false
                    p.id == FOLDER_WIDGET && live.spanX * live.spanY == 1 -> model.shrinkLargeFolder(subject.slot, installedOnly(LargeFolders.of(subject.slot).appIds)) != null
                    live.spanX != p.spanX || live.spanY != p.spanY -> model.resizeFromCorner(subject.slot, live.spanX, live.spanY)
                    else -> false
                }
            }
        }
        if (changed) UnoFeedback.play(Cue.TICK, haptic)
    }
    // Made with each composition of the screen, so its callbacks always see this composition's values (a remembered copy held an old one).
    val resizeActions = HomeResizeActions(liveResize, canResize = { resizeLimits(it) != null }, drag = { s, w, h -> resizeTo(s, w, h) },
        end = { endResize(it) })
    val landingGhostPx = with(LocalDensity.current) { 66.dp.toPx() }
    fun finishDrag(cancelled: Boolean) {
        val source = drag.source ?: return
        val stackOnto = if (drag.moved && !cancelled && source.target is DropTarget.Widget) drag.stackIntentSlot else null
        val moved = drag.moved
        // A drag that follows a hold takes the menu the hold opened away with it, whether or not the effect that watches for a move got to run.
        if (menuFromHold && (moved || cancelled)) { menuFromHold = false; selectedId = null }
        val holdShown = holdMenu != null
        if (holdShown && (moved || cancelled)) holdMenu = null
        val rawDestination = if (moved && !cancelled) drag.destination(drag.pointer, eligibleDragPages)?.target else null
        val destination = if (rawDestination is DropTarget.Home && source.category != null) DropTarget.Home(categoryDropIndex(rawDestination.index, source, drag.origin))
        else if (rawDestination is DropTarget.Home && source.target is DropTarget.Widget) {
            model.placement(source.target.index)?.let {
                DropTarget.Home(adjustedWidgetDropIndex(rawDestination.index, it, source.bounds, drag.origin))
            }
                ?: rawDestination
        } else rawDestination
        // An app dropped on a large folder goes into it (and leaves its Home or dock spot, as it would into an ordinary folder).
        val largeFolderSlot = if (moved && !cancelled && source.appId != null && !isFolderId(source.appId) && source.folderId == null &&
            (source.target is DropTarget.Home || source.target is DropTarget.Dock || source.target is DropTarget.Library))
            drag.regions.values.firstOrNull { it.target is DropTarget.Widget && it.widgetId == FOLDER_WIDGET && it.page in eligibleDragPages &&
                it.bounds.contains(drag.pointer) }?.let { (it.target as DropTarget.Widget).index } else null
        var madeFolderId: String? = null
        val folderOntoApp = if (moved && !cancelled && destination is DropTarget.Home)
            folderDropTarget(drag.destination(drag.pointer, eligibleDragPages), drag.pointer, source, ::isFolderId, drag.folderHeld)?.takeIf { it == drag.folderIntentApp } else null
        val changed = when {
            // A category tile: let go over Home it becomes a large folder of its apps there; let go in the library it keeps its new place.
            source.category != null -> when {
                !moved || cancelled -> false
                destination is DropTarget.Home -> LibraryCategoryDrag.groups[source.category]?.let { apps ->
                    model.addLargeFolder(destination.index, LargeFolder(source.category.take(LargeFolderRules.MAX_TITLE),
                        apps.map { it.id }.take(LargeFolderRules.MAX_APPS))) != null } ?: false
                pager.currentPage >= visibleHomePages -> { LibraryCategoryDrag.previewOrder?.let(LibraryCategoryOrder::save); false }
                else -> false
            }
            stackOnto != null && source.target is DropTarget.Widget -> mergeWidgetIntoStack(stackOnto, source.target.index)
            largeFolderSlot != null && source.appId != null && LargeFolders.add(largeFolderSlot, source.appId) -> {
                if (source.target is DropTarget.Home || source.target is DropTarget.Dock) model.removePlacement(source.target)
                true
            }
            folderOntoApp != null && destination is DropTarget.Home && source.folderId == null -> {
                val name = suggestedFolderName(context, listOfNotNull(appsById[folderOntoApp], appsById[source.appId]))
                madeFolderId = model.createFolder(folderOntoApp, source.appId ?: "", destination.index, name)
                madeFolderId != null
            }
            source.folderId != null && destination is DropTarget.Folder ->
                model.addAppToFolder(destination.id, source.appId ?: "")
            source.folderId != null && destination != null && source.appId != null ->
                model.removeAppFromFolder(source.folderId, source.appId, destination)
            destination == DropTarget.Remove -> model.removePlacement(source.target)
                .also { removed -> if (removed && source.target is DropTarget.Widget) noteWidgetRemoved(source.target.index) }
            destination is DropTarget.Home && source.target is DropTarget.Widget -> model.moveWidgetTo(source.target.index, destination.index)
            destination != null && source.appId != null -> model.applyDrop(source.appId, destination)
            else -> false
        }
        val returnToLibrary = source.target is DropTarget.Library && source.folderId == null && !changed
        // The picture under the finger glides into the place the app or folder now has (or back to where it was, when the drop changed
        // nothing), as on iOS, instead of vanishing there and the icon popping up in its cell.
        val landsOnHome = destination is DropTarget.Home || destination is DropTarget.Dock || (!changed && (source.target is DropTarget.Home || source.target is DropTarget.Dock))
        if (moved && !cancelled && source.appId != null && source.folderId == null && madeFolderId == null && largeFolderSlot == null && landsOnHome &&
            (appsById[source.appId] != null || state.layout.folder(source.appId) != null))
            drag.landing = DropLanding(source.appId, drag.pointer + Offset(0f, -landingGhostPx * .15f), landingGhostPx)
        val destinationHomePage = (destination as? DropTarget.Home)?.index?.let(::homeCellPage)
        val currentWindow = pager.settledPage.coerceIn(0, visibleHomePages - 1)
        val page = when (destination) {
            is DropTarget.Home -> if (expandedWorkspace && homeCellPage(destination.index) in eligibleDragPages) currentWindow else destinationHomePage!!
            is DropTarget.Dock -> dropHomePage
            is DropTarget.Widget -> 0
            else -> if (source.target is DropTarget.Library) pager.currentPage else drag.originPage
        }
        scope.launch {
            // Let a new home page compose before removing the temporary drop page.
            withFrameNanos { }
            drag.clear()
            withFrameNanos { }
            pager.scrollToPage(if (returnToLibrary) model.state.value.homePages else page.coerceIn(0, model.state.value.homePages - 1))
            if (moved && !cancelled && madeFolderId != null) { newFolderId = madeFolderId; openFolderId = madeFolderId }
            // Let go after the hold menu opened, without moving: the menu stays and the resize frame comes round the widget, as on Pixel.
            if (!moved && !cancelled && holdShown && source.target is DropTarget.Widget && holdMenu?.widgetSlot == source.target.index)
                startResize(source.target.index)
            if (!moved && !cancelled && !holdShown) {
                if (source.target is DropTarget.Dock && (source.appId == null || selectedId == null)) { dockSlot = source.target.index; sheet = "dock" }
                else if (source.target is DropTarget.Widget) { widgetSlot = source.target.index; sheet = "widgetActions" }
                else if (source.appId?.let(::isFolderId) == true) openFolderId = source.appId
                else if (source.folderId != null) drag.folderMenuRequest = source.appId
                else if (source.folderId == null && source.category == null) {
                    selectedId = source.appId
                    if (menuAnchor == null && (source.target is DropTarget.Home || source.target is DropTarget.Library || source.target is DropTarget.Dock)) menuAnchor = source.bounds
                }
            }
        }
    }

    // As iOS does, the menu opens as soon as the press is long enough, with the finger still down, and goes away if the finger then drags the app.
    // Only a plain app on Home or in the App Library gets it; the dock, folders and widgets keep what they had.
    val heldSource = drag.source
    LaunchedEffect(drag.active, drag.moved, heldSource) {
        val held = heldSource
        if (drag.moved) {
            if (menuFromHold) { menuFromHold = false; selectedId = null }
            holdMenu = null
            return@LaunchedEffect
        }
        // A held widget or folder on Home gets its own small menu.
        val heldWidget = (held?.target as? DropTarget.Widget)?.takeIf { held.movable }
        val heldFolder = held?.appId?.takeIf { isFolderId(it) && held.folderId == null && held.target is DropTarget.Home }
        if (drag.active && held != null && (heldWidget != null || heldFolder != null) && !homeEditing && sheet.isEmpty() && selectedId == null && holdMenu == null) {
            delay(120L)
            if (drag.active && !drag.moved && holdMenu == null) holdMenu = HoldTarget(heldWidget?.index, heldFolder, held.bounds)
            return@LaunchedEffect
        }
        val appId = held?.appId
        if (!drag.active || held == null || appId == null || homeEditing || sheet.isNotEmpty() || selectedId != null) return@LaunchedEffect
        if (isFolderId(appId) || held.folderId != null || !(held.target is DropTarget.Home || held.target is DropTarget.Library || held.target is DropTarget.Dock)) return@LaunchedEffect
        delay(120L)   // a press that goes straight into a drag never flashes the menu
        if (drag.active && !drag.moved && selectedId == null) { menuFromHold = true; selectedId = appId; menuAnchor = held.bounds }
    }

    LaunchedEffect(drag.moved, drag.active) {
        // A category tile stays in the library while it is moved there (the tiles reorder); the left edge turns the page to Home.
        if (drag.active && drag.moved && drag.source?.target is DropTarget.Library && drag.source?.category == null && pager.currentPage >= homePages) {
            withFrameNanos { }
            pager.scrollToPage(lastHomePage.coerceIn(0, homePages - 1))
        }
    }

    Box(Modifier.fillMaxSize().testTag("launcher-root").homeDragInput(drag,
        enabled = sheet.isEmpty() && !showFirstRun && selectedId == null && resizeSlot == null && pager.currentPage >= 0,

        page = pager.currentPage, eligiblePages = eligibleDragPages, instant = homeEditing, onStart = {
            focus.clearFocus(); keyboard?.hide(); UnoFeedback.play(Cue.LONG_PRESS, haptic)
            if (drag.source?.folderId != null) openFolderId = null
            // An app held in the App Library stays there, with its menu open, until the finger moves; only then does the pager go to Home to
            // take the drag (below). It used to jump to Home the moment the press was long enough, which left no library to show a menu over.
        },
        onFinish = { cancelled -> finishDrag(cancelled) })) {
        val homeBackdrop = rememberHomeBackdrop()
        val glassEnabled = appearance.liquidGlass
        val glassSettings = appearance.glass
        SideEffect { SharedWallpaperRuntime.settings = glassSettings }
        // With "Color from wallpaper" on, the glass takes the wallpaper's hue as well as the muted palette tint.
        val wallpaperAccent = LocalWallpaperAccent.current
        val glassTint = (if (glassEnabled) rememberGlassTint(Glass) else Glass).let { base ->
            if (wallpaperAccent != null) androidx.compose.ui.graphics.lerp(base, wallpaperAccent.glass, .6f) else base
        }
        // The wallpaper blurred once, for the big panels that move with a page (see FrostedGlass); rebuilt when the wallpaper or the theme changes.
        val frostedWallpaper = rememberFrostedWallpaper(homeBackdrop.wallpaper.graphicsLayer, Triple(appearance.dark, LauncherBackgroundCache.revision.intValue, glassEnabled))
        val pageGlass = remember(glassEnabled, homeBackdrop, glassTint, glassSettings, appearance.widgetStyle) {
            if (glassEnabled) PageGlass(homeBackdrop.wallpaper, glassTint, glassSettings, appearance.widgetStyle) else null
        }
        // Controls stacked over the pager (search, back to Home) refract the whole Home view.
        // It carries Home's widget tile too: the widgets sheet draws its previews with it, and they should look as they will on Home.
        val controlGlass = remember(glassEnabled, homeBackdrop, glassTint, glassSettings, appearance.widgetStyle) {
            if (glassEnabled) PageGlass(homeBackdrop.combined, glassTint, glassSettings, appearance.widgetStyle) else null
        }
        // Depth: the wallpaper is drawn a little larger than the screen and drifts the other way as the pages scroll, so it sits behind
        // them. It is recorded for the glass after the drift, so the glass bends what is really on screen.
        val animationsOn = remember { android.provider.Settings.Global.getFloat(launcherActivity.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f }
        val driftOn = appearance.wallpaperDepth && animationsOn
        // The wallpaper blurred once and read by the dock and every widget (see SharedGlass); rebuilt when anything that changes the wallpaper does.
        if (glassEnabled) rememberSharedWallpaper(homeBackdrop.wallpaper, homeBackdrop.art.graphicsLayer,
            listOf(appearance.dark, LauncherBackgroundCache.revision.intValue, DuneSceneCache.version.intValue, androidx.compose.ui.platform.LocalWindowInfo.current.containerSize)) { width ->
            if (driftOn) WallpaperDepth.drift(nativePager.currentPage + nativePager.currentPageOffsetFraction, nativePager.pageCount, width) else null
        }
        Box(Modifier.matchParentSize().then(if (glassEnabled) Modifier.recordBackdrop(homeBackdrop.wallpaper) else Modifier)) {
            Box(Modifier.matchParentSize().graphicsLayer {
                if (driftOn) {
                    val pages = nativePager.pageCount
                    val position = nativePager.currentPage + nativePager.currentPageOffsetFraction
                    val drift = WallpaperDepth.drift(position, pages, size.width)
                    scaleX = drift.scale; scaleY = drift.scale; translationX = drift.translationX
                }
            }) { DuneWallpaper(if (glassEnabled) Modifier.recordBackdrop(homeBackdrop.art) else Modifier) }
        }
        // On the App Library and the feed the wallpaper behind the glass cards is blurred, as on iOS: the blurred picture fades in as those pages come
        // into view (and out as Home returns), so the cards are translucent glass over a soft background. One picture drawn with an alpha: it costs
        // nothing while the pages move, and nothing at all on Home.
        frostedWallpaper.vivid?.let { blurred ->
            // Drawn with its alpha in the draw itself (no layer for the alpha) and not at all while Home is shown.
            Box(Modifier.matchParentSize().drawBehind {
                val amount = blurredPagesAmount(nativePager.currentPage + nativePager.currentPageOffsetFraction, nativePager.pageCount, firstHome)
                if (amount > .003f && size.width > 0f) drawImage(blurred, srcOffset = androidx.compose.ui.unit.IntOffset.Zero,
                    srcSize = androidx.compose.ui.unit.IntSize(blurred.width, blurred.height),
                    dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()),
                    alpha = amount, filterQuality = FilterQuality.Medium)
            })
        }
        // Home is deliberately IME-agnostic: it pads for the system bars and the display cutout
        // only, never for the soft keyboard. Spotlight's panel and the bottom glass consume the
        // IME themselves (and track it smoothly), so a keyboard never reflows the pager, dock,
        // rail, icons or wallpaper.
        // Jiggle mode's bar. The side layout draws it inside Home's safe area, below the status bar; the iOS layout draws it out here,
        // across the whole window, in the status bar's row (hidden while editing), where its two capsules sit on an iPhone. Drawn inside
        // the safe area and lifted up into that row, it took no touches: Compose delivers a touch only within a parent's bounds.
        val editBarShown = homeEditing && sheet.isEmpty() && !drag.active && !controlPanelOpen && !spotlightOpen && !showFirstRun
        val editBar: @Composable (Modifier) -> Unit = { barModifier ->
                HomeEditBar(controlGlass, ios = true,
                    onCustomize = { homeEditing = false; customizationPage = CustomizationPage.OVERVIEW; sheet = "settings:wallpaper" },
                    onAddApps = { homeEditing = false; sheet = "pins" },
                    onAddWidget = {
                        val page = pager.currentPage.coerceIn(0, homePages - 1)
                        homeEditing = false; widgetSlot = model.nextWidgetSlot(); widgetTargetIndex = page * HOME_CELLS
                        widgetPackage = null; widgetProfileSerial = null; widgetExactTarget = false; sheet = "widgets"
                    },
                    onAddPage = { if (model.addHomePage()) scope.launch { pager.animateScrollToPage(model.state.value.homePages - 1) } },
                    onRemovePage = pager.currentPage.takeIf { it in 1 until homePages && state.layout.pageIsEmpty(it) }?.let { page ->
                        { model.removeHomePage(page); Unit }
                    },
                    onMovePageEarlier = pager.currentPage.takeIf { it in 1 until homePages }?.let { page ->
                        { if (model.moveHomePage(page, -1)) scope.launch { pager.animateScrollToPage(page - 1) }; Unit }
                    },
                    onMovePageLater = pager.currentPage.takeIf { it in 0 until homePages - 1 }?.let { page ->
                        { if (model.moveHomePage(page, 1)) scope.launch { pager.animateScrollToPage(page + 1) }; Unit }
                    },
                    // Not straight after two widgets were stacked: Undo puts the layout back but not the stack, which would show one widget twice.
                    onUndo = if (state.canUndoEdit && state.editRevision != stackedAtRevision) {{ model.undoEdit(); UnoFeedback.play(Cue.TICK, haptic) }} else null,
                    onDone = { homeEditing = false }, modifier = barModifier)
        }
        // The iOS layout keeps the status bar's room even while the bar is hidden (in jiggle mode), so Home does not jump up as editing starts.
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        val homeInsets = (if (iosLayout || homeEditing) WindowInsets.systemBarsIgnoringVisibility else WindowInsets.systemBars).union(WindowInsets.displayCutout)
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(homeInsets)) {
            val wide = maxWidth.value >= 650f
            val sidewaysHome = maxWidth > maxHeight
            SideEffect { HomeScrollRegistry.sideways = sidewaysHome }
            val preset = if (wide) state.expanded else state.compact
            val density = LocalDensity.current
            val inLibrary = pager.currentPage == visibleHomePages
            var statusHeight by remember { mutableFloatStateOf(0f) }
            // The iOS layout applies to a phone-sized screen; the inner screen of a foldable keeps the side layout.
            val iosHome = iosLayout && !wide
            val geometry = if (iosHome) iosHomeGeometry(maxWidth.value, maxHeight.value, state.labels,
                    labelHeight = with(density) { 14.sp.toDp().value } + 6f, iconScale = preset.iconSize / 66f)
                else homeGeometry(maxWidth.value, maxHeight.value, preset, state.labels,
                statusHeight = if (railShown) statusHeight + 22f else 0f,
                labelHeight = with(density) { 14.sp.toDp().value } + 6f, inLibrary = inLibrary,
                homeBottomSpace = PageIndicatorLayout.reserveDp(isDefaultHome))
            SideEffect {
                resizePitchX = with(density) { (geometry.gridWidth / GRID_COLUMNS).dp.toPx() }
                resizePitchY = with(density) { minOf((geometry.widgetHeight + geometry.widgetGapY) / 2f, geometry.rowHeight).dp.toPx() }
                resizeTopPitch = with(density) { ((geometry.widgetHeight + geometry.widgetGapY) / 2f).dp.toPx() }
                resizeGapY = with(density) { geometry.widgetGapY.dp.toPx() }
                resizeIos = geometry.ios
                resizeAppPitch = with(density) { geometry.rowHeight.dp.toPx() }
                val topPitch = (geometry.widgetHeight + geometry.widgetGapY) / 2f
                gridSizingNow = WidgetGridSizing(GRID_COLUMNS, GRID_ROWS, geometry.gridWidth / GRID_COLUMNS,
                    minOf(topPitch, geometry.rowHeight), maxOf(topPitch, geometry.rowHeight), geometry.widgetGapX, geometry.widgetGapY,
                    topRowHeightDp = topPitch, appRowHeightDp = geometry.rowHeight)
            }
            LaunchedEffect(geometry.gridWidth, geometry.widgetHeight, geometry.rowHeight) { resizeSlot = null }
            SideEffect { expandedWorkspace = geometry.expanded }
            LaunchedEffect(geometry.expanded) {
                if (!geometry.expanded) {
                    val sessionTargetsLeading = widgetSession?.let { session ->
                        session.candidate?.page == -1 || session.targetIndex?.let(::homeCellPage) == -1
                    } == true
                    val savedTargetLeading = widgetTargetIndex != Int.MIN_VALUE && homeCellPage(widgetTargetIndex) == -1
                    if (sessionTargetsLeading || savedTargetLeading) {
                        widgetSession = null
                        widgetTargetIndex = Int.MIN_VALUE
                        widgetExactTarget = false
                        widgetPackage = null
                        widgetProfileSerial = null
                        widgetPlacementMessage = null
                        sheet = ""
                    }
                    val dragTouchesLeading = drag.source?.page == -1 ||
                        ((target as? DropTarget.Home)?.index?.let(::homeCellPage) == -1)
                    if (dragTouchesLeading) {
                        drag.clear()
                    }
                }
            }
            val contentHeight = maxHeight
            val panelWidth = maxWidth - geometry.homeWidth.dp
            // The iOS layout has no dock column: the pages run the full width, and the dock sits along the bottom.
            val pagerWidth = if (iosHome) maxWidth else maxWidth - preset.dockWidth.dp - 28.dp
            val pagerWidthPx = with(density) { pagerWidth.toPx() }
            val screenWidthPx = with(density) { maxWidth.toPx() }
            // Home runs the pager under the dock and status rail, iOS-style, so page content
            // slides beneath the glass during swipes and the lens has edges to bend. Compact
            // pages inset their content by this much, so the resting layout is unchanged.
            // Expanded widens only the workspace's clip: its gesture pager and
            // WorkspacePageMotion stay on pagerWidth, and panes keep their pagerWidth sizes.
            val pagerEndInset = maxWidth - pagerWidth
            val leftColumnOrigin = (maxWidth / 2f - geometry.gridWidth.dp) / 2f - 16.dp
            val homeStride = panelWidth - leftColumnOrigin
            val bottomSpace = if (iosHome) (geometry.bottomBarReserve + if (isDefaultHome) 0f else PageIndicatorLayout.SETUP_BUTTON_DP).dp
                else PageIndicatorLayout.reserveDp(isDefaultHome).dp
            // The App Library and the feed reach down to the page strip in both layouts: on the iPhone layout the dock and the Search pill slide away on those
            // pages, so the room they hold on Home is not kept free under the cards (they stopped well short of the bottom there).
            val surfaceBottomSpace = PageIndicatorLayout.reserveDp(isDefaultHome).dp
            val workspaceMotion = if (geometry.expanded) remember(firstHome, visibleHomePages, pagerWidth, homeStride, density) {
                WorkspacePageMotion(firstHome, visibleHomePages, with(density) { pagerWidth.toPx() }, with(density) { homeStride.toPx() })
            } else null
            val dockScroll = rememberScrollState()
            var gestureOriginInRoot by remember { mutableStateOf(Offset.Zero) }
            // Where the page-dots strip sits, so a press on it scrubs pages instead of dragging the pager.
            var pageStripBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
            var gestureOriginInWindow by remember { mutableStateOf(Offset.Zero) }
            val pagerInputEnabled = pager.currentPage in -firstHome..visibleHomePages && !drag.active &&
                widgetSession == null && resizeSlot == null && sheet.isEmpty() && !showFirstRun && selectedId == null &&
                openFolderId == null && emptyCellIndex == null && createFolderFirstId == null &&
                launcherActivity.backups.preview == null && !launcherActivity.backups.pickerPending &&
                !launcherActivity.backgrounds.pickerPending && widgets.setupStatus == null &&
                widgets.reconfigureWidgetId == null && !controlPanelOpen && !spotlightOpen
            Box(Modifier.fillMaxSize().onGloballyPositioned {
                gestureOriginInRoot = it.boundsInRoot().topLeft
                gestureOriginInWindow = it.boundsInWindow().topLeft
            }.onePageGestures(
                nativePager,
                pageGestures,
                motion = workspaceMotion,
                enabled = pagerInputEnabled,
                // Positive IDs are provider-owned Android views. Leave their vertical
                // stream untouched so scrollable widgets retain native gesture handling.
                // A dock that is already scrolled also gets first use of a downward drag.
                canStartDownwardSwipe = { point ->
                    if (pager.currentPage !in 0 until visibleHomePages) false else {
                        val region = drag.hit(point + gestureOriginInRoot, eligibleDragPages)
                        val rootOnScreen = IntArray(2).also(launcherRootView::getLocationOnScreen)
                        val screenPoint = point + gestureOriginInWindow +
                            Offset(rootOnScreen[0].toFloat(), rootOnScreen[1].toFloat())
                        val windowPoint = point + gestureOriginInWindow
                        !(region?.target is DropTarget.Dock && dockScroll.value > 0) &&
                            // A stack takes a vertical swipe that starts on it (it switches widgets); sideways swipes still turn pages.
                            StackBodyRegistry.bounds.values.none { it.contains(point + gestureOriginInRoot) } &&
                            !nativeWidgetConsumesVerticalGesture(launcherRootView, screenPoint) &&
                            // A downward drag that starts on the island pill is the island's pull (the peek) alone, never also a
                            // launcher shade/panel/search pull (docs/design.md: one owner per event).
                            !IslandEventArbiter.pressOnIslandPill(IslandRuntime.state.restPill, windowPoint.x, windowPoint.y)
                    }
                },
                // The right-hand swipe opens the launcher's own control panel; Notifications still use the system shade.
                onDownwardSwipeAt = { panel, startFraction ->
                    // A detent tick the moment the pull crosses its activation threshold, before the panel opens.
                    UnoFeedback.play(Cue.DETENT, haptic)
                    when (PullDownRouting.route(extras?.store?.state?.pullDown ?: PullDown.SMART, panel, startFraction)) {
                        // Opening search or the control panel tucks away a card that is down (it stays the island's recent notification), as
                        // the island's own Search button does, instead of leaving the island open underneath.
                        PullRoute.SEARCH -> { UnoFeedback.play(Cue.OPEN, haptic); island.collapse(); spotlightOpen = true }
                        PullRoute.QUICK_SETTINGS ->
                            if ((extras?.store?.state?.rightSwipe ?: RightSwipe.PANEL) == RightSwipe.PANEL) { UnoFeedback.play(Cue.OPEN, haptic); island.collapse(); controlPanelOpen = true }
                            else launcherActivity.openSystemShade(ShadePanel.QUICK_SETTINGS)
                        PullRoute.NOTIFICATIONS -> launcherActivity.openSystemShade(ShadePanel.NOTIFICATIONS)
                    }
                },
                onUpwardSwipe = { UnoFeedback.play(Cue.OPEN, haptic); island.collapse(); sheet = "settings" },
                innerScrollTakes = { point, upward -> pager.currentPage in 0 until visibleHomePages &&
                    HomeScrollRegistry.takes(point + gestureOriginInRoot, upward) },
                ignorePress = { point -> pageStripBounds.contains(point + gestureOriginInRoot) ||
                    StackRailRegistry.bounds.values.any { it.contains(point + gestureOriginInRoot) } ||
                    HorizontalScrollerRegistry.bounds.values.any { it.contains(point + gestureOriginInRoot) } ||
                    ResizeArcBounds.contains(point + gestureOriginInRoot) },
            )) {
            val pagerModifier = Modifier.fillMaxHeight().width(pagerWidth + pagerEndInset).testTag("app-pager")
                .then(if (glassEnabled) Modifier.recordBackdrop(homeBackdrop.pages) else Modifier)
                .semantics { stateDescription = if (pager.currentPage == -1) "Feed" else if (pager.currentPage == visibleHomePages) "App Library" else "Home page ${pager.currentPage + 1} of $visibleHomePages" }
            if (geometry.expanded) {
                Box(pagerModifier) {
                    // PagerState remains the source of truth for snapping, accessibility state, and programmatic page requests.
                    HorizontalPager(nativePager, Modifier.fillMaxHeight().width(pagerWidth), userScrollEnabled = false,
                        key = { if (it < firstHome) "feed" else if (it - firstHome == visibleHomePages) "library" else "home-${it - firstHome}" }) { }
                    CompositionLocalProvider(LocalPageGlass provides pageGlass, LocalFrostedWallpaper provides frostedWallpaper, LocalHomeEditing provides homeEditing, LocalHomeEditActions provides editActions, LocalHomeResize provides resizeActions, LocalPreviewFolders provides previewLayout.folders.takeIf { liveResize != null }, LocalHomeApps provides homeApps) { ExpandedWorkspace(
                        nativePager = nativePager, motion = workspaceMotion!!, firstHome = firstHome,
                        viewportWidth = pagerWidth, trailingOverscan = pagerEndInset,
                        visibleHomePages = visibleHomePages, panelWidth = panelWidth,
                        contentHeight = contentHeight, bottomSpace = bottomSpace, geometry = geometry,
                        state = state, previewSlots = previewLayout.slots, previewLeadingSlots = previewLayout.leadingSlots,
                        previewWidgetPlacements = previewLayout.widgetPlacements, appsById = appsById,
                        widgets = widgets, drag = drag, target = target, insertionTarget = insertionTarget,
                        feed = feed,
                        onFeedRefresh = onFeedRefresh, onFeedOpenEntry = onFeedOpenEntry,
                        onFeedToggleSave = onFeedToggleSave,
                        onFeedAdd = { customizationPage = CustomizationPage.FEED; sheet = "settings" },
                        glassBackdrop = homeBackdrop.wallpaper.takeIf { glassEnabled },
                        glassTint = glassTint.copy(alpha = .55f),
                        settings = glassSettings,
                        libraryQuery = libraryQuery, onLibraryQuery = { libraryQuery = it },
                        contacts = contactResults, onContact = { ContactsSearch.open(launcherActivity, it) }, handoff = handoffResolver,
                        onLaunch = onLaunch, onLaunchFrom = onLaunchFrom, onPinned = model::setPinned,
                        onTurnOnWork = { model.turnOnWork(it) },
                        onActions = { selectedId = it.id }, onWidget = { widgetSlot = it; sheet = "widgetActions" },
                        onFolder = { openFolderId = it },
                        onEmptyWidget = { emptyCellIndex = it },
                        onRefresh = model::refresh,
                    ) }
                }
            } else {
                HorizontalPager(nativePager, pagerModifier,
                    // Keep adjacent Home panes attached so ordinary back-and-forth paging does
                    // not synchronously inflate provider RemoteViews inside the gesture frame.
                    beyondViewportPageCount = 1,
                    userScrollEnabled = !drag.active && resizeSlot == null && liveResize == null, flingBehavior = pageFling,
                    key = { if (it < firstHome) "feed" else if (it - firstHome == visibleHomePages) "library" else "home-${it - firstHome}" }) { physicalPage ->
                    val page = physicalPage - firstHome
                    // The pager already spans the full width; only the Home pages reserve the dock's
                    // column. Feed and All apps fill the whole width, so once the dock/rail have slid
                    // off with an edge (see EdgeDockShift) they use the space those controls vacated.
                    Box(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalPageGlass provides pageGlass, LocalFrostedWallpaper provides frostedWallpaper, LocalHomeEditing provides homeEditing, LocalHomeEditActions provides editActions, LocalHomeResize provides resizeActions, LocalPreviewFolders provides previewLayout.folders.takeIf { liveResize != null }, LocalHomeApps provides homeApps) {
                    if (page == -1) {
                        com.jake.duolauncher.feed.FeedPage(feed, onFeedRefresh, onFeedOpenEntry,
                            onAddFeed = { customizationPage = CustomizationPage.FEED; sheet = "settings" },
                            onToggleSave = onFeedToggleSave,
                            modifier = Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = PAGE_TOP_DP.dp, bottom = surfaceBottomSpace),
                            glassBackdrop = homeBackdrop.wallpaper.takeIf { glassEnabled },
                            glassTint = glassTint.copy(alpha = .55f),
                            settings = glassSettings)
                    } else if (page == visibleHomePages) {
                        AppLibrary(state, libraryQuery, { libraryQuery = it }, onLaunch, model::setPinned,
                            onActions = { selectedId = it.id }, modifier = Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = PAGE_TOP_DP.dp, bottom = surfaceBottomSpace).libraryCardWithoutGlass().testTag("library-page"),
                            drag = drag, page = visibleHomePages, onLaunchFrom = onLaunchFrom, onTurnOnWork = { model.turnOnWork(it) },
                            contacts = contactResults, onContact = { ContactsSearch.open(launcherActivity, it) }, handoff = handoffResolver)
                    } else {
                        Row(Modifier.fillMaxSize().padding(end = pagerEndInset).testTag("home-surface")) {
                            HomePagePane(page, state, previewLayout.slots, previewLayout.leadingSlots, previewLayout.widgetPlacements, appsById, geometry, contentHeight,
                                bottomSpace, widgets, drag, target, insertionTarget, showLargeWidget = false,
                                onLaunch = onLaunchFrom, onActions = { selectedId = it.id },
                                onWidget = { widgetSlot = it; sheet = "widgetActions" },
                                onFolder = { openFolderId = it },
                                // The iOS layout: holding empty space goes straight into jiggle mode, as on an iPhone; its Edit menu has what the
                                // side layout's empty-space sheet offers (a widget, the wallpaper and look).
                                onEmptyWidget = { emptyCellIndex = it },
                                onRefresh = model::refresh,
                                onDoubleTapEmpty = if (extras?.store?.state?.doubleTapLock == true) ({ lockFromHome(context) }) else null)
                        }
                    }
                    }
                    }
                }
            }
            // Soft blur toward the top and bottom edges, beneath the island, rail, dock and page dots.
            if (glassEnabled) {
                // The edge blur hugs the screen edges (system bars + cutout), never the keyboard. Measured from the bars whether they show or not:
                // the status bar hides while the island is open (on the iOS layout), and following it re-laid the strip out and re-blurred all
                // of Home on every frame of the island's open and close (on a Pixel 10a this halved Home's late frames, 31 % to 17 %, and its
                // render-thread time during them).
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                val insets = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout).asPaddingValues()
                val topInset = insets.calculateTopPadding()
                val bottomInset = insets.calculateBottomPadding()
                ScrollEdgeBlur(homeBackdrop.combined, atTop = true, height = topInset + EdgeBlur.TOP_EXTRA,
                    modifier = Modifier.align(Alignment.TopStart).offset(y = -topInset))
                // Not on the iOS layout: nothing scrolls under its bottom (the grid stops above the Search pill; the App Library and the
                // feed scroll inside their own panels), so the strip only blurred the wallpaper behind the dock, which an iPhone does not,
                // and it was the costliest thing on Home: three full-width blurs of the whole backdrop, redrawn on every frame of a page
                // swipe (on a Pixel 10a, about a third of each paging frame).
                if (!iosHome) ScrollEdgeBlur(homeBackdrop.combined, atTop = false,
                    height = bottomInset + bottomSpace,
                    modifier = Modifier.align(Alignment.BottomStart).offset(y = bottomInset))
            }
            // The dock and the status rail belong to the home screen: they stay pinned between home pages, but slide
            // off-screen with the page they border when the pager crosses into the feed or the app list, so the edge
            // pages fill the width the dock/rail vacated. The math lives in EdgeDockShift, read here as a derived
            // state so the four rail/dock layers track pager.position frame-by-frame without recomposing the screen.
            val dockRailShiftPx = remember(visibleHomePages, screenWidthPx) {
                derivedStateOf { EdgeDockShift.shiftPx(pager.position, visibleHomePages, screenWidthPx) }
            }
            // The side dock and the status rail share one shape, concentric with the dock's icons: their corner plus the inset around them.
            val sideDockShape = remember(preset.dockWidth, geometry.iconSize) {
                val icon = dockIconSize(geometry.iconSize)
                ContinuousShape((icon * Corner.ICON_FRACTION + (preset.dockWidth - icon) / 2f).dp) }
            if (railShown) {
                val railInk = rememberAdaptiveInk(glassTint, if (glassEnabled) .12f else .0f)
                if (glassEnabled) Box(Modifier.align(Alignment.TopEnd).graphicsLayer { translationX = dockRailShiftPx.value }.padding(end = 16.dp).offset(y = geometry.contentTop.dp)
                    .width(preset.dockWidth.dp).then(railInk.track)
                    .liquidGlass(homeBackdrop.combined, sideDockShape, glassTint, kind = GlassKind.CLEAR, settings = glassSettings)
                    .padding(vertical = 8.dp)) {
                    StatusRail(deviceStatus, Modifier.fillMaxWidth().onSizeChanged {
                        statusHeight = (with(density) { it.height.toDp().value } -
                            if (contentHeight < 500.dp) 0f else 23f).coerceAtLeast(0f)
                    }, compact = contentHeight < 500.dp, iconSize = dockIconSize(geometry.iconSize).dp, ink = railInk.color)
                } else StatusRail(deviceStatus,
                    Modifier.align(Alignment.TopEnd).graphicsLayer { translationX = dockRailShiftPx.value }.padding(end = 16.dp).offset(y = geometry.contentTop.dp)
                        .width(preset.dockWidth.dp).then(railInk.track)
                        .onSizeChanged {
                            // The normal rail's 20dp location slot and 3dp gap do not move the dock.
                            statusHeight = (with(density) { it.height.toDp().value } -
                                if (contentHeight < 500.dp) 0f else 23f).coerceAtLeast(0f)
                        },
                    compact = contentHeight < 500.dp, iconSize = dockIconSize(geometry.iconSize).dp, ink = railInk.color)
            }
            if (!iosHome) {
                if (glassEnabled) Box(Modifier.align(Alignment.TopEnd).graphicsLayer { translationX = dockRailShiftPx.value }.padding(end = 16.dp).offset(y = geometry.dockTop.dp)
                    .width(preset.dockWidth.dp).height(geometry.dockHeight.dp)
                    .liquidGlass(homeBackdrop.combined, sideDockShape, glassTint, kind = GlassKind.CLEAR, settings = glassSettings)
                    .graphicsLayer {
                        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                    }.testTag("dock")) {
                    Column(Modifier.padding(vertical = 8.dp).verticalScroll(dockScroll)) {
                        DockAppColumn(state.dock, previewLayout.dock, appsById, geometry.dockRowHeight,
                            dockIconSize(geometry.iconSize), drag, insertionTarget,
                            onLaunch = onLaunchFrom, onChoose = { dockSlot = it; sheet = "dock" }, glass = controlGlass)
                    }
                } else Surface(Modifier.align(Alignment.TopEnd).graphicsLayer { translationX = dockRailShiftPx.value }.padding(end = 16.dp).offset(y = geometry.dockTop.dp)
                    .width(preset.dockWidth.dp).height(geometry.dockHeight.dp).graphicsLayer {
                        // Composite the dock independently of the shared pager layer, so its edge
                        // slide never re-renders the pages behind it.
                        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                    }.testTag("dock"),
                    shape = sideDockShape, color = Glass.copy(alpha = .32f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = .3f))) {
                    Column(Modifier.padding(vertical = 8.dp).verticalScroll(dockScroll)) {
                        DockAppColumn(state.dock, previewLayout.dock, appsById, geometry.dockRowHeight,
                            dockIconSize(geometry.iconSize), drag, insertionTarget,
                            onLaunch = onLaunchFrom, onChoose = { dockSlot = it; sheet = "dock" })
                    }
                }
            }
            // The floating bottom glass tracks the keyboard's top edge frame-by-frame. The inset is
            // read inside each offset lambda (re-evaluated every frame as the IME slides), instead
            // of imePadding(), which only updates at the discrete start/end of the animation. Not while search is open over Home: search has
            // its own field at the top, and the strip lifted above its keyboard sat on top of the widgets' text.
            val imeInset = WindowInsets.ime
            val navBarInset = WindowInsets.navigationBars
            if (!iosHome) {
                Column(Modifier.align(Alignment.BottomStart).width(pagerWidth).offset {
                    IntOffset(0, if (spotlightOpen) 0 else imeLiftPx(imeInset.getBottom(this), navBarInset.getBottom(this)))
                }.padding(start = 16.dp, bottom = PageIndicatorLayout.BOTTOM_MARGIN_DP.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!isDefaultHome) GlassButton(onClick = { sheet = ""; onMakeDefault() }, Modifier.heightIn(min = 48.dp).testTag("home-setup")) {
                        Icon(Icons.Rounded.Home, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(com.jake.duolauncher.R.string.set_as_home_app))
                    }
                    // The page dots ride in a small glass capsule, like iOS's page indicator, with a
                    // selection lens that follows the pager and the finger.
                    PageStrip(pager, homePages, visibleHomePages, showCompass = !drag.active, glass = controlGlass,
                        onFeed = openFeed, onLibrary = openLibrary, onBounds = { pageStripBounds = it })
                }
                if (!inLibrary && !drag.active) Column(Modifier.align(Alignment.BottomEnd).offset {
                    IntOffset(0, if (spotlightOpen) 0 else imeLiftPx(imeInset.getBottom(this), navBarInset.getBottom(this)))
                }.padding(end = 16.dp, bottom = 8.dp)
                    .width(preset.dockWidth.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val controlSize = dockIconSize(geometry.iconSize).dp
                    if (pager.currentPage == -1) CircleControl(Icons.AutoMirrored.Rounded.ArrowForward, "Back to home", "feed-home", controlSize, controlGlass) { scope.launch { pager.animateScrollToPage(0) } }
                    val searchBounds = remember { android.graphics.Rect() }
                    Box(Modifier.onGloballyPositioned { searchBounds.set(it.boundsInWindow().toAndroidBounds()) }) {
                        CircleControl(Icons.Rounded.Search, if (state.googleSearch) "Search Google" else "Search apps", "search", controlSize, controlGlass) {
                            if (!state.googleSearch || !onGoogleSearch(searchBounds)) openLibrary()
                        }
                    }
                }
            } else {
                // The iOS layout's bottom: the dock, a clear glass slab of four apps along the bottom, and above it the Search pill, which
                // gives way to the page dots while the pages move. Both slide down out of sight as the pager crosses into the feed or All apps,
                // as the iPhone's dock leaves its Today view and App Library.
                val barSlide = remember(visibleHomePages, screenWidthPx) { derivedStateOf {
                    kotlin.math.abs(EdgeDockShift.shiftPx(pager.position, visibleHomePages, screenWidthPx)) / screenWidthPx.coerceAtLeast(1f)
                } }
                val barSlidePx = with(density) { (geometry.bottomBarReserve + 24f).dp.toPx() }
                // Concentric with the icons it holds: their corner (22.37 percent of the icon) plus the inset around them.
                val dockShape = remember(geometry.dockBarHeight, geometry.iconSize) {
                    ContinuousShape((geometry.iconSize * Corner.ICON_FRACTION + (geometry.dockBarHeight - geometry.iconSize) / 2f).dp) }
                Box(Modifier.align(Alignment.BottomCenter).graphicsLayer { translationY = barSlide.value * barSlidePx }
                    .padding(start = geometry.dockBarSide.dp, end = geometry.dockBarSide.dp, bottom = geometry.dockBarBottom.dp)
                    .fillMaxWidth().height(geometry.dockBarHeight.dp)
                    // The wallpaper alone: no page content ever passes under the iOS layout's dock (its grid stops above the Search pill), and
                    // sampling the pages as well redrew them into the dock's glass on every frame of a swipe.
                    .then(if (glassEnabled) Modifier.liquidGlass(homeBackdrop.wallpaper, dockShape, glassTint, kind = GlassKind.CLEAR, settings = glassSettings)
                        else Modifier.background(Glass.copy(alpha = .32f), dockShape).border(1.dp, Color.White.copy(alpha = .3f), dockShape))
                    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .testTag("dock"), contentAlignment = Alignment.Center) {
                    DockAppColumn(state.dock, previewLayout.dock, appsById, geometry.dockBarHeight, geometry.iconSize, drag, insertionTarget,
                        onLaunch = onLaunchFrom, onChoose = { dockSlot = it; sheet = "dock" }, glass = controlGlass, horizontal = true)
                }
                // The dots show while the pages move (and a little after), and while something is being dragged; Search otherwise.
                // Moving means between two pages: Home's own swipe drives the pager itself, so the pager's isScrollInProgress stays false.
                val paging by remember { derivedStateOf { nativePager.isScrollInProgress ||
                    kotlin.math.abs(pager.position - kotlin.math.round(pager.position)) > .01f } }
                var dotsHeld by remember { mutableStateOf(false) }
                LaunchedEffect(paging) { if (paging) dotsHeld = true else { delay(900); dotsHeld = false } }
                val dots by animateFloatAsState(if (dotsHeld || paging || drag.active) 1f else 0f, tween(220), label = "dots or search")
                if (dots <= .01f) SideEffect { pageStripBounds = androidx.compose.ui.geometry.Rect.Zero }
                Column(Modifier.align(Alignment.BottomCenter).graphicsLayer { translationY = barSlide.value * barSlidePx }
                    .padding(bottom = (geometry.dockBarBottom + geometry.dockBarHeight + geometry.pillGap).dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!isDefaultHome) GlassButton(onClick = { sheet = ""; onMakeDefault() }, Modifier.heightIn(min = 48.dp).testTag("home-setup")) {
                        Icon(Icons.Rounded.Home, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(com.jake.duolauncher.R.string.set_as_home_app))
                    }
                    Box(contentAlignment = Alignment.Center) {
                        val searchBounds = remember { android.graphics.Rect() }
                        // On the wallpaper's glass, as the dock is: nothing on the pages passes under it.
                        if (dots < .99f) HomeSearchPill(pageGlass, geometry.pillHeight.dp, onClick = {
                            // As the iPhone's: search opens over Home (from the island, when there is one); "Search button opens Google" still applies.
                            if (!state.googleSearch || !onGoogleSearch(searchBounds)) { UnoFeedback.play(Cue.OPEN, haptic); island.collapse(); spotlightOpen = true }
                        }, Modifier.graphicsLayer { alpha = 1f - dots }.onGloballyPositioned { searchBounds.set(it.boundsInWindow().toAndroidBounds()) })
                        if (dots > .01f) PageStrip(pager, homePages, visibleHomePages, showCompass = !drag.active, glass = controlGlass,
                            onFeed = openFeed, onLibrary = openLibrary, onBounds = { pageStripBounds = it },
                            modifier = Modifier.graphicsLayer { alpha = dots })
                    }
                }
            }
            // The island is not composed while Spotlight is open (once its short fade is done), so a tap on the camera cutout can never expand it
            // underneath the search: the Spotlight scrim/panel owns that touch (it does nothing there).
            // The overlay (the accessibility service's window) draws the Home island when it is running, so it never moves with this window.
            //
            // It is not cut away, though: when a sheet, the control panel, search or a drag takes over, the island closes (if open) and fades
            // as it goes, and fades back in after. Removed at once, an open island vanished in one frame the moment one of its own buttons
            // (Settings, Search) was tapped. Search grows out of the island's body from the same frame, on top of it, so it hides the fade.
            //
            // What has taken Home over is shared with the overlay's island too (IslandRuntime.homeTakeover), which steps aside the same way; it
            // used to stay on top of search with its music pill, being a window of its own above this one.
            // Search counts until it has nearly shrunk back into the pill, not just until it starts closing: the island came back on the first
            // frame of the close and sat on top of search's still panel-sized body, two black shapes for a moment, then the body slid under it.
            val homeTakeover = sheet.isNotEmpty() || showFirstRun || drag.active || controlPanelOpen || spotlightOpen || spotlightLanding
            SideEffect { IslandRuntime.homeTakeover = homeTakeover }
            if (appearance.island && !islandEverywhere && !IslandRuntime.overlayActive) androidx.compose.animation.AnimatedVisibility(
                !homeTakeover,
                enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(200, delayMillis = 60)),
                exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(160))) {
                DynamicIsland(island, controlGlass, deviceStatus,
                    feedHeadline = feed.shownEntries.firstOrNull()?.title,
                    sizeScale = appearance.islandScale,
                    wideFactor = extras?.store?.state?.islandWideMode?.wideFactor ?: 1f,
                    ringWhenIdle = extras?.store?.state?.islandCameraOnly == true,
                    belowStatusBar = true,
                    statusRailShown = railShown,
                    statusBarShown = !statusHidden,
                    resumeWindowMs = IslandPlayback.resumeWindowMs(extras?.store?.state?.mediaResumeMinutes ?: 2),
                    dockWidthPx = with(density) { preset.dockWidth.dp.toPx() },
                    onSearch = { island.collapse(); spotlightOpen = true },
                    onWebSearch = { query -> island.collapse(); handoffResolver.searchWeb(query) },
                    onOpenFeed = {
                        island.collapse()
                        if (pager.currentPage != -1) scope.launch { pager.animateScrollToPage(-1) }
                    },
                    onCustomize = { island.collapse(); customizationPage = CustomizationPage.OVERVIEW; sheet = "settings" })
                // Charging and low battery flash through the island from its system events (BatteryMoments), on Home and over apps alike.
            }
            // Turned sideways, notifications drop from the top as a card in Home's look instead of opening the island (LandscapeNotice). Home
            // draws it while it is in front, the island's overlay over other apps.
            if (appearance.island) CompositionLocalProvider(LocalPageGlass provides controlGlass) {
                com.jake.duolauncher.island.LandscapeNoticeLayer(onOpen = { com.jake.duolauncher.island.sendTapAction(launcherActivity, it.open) })
            }
            if (sheet.isNotEmpty() && sheet != "widgets") {
                val activeCustomizationPage = if (sheet == "settings:wallpaper") CustomizationPage.APPEARANCE else customizationPage
                GlassModalSheet(controlGlass, onDismissRequest = {
                    sheet = ""; widgetPackage = null; widgetExactTarget = false
                }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false),
                    containerColor = MaterialTheme.colorScheme.surface) {
                    ModalDialogBackHandler {
                        if ((sheet == "settings" || sheet == "settings:wallpaper") &&
                            activeCustomizationPage != CustomizationPage.OVERVIEW) {
                            customizationPage = CustomizationPage.OVERVIEW
                            sheet = "settings"
                        } else {
                            sheet = ""; widgetPackage = null; widgetExactTarget = false
                        }
                    }
                    when (sheet) {
                        "dock" -> AppPicker(state.visibleApps, dockSlot,
                            onSelect = {
                                if (canPlaceInDock(state.layout, it.id)) {
                                    model.applyDrop(it.id, DropTarget.Dock(dockSlot)); sheet = ""
                                }
                            },
                            onClear = { model.removePlacement(DropTarget.Dock(dockSlot)) },
                            onLongClick = { selectedId = it.id; sheet = "" },
                            canSelect = { canPlaceInDock(state.layout, it.id) },
                            blockedHint = if (state.dock.none { it == null }) "Dock full • Move an app out first" else null)
                        "split" -> {
                            val first = splitFirstId?.let(appsById::get)
                            if (first == null) LaunchedEffect(Unit) { sheet = "" }
                            else AppPicker(state.visibleApps.filter { it.id != first.id }, null,
                                onSelect = { second -> sheet = ""; splitFirstId = null; launcherActivity.launchSplit(first, second) },
                                onClear = {}, onLongClick = {},
                                title = "Open ${first.label} with…")
                        }
                        "pins" -> Column(Modifier.fillMaxHeight(.9f).imePadding()) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.End) {
                                GlassButton(onClick = { sheet = "" }) { Text(stringResource(com.jake.duolauncher.R.string.done)) }
                            }
                            AppLibrary(state, pinQuery, { pinQuery = it }, onLaunch, model::setPinned,
                                onActions = { selectedId = it.id; sheet = "" }, editing = true, modifier = Modifier.weight(1f).fillMaxWidth(),
                                onTurnOnWork = { model.turnOnWork(it) })
                        }
                        "settings", "settings:wallpaper" -> Box(Modifier.nestedScroll(
                            SheetDismissGuard(with(LocalDensity.current) { SheetMotion.FLING_DISMISS_VELOCITY_DP.dp.toPx() })
                        )) { CustomizationSheet(state, wide, model, isDefaultHome,
                            page = activeCustomizationPage, onPage = { customizationPage = it; sheet = "settings" },
                            onMakeDefault = { sheet = ""; onMakeDefault() },
                            onClose = { sheet = "" }, onEditPins = { sheet = "pins" },
                            onWidget = { widgetSlot = it; widgetPackage = null; widgetProfileSerial = null; widgetExactTarget = false; sheet = "widgets" },
                            onAddWidget = { page -> widgetSlot = model.nextWidgetSlot(); widgetTargetIndex = page * HOME_CELLS; widgetPackage = null; widgetProfileSerial = null; widgetExactTarget = false; sheet = "widgets" },
                            onRemoveWidget = widgets::remove,
                            onExportLayout = { sheet = ""; launcherActivity.backups.startExport() },
                            onImportLayout = { sheet = ""; launcherActivity.backups.startImport() },
                            appearance = appearance, onAppearanceMode = onAppearanceMode,
                            onAppearanceManual = onAppearanceManual, onAppearanceDeviceLocation = onAppearanceDeviceLocation, onAppearanceCancelLocation = onAppearanceCancelLocation,
                            onAppearanceClear = onAppearanceClear,
                            onShadeSetup = { sheet = ""; onShadeSetup() },
                            extras = extras,
                            onWallpaperColor = onWallpaperColor,
                            onWallpaperDepth = onWallpaperDepth,
                            onWidgetStyle = onWidgetStyle,
                            onHomeStyle = onHomeStyle,
                            onTiltHighlight = onTiltHighlight,
                            onEdgeHighlight = onEdgeHighlight,
                            onAesthetic = onAesthetic,
                            backgrounds = launcherActivity.backgrounds,
                            onWallpaperPreview = { sheet = ""; onWallpaperPreview() }, homePage = pager.currentPage.coerceIn(0, homePages - 1),
                            feed = feed, onFeedRefresh = onFeedRefresh,
                            onAddFeed = onAddFeed, onRemoveFeed = onRemoveFeed, onSourceEnabled = onSourceEnabled,
                            onImportOpml = onImportOpml,
                            onKeepPerFeed = onKeepPerFeed,
                            // The glass sheet already supplies the surface; no second glass layer.
                            glassBackdrop = null,
                            glassTint = glassTint.copy(alpha = .62f),
                            settings = glassSettings,
                            onGlass = onGlass,
                            onIsland = onIsland,
                            onIslandHeight = onIslandHeight,
                            islandEverywhere = islandEverywhere,
                            onIslandEverywhere = onIslandEverywhere,
                            updates = updates,
                            onCheckUpdates = onCheckUpdates,
                            onInstallRelease = onInstallRelease,
                            onAutoUpdate = onAutoUpdate) }
                        "widgetActions" -> model.placement(widgetSlot)?.let { placement ->
                            val topPitch = (geometry.widgetHeight + geometry.widgetGapY) / 2f
                            val gridSizing = WidgetGridSizing(GRID_COLUMNS, GRID_ROWS, geometry.gridWidth / GRID_COLUMNS,
                                minOf(topPitch, geometry.rowHeight), maxOf(topPitch, geometry.rowHeight), geometry.widgetGapX, geometry.widgetGapY,
                                topRowHeightDp = topPitch, appRowHeightDp = geometry.rowHeight)
                            val constraints = if (placement.id == FOLDER_WIDGET) FOLDER_SPAN_CONSTRAINTS
                                else widgets.manager.getAppWidgetInfo(placement.id)?.let { widgets.sizing(it, gridSizing) }
                            WidgetActions(placement, constraints, iosSizes = geometry.ios,
                                canConfigure = widgets.canReconfigure(placement.id),
                                onConfigure = { widgets.reconfigure(placement.id); sheet = "" },
                                isValid = { x, y -> (placement.id != FOLDER_WIDGET || x * y >= 2) &&
                                    ((x == placement.spanX && y == placement.spanY) || resizeWidget(state.layout, widgetSlot, x, y) != state.layout) },
                                onResize = { x, y -> model.resizeWidget(widgetSlot, x, y) },
                                onStartResize = { _, _ -> startResize(widgetSlot); sheet = "" },
                                onMoveToPage = { page ->
                                    (0 until HOME_CELLS).firstOrNull { local ->
                                        widgetCandidate(state.layout, placement.slot, page * HOME_CELLS + local,
                                            placement.spanX, placement.spanY) != null
                                    }?.let { model.moveWidgetTo(placement.slot, page * HOME_CELLS + it) } == true
                                }, homePages = homePages,
                                onReplace = {
                                    widgetPackage = null
                                    widgetProfileSerial = widgets.manager.getAppWidgetInfo(placement.id)?.profile?.let {
                                        launcherActivity.getSystemService(UserManager::class.java).getSerialNumberForUser(it)
                                    }?.takeIf { it >= 0 }
                                    widgetExactTarget = false; sheet = "widgets"
                                },
                                onRemove = { removeWidgetWithUndo(widgetSlot); sheet = "" }, widgetName = widgetLabel(placement.id, widgets),
                                onClose = { sheet = "" },
                                ownStyle = WidgetStyles.own(widgetSlot), defaultStyle = appearance.widgetStyle,
                                onStyle = { WidgetStyles.set(launcherActivity, widgetSlot, it) },
                                onEditFolder = if (placement.id == FOLDER_WIDGET) {{ sheet = "largeFolder" }} else null,
                                // At its size on Home (made smaller to fit the sheet), over Home's own glass so a glass style looks as it will.
                                preview = {
                                    val cellW = geometry.gridWidth / GRID_COLUMNS
                                    val w = cellW * placement.spanX - geometry.widgetGapX
                                    val h = homeRowTop(placement.row + placement.spanY, topPitch, geometry.rowHeight) -
                                        homeRowTop(placement.row, topPitch, geometry.rowHeight) - geometry.widgetGapY
                                    val fit = minOf(1f, 300f / w.coerceAtLeast(1f), 240f / h.coerceAtLeast(1f))
                                    Box(Modifier.size((w * fit).dp, (h * fit).dp)) {
                                        CompositionLocalProvider(LocalPageGlass provides pageGlass) {
                                            WidgetCustomizePreview(placement, widgets, Modifier.requiredSize(w.dp, h.dp).graphicsLayer { scaleX = fit; scaleY = fit })
                                        }
                                    }
                                },
                                stackMembers = WidgetStacks.members(widgetSlot).map { it to stackMemberLabel(it, widgets) },
                                onStackWith = if (state.widgetPlacements.any { it.slot != widgetSlot && stackable(it, widgets) }
                                    && WidgetStacks.members(widgetSlot).size < StackRules.MAX_MEMBERS) {{ sheet = "stackPick" }} else null,
                                onRemoveFromStack = { memberId ->
                                    // An Uno widget in the stack has no Android id to release: forgetting it is all there is to do, and
                                    // its saved data is pruned once nothing refers to its slot.
                                    WidgetStacks.remove(widgetSlot, memberId); if (!StackRules.isUno(memberId)) widgets.pruneUnusedIds()
                                })
                        }
                        "largeFolder" -> LargeFolderEditor(widgetSlot, state.apps) { sheet = "widgetActions" }
                        "stackPick" -> Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)
                            .verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(com.jake.duolauncher.R.string.stack_which_widget), Modifier.weight(1f), style = com.jake.duolauncher.appearance.Heads.sheet)
                                IconButton(onClick = { sheet = "widgetActions" }) { Icon(Icons.Rounded.Close, "Cancel") }
                            }
                            Text(stringResource(com.jake.duolauncher.R.string.it_moves_into_this_widget_s),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            state.widgetPlacements.filter { it.slot != widgetSlot && stackable(it, widgets) }
                                .forEach { other ->
                                    ActionRow(Icons.Rounded.Widgets, "${widgetLabel(other.id, widgets)}  ·  page ${other.page + 1}", {
                                        // Remember it as a stack member first, so removing its grid spot doesn't unbind it.
                                        mergeWidgetIntoStack(widgetSlot, other.slot)
                                        sheet = ""
                                    }, Modifier.testTag("stack-pick-${other.slot}"))
                                }
                            Spacer(Modifier.height(16.dp))
                        }
                    }
                }
            }
            if (showWhatsNew && !showFirstRun) CompositionLocalProvider(LocalPageGlass provides controlGlass) {
                // The build suffix is for the release page, not for people: "0.122.0", never "0.122.0-uno01".
                WhatsNewDialog(UpdateSecurity.appVersion.substringBefore('-'), onWhatsNewDone)
            }
            if (showFirstRun) {
                GlassModalSheet(controlGlass,
                    onDismissRequest = onFinishFirstRun,
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.testTag("first-run-setup"),
                ) {
                    FirstRunSetupSheet(
                        isDefaultHome = isDefaultHome,
                        onMakeDefault = onMakeDefault,
                        onAddWidget = {
                            onFinishFirstRun()
                            widgetSlot = model.nextWidgetSlot()
                            widgetTargetIndex = pager.currentPage.coerceIn(0, homePages - 1) * HOME_CELLS
                            widgetPackage = null
                            widgetProfileSerial = null
                            widgetExactTarget = false
                            sheet = "widgets"
                        },
                        onExplore = onFinishFirstRun,
                        onSkip = onFinishFirstRun,
                        appearanceMode = appearance.mode, onAppearanceMode = onAppearanceMode,
                        widgetStyle = appearance.widgetStyle, onWidgetStyle = onWidgetStyle,
                    )
                }
            }
            if (sheet == "widgets") {
                val catalogProfiles = remember(state.profiles) { state.profiles.filter { it.isPersonal || it.isWork } }
                val selectedProfile = catalogProfiles.firstOrNull { it.userSerial == widgetProfileSerial }
                    ?: catalogProfiles.firstOrNull { it.isPersonal } ?: AppProfile(0, "Personal", true, false, false, true, true)
                val userManager = remember(launcherActivity) { launcherActivity.getSystemService(UserManager::class.java) }
                val providers = remember(widgetPackage, selectedProfile, sheet, state.apps) {
                    val user = userManager.getUserForSerialNumber(selectedProfile.userSerial)
                    if (user == null || !selectedProfile.available || !selectedProfile.unlocked || selectedProfile.quiet) emptyList()
                    else runCatching { widgetPackage?.let { widgets.providersForPackage(it, user) }
                        ?: widgets.providers(user) }.getOrDefault(emptyList()).filter { provider ->
                        provider.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 &&
                            provider.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER == 0
                    }
                }
                val catalog by produceState<List<WidgetCatalogEntry>?>(null, providers, selectedProfile.userSerial, sheet) {
                    value = withContext(Dispatchers.IO) { widgetCatalog(launcherActivity, providers, selectedProfile) }
                }
                val topPitch = (geometry.widgetHeight + geometry.widgetGapY) / 2f
                val pickerSizing = remember(geometry) { WidgetGridSizing(GRID_COLUMNS, GRID_ROWS,
                    geometry.gridWidth / GRID_COLUMNS, minOf(topPitch, geometry.rowHeight),
                    maxOf(topPitch, geometry.rowHeight), geometry.widgetGapX, geometry.widgetGapY,
                    topRowHeightDp = topPitch, appRowHeightDp = geometry.rowHeight) }
                // On the iOS layout a widget comes at one of the iOS sizes (small, medium, large) that it allows.
                val footprint: (AppWidgetProviderInfo) -> WidgetSpan? = { provider ->
                    widgets.sizing(provider, pickerSizing)?.takeIf { it.minimumFitsGrid }?.let { c ->
                        if (geometry.ios) IosWidgetSizes.snap(c.preferred, c) else c.preferred }
                }
                // Add, from the sheet: the widget goes on Home now (an app's after its binding and setup), the sheet closes, Home shows the page it is
                // on, and the widget springs in. A new one can be undone for a few seconds; a replacement keeps its place and is not offered Undo.
                fun commitFromSheet(draft: WidgetPlacement, isNew: Boolean, place: () -> Unit) {
                    place()
                    WidgetLanding.slot = draft.slot
                    undoWidgetSlot = if (isNew) draft.slot else null
                    widgetPlacementMessage = null; widgetSession = null; sheet = ""; widgetPackage = null
                    scope.launch { pager.animateScrollToPage(draft.page.coerceIn(0, homePages)) }
                }
                VisualWidgetPicker(catalog, catalogProfiles.ifEmpty { listOf(selectedProfile) }, selectedProfile, glass = controlGlass, previewGlass = pageGlass,
                    suggestedPackages = remember(state.layout) { state.homeSlots.filterNotNull().mapNotNull { id -> appsById[id]?.packageName } },
                    openApp = widgetPackage?.takeIf { it == UNO_WIDGET_PACKAGE } ?: widgetPackage, iosSizes = geometry.ios,
                    onSelectProfile = { widgetProfileSerial = it.userSerial; widgetPlacementMessage = null },
                    onTurnOnWork = { model.turnOnWork(it) }, hiddenForDrag = widgetSession != null,
                    footprint = footprint,
                    onBack = widgetPickerBack,
                    onTap = { provider ->
                        footprint(provider)?.let { preferredSpan ->
                            val existing = model.placement(widgetSlot)
                            val constraints = widgets.sizing(provider, pickerSizing)
                            val span = existing?.let { placement ->
                                WidgetSpan(placement.spanX, placement.spanY).takeIf {
                                    constraints != null && it.width in constraints.minimum.width..constraints.maximum.width &&
                                        it.height in constraints.minimum.height..constraints.maximum.height &&
                                        (!geometry.ios || it in IosWidgetSizes.ALL)
                                }
                            } ?: preferredSpan
                            val special = existing?.takeIf { it.row + it.spanY > GRID_ROWS }
                            if (special != null) {
                                widgetSession = WidgetPickerSession(provider, widgetSlot,
                                    WidgetSpan(special.spanX, special.spanY), Offset.Zero,
                                    dragging = false, candidate = special)
                                widgetPlacementMessage = null
                                scope.launch { pager.scrollToPage(special.page.coerceAtLeast(0).coerceAtMost(homePages - 1)) }
                                return@let
                            }
                            val requestedIndex = existing?.let { homeCellIndex(it.page, it.row * GRID_COLUMNS + it.column) }
                                ?: widgetTargetIndex.takeUnless { it == Int.MIN_VALUE } ?: 0
                            val requestedPage = homeCellPage(requestedIndex).coerceIn(if (expandedWorkspace) -1 else 0, homePages)
                            val availablePages = (if (expandedWorkspace) -1 else 0)..homePages
                            val autoPages = (listOf(requestedPage) + availablePages.filter { it != requestedPage })
                            // A replacement keeps its place; a new one goes where the empty space was pressed if it fits there, else to the first room.
                            val fitsAt = { index: Int -> widgetCandidate(state.layout, widgetSlot, index, span.width, span.height) != null }
                            val freeIndex = if (existing != null) requestedIndex.takeIf(fitsAt)
                                else requestedIndex.takeIf { widgetExactTarget && widgetFitsEmpty(state.layout, widgetSlot, it, span.width, span.height) }
                                    ?: firstWidgetSpot(state.layout, widgetSlot, autoPages, span.width, span.height)
                            val draft = freeIndex?.let { widgetCandidate(state.layout, widgetSlot, it, span.width, span.height) }
                            if (draft == null) {
                                widgetPlacementMessage = "There isn’t room for this size. Make room on a page, or hold the widget and drag it where you want it."
                                return@let
                            }
                            // As Pixel's Add: straight onto Home, the sheet closes, and the widget springs in where it landed.
                            commitFromSheet(draft, existing == null) { widgets.add(draft, provider, pickerSizing) }
                        }
                    },
                    onBuiltin = builtin@{ pickedId ->
                        // The wide and tall large folders are picker choices only: a large folder with that footprint.
                        val builtinId = if (pickedId == FOLDER_WIDE_PICK || pickedId == FOLDER_TALL_PICK) FOLDER_WIDGET else pickedId
                        val pickedSpan = when (pickedId) { FOLDER_WIDE_PICK -> WidgetSpan(2, 1); FOLDER_TALL_PICK -> WidgetSpan(1, 2)
                            else -> UnoWidgets.byId(pickedId)?.let { WidgetSpan(it.spanX, it.spanY) } }
                        val existing = model.placement(widgetSlot)
                        val special = existing?.takeIf { it.row + it.spanY > GRID_ROWS }
                        val folderPick = pickedId == FOLDER_WIDE_PICK || pickedId == FOLDER_TALL_PICK
                        val chosen = pickedSpan ?: existing?.let { WidgetSpan(it.spanX, it.spanY) } ?: WidgetSpan(2, 2)
                        // An Uno widget draws at any size, so on the iOS layout it takes the nearest iOS size; a large folder keeps its own shape.
                        val span = if (geometry.ios && !folderPick) IosWidgetSizes.snap(chosen) else chosen
                        if (special != null) {
                            widgetSession = WidgetPickerSession(null, widgetSlot, span, Offset.Zero,
                                dragging = false, candidate = special, builtinId = builtinId)
                            widgetPlacementMessage = null
                            scope.launch { pager.scrollToPage(special.page.coerceAtLeast(0).coerceAtMost(homePages - 1)) }
                            return@builtin
                        }
                        val requested = existing?.let {
                            homeCellIndex(it.page, it.row * GRID_COLUMNS + it.column)
                        } ?: widgetTargetIndex.takeUnless { it == Int.MIN_VALUE } ?: 0
                        val requestedPage = homeCellPage(requested).coerceIn(if (expandedWorkspace) -1 else 0, homePages)
                        val availablePages = (if (expandedWorkspace) -1 else 0)..homePages
                        val fitsAt = { index: Int -> widgetCandidate(state.layout, widgetSlot, index, span.width, span.height) != null }
                        val free = if (model.placement(widgetSlot) != null) requested.takeIf(fitsAt)
                            else requested.takeIf { widgetExactTarget && widgetFitsEmpty(state.layout, widgetSlot, it, span.width, span.height) } ?: firstWidgetSpot(state.layout, widgetSlot, listOf(requestedPage) + availablePages.filter { it != requestedPage }, span.width, span.height)
                        val draft = free?.let { widgetCandidate(state.layout, widgetSlot, it, span.width, span.height) }
                        if (draft == null) {
                            widgetPlacementMessage = "There isn’t room for this card. Make room on a page first."
                            return@builtin
                        }
                        commitFromSheet(draft, existing == null) { widgets.setBuiltin(draft.copy(id = builtinId)) }
                    },
                    onDragStart = { provider, point ->
                        footprint(provider)?.let { span ->
                            widgetSession = WidgetPickerSession(provider, widgetSlot, span, point, dragging = true)
                            widgetPlacementMessage = null
                            scope.launch { pager.scrollToPage(lastHomePage.coerceIn(0, homePages - 1)) }
                        }
                    },
                    onBuiltinDragStart = { pickedId, point ->
                        // One of Uno's widgets held in the sheet: dragged onto Home as an app's is, at the size Add would give it.
                        val folderPick = pickedId == FOLDER_WIDE_PICK || pickedId == FOLDER_TALL_PICK
                        val chosen = when (pickedId) { FOLDER_WIDE_PICK -> WidgetSpan(2, 1); FOLDER_TALL_PICK -> WidgetSpan(1, 2)
                            else -> UnoWidgets.byId(pickedId)?.let { WidgetSpan(it.spanX, it.spanY) } ?: WidgetSpan(2, 2) }
                        val span = if (geometry.ios && !folderPick) IosWidgetSizes.snap(chosen) else chosen
                        widgetSession = WidgetPickerSession(null, widgetSlot, span, point, dragging = true,
                            builtinId = if (folderPick) FOLDER_WIDGET else pickedId)
                        widgetPlacementMessage = null
                        scope.launch { pager.scrollToPage(lastHomePage.coerceIn(0, homePages - 1)) }
                    },
                    onDrag = { point -> widgetSession = widgetSession?.copy(pointer = point) },
                    onDrop = {
                        val session = widgetSession
                        if (session != null && widgetDraft != null) {
                            session.provider?.let { widgets.add(widgetDraft, it, pickerSizing) }
                                ?: session.builtinId?.let { widgets.setBuiltin(widgetDraft.copy(id = it)) }
                            WidgetLanding.slot = widgetDraft.slot
                            widgetSession = null; sheet = ""; widgetPackage = null
                        } else {
                            leaveTemporaryWidgetPage(); widgetSession = null
                            widgetPlacementMessage = "There isn’t room there. Try another space or page."
                        }
                    },
                    onCancelDrag = {
                        if (widgetSession != null) {
                            leaveTemporaryWidgetPage(); widgetSession = null
                        }
                    })
                widgetSession?.let { session ->
                    val placementDensity = LocalDensity.current
                    val sessionEntry = session.provider?.let { selected -> catalog?.firstOrNull {
                        it.provider.provider == selected.provider && it.provider.profile == selected.profile } }
                    // Legacy overflow replacements are locked to their existing view
                    // bounds and may begin below the canonical six-row grid. They have
                    // no Home-cell address; specialAnchor below is their visual anchor.
                    val candidateIndex = widgetDraft?.takeIf { session.candidate == null }
                        ?.let { homeCellIndex(it.page, it.row * GRID_COLUMNS + it.column) }
                    val visualIndex = candidateIndex ?: widgetRawTarget?.index ?: session.targetIndex
                    val specialAnchor = session.candidate?.let { drag.regions[DropTarget.Widget(session.slot)]?.bounds }
                    val anchor = specialAnchor ?: visualIndex?.let { drag.regions[DropTarget.Home(it)]?.bounds }
                    // Where this layer's own corner is in the root. Cell bounds are in root coordinates, but this layer is not at the drag root's corner
                    // (it sits inside the window's insets), so its offsets were taken from the wrong origin: on a phone with a status bar the preview was drawn
                    // about 50 dp below the widget it stood for.
                    var layerOrigin by remember { mutableStateOf(Offset.Zero) }
                    Box(Modifier.fillMaxSize().onGloballyPositioned { layerOrigin = it.positionInRoot() }.testTag("widget-placement-mode")
                        .then(if (!session.dragging && session.candidate == null) Modifier.pointerInput(session.slot, session.span) {
                            detectTapGestures { local ->
                                val point = local + layerOrigin
                                val cell = drag.regions.values.firstOrNull {
                                    it.target is DropTarget.Home && it.page in eligibleDragPages && it.bounds.contains(point)
                                }?.target as? DropTarget.Home
                                cell?.let { widgetSession = session.copy(pointer = point, targetIndex = it.index) }
                            }
                        } else Modifier)) {
                        val targetPage = homeCellPage(session.targetIndex ?: 0)
                        val canMovePage = !session.dragging && session.candidate == null
                        WidgetPlacementBar(
                            sizeLabel = "${session.span.width} × ${session.span.height}",
                            paging = canMovePage, replacing = session.candidate != null,
                            canGoPrevious = targetPage > if (expandedWorkspace) -1 else 0, canGoNext = targetPage < homePages,
                            showPlace = !session.dragging, canPlace = widgetDraft != null,
                            onPrevious = {
                                val local = homeCellLocal(session.targetIndex ?: 0)
                                val page = targetPage - 1
                                widgetSession = session.copy(targetIndex = homeCellIndex(page, local))
                                scope.launch { pager.animateScrollToPage(page.coerceAtLeast(0)) }
                            },
                            onNext = {
                                val local = homeCellLocal(session.targetIndex ?: 0)
                                val page = (targetPage + 1).coerceAtMost(homePages)
                                widgetSession = session.copy(targetIndex = homeCellIndex(page, local))
                                scope.launch { pager.animateScrollToPage(page.coerceAtLeast(0)) }
                            },
                            onPlace = {
                                widgetDraft?.let { draft ->
                                    val contentSize = specialAnchor?.let { bounds -> with(placementDensity) {
                                        WidgetContentSize(bounds.width.toDp().value, bounds.height.toDp().value)
                                    } }
                                    session.provider?.let { widgets.add(draft, it, pickerSizing, contentSize) }
                                        ?: session.builtinId?.let { widgets.setBuiltin(draft.copy(id = it)) }
                                    widgetSession = null; sheet = ""; widgetPackage = null
                                }
                            },
                            onCancel = { leaveTemporaryWidgetPage(); widgetSession = null; sheet = ""; widgetPackage = null },
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                        WidgetPlacementBack(widgetPickerBack, Modifier.align(Alignment.BottomCenter))
                        if (anchor != null) {
                            val density = LocalDensity.current
                            val cellWidthPx = with(density) { (geometry.gridWidth / GRID_COLUMNS).dp.toPx() }
                            fun pickerRowTop(row: Int): Float = if (row <= 2) row * with(density) { topPitch.dp.toPx() }
                                else with(density) { (geometry.widgetHeight + geometry.widgetGapY + (row - 2) * geometry.rowHeight).dp.toPx() }
                            val candidateRow = homeCellLocal(visualIndex ?: 0) / GRID_COLUMNS
                            val previewWidth = specialAnchor?.let { with(density) { it.width.toDp() } }
                                ?: with(density) { (cellWidthPx * session.span.width - geometry.widgetGapX.dp.toPx()).toDp() }
                            val previewHeight = specialAnchor?.let { with(density) { it.height.toDp() } }
                                ?: with(density) { (pickerRowTop(candidateRow + session.span.height) -
                                    pickerRowTop(candidateRow) - geometry.widgetGapY.dp.toPx()).coerceAtLeast(48.dp.toPx()).toDp() }
                            val previewX = if (specialAnchor != null) anchor.left
                                else anchor.left + with(density) { (geometry.widgetGapX / 2f).dp.toPx() }
                            // Cell bounds are in root coordinates and this layer is drawn inside the launcher root, so its origin is taken off (as the
                            // drag ghost does); without that the preview sits off from where the widget lands whenever the root is not at the origin.
                            val ready = widgetDraft != null
                            val ring = if (ready) launcherAccent().first else Color(0xFFFF453A)
                            // What will land here, drawn as it will look, in the accent's ring (red with no room), lifted a little off the page, as
                            // a widget picked up on iOS is. It was a grey box with the widget's name and a thick white border.
                            Surface(Modifier.offset { IntOffset((previewX - layerOrigin.x).roundToInt(), (anchor.top - layerOrigin.y).roundToInt()) }
                                .size(previewWidth, previewHeight).testTag("widget-placement-preview")
                                .semantics { stateDescription = if (ready) "Ready to place" else "No room here" }
                                .shadow(14.dp, Corner.large, clip = false, ambientColor = Color.Black.copy(alpha = .18f), spotColor = Color.Black.copy(alpha = .30f)),
                                color = if (ready) Color.White.copy(alpha = .94f) else Color(0xFFFFE9E7),
                                shape = Corner.large, border = androidx.compose.foundation.BorderStroke(2.dp, ring)) {
                                Box(Modifier.fillMaxSize()) {
                                    if (sessionEntry != null) WidgetProviderPreview(sessionEntry, session.span,
                                        Modifier.fillMaxSize().padding(3.dp).clip(Corner.inside(Corner.LARGE_DP.dp, 3.dp)))
                                    else PlacementBuiltinFace(session.builtinId,
                                        session.provider?.loadLabel(launcherActivity.packageManager)?.toString(), session.span)
                                    if (!ready) Box(Modifier.matchParentSize().background(Color(0xFFB83B3B).copy(alpha = .30f)), contentAlignment = Alignment.Center) {
                                        Text(stringResource(com.jake.duolauncher.R.string.no_room_here), color = Color.White, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        } else if (session.dragging) {
                            Surface(Modifier.offset { IntOffset((session.pointer.x - layerOrigin.x - 90.dp.toPx()).roundToInt(),
                                (session.pointer.y - layerOrigin.y - 60.dp.toPx()).roundToInt()) }.size(180.dp, 120.dp)
                                .testTag("widget-placement-preview").semantics { stateDescription = "No room here" },
                                color = Color(0xFFE7B6B6).copy(alpha = .9f), shape = Corner.large) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (sessionEntry != null) WidgetProviderPreview(sessionEntry, session.span,
                                        Modifier.fillMaxSize().padding(5.dp).clip(Corner.inside(Corner.LARGE_DP.dp, 5.dp)))
                                    Box(Modifier.matchParentSize().background(Color(0xFFB83B3B).copy(alpha = .34f)),
                                        contentAlignment = Alignment.Center) { Text(stringResource(com.jake.duolauncher.R.string.no_room_here), color = Color.White) }
                                }
                            }
                        }
                    }
                }
                widgetPlacementMessage?.let { message ->
                    Surface(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp)
                        .noticeSurface(Corner.medium, if (glassEnabled) homeBackdrop.wallpaper else null, glassTint, glassSettings),
                        color = Color.Transparent, shape = Corner.medium) { Text(message, Modifier.padding(16.dp), color = Ink) }
                }
            }
        }
        removedWidget?.let { (slot, revision) ->
            Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp)
                .noticeSurface(Corner.pill, if (glassEnabled) homeBackdrop.wallpaper else null, glassTint, glassSettings).padding(start = 18.dp, end = 6.dp)
                .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }.testTag("widget-removed-snackbar"),
                verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.widget_removed), color = Ink)
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = {
                    if (state.editRevision == revision) model.undoEdit()
                    removedWidget = null
                    if (model.placement(slot) == null) forgetWidgetLook(slot)
                }, modifier = Modifier.testTag("widget-removed-undo")) { Text(stringResource(R.string.undo), color = launcherAccent().first, fontWeight = FontWeight.SemiBold) }
            }
        }
        // Pixel's "Widget added" with Undo, for a few seconds after Add.
        undoShown?.let { slot ->
            Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp)
                .noticeSurface(Corner.pill, if (glassEnabled) homeBackdrop.wallpaper else null, glassTint, glassSettings).padding(start = 18.dp, end = 6.dp)
                .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }.testTag("widget-added-snackbar"),
                verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.widget_added), color = Ink)
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = {
                    // Home goes back to how it was before the Add (icons it moved aside return); if Home has changed since, only the widget goes.
                    if (state.editRevision == undoRevision && model.undoEdit()) widgets.pruneUnusedIds() else widgets.remove(slot)
                    forgetWidgetLook(slot); undoWidgetSlot = null
                }, modifier = Modifier.testTag("widget-added-undo")) { Text(stringResource(R.string.undo), color = launcherAccent().first, fontWeight = FontWeight.SemiBold) }
            }
        }
        // The control panel lives out here, beside the inset-padded Home content, so its dimming layer covers the whole
        // window. Inside that content it stopped at the status and navigation bars, leaving two undimmed strips that
        // read as the edges of a panel behind the glass; the panel itself applies the safe-area padding.
        // Search grows out of the island: the panel starts as the island's body, wherever and whatever size it was (the open island when
        // search is opened from it), opens to full size, and shrinks back into the settled pill on the way out. The enter and exit are driven
        // by this transition's own progress, not by a fade. Where it grows from is read the moment search opens.
        val spotlightFrom = remember(spotlightOpen) { if (spotlightOpen && appearance.island) island.liveFrame else null }
        androidx.compose.animation.AnimatedVisibility(spotlightOpen,
            enter = androidx.compose.animation.EnterTransition.None,
            exit = androidx.compose.animation.ExitTransition.None) {
            // Read in here, so a change to the pill (an event widening it) recomposes only search while it is open, not all of Home.
            val spotlightPill = if (appearance.island) island.restPill else null
            // Read here, in composition: a transition's value read only inside the panel's draw did not redraw it, so it jumped open.
            // Opening, the outline springs out at once and the contents follow it; closing, it waits for the contents to start going back
            // (SpotlightEmerge.OUTLINE_CLOSE_DELAY_MS) and then draws in, so they are seen leaving rather than cut off.
            val grow by transition.animateFloat(transitionSpec = {
                // Slower than the island (SpotlightEmerge.OPEN_TEMPO on top of IslandMotion.TEMPO): search grows much further than the island does.
                if (targetState == androidx.compose.animation.EnterExitState.Visible) androidx.compose.animation.core.spring(UnoMotion.OPEN_DAMPING,
                    com.jake.duolauncher.search.SpotlightEmerge.outlineOpenStiffness())
                // Closing: a critically damped spring from wherever it is (see SpotlightEmerge.closeSpring), not a timed curve.
                else com.jake.duolauncher.search.SpotlightEmerge.closeSpring(.001f)
            }, label = "search grows from the island") { if (it == androidx.compose.animation.EnterExitState.Visible) 1f else 0f }
            // Closing, the island is let back once search is a quarter of the way out of the pill: its fade-in (60 ms wait, 200 ms) then overlaps
            // search's last stretch into the very place it sits, so the two meet as one shape.
            val landing = !spotlightOpen && grow > .25f
            SideEffect { spotlightLanding = landing }
            DisposableEffect(Unit) { onDispose { spotlightLanding = false } }
            // The panel itself is the surface's, the same one search over an app shows (search.SearchPanel); Home gives it how Home opens things.
            val searchHost = remember(extras) { com.jake.duolauncher.search.SearchHost(
                launch = { app, bounds -> onLaunchFrom(app, bounds) },
                openFeedLink = { link -> onFeedOpenEntry(link) },
                openContact = { contact -> ContactsSearch.open(launcherActivity, contact) },
                toggleFocus = { extras?.toggleFocus?.invoke() },
                openSearchSettings = { customizationPage = CustomizationPage.SEARCH; sheet = "settings" }) }
            com.jake.duolauncher.search.SearchPanel(island.surface, searchHost, launcherActivity, controlGlass, state, extras?.store?.state,
                appearance, feed.shownEntries, handoffResolver, screenText = assistText,
                visible = spotlightOpen, progress = { grow }, pill = spotlightPill, from = spotlightFrom,
                initialQuery = spotlightQuery, autoAsk = spotlightAsk)
        }
        androidx.compose.animation.AnimatedVisibility(controlPanelOpen,
            enter = androidx.compose.animation.slideInVertically(UnoMotion.glide()) { -it / 2 } + androidx.compose.animation.fadeIn(UnoMotion.glide()),
            exit = androidx.compose.animation.slideOutVertically(UnoMotion.settle()) { -it / 2 } + androidx.compose.animation.fadeOut(UnoMotion.settle())) {
            ControlPanel(controlGlass, extras?.store?.state ?: ExtrasState(), state.apps,
                onToggleFocus = { extras?.toggleFocus?.invoke() },
                onLaunchApp = { app -> controlPanelOpen = false; onLaunch(app) },
                onCustomize = { controlPanelOpen = false; customizationPage = CustomizationPage.GESTURES; sheet = "settings" },
                onDismiss = { controlPanelOpen = false }, onSystemSettings = {
                controlPanelOpen = false
                launcherActivity.openSystemShade(ShadePanel.QUICK_SETTINGS)
            })
        }
        drag.landing?.let { DropLandingGhost(it, drag, appsById, state.layout) }
        if (drag.active) {
            if (drag.moved) {
                if (pager.currentPage > 0) Box(Modifier.align(Alignment.CenterStart).width(6.dp).height(112.dp)
                    .background(Color.White.copy(alpha = if (edge < 0) .9f else .3f), Corner.pill).testTag("drag-edge-left"))
                if (pager.currentPage < homePages) Box(Modifier.align(Alignment.CenterEnd).width(6.dp).height(112.dp)
                    .background(Color.White.copy(alpha = if (edge > 0) .9f else .3f), Corner.pill).testTag("drag-edge-right"))
            }
            DragGhosts(drag, appsById, state.layout, showAppGhost = menuAnchor == null || drag.moved, glassEnabled, homeBackdrop, glassTint, glassSettings, widgets)
            if (blockedDock) Surface(
                Modifier.align(Alignment.TopCenter).statusBarsPadding()
                    .padding(top = 12.dp, start = 16.dp, end = 100.dp)
                    .noticeSurface(Corner.medium, if (glassEnabled) homeBackdrop.wallpaper else null, glassTint, glassSettings),
                color = Color.Transparent, shape = Corner.medium
            ) {
                Text(stringResource(com.jake.duolauncher.R.string.dock_full_move_an_app_out),
                    Modifier.padding(horizontal = 16.dp, vertical = 12.dp), color = Ink, fontSize = 13.sp)
            }
            if (drag.moved && drag.source?.target !is DropTarget.Library &&
                drag.source?.appId?.let(::isFolderId) != true) Surface(
                // Keep removal in the right-side control area that is vacated during a drag.
                // A centered target overlaps the expanded workspace's right-hand first cell.
                Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 12.dp, bottom = 12.dp)
                    .width((if (expandedWorkspace) state.expanded else state.compact).dockWidth.dp).height(64.dp)
                    .dropRegion(drag, DropTarget.Remove).testTag("remove-drop-target"),
                color = if (target == DropTarget.Remove) Color(0xFFB33B3B) else Glass.copy(alpha = .96f), shape = Corner.large) {
                Column(Modifier.fillMaxSize().padding(vertical = 6.dp), verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.DeleteOutline, null)
                    Text(stringResource(com.jake.duolauncher.R.string.remove), fontSize = 11.sp, maxLines = 1)
                }
            }
        }
        // Notification access was on and is now off (an update can drop it): say so, with the way back, instead of the island going quiet.
        if (accessLost && !showFirstRun) GlassDialog(onDismissRequest = onAccessLostDone, title = stringResource(R.string.access_lost_title), actions = {
            GlassButton(stringResource(R.string.access_lost_later), onAccessLostDone, Modifier.testTag("access-lost-later"))
            GlassButton(stringResource(R.string.access_lost_fix), onFixAccess, prominent = true, modifier = Modifier.testTag("access-lost-fix"))
        }) { Text(stringResource(R.string.access_lost_message)) }
        holdMenu?.let { hold ->
            val red = Color(0xFFFF453A)
            // Closing the menu ends the resize frame that came with it.
            val close = { holdMenu = null; resizeSlot = null }
            // A folder, small or large, has the reference's folder menu: Rename, Edit, Ungroup apps and Remove folder.
            val largeHeld = hold.widgetSlot?.let { model.placement(it) }?.takeIf { it.id == FOLDER_WIDGET }
            val items = if (largeHeld != null) listOf(
                HoldMenuItem(Icons.Rounded.Edit, stringResource(R.string.hold_rename_folder), "hold-rename-folder") { widgetSlot = largeHeld.slot; sheet = "largeFolder"; close() },
                HoldMenuItem(Icons.Rounded.Tune, stringResource(R.string.hold_edit_folder), "hold-edit-folder") { widgetSlot = largeHeld.slot; sheet = "largeFolder"; close() },
                HoldMenuItem(Icons.Rounded.GridView, stringResource(R.string.hold_ungroup_folder), "hold-ungroup-folder") {
                    model.ungroupLargeFolder(largeHeld.slot, installedOnly(LargeFolders.of(largeHeld.slot).appIds)); close() },
                HoldMenuItem(Icons.Rounded.RemoveCircleOutline, stringResource(R.string.hold_remove_folder), "hold-remove-folder", red) { editActions.removeWidget(largeHeld.slot); close() },
            ) else if (hold.widgetSlot != null) {
                val held = model.placement(hold.widgetSlot)
                listOfNotNull(
                    // As Pixel's widget menu: Customize, this app's other widgets, the app's own settings for it, then Home's and Remove.
                    HoldMenuItem(Icons.Rounded.Tune, stringResource(R.string.hold_edit_widget), "hold-edit-widget") { widgetSlot = hold.widgetSlot; sheet = "widgetActions"; close() },
                    held?.takeIf { it.id >= 0 || UnoWidgets.byId(it.id) != null || it.id == CLOCK_WIDGET || it.id == DATE_WIDGET }?.let { placement ->
                        HoldMenuItem(Icons.Rounded.Widgets, stringResource(R.string.hold_more_widgets), "hold-widgets") {
                            val info = if (placement.id >= 0) widgets.manager.getAppWidgetInfo(placement.id) else null
                            widgetPackage = info?.provider?.packageName ?: UNO_WIDGET_PACKAGE
                            widgetProfileSerial = info?.profile?.let { launcherActivity.getSystemService(UserManager::class.java).getSerialNumberForUser(it) }?.takeIf { it >= 0 }
                            widgetTargetIndex = homeCellIndex(placement.page.coerceAtLeast(0), 0); widgetExactTarget = false
                            widgetSlot = model.nextWidgetSlot(); sheet = "widgets"; close()
                        }
                    },
                    held?.takeIf { widgets.canReconfigure(it.id) }?.let { placement ->
                        HoldMenuItem(Icons.Rounded.Settings, stringResource(R.string.widget_settings), "hold-widget-settings") { widgets.reconfigure(placement.id); close() }
                    },
                    HoldMenuItem(Icons.Rounded.Smartphone, stringResource(R.string.edit_home_screen), "hold-edit-home") { homeEditing = true; close() },
                    HoldMenuItem(Icons.Rounded.RemoveCircleOutline, stringResource(R.string.hold_remove_widget), "hold-remove-widget", red) { editActions.removeWidget(hold.widgetSlot); close() },
                )
            } else listOf(
                HoldMenuItem(Icons.Rounded.Edit, stringResource(R.string.hold_rename_folder), "hold-rename-folder") { openFolderId = hold.folderId; close() },
                HoldMenuItem(Icons.Rounded.Tune, stringResource(R.string.hold_edit_folder), "hold-edit-folder") { openFolderId = hold.folderId; close() },
                HoldMenuItem(Icons.Rounded.GridView, stringResource(R.string.hold_ungroup_folder), "hold-ungroup-folder") { hold.folderId?.let(model::ungroupFolder); close() },
                HoldMenuItem(Icons.Rounded.RemoveCircleOutline, stringResource(R.string.hold_remove_folder), "hold-remove-folder", red) { hold.folderId?.let(model::removeFolder); close() },
            )
            // The window in the dim has the held widget's own outline: its Material shape if it has one (a rounded square round a cookie left a bright square).
            HoldMenu(hold.anchor, controlGlass, items, hold.widgetSlot?.let { slot -> model.placement(slot)?.let { WidgetShapes.outlineOf(it) } ?: Corner.widget }
                ?: Corner.icon, onDismiss = close)
        }
        // Pixel's resize frame: a handle on each edge, each snapping to cells as it is dragged; the size is kept when the finger lifts, and a tap
        // anywhere else (or Back) ends it. Drawn over the hold menu, which stays open beside it.
        resizeSlot?.let { slot ->
            val placement = model.placement(slot)
            // Widget bounds are in root coordinates; this layer may start lower (inside the status bar's inset on the iOS layout), so its own
            // corner is taken off, as the hold menu does.
            var frameOrigin by remember { mutableStateOf(Offset.Zero) }
            Box(Modifier.fillMaxSize().onGloballyPositioned { frameOrigin = it.positionInRoot() })
            val bounds = drag.regions[DropTarget.Widget(slot)]?.bounds?.translate(-frameOrigin)
            if (placement != null && bounds != null) {
                val minW = resizeConstraints?.minimum?.width ?: 2
                val minH = resizeConstraints?.minimum?.height ?: 2
                val maxW = resizeConstraints?.maximum?.width ?: GRID_COLUMNS
                val maxH = resizeConstraints?.maximum?.height ?: GRID_ROWS
                val feasible = placement.page >= -1 && placement.row in 0 until GRID_ROWS &&
                    !(placement.id >= 0 && resizeConstraints == null) && minW <= maxW && minH <= maxH
                val unchanged = resizeColumn == placement.column && resizeRow == placement.row && resizeWidth == placement.spanX && resizeHeight == placement.spanY
                fun validFrame(c: Int, r: Int, w: Int, h: Int) = feasible && (placement.id != FOLDER_WIDGET || w * h >= 2) &&
                    ((c == placement.column && r == placement.row && w == placement.spanX && h == placement.spanY) ||
                        reframeWidget(state.layout, slot, c, r, w, h) != state.layout)
                val valid = validFrame(resizeColumn, resizeRow, resizeWidth, resizeHeight)
                fun rowTop(row: Int) = homeRowTop(row, resizeTopPitch, resizeAppPitch)
                fun commit(c: Int, r: Int, w: Int, h: Int) {
                    if (validFrame(c, r, w, h) && !(c == placement.column && r == placement.row && w == placement.spanX && h == placement.spanY)) {
                        model.reframeWidget(slot, c, r, w, h); UnoFeedback.play(Cue.TICK, haptic)
                    }
                    val now = model.placement(slot) ?: placement
                    resizeColumn = now.column; resizeRow = now.row; resizeWidth = now.spanX; resizeHeight = now.spanY
                }
                // The iOS layout keeps a widget to the iOS sizes: a dragged size snaps to the nearest one that fits.
                // [availW] and [availH] are the cells there are from the edge that stays put to the grid's far side.
                fun snapped(w: Int, h: Int, availW: Int = GRID_COLUMNS - resizeColumn, availH: Int = GRID_ROWS - resizeRow): Pair<Int, Int> = if (!resizeIos) w to h else {
                    val limit = WidgetSpan(minOf(maxW, availW).coerceAtLeast(minW), minOf(maxH, availH).coerceAtLeast(minH))
                    val room = resizeConstraints?.let { it.copy(maximum = WidgetSpan(minOf(it.maximum.width, limit.width), minOf(it.maximum.height, limit.height))) }
                        ?: WidgetSpanConstraints(WidgetSpan(minW, minH), WidgetSpan(minW, minH), limit, true, true)
                    IosWidgetSizes.snap(WidgetSpan(w, h), room).let { it.width to it.height }
                }
                val density = LocalDensity.current
                val left = bounds.left + (resizeColumn - placement.column) * resizePitchX
                val top = bounds.top + rowTop(resizeRow) - rowTop(placement.row)
                val widthPx = (bounds.width + (resizeWidth - placement.spanX) * resizePitchX).coerceAtLeast(resizePitchX)
                val heightPx = (rowTop(resizeRow + resizeHeight) - rowTop(resizeRow) - resizeGapY).coerceAtLeast(resizePitchY)
                val tint = if (valid) Color.White else Color(0xFFFF6B6B)
                if (holdMenu == null) Box(Modifier.fillMaxSize().pointerInput(slot) { detectTapGestures { resizeSlot = null } }.testTag("widget-resize-scrim"))
                // What the frame is for, said once it is the only thing up (the menu has gone): a new user would not guess the edges move.
                if (holdMenu == null && feasible) Text(stringResource(R.string.resize_hint), color = Ink, textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp, start = 24.dp, end = 24.dp)
                        .noticeSurface(Corner.pill, if (glassEnabled) homeBackdrop.wallpaper else null, glassTint, glassSettings).padding(horizontal = 18.dp, vertical = 12.dp)
                        .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }.testTag("widget-resize-hint"))
                val wider = stringResource(R.string.resize_wider); val narrower = stringResource(R.string.resize_narrower)
                val taller = stringResource(R.string.resize_taller); val shorter = stringResource(R.string.resize_shorter)
                Box(Modifier.offset { IntOffset(left.roundToInt(), top.roundToInt()) }
                    .size(with(density) { widthPx.toDp() }, with(density) { heightPx.toDp() })
                    .border(2.dp, tint, Corner.widget)
                    .semantics {
                        contentDescription = "Resize ${widgetLabel(placement.id, widgets)}, $resizeWidth by $resizeHeight"
                        customActions = listOf(
                            CustomAccessibilityAction(wider) { val (w, h) = snapped(resizeWidth + 1, resizeHeight); commit(resizeColumn, resizeRow, w, h); true },
                            CustomAccessibilityAction(narrower) { val (w, h) = snapped(resizeWidth - 1, resizeHeight); commit(resizeColumn, resizeRow, w, h); true },
                            CustomAccessibilityAction(taller) { val (w, h) = snapped(resizeWidth, resizeHeight + 1); commit(resizeColumn, resizeRow, w, h); true },
                            CustomAccessibilityAction(shorter) { val (w, h) = snapped(resizeWidth, resizeHeight - 1); commit(resizeColumn, resizeRow, w, h); true },
                        )
                    }
                    .testTag("widget-resize-preview-$slot")) {
                    // One handle per edge, a short pill at its middle, as Pixel draws them.
                    listOf(Alignment.CenterStart, Alignment.TopCenter, Alignment.CenterEnd, Alignment.BottomCenter).forEach { edge ->
                        val horizontal = edge == Alignment.CenterStart || edge == Alignment.CenterEnd
                        val leading = edge == Alignment.CenterStart || edge == Alignment.TopCenter
                        val allowed = feasible && if (horizontal) resizeConstraints?.canResizeHorizontally != false else resizeConstraints?.canResizeVertically != false
                        if (allowed) Box(Modifier.align(edge)
                            .offset(x = when (edge) { Alignment.CenterStart -> (-22).dp; Alignment.CenterEnd -> 22.dp; else -> 0.dp },
                                y = when (edge) { Alignment.TopCenter -> (-22).dp; Alignment.BottomCenter -> 22.dp; else -> 0.dp })
                            .size(44.dp)
                            .then(if (edge == Alignment.BottomCenter) Modifier.testTag("widget-resize-handle-$slot") else Modifier.testTag("widget-resize-handle-$slot-${if (horizontal) (if (leading) "left" else "right") else "top"}"))
                            .pointerInput(slot, edge, resizeConstraints) {
                                var d = 0f; var startC = 0; var startR = 0; var startW = 0; var startH = 0
                                detectDragGestures(onDragStart = {
                                    d = 0f; startC = resizeColumn; startR = resizeRow; startW = resizeWidth; startH = resizeHeight
                                    // Resizing puts the menu away, as on Pixel; the frame stays until a tap elsewhere.
                                    holdMenu = null
                                }, onDragEnd = { commit(resizeColumn, resizeRow, resizeWidth, resizeHeight) },
                                    onDragCancel = { commit(startC, startR, startW, startH) }) { change, amount ->
                                    change.consume(); d += if (horizontal) amount.x else amount.y
                                    if (horizontal) {
                                        val (c, w) = dragFrameEdge(startC, startW, (d / resizePitchX).roundToInt(), leading, minW, maxW, GRID_COLUMNS)
                                        // On the iOS layout the size snaps whole (Small, Medium, Large): both its sides are taken.
                                        val (sw, sh) = snapped(w, startH, availW = if (leading) c + w else GRID_COLUMNS - c, availH = GRID_ROWS - startR)
                                        resizeColumn = if (leading) c + w - sw else c; resizeWidth = sw; resizeHeight = sh
                                    } else {
                                        // Rows differ in height (widget rows and icon rows), so the edge goes to the row line nearest the finger.
                                        val target = rowTop(if (leading) startR else startR + startH) + d
                                        val line = (0..GRID_ROWS).minByOrNull { kotlin.math.abs(rowTop(it) - target) } ?: startR
                                        val cells = line - (if (leading) startR else startR + startH)
                                        val (r, h) = dragFrameEdge(startR, startH, cells, leading, minH, maxH, GRID_ROWS)
                                        val (sw, sh) = snapped(startW, h, availW = GRID_COLUMNS - startC, availH = if (leading) r + h else GRID_ROWS - r)
                                        resizeRow = if (leading) r + h - sh else r; resizeHeight = sh; resizeWidth = sw
                                    }
                                }
                            }, contentAlignment = Alignment.Center) {
                            Box(Modifier.size(if (horizontal) 6.dp else 28.dp, if (horizontal) 28.dp else 6.dp).background(tint, CircleShape)
                                .border(1.dp, Color.Black.copy(alpha = .25f), CircleShape))
                        }
                    }
                    if (!feasible) Text(stringResource(com.jake.duolauncher.R.string.move_this_widget_into_the_six),
                        color = Color.White, modifier = Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = .65f)).padding(8.dp))
                }
            }
        }
        appsById[selectedId]?.takeIf { menuAnchor != null && !menuMore }?.let { app ->
            val pinnedNow = state.layout.indexOfShortcut(app.id) != null
            val menuShortcuts by produceState(emptyList<AppShortcut>(), app.id) { value = AppShortcuts.load(launcherActivity, app) }
            AppContextMenu(app, menuAnchor!!, geometry.iconSize, controlGlass, iconInsetDp = geometry.iconInset, actions = AppMenuActions(
                placed = pinnedNow, shortcuts = menuShortcuts,
                onShortcut = { AppShortcuts.start(launcherActivity, it); selectedId = null },
                onEditHome = { homeEditing = true; selectedId = null },
                onAddToHome = { model.setPinned(app.id, true); selectedId = null },
                onInfo = { onAppInfo(app); selectedId = null },
                onHide = if (state.folders.none { app.id in it.appIds }) {{ model.hideApp(app.id); selectedId = null }} else null,
                onMore = { menuMore = true },
                onRemoveFromHome = { model.setPinned(app.id, false); selectedId = null },
                onDelete = if (!isSystemApp(launcherActivity, app)) {{
                    runCatching {
                        launcherActivity.startActivity(android.content.Intent(android.content.Intent.ACTION_DELETE, android.net.Uri.parse("package:${app.packageName}"))
                            .putExtra(android.content.Intent.EXTRA_USER, app.user))
                    }
                    selectedId = null
                }} else null), onDismiss = { selectedId = null })
        }
        appsById[selectedId]?.takeIf { menuAnchor == null || menuMore }?.let { app ->
            val pinned = state.layout.indexOfShortcut(app.id) != null
            val packageName = app.packageName
            val hasWidgets = packageName.isNotEmpty() && runCatching {
                widgets.providersForPackage(packageName, app.user)
            }.getOrDefault(emptyList()).isNotEmpty()
            GlassModalSheet(controlGlass, onDismissRequest = { appMoveMenu = false; selectedId = null },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false)) {
                // The app's own shortcuts load in the background; the sheet is usable immediately and they fill in.
                val shortcuts by produceState(emptyList<AppShortcut>(), app.id) { value = AppShortcuts.load(launcherActivity, app) }
                LauncherAppActionSheet(app, pinned, homePages, appMoveMenu, { appMoveMenu = it },
                    onAddOrRemove = { model.setPinned(app.id, !pinned); selectedId = null },
                    onMoveFirst = { model.move(app.id, -maxOf(HOME_CELLS, state.homeSlots.size)); selectedId = null },
                    onMoveEarlier = { model.move(app.id, -1); selectedId = null },
                    onMoveLater = { model.move(app.id, 1); selectedId = null },
                    onMovePage = { page -> model.applyDrop(app.id, DropTarget.Home(homeCellIndex(page, 0))); selectedId = null },
                    onInfo = { onAppInfo(app); selectedId = null },
                    onWidgets = if (hasWidgets) {{
                        val page = lastHomePage.coerceIn(0, homePages - 1)
                        widgetTargetIndex = homeCellIndex(page, 0); widgetExactTarget = false
                        widgetSlot = model.nextWidgetSlot(); widgetPackage = packageName
                        widgetProfileSerial = app.userSerial; selectedId = null; sheet = "widgets"
                    }} else null,
                    onCreateFolder = { createFolderFirstId = app.id; selectedId = null },
                    onClose = { appMoveMenu = false; selectedId = null },
                    onSplit = { splitFirstId = app.id; selectedId = null; sheet = "split" },
                    shortcuts = shortcuts, onShortcut = { AppShortcuts.start(launcherActivity, it); selectedId = null },
                    onEditHome = { homeEditing = true; selectedId = null },
                    onHide = if (state.folders.none { app.id in it.appIds }) {{ model.hideApp(app.id); selectedId = null }} else null,
                    onUninstall = if (!isSystemApp(launcherActivity, app)) {{
                        runCatching {
                            launcherActivity.startActivity(android.content.Intent(android.content.Intent.ACTION_DELETE, android.net.Uri.parse("package:$packageName"))
                                .putExtra(android.content.Intent.EXTRA_USER, app.user))
                        }
                        selectedId = null
                    }} else null,
                    badgesMuted = extras?.store?.state?.takeIf { it.badges }?.let { packageName in BadgeMute.parse(it.badgeMuted) },
                    onToggleBadges = {
                        extras?.store?.let { store -> store.setBadgeMuted(packageName, packageName !in BadgeMute.parse(store.state.badgeMuted)) }
                        selectedId = null
                    })
            }
        }
        // Pixel's menu for a press on empty Home, at the place pressed: Wallpaper & style, Widgets, Home settings, and Edit Home (the wiggle mode).
        emptyCellIndex?.let { index ->
            val cell = drag.regions[DropTarget.Home(index)]?.bounds
            val close = { emptyCellIndex = null }
            val items = listOf(
                HoldMenuItem(Icons.Rounded.Wallpaper, stringResource(R.string.empty_wallpaper_style), "empty-space-wallpaper") { close(); sheet = "settings:wallpaper" },
                HoldMenuItem(Icons.Rounded.Widgets, stringResource(R.string.widgets), "empty-space-widgets") {
                    widgetTargetIndex = index; widgetExactTarget = true; widgetSlot = model.nextWidgetSlot(); widgetPackage = null; widgetProfileSerial = null
                    close(); sheet = "widgets"
                },
                HoldMenuItem(Icons.Rounded.Settings, stringResource(R.string.empty_home_settings), "empty-space-customize") { close(); customizationPage = CustomizationPage.OVERVIEW; sheet = "settings" },
                HoldMenuItem(Icons.Rounded.DragIndicator, stringResource(R.string.edit_home_screen), "empty-space-edit") { close(); homeEditing = true },
            )
            if (cell != null) HoldMenu(cell, controlGlass, items, Corner.icon, onDismiss = close)
            else GlassModalSheet(controlGlass, onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
                EmptySpaceActionSheet(onWidgets = items[1].onClick, onWallpaper = items[0].onClick, onCustomize = items[2].onClick, onClose = close, onEditHome = items[3].onClick)
            }
        }
        createFolderFirstId?.let { firstId ->
            val first = appsById[firstId]
            GlassAlertDialog(onDismissRequest = { createFolderFirstId = null }, title = { Text("Create folder with ${first?.label ?: "app"}") },
                text = { LazyColumn(Modifier.heightIn(max = 420.dp).testTag("folder-app-picker")) {
                    items(state.visibleApps.filter { it.id != firstId && it.available }, key = { it.id }) { second ->
                        GlassButton(onClick = {
                            val preferredPage = state.layout.indexOfShortcut(firstId)?.let(::homeCellPage)
                                ?.takeIf { it >= 0 || expandedWorkspace } ?: lastHomePage.coerceIn(0, homePages - 1)
                            val blocked = state.widgetPlacements.flatMapTo(mutableSetOf()) { it.coveredIndices() }
                            val targetIndex = (0 until HOME_CELLS).map { homeCellIndex(preferredPage, it) }
                                .firstOrNull { it !in blocked && state.layout.slotAt(it) in listOf(null, firstId, second.id) }
                            if (targetIndex != null) model.createFolder(firstId, second.id, targetIndex,
                                suggestedFolderName(context, listOfNotNull(first, second)))?.let { newFolderId = it; openFolderId = it }
                            createFolderFirstId = null
                        }, modifier = Modifier.fillMaxWidth().testTag("folder-app-${second.id}")) {
                            Text(second.label, Modifier.fillMaxWidth())
                        }
                    }
                } }, confirmButton = { GlassButton(onClick = { createFolderFirstId = null }) { Text(stringResource(com.jake.duolauncher.R.string.cancel)) } })
        }
        openFolderId?.let { id ->
            state.folders.firstOrNull { it.id == id }?.let { folder ->
                val blocked = state.widgetPlacements.flatMapTo(mutableSetOf()) { it.coveredIndices() }
                val destinationPages = (if (expandedWorkspace) listOf(-1) else emptyList()) + (0 until homePages)
                val homeDestinations = destinationPages.mapNotNull { destinationPage ->
                    (0 until HOME_CELLS).map { homeCellIndex(destinationPage, it) }
                        .firstOrNull { it !in blocked && state.layout.slotAt(it) == null }
                }
                FolderPanel(folder, appsById, drag, pager.currentPage, homeDestinations,
                    dockVacancies = state.dock.indices.filter { state.dock[it] == null },
                    onDismiss = { openFolderId = null; newFolderId = null }, onRename = { model.renameFolder(id, it) },
                    onLaunch = onLaunchFrom,
                    onMoveOut = { appId, destination ->
                        if (model.removeAppFromFolder(id, appId, destination)) openFolderId = model.folder(id)?.id
                    },
                    glassBackdrop = homeBackdrop.combined.takeIf { glassEnabled },
                    glassTint = glassTint.copy(alpha = .90f),
                    settings = glassSettings, editTitle = newFolderId == id)
            } ?: LaunchedEffect(id) { openFolderId = null }
        }
        launcherActivity.backups.preview?.let { preview ->
            LayoutRestorePreview(preview, onRestore = {
                launcherActivity.backups.applyImport(); sheet = ""
            }, onCancel = launcherActivity.backups::cancelImport)
        }
        if (launcherActivity.backups.pickerPending) GlassAlertDialog(onDismissRequest = {},
            title = { Text(stringResource(com.jake.duolauncher.R.string.layout_document)) },
            text = { Text(stringResource(com.jake.duolauncher.R.string.the_system_document_picker_is_still)) },
            confirmButton = { GlassButton(onClick = { launcherActivity.backups.resumePendingPicker() },
                modifier = Modifier.testTag("backup-picker-resume")) { Text(stringResource(com.jake.duolauncher.R.string.resume)) } },
            dismissButton = { GlassButton(onClick = launcherActivity.backups::cancelImport,
                modifier = Modifier.testTag("backup-picker-cancel")) { Text(stringResource(com.jake.duolauncher.R.string.cancel)) } })
        if (launcherActivity.backgrounds.pickerPending && !launcherActivity.backgrounds.loading) GlassAlertDialog(
            onDismissRequest = {}, title = { Text(stringResource(com.jake.duolauncher.R.string.background_photo)) },
            text = { Text(stringResource(com.jake.duolauncher.R.string.the_photo_picker_was_interrupted_resume)) },
            confirmButton = { GlassButton(onClick = launcherActivity.backgrounds::choosePhoto,
                modifier = Modifier.testTag("background-picker-resume")) { Text(stringResource(com.jake.duolauncher.R.string.resume)) } },
            dismissButton = { GlassButton(onClick = launcherActivity.backgrounds::cancelPendingSelection,
                modifier = Modifier.testTag("background-picker-cancel")) { Text(stringResource(com.jake.duolauncher.R.string.cancel)) } })
        (launcherActivity.backups.errorMessage ?: launcherActivity.backups.successMessage)?.let { message ->
            GlassAlertDialog(onDismissRequest = launcherActivity.backups::clearMessage,
                title = { Text(if (launcherActivity.backups.errorMessage != null) "Layout backup problem" else "Layout backup") },
                text = { Text(message) }, confirmButton = { GlassButton(onClick = launcherActivity.backups::clearMessage) { Text(stringResource(com.jake.duolauncher.R.string.ok)) } })
        }
        widgets.failureMessage?.let { message ->
            GlassAlertDialog(onDismissRequest = widgets::clearFailure, title = { Text(stringResource(com.jake.duolauncher.R.string.widget_not_added)) },
                text = { Text(message, Modifier.testTag("widget-bind-error")) },
                confirmButton = { GlassButton(onClick = widgets::clearFailure) { Text(stringResource(com.jake.duolauncher.R.string.ok)) } })
        }
        if (widgets.pendingPlacement != null && widgets.setupStatus != null) {
            GlassAlertDialog(onDismissRequest = {}, title = { Text(stringResource(com.jake.duolauncher.R.string.finish_widget_setup)) },
                text = { Text(stringResource(com.jake.duolauncher.R.string.the_widget_is_waiting_at_its)) },
                confirmButton = { GlassButton(onClick = widgets::finishPendingSetup,
                    modifier = Modifier.semantics { contentDescription = "Continue widget setup" }) { Text(stringResource(com.jake.duolauncher.R.string.finish_setup)) } },
                dismissButton = { GlassButton(onClick = { leaveTemporaryWidgetPage(); widgets.cancelPendingSetup() },
                    modifier = Modifier.semantics { contentDescription = "Cancel widget setup" }) { Text(stringResource(com.jake.duolauncher.R.string.cancel)) } })
        }
        widgets.reconfigureWidgetId?.let {
            GlassAlertDialog(onDismissRequest = {}, title = { Text(stringResource(com.jake.duolauncher.R.string.widget_settings)) },
                text = { Text(stringResource(com.jake.duolauncher.R.string.widget_settings_were_interrupted_resume_co)) },
                confirmButton = { GlassButton(onClick = widgets::finishPendingReconfigure,
                    modifier = Modifier.testTag("widget-reconfigure-resume")) { Text(stringResource(com.jake.duolauncher.R.string.resume)) } },
                dismissButton = { GlassButton(onClick = widgets::cancelPendingReconfigure,
                    modifier = Modifier.testTag("widget-reconfigure-cancel")) { Text(stringResource(com.jake.duolauncher.R.string.cancel)) } })
        }
        // The activity's own dialogs, in glass like every other: the shade-gesture explainer and the island-everywhere explainer. Two actions share the bottom row; three stack full-width, as iOS stacks them.
        // Nothing above this point provides the glass, so they take the controls' (as What's New does); without it GlassDialog is Material.
        CompositionLocalProvider(LocalPageGlass provides controlGlass) {
        if (launcherActivity.shadeSetupVisible.value) GlassDialog(
            onDismissRequest = launcherActivity::shadeSetupDeclined,
            title = stringResource(com.jake.duolauncher.R.string.shade_gestures_optional),
            modifier = Modifier.testTag("shade-setup"),
            actions = {
                GlassButton(stringResource(com.jake.duolauncher.R.string.no_thanks), launcherActivity::shadeSetupDeclined,
                    modifier = Modifier.testTag("shade-setup-no"))
                GlassButton(stringResource(com.jake.duolauncher.R.string.open_settings), launcherActivity::shadeSetupOpenSettings,
                    prominent = true, modifier = Modifier.testTag("shade-setup-open"))
            }) {
            Text(stringResource(com.jake.duolauncher.R.string.shade_gestures_message), style = MaterialTheme.typography.bodyMedium)
        }
        if (launcherActivity.islandEverywherePromptVisible.value) GlassDialog(
            onDismissRequest = launcherActivity::islandEverywhereDismiss,
            title = stringResource(com.jake.duolauncher.R.string.island_everywhere_title),
            modifier = Modifier.testTag("island-everywhere"),
            actions = {}) {
            Text(stringResource(com.jake.duolauncher.R.string.island_everywhere_message), style = MaterialTheme.typography.bodyMedium)
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(stringResource(com.jake.duolauncher.R.string.open_settings), launcherActivity::islandEverywhereOpenSettings,
                    prominent = true, modifier = Modifier.fillMaxWidth())
                GlassButton(stringResource(com.jake.duolauncher.R.string.tappable_island), launcherActivity::islandEverywhereTappable,
                    modifier = Modifier.fillMaxWidth())
                GlassButton(stringResource(com.jake.duolauncher.R.string.not_now), launcherActivity::islandEverywhereNotNow,
                    modifier = Modifier.fillMaxWidth())
            }
        }
        }
        }
        // Jiggle mode's bar, on every layout: here, in the launcher's root and outside the safe area, so it can take the status bar's row.
        if (editBarShown) editBar(Modifier)
    }
}

/** What is under the finger during a drag. */
private data class DragTargets(val raw: DropTarget?, val target: DropTarget?, val folderApp: String?, val stackSlot: Int? = null)

/** What a held widget or folder is, for [HoldMenu]: the widget's slot or the folder's id, and where it is on screen. */
/** How long "Widget added" and "Widget removed" offer Undo: long enough to read and reach, with a screen reader too. */
internal const val UNDO_WINDOW_MS = 8_000L

internal class HoldTarget(val widgetSlot: Int?, val folderId: String?, val anchor: Rect)

/** How blurred the wallpaper is at pager [position] (the page being shown, fractionally): 1 on the App Library (the last page) and on the feed
 *  (the page before the Home pages), 0 on Home, and eased between as a swipe moves. Pure, so it is unit-tested. */
internal fun blurredPagesAmount(position: Float, pageCount: Int, leadingPages: Int): Float {
    if (pageCount <= 1) return 0f
    val library = (position - (pageCount - 2)).coerceIn(0f, 1f)
    val feed = if (leadingPages > 0) (leadingPages - position).coerceIn(0f, 1f) else 0f
    return maxOf(library, feed)
}

/**
 * A notice over Home (Undo, "No room here", the resize hint, a dragged folder or widget's card): the look's panel material, as every panel
 * is (a card under Standard or with Reduce Transparency, frosted or hyper glass otherwise), instead of each drawing its own flat tint.
 */
@Composable
internal fun Modifier.noticeSurface(shape: androidx.compose.ui.graphics.Shape, backdrop: com.kyant.backdrop.Backdrop?, tint: Color,
    settings: com.jake.duolauncher.appearance.GlassSettings): Modifier =
    if (backdrop != null) liquidGlass(backdrop, shape, tint, kind = GlassKind.REGULAR, settings = settings)
    else cardSurface(shape, Glass)

/**
 * Under the App Library with Reduce Transparency on, the plain card every other panel is then (see Aesthetic): the library's own panel is
 * only a light wash without glass, which let Home show through it. Nothing with glass on.
 */
@Composable
internal fun Modifier.libraryCardWithoutGlass(): Modifier =
    if (LocalPageGlass.current == null && UnoAesthetic.material(GlassKind.REGULAR) == com.jake.duolauncher.appearance.SurfaceMaterial.CARD)
        cardSurface(Corner.xlarge, Glass, depth = false) else this

/** The top-left cell a category tile from the App Library lands on as a 2 by 2 large folder, keeping the point of the tile the finger holds
 *  under the finger (as a moved widget does). */
private fun categoryDropIndex(rawIndex: Int, source: DragRegion, grab: Offset): Int =
    adjustedWidgetDropIndex(rawIndex, WidgetPlacement(0, FOLDER_WIDGET, homeCellPage(rawIndex), 0, 0, 2, 2), source.bounds, grab)

/** The picture of a dropped app or folder gliding from where the finger let it go to its new place (see [DropLanding]). Its own composable,
 *  so the screen's root lambda does not grow past what the release build's optimiser handles. */
@Composable
private fun DropLandingGhost(landing: DropLanding, drag: HomeDragState, appsById: Map<String, AppEntry>, layout: HomeLayout) {
    val ghostPx = with(LocalDensity.current) { 66.dp.toPx() }
    val progress = remember(landing.token) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(landing.token) {
        drag.landingTarget = null
        // A few frames for the new place to report itself (one on a page that is not drawn never will, and the glide is dropped).
        var frames = 0
        while (drag.landingTarget == null && frames < 6) { withFrameNanos { }; frames++ }
        if (drag.landingTarget != null) progress.animateTo(1f, androidx.compose.animation.core.spring(.9f, 1400f))
        if (drag.landing?.token == landing.token) { drag.landing = null; drag.landingTarget = null }
    }
    val to = drag.landingTarget
    val app = appsById[landing.id]
    val folder = layout.folder(landing.id)
    Box(Modifier.offset {
            val t = progress.value
            val end = to?.center ?: landing.from
            val c = landing.from + (end - landing.from) * t - drag.rootOrigin
            IntOffset((c.x - ghostPx / 2).roundToInt(), (c.y - ghostPx / 2).roundToInt())
        }
        .size(66.dp)
        .graphicsLayer {
            val t = progress.value
            val sc = 1.04f + ((to?.width ?: (ghostPx * 1.04f)) / ghostPx - 1.04f) * t
            scaleX = sc; scaleY = sc; shadowElevation = 14.dp.toPx() * (1f - t); shape = Corner.icon; clip = app != null
        }.testTag("drop-landing")) {
        if (app != null) Image(app.image, null, Modifier.fillMaxSize())
        else if (folder != null) FolderTile(folder, appsById, 66f, labels = false, drag = remember { HomeDragState() }, page = -99) { }
    }
}

/** A category tile from the App Library under the finger, as itself: a large folder's face, held where the finger took it. */
@Composable
private fun CategoryDragGhost(drag: HomeDragState, lift: Float) {
    val src = drag.source ?: return
    val apps = src.category?.let { LibraryCategoryDrag.groups[it] } ?: return
    val grab = drag.origin - src.bounds.topLeft
    val density = LocalDensity.current
    Box(Modifier.offset { IntOffset((drag.pointer.x - drag.rootOrigin.x - grab.x).roundToInt(), (drag.pointer.y - drag.rootOrigin.y - grab.y).roundToInt()) }
        .size(with(density) { src.bounds.width.toDp() }, with(density) { src.bounds.height.toDp() })
        .graphicsLayer { val sc = .96f + .08f * lift; scaleX = sc; scaleY = sc; shadowElevation = 18.dp.toPx() * lift
            shape = LargeFolderRules.shape(); clip = false }) {
        LargeFolderTile(apps, Modifier.fillMaxSize().testTag("category-drag-ghost")) { }
    }
}

/** What is under the finger while something is dragged on Home or out of the App Library: the app, folder, category tile or widget itself.
 *  Its own composable: inlined, it made the screen's root lambda too big for the release build's optimiser (a class that failed to verify). */
@Composable
private fun DragGhosts(drag: HomeDragState, appsById: Map<String, AppEntry>, layout: HomeLayout, showAppGhost: Boolean, glassEnabled: Boolean,
    homeBackdrop: com.jake.duolauncher.appearance.HomeBackdrop, glassTint: Color, glassSettings: com.jake.duolauncher.appearance.GlassSettings,
    widgets: WidgetController) {
    // While the held app's menu is open (before the finger moves) the menu's own lifted icon stands for it: a second copy under the finger,
    // 66 dp beside a row's 40 dp icon, read as a stray duplicate in the App Library.
    // The picked-up icon lifts from exactly where it sat (it does not jump to centre on the finger), grows a little with a soft spring and
    // a shadow, and eases over to sit just above the finger, so picking it up reads as one smooth motion.
    val lift = remember { androidx.compose.animation.core.Animatable(0f) }
    val ghostKey = drag.source?.target
    LaunchedEffect(ghostKey) { lift.snapTo(0f); if (ghostKey != null) lift.animateTo(1f, androidx.compose.animation.core.spring(.62f, 420f)) }
    val ghostDensity = LocalDensity.current
    val ghostFrom = remember(ghostKey) {
        drag.source?.let { src ->
            val b = src.bounds
            val centre = if (src.target is DropTarget.Home) Offset(b.center.x, b.top + minOf(b.height / 2f, with(ghostDensity) { 34.dp.toPx() })) else b.center
            centre - drag.origin
        } ?: Offset.Zero
    }
    fun ghostCentre(size: Float): Offset {
        val settled = Offset(0f, -size * .15f)
        val t = lift.value.coerceIn(0f, 1.2f)
        return drag.pointer - drag.rootOrigin + ghostFrom + (settled - ghostFrom) * t
    }
    appsById[drag.source?.appId]?.takeIf { showAppGhost }?.let { app ->
        val size = 66.dp
        val px = with(LocalDensity.current) { size.toPx() }
        Image(app.image, "Moving ${app.label}", Modifier
            .offset { val c = ghostCentre(px); IntOffset((c.x - px / 2).roundToInt(), (c.y - px / 2).roundToInt()) }
            .size(size)
            .graphicsLayer { val sc = .9f + .14f * lift.value; scaleX = sc; scaleY = sc; shadowElevation = 14.dp.toPx() * lift.value
                shape = Corner.icon; clip = true }
            .testTag("drag-ghost"))
    }
    // A category tile is carried as itself, a large folder's face, held where the finger took it.
    CategoryDragGhost(drag, lift.value)
    // A folder is carried as itself: its glass tile with its apps, not a card with its name.
    drag.source?.appId?.let { layout.folder(it) }?.let { folder ->
        val size = 66.dp
        val px = with(LocalDensity.current) { size.toPx() }
        Box(Modifier.offset { val c = ghostCentre(px); IntOffset((c.x - px / 2).roundToInt(), (c.y - px / 2).roundToInt()) }
            .graphicsLayer { val sc = .9f + .14f * lift.value; scaleX = sc; scaleY = sc; shadowElevation = 14.dp.toPx() * lift.value
                shape = Corner.icon; clip = false }
            .testTag("folder-drag-ghost")) {
            FolderTile(folder, appsById, size.value, labels = false, drag = remember { HomeDragState() }, page = -99) { }
        }
    }
    // A dragged widget is its own picture under the finger, lifted a little, as on Pixel; the plain card only if it has not been drawn yet.
    // Taken as a picture a frame after the drag starts (once the widget has been recorded), so it survives the widget's page being left.
    val ghostTarget = drag.source?.target as? DropTarget.Widget
    val ghostImage by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, ghostTarget) {
        value = null
        if (ghostTarget == null) return@produceState
        withFrameNanos { }; withFrameNanos { }
        value = WidgetGhosts.layers[ghostTarget.index]?.takeIf { it.size.width > 0 && it.size.height > 0 }?.let { runCatching { it.toImageBitmap() }.getOrNull() }
    }
    val ghostSource = drag.source
    val ghostPicture = ghostImage
    if (ghostPicture != null && ghostSource != null && ghostSource.widgetId != null) {
        val grab = drag.origin - ghostSource.bounds.topLeft
        val density = LocalDensity.current
        Box(Modifier.offset { IntOffset((drag.pointer.x - grab.x).roundToInt(), (drag.pointer.y - grab.y).roundToInt()) }
            .size(with(density) { ghostSource.bounds.width.toDp() }, with(density) { ghostSource.bounds.height.toDp() })
            .graphicsLayer { scaleX = 1.05f; scaleY = 1.05f; shadowElevation = 18.dp.toPx(); shape = Corner.widget; clip = false }
            .drawBehind { drawImage(ghostPicture, dstSize = androidx.compose.ui.unit.IntSize(size.width.roundToInt(), size.height.roundToInt())) }.testTag("drag-ghost"))
    } else drag.source?.widgetId?.let { id ->
        val width = 144.dp; val height = 108.dp
        val x = with(LocalDensity.current) { width.toPx() }
        val y = with(LocalDensity.current) { height.toPx() }
        Surface(Modifier.offset { IntOffset((drag.pointer.x - x / 2).roundToInt(), (drag.pointer.y - y * .65f).roundToInt()) }
            .size(width, height).testTag("drag-ghost").noticeSurface(Corner.large, if (glassEnabled) homeBackdrop.wallpaper else null, glassTint, glassSettings),
            color = Color.Transparent, shape = Corner.large) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.Widgets, null, tint = Ink)
                Spacer(Modifier.height(8.dp))
                Text(remember(id, widgets) { widgetLabel(id, widgets) }, color = Ink, maxLines = 2, textAlign = TextAlign.Center)
            }
        }
    }
}
