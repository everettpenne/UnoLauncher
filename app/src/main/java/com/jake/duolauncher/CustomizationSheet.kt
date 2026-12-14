package com.jake.duolauncher

import androidx.compose.ui.res.stringResource
import com.jake.duolauncher.island.*
import com.jake.duolauncher.feed.*
import com.jake.duolauncher.panel.*
import com.jake.duolauncher.appearance.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTransformGestures

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * The settings' pages. [PRIVACY] is Notifications & Focus; [PRIVACY_DATA] is Privacy (what Uno keeps and may read). The pages inside
 * another (see [parent]): App Icons in Appearance; and in Island, its style, its place by the status bar, what it shows, its notifications,
 * and its widget and apps.
 */
internal enum class CustomizationPage { OVERVIEW, APPEARANCE, HOME, GESTURES, SEARCH, ISLAND, KEYBOARD, PRIVACY, FEED, BACKUP, DEBUG, STATUS_GRID, ISLAND_STYLE,
    APP_ICONS, ASSISTANT, PRIVACY_DATA, ISLAND_SHOWS, ISLAND_NOTIFICATIONS, ISLAND_EXTRAS, WALLPAPERS }

/** Where the back arrow goes from a page: a sub-page goes back to its parent, every other page to the overview. */
internal fun CustomizationPage.parent(): CustomizationPage = when (this) {
    CustomizationPage.STATUS_GRID, CustomizationPage.ISLAND_STYLE, CustomizationPage.ISLAND_SHOWS, CustomizationPage.ISLAND_NOTIFICATIONS,
    CustomizationPage.ISLAND_EXTRAS -> CustomizationPage.ISLAND
    CustomizationPage.APP_ICONS, CustomizationPage.WALLPAPERS -> CustomizationPage.APPEARANCE
    else -> CustomizationPage.OVERVIEW
}

@Composable
internal fun CustomizationSheet(state: LauncherState, initiallyWide: Boolean, model: LauncherModel,
    isDefaultHome: Boolean, page: CustomizationPage, onPage: (CustomizationPage) -> Unit,
    onMakeDefault: () -> Unit, onClose: () -> Unit, onEditPins: () -> Unit, onWidget: (Int) -> Unit,
    onAddWidget: (Int) -> Unit, onRemoveWidget: (Int) -> Unit, onWallpaperPreview: () -> Unit,
    onExportLayout: () -> Unit, onImportLayout: () -> Unit,
    appearance: AppearanceState, onAppearanceMode: (AppearanceMode) -> Unit,
    onAppearanceManual: (String, Double, Double) -> Unit, onAppearanceDeviceLocation: () -> Unit,
    onAppearanceCancelLocation: () -> Unit = {},
    onAppearanceClear: () -> Unit, backgrounds: LauncherBackgroundController, homePage: Int = 0,
    onShadeSetup: () -> Unit = {},
    extras: ExtrasActions? = null,
    feed: FeedState = FeedState(),
    onFeedRefresh: () -> Unit = {},
    onAddFeed: (String, (FeedAddResult) -> Unit) -> Unit = { _, _ -> },
    onRemoveFeed: (String) -> Unit = {},
    onSourceEnabled: (String, Boolean) -> Unit = { _, _ -> },
    onImportOpml: (String) -> FeedOpmlResult = { _ -> FeedOpmlResult(0, 0) },
    onKeepPerFeed: (Int) -> Unit = {},
    glassBackdrop: com.kyant.backdrop.Backdrop? = null,
    glassTint: Color = Glass.copy(alpha = .62f),
    settings: GlassSettings = GlassSettings.Default,
    onGlass: (GlassChoice) -> Unit = {},
    onWallpaperColor: (Boolean) -> Unit = {},
    onWallpaperDepth: (Boolean) -> Unit = {},
    onWidgetStyle: (WidgetStyle) -> Unit = {},
    onHomeStyle: (HomeStyle) -> Unit = {},
    onTiltHighlight: (Boolean) -> Unit = {},
    onEdgeHighlight: (Boolean) -> Unit = {},
    onAesthetic: (com.jake.duolauncher.appearance.Aesthetic) -> Unit = {},
    onIsland: (Boolean) -> Unit = {},
    onIslandHeight: (Float) -> Unit = {},
    islandEverywhere: Boolean = false,
    onIslandEverywhere: (Boolean) -> Unit = {},
    updates: UpdateState = UpdateState(),
    onCheckUpdates: () -> Unit = {},
    onInstallRelease: (String) -> Unit = {},
    onAutoUpdate: (Boolean) -> Unit = {},
    labUpdates: UpdateState = UpdateState(),
    onCheckLabUpdates: () -> Unit = {},
    onInstallLabRelease: (String) -> Unit = {},
) {
    var wide by rememberSaveable { mutableStateOf(initiallyWide) }
    val title = SettingsSearch.pageName(page)
    val bodyScroll = rememberScrollState()
    val apps = model.state.collectAsState().value.apps
    LaunchedEffect(page) { bodyScroll.scrollTo(0) }
    // A photo or a built-in scene waiting to be applied opens the full-screen editor, whichever page is showing.
    SideEffect { backgrounds.dark = appearance.dark }
    WallpaperEditor(backgrounds, state, appearance.dark)
    Column(Modifier.fillMaxWidth().fillMaxHeight(.92f)
        .then(if (glassBackdrop != null) Modifier.liquidGlass(glassBackdrop, Corner.floatingSheet(8.dp),
            glassTint, kind = GlassKind.REGULAR, settings = settings) else Modifier)
        .padding(horizontal = SHEET_INSET).padding(bottom = 12.dp)) {
        // iOS's navigation bar: the way back on the left, the page's name in the middle, and Done on the right.
        Box(Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            if (page != CustomizationPage.OVERVIEW) Row(Modifier.align(Alignment.CenterStart).clip(Corner.pill)
                .clickable(role = androidx.compose.ui.semantics.Role.Button) { onPage(page.parent()) }
                .padding(end = 8.dp, top = 8.dp, bottom = 8.dp).testTag("customization-back")
                .semantics(mergeDescendants = true) { contentDescription = "Back" }, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, null, Modifier.size(30.dp), tint = SettingsAccentText)
                Text(SettingsSearch.pageName(page.parent()).let { if (page.parent() == CustomizationPage.OVERVIEW) "Settings" else it },
                    color = SettingsAccentText, maxLines = 1)
            }
            // The first page takes iOS's large title below the bar; the pages inside it keep the small one in the middle.
            if (page != CustomizationPage.OVERVIEW) Text(title, Modifier.align(Alignment.Center).padding(horizontal = 96.dp), style = UnoType.headline, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(stringResource(com.jake.duolauncher.R.string.wallpaper_done), Modifier.align(Alignment.CenterEnd).clip(Corner.pill).clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClose)
                .padding(8.dp).semantics { contentDescription = "Close settings" }, color = SettingsAccentText,
                style = UnoType.body.copy(fontWeight = FontWeight.SemiBold))
        }
        // At Expressive the sheet is named as My feed and the App Library are: in the display face.
        if (page == CustomizationPage.OVERVIEW) Text(title, Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 10.dp).semantics { heading() },
            style = if (Expression.now.displayHeads) Expressive.pageTitle else UnoType.largeTitle.copy(fontWeight = FontWeight.Bold), maxLines = 1)
        // The island page keeps a live copy of the island above its settings, so a change can be watched as it is made.
        val islandPreview = remember { com.jake.duolauncher.island.IslandPreviewController() }
        if ((page == CustomizationPage.ISLAND || page == CustomizationPage.ISLAND_STYLE || page == CustomizationPage.ISLAND_SHOWS ||
                page == CustomizationPage.ISLAND_NOTIFICATIONS) && appearance.island && extras != null) {
            val es = extras.store.state
            com.jake.duolauncher.island.IslandSettingsPreview(islandPreview, com.jake.duolauncher.island.PreviewSettings(appearance.islandScale, es.islandWideMode,
                es.liveCompactLevel, es.peekLevel, es.peekActions, es.islandShortcuts, es.privacyIndicators, es.liveUpdates, es.islandCameraOnly), Modifier.padding(bottom = 8.dp))
        }
        CompositionLocalProvider(com.jake.duolauncher.island.LocalIslandPreview provides islandPreview) {
        // The launcher's own rubber band at the top and bottom of every settings page.
        val elastic = rememberElasticOverscrollState()
        Column(Modifier.weight(1f).elasticVerticalEdges(elastic, atStart = { !bodyScroll.canScrollBackward }, atEnd = { !bodyScroll.canScrollForward })
            .verticalScroll(bodyScroll).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(Space.L.dp)) {
            when (page) {
                CustomizationPage.OVERVIEW -> OverviewPage(state, model, isDefaultHome, onMakeDefault, onPage, onClose)
                CustomizationPage.APPEARANCE -> {
                    WallpaperGroups(backgrounds, state, appearance.dark, onWallpaperPreview) { onPage(CustomizationPage.WALLPAPERS) }
                    AppearanceSettings(appearance, onAppearanceMode, onAppearanceManual, onAppearanceDeviceLocation, onAppearanceClear, onAppearanceCancelLocation)
                    GlassGroups(appearance, onGlass, onEdgeHighlight, onAesthetic, onTiltHighlight, onWallpaperColor, onWallpaperDepth, onWidgetStyle)
                    // App icons have a page of their own: a style, a shape, lighting and icon packs are a subject in themselves.
                    if (extras != null) SettingsGroup(footer = "Icon style and shape, lighting, and icon packs.") {
                        row { NavRow("App Icons", "customization-app-icons", value = iconStyleName(extras.store.state.iconStyle)) { onPage(CustomizationPage.APP_ICONS) } }
                    }
                }
                CustomizationPage.APP_ICONS -> if (extras != null) ExtrasSettingsPage(extras, apps, ExtrasSection.ICONS)
                CustomizationPage.WALLPAPERS -> WallpapersPage(backgrounds, appearance.dark)
                CustomizationPage.ASSISTANT -> if (extras != null) ExtrasSettingsPage(extras, apps, ExtrasSection.ASSISTANT)
                CustomizationPage.ISLAND_SHOWS -> if (extras != null) IslandSettingsGroups(extras, apps, IslandPart.SHOWS)
                CustomizationPage.ISLAND_NOTIFICATIONS -> if (extras != null) IslandSettingsGroups(extras, apps, IslandPart.NOTIFICATIONS)
                CustomizationPage.ISLAND_EXTRAS -> if (extras != null) IslandSettingsGroups(extras, apps, IslandPart.EXTRAS)
                CustomizationPage.PRIVACY_DATA -> {
                    if (extras != null) ExtrasSettingsPage(extras, apps, ExtrasSection.SENSORS)
                    val hiddenState = model.state.collectAsState().value
                    SettingsGroup { row { Column(Modifier.padding(vertical = Space.M.dp)) {
                        HiddenAppsSetting(hiddenState.apps.filter { it.id in hiddenState.hiddenApps }) { model.unhideApp(it.id) } } } }
                    if (extras != null) SettingsGroup { row { Column(Modifier.padding(vertical = Space.M.dp)) { PermissionLedgerSection(extras) } } }
                }
                CustomizationPage.HOME -> HomeLayoutSettings(state, wide, { wide = it }, model, homePage,
                    onEditPins, onWidget, onAddWidget, onRemoveWidget, appearance.homeStyle, onHomeStyle)
                CustomizationPage.GESTURES -> {
                    if (extras != null) ExtrasSettingsPage(extras, apps, ExtrasSection.GESTURES)
                    // The status rail belongs to the side dock; the iPhone layout shows the system status bar instead.
                    if (appearance.homeStyle == HomeStyle.SIDE || wide) SettingsGroup(footer = "Battery, time and signal in a glass column above the side dock.") {
                        row { SettingsSwitch("Status at Upper Right", state.verticalStatus, model::setVerticalStatus, "status-switch") }
                    }
                    SettingsGroup(footer = "Swipe sideways on Home to change pages, and up anywhere to open these settings.") {}
                }
                CustomizationPage.SEARCH -> {
                    SettingsGroup(footer = "The search pill opens Google's own search page in your browser. The App Library always searches your apps on the phone.") {
                        row { SettingsSwitch("Search Button Opens Google", state.googleSearch, model::setGoogleSearch, "google-search-switch") }
                    }
                    if (extras != null) ExtrasSettingsPage(extras, apps, ExtrasSection.SEARCH)
                    // Qwen has a page of its own; from here it is one tap.
                    SettingsGroup(footer = "Ask Qwen, tasks, conversations and what the assistant is told about this phone.") {
                        row { NavRow("Assistant", "customization-assistant-from-search") { onPage(CustomizationPage.ASSISTANT) } }
                    }
                }
                CustomizationPage.ISLAND -> IslandPage(appearance, extras, apps, islandEverywhere, onIsland, onIslandEverywhere, onIslandHeight, onPage)
                CustomizationPage.ISLAND_STYLE -> IslandStyleSection(IslandThemeController.current)
                CustomizationPage.KEYBOARD -> if (extras != null) ExtrasSettingsPage(extras, apps, ExtrasSection.KEYBOARD)
                CustomizationPage.PRIVACY -> if (extras != null) ExtrasSettingsPage(extras, apps, ExtrasSection.PRIVACY)
                CustomizationPage.DEBUG -> IslandDebugSettings()
                CustomizationPage.STATUS_GRID -> StatusBarCalibrationSettings()
                CustomizationPage.FEED -> FeedSettings(feed, onFeedRefresh, onAddFeed, onRemoveFeed, onSourceEnabled, onImportOpml, onKeepPerFeed)
                CustomizationPage.BACKUP -> {
                    SettingsGroup(header = "Backup", footer = "Saves Home, folders, widgets and your Uno settings to a file. Restore shows a review before anything changes.") {
                        row { ActionRow("Save Backup…", "layout-export", onClick = onExportLayout) }
                        row { ActionRow("Restore Backup…", "layout-import", onClick = onImportLayout) }
                    }
                    SettingsGroup(header = "Updates") { row { Column(Modifier.padding(vertical = Space.M.dp), verticalArrangement = Arrangement.spacedBy(Space.S.dp)) {
                        UpdatesPanel(updates, onCheckUpdates, onInstallRelease, onAutoUpdate) } } }
                    // Uno Lab cannot reach the network, so its updates are fetched here; only while it is installed.
                    if (labUpdates.installed.isNotBlank()) SettingsGroup(header = "Uno Lab Updates") { row { Column(Modifier.padding(vertical = Space.M.dp), verticalArrangement = Arrangement.spacedBy(Space.S.dp)) {
                        LabUpdatesPanel(labUpdates, onCheckLabUpdates, onInstallLabRelease) } } }
                    LauncherHelp(isDefaultHome = isDefaultHome, onHomeSettings = onMakeDefault, onAddWidget = { onAddWidget(homePage) }, onShadeSetup = onShadeSetup)
                }
            }
        }
        }
    }
}

/** An icon style's name, as the settings show it. Every hyper glass look is "Hyper Glass" in the style menu; [hyperLookName] tells them apart. */
internal fun iconStyleName(style: IconStyle): String = when (style) {
    IconStyle.ORIGINAL -> "Original"; IconStyle.THEMED -> "Themed"; IconStyle.TINTED -> "Tinted"; IconStyle.DARK -> "Dark"; IconStyle.AUTOMATIC -> "Auto"
    else -> "Hyper Glass"
}

/** A hyper glass look's name: the picture, then what it is on. */
internal fun hyperLookName(style: IconStyle): String = when (style) {
    IconStyle.HYPER_LIGHT -> "Black on White"; IconStyle.HYPER_ACCENT -> "White on Accent"; IconStyle.HYPER_COLOR -> "App Colors on Black"
    IconStyle.HYPER_CLEAR -> "White on Clear"; IconStyle.HYPER_CLEAR_COLOR -> "App Colors on Clear"; IconStyle.HYPER_LIGHT_COLOR -> "App Colors on White"
    else -> "White on Black"
}

/** The two icon menus: styles (the hyper glass looks as one entry), and the looks. Pure, so it is unit-tested. */
internal object IconStyleMenu {
    val styles = listOf(IconStyle.ORIGINAL, IconStyle.THEMED, IconStyle.TINTED, IconStyle.DARK, IconStyle.AUTOMATIC, IconStyle.HYPER)
    /** The app's own colours first: they are what is most often looked for. */
    val looks = listOf(IconStyle.HYPER_COLOR, IconStyle.HYPER_LIGHT_COLOR, IconStyle.HYPER_CLEAR_COLOR, IconStyle.HYPER_CLEAR, IconStyle.HYPER, IconStyle.HYPER_LIGHT,
        IconStyle.HYPER_ACCENT)
    /** Which entry of [styles] stands for [style]. */
    fun styleOf(style: IconStyle): IconStyle = if (style.hyper) IconStyle.HYPER else style
    /** What choosing [picked] from the style menu sets: Hyper Glass keeps the look already [current], and otherwise starts in app colours. */
    fun chosen(picked: IconStyle, current: IconStyle): IconStyle = when {
        picked != IconStyle.HYPER -> picked
        current.hyper -> current
        else -> IconStyle.HYPER_COLOR
    }
}

/** The first page: search, then the pages in iOS's grouped rows, each with its coloured icon tile. */
@Composable
private fun OverviewPage(state: LauncherState, model: LauncherModel, isDefaultHome: Boolean, onMakeDefault: () -> Unit,
    onPage: (CustomizationPage) -> Unit, onClose: () -> Unit) {
    // Search every setting by name, and go straight to its page.
    var settingsQuery by rememberSaveable { mutableStateOf("") }
    GlassTextField(settingsQuery, { settingsQuery = it }, Modifier.fillMaxWidth(), placeholder = stringResource(com.jake.duolauncher.R.string.search_settings),
        singleLine = true, minHeight = 40.dp, tag = "settings-search")
    val found = SettingsSearch.search(settingsQuery)
    if (settingsQuery.isNotBlank()) {
        SettingsGroup(footer = if (found.isEmpty()) stringResource(com.jake.duolauncher.R.string.no_settings_match) else null) {
            found.take(12).forEach { e -> row { NavRow(e.title, "settings-result", value = SettingsSearch.pageName(e.page)) { settingsQuery = ""; onPage(e.page) } } }
        }
        return
    }
    if (!isDefaultHome || state.canUndoEdit) SettingsGroup {
        if (!isDefaultHome) row { ActionRow(stringResource(com.jake.duolauncher.R.string.set_as_home_app), "default-home-settings", onClick = onMakeDefault) }
        if (state.canUndoEdit) row { ActionRow(stringResource(com.jake.duolauncher.R.string.undo_last_layout_change), "undo-layout") { model.undoEdit(); onClose() } }
    }
    SettingsGroup {
        row { NavRow("Appearance", "customization-wallpaper", icon = Icons.Rounded.Wallpaper, iconTint = Color(0xFF0A84FF), order = 0) { onPage(CustomizationPage.APPEARANCE) } }
        row { NavRow("Home Screen", "customization-home", icon = Icons.Rounded.GridView, iconTint = Color(0xFF5E5CE6), order = 1) { onPage(CustomizationPage.HOME) } }
        row { NavRow("Island", "customization-island", icon = IslandPillIcon, iconTint = Color(0xFF1C1C1E), order = 2) { onPage(CustomizationPage.ISLAND) } }
    }
    // How it looks (above); what you do with it; what it may see and how it answers a touch; and the rest.
    SettingsGroup {
        row { NavRow("Search", "customization-search", icon = Icons.Rounded.Search, iconTint = Color(0xFF8E8E93), order = 3) { onPage(CustomizationPage.SEARCH) } }
        row { NavRow("Assistant", "customization-assistant", icon = Icons.Rounded.AutoAwesome, iconTint = Color(0xFFBF5AF2), order = 4) { onPage(CustomizationPage.ASSISTANT) } }
        row { NavRow("Keyboard", "customization-keyboard", icon = Icons.Rounded.Keyboard, iconTint = Color(0xFF8E8E93), order = 5) { onPage(CustomizationPage.KEYBOARD) } }
        row { NavRow("My Feed", "customization-feed", icon = Icons.Rounded.RssFeed, iconTint = IosOrange, order = 6) { onPage(CustomizationPage.FEED) } }
    }
    SettingsGroup {
        row { NavRow("Notifications & Focus", "customization-privacy", icon = Icons.Rounded.Notifications, iconTint = Color(0xFFFF3B30), order = 7) { onPage(CustomizationPage.PRIVACY) } }
        row { NavRow("Privacy", "customization-privacy-data", icon = Icons.Rounded.Lock, iconTint = Color(0xFF0A84FF), order = 8) { onPage(CustomizationPage.PRIVACY_DATA) } }
        row { NavRow("Gestures", "customization-gestures", icon = Icons.Rounded.Gesture, iconTint = Color(0xFF8E8E93), order = 9) { onPage(CustomizationPage.GESTURES) } }
    }
    val debuggable = androidx.compose.ui.platform.LocalContext.current.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
    SettingsGroup {
        row { NavRow("General", "customization-backup", icon = Icons.Rounded.Settings, iconTint = Color(0xFF8E8E93), order = 10) { onPage(CustomizationPage.BACKUP) } }
        // Only a debug build has the island debug page; a release build neither shows it nor reads anything it saved.
        if (debuggable) row { NavRow("Island Debug", "customization-debug", icon = Icons.Rounded.BugReport, iconTint = Color(0xFF30D158), order = 11) { onPage(CustomizationPage.DEBUG) } }
    }
    if (isDefaultHome) SettingsGroup { row { ActionRow(stringResource(com.jake.duolauncher.R.string.change_home_app), "default-home-settings", onClick = onMakeDefault) } }
}

/** Glass, accent and depth: Appearance's groups below the wallpaper and light and dark. */
@Composable
private fun GlassGroups(appearance: AppearanceState, onGlass: (GlassChoice) -> Unit, onEdgeHighlight: (Boolean) -> Unit, onAesthetic: (com.jake.duolauncher.appearance.Aesthetic) -> Unit, onTiltHighlight: (Boolean) -> Unit,
    onWallpaperColor: (Boolean) -> Unit, onWallpaperDepth: (Boolean) -> Unit, onWidgetStyle: (WidgetStyle) -> Unit) {
    val samples = GlassRim.samples.intValue
    val context = androidx.compose.ui.platform.LocalContext.current
    // Read when the page opens and when the switch changes; reopening the page after allowing Sensors clears the note.
    val sensorsAllowed = remember(appearance.tiltHighlight) { GrapheneSensors.allowed(context) }
    val look = appearance.aesthetic
    val hyperOffered = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
    SettingsGroup(header = "Look", footer = buildString {
        append("One look for the whole launcher: panels, folders, menus, the dock, widgets and icons. ")
        append(when (look) {
            com.jake.duolauncher.appearance.Aesthetic.STANDARD -> "Standard is Android's: panels and menus are plain cards, Home's dock and search pill are clear glass over the wallpaper, widgets are cards and icons are the apps' own."
            com.jake.duolauncher.appearance.Aesthetic.FROSTED -> "Frosted Glass is iOS's: every panel, the dock and the widgets are the wallpaper softly blurred under a light tint."
            com.jake.duolauncher.appearance.Aesthetic.HYPER -> "Hyper Glass is Uno's own: nearly clear panes with grain and a little split colour toward their edges, hyper glass widgets, and icons inside crystal glass." +
                if (hyperOffered) "" else " It needs Android 13, so here it is drawn as frosted glass."
        })
        append(" A widget or icon style you choose yourself is kept.")
        append(" Reduce Transparency draws every panel as a plain card and the glass without blur, which is lighter work for the phone.")
        if (appearance.liquidGlass) append(" Edge Highlight is the light along the edge of every glass surface.")
        if (appearance.liquidGlass && appearance.edgeHighlight) append(" Tilt Highlight moves it as you tilt the phone.")
        if (appearance.liquidGlass && appearance.edgeHighlight && appearance.tiltHighlight) when {
            // GrapheneOS answers a denied app with readings that never change, not an error, so the grant itself is the reliable sign.
            sensorsAllowed == false -> append(" Sensors is off for Uno Launcher, so the highlight stays still. Allow it in App info › Permissions.")
            samples == 0 -> append(" No motion readings yet.")
        }
    }) {
        row { SegmentRow(com.jake.duolauncher.appearance.Aesthetic.entries.toList(), look,
            { when (it) { com.jake.duolauncher.appearance.Aesthetic.STANDARD -> "Standard"; com.jake.duolauncher.appearance.Aesthetic.FROSTED -> "Frosted"; else -> "Hyper" } },
            { "look-${it.name.lowercase()}" }, onAesthetic) }
        row { SettingsSwitch("Reduce Transparency", !appearance.liquidGlass,
            { reduce -> onGlass(if (reduce) GlassChoice.OFF else if (look == com.jake.duolauncher.appearance.Aesthetic.FROSTED) GlassChoice.FROSTED else GlassChoice.CLEAR) },
            "reduce-transparency-switch") }
        if (appearance.liquidGlass) row { SettingsSwitch("Edge Highlight", appearance.edgeHighlight, onEdgeHighlight, "edge-highlight-switch") }
        if (appearance.liquidGlass && appearance.edgeHighlight) row { SettingsSwitch("Tilt Highlight", appearance.tiltHighlight, onTiltHighlight, "tilt-highlight-switch") }
    }
    SettingsGroup(header = "Widget Tiles", footer = "What Home's widgets sit on. Each look sets its own (Card for Standard, Frosted for Frosted Glass, Hyper for Hyper Glass); choose another here to mix. Card keeps swiping between pages smoothest; Glass bends the wallpaper behind each widget. Each widget can still choose its own in Customize.") {
        row { SegmentRow(WidgetStyleRules.defaults.filter { it != WidgetStyle.HYPER || android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU },
            // "Hyper Glass" does not fit a third of the row; the footer names it in full.
            appearance.widgetStyle, { if (it == WidgetStyle.HYPER) "Hyper" else WidgetStyleRules.label(it) },
            { "widget-style-${it.name.lowercase()}" }, onWidgetStyle) }
    }
    val fontContext = androidx.compose.ui.platform.LocalContext.current
    SettingsGroup(header = "Style", footer = "How far Uno leans from iOS toward Pixel. Calm is the plain iOS look. Balanced adds bold titles, Material shapes and tonal colour where something is selected or on. Expressive adds big display numbers in widgets and controls that change shape. Glass stays glass at every level. The island keeps its own switch for its playful touches, in Island › Style.") {
        row { DropdownRow("Style", com.jake.duolauncher.appearance.Personality.values().toList(), com.jake.duolauncher.appearance.UnoPersonality.level, { it.label },
            "personality", optionTag = { "personality-${it.name.lowercase()}" }) { com.jake.duolauncher.appearance.UnoPersonality.set(fontContext, it) } }
    }
    SettingsGroup(header = "Font", footer = "System sets Uno's text in your phone's own font (Roboto on GrapheneOS) instead of Inter. Big display type, like the island's headline font, is chosen on its own.") {
        row { SegmentRow(listOf(false, true), com.jake.duolauncher.appearance.UnoFonts.system, { if (it) "System" else "Inter" },
            { if (it) "font-system" else "font-inter" }) { com.jake.duolauncher.appearance.UnoFonts.setSystem(fontContext, it) } }
    }
    SettingsGroup(header = "Accent", footer = "The colour of switches, sliders, check marks and highlights. From Wallpaper picks one colour from your background and keeps text readable.") {
        row { SegmentRow(listOf(false, true), appearance.wallpaperColor, { if (it) "From Wallpaper" else "Uno Orange" },
            { if (it) "accent-wallpaper" else "accent-orange" }, onWallpaperColor) }
    }
    SettingsGroup(footer = "The wallpaper drifts a little against the pages as you swipe. It stays still when Android's animations are off.") {
        row { SettingsSwitch("Wallpaper Depth", appearance.wallpaperDepth, onWallpaperDepth, "wallpaper-depth-switch") }
    }
}

/** The island's page: on and where, a way to line it up, what it shows, notifications, and its style a page further in. */
@Composable
private fun IslandPage(appearance: AppearanceState, extras: ExtrasActions?, apps: List<AppEntry>, islandEverywhere: Boolean,
    onIsland: (Boolean) -> Unit, onIslandEverywhere: (Boolean) -> Unit, onIslandHeight: (Float) -> Unit, onPage: (CustomizationPage) -> Unit) {
    val greyOverlay = islandEverywhere && !SystemShadeAccessibilityService.isConnected()
    val islandPreview = com.jake.duolauncher.island.LocalIslandPreview.current
    SettingsGroup(footer = buildString {
        append("A capsule at the camera that shows the time, music, timers and what apps are doing, and opens with a tap.")
        append(" Over Other Apps keeps it there in every app.")
        append(" With Pill at Rest off, it is only the camera until it has something to show, and grows out of it.")
        if (greyOverlay) append(" Without Uno's accessibility service Android draws it slightly see-through over apps, so it looks grey; turn the service on for a solid island that also covers the status bar.")
        else append(" With Uno's accessibility service on, the Home island stays still at the camera while Android animates the launcher.")
    }) {
        row { SettingsSwitch("Island", appearance.island, onIsland, "island-switch") }
        row { SettingsSwitch("Over Other Apps", islandEverywhere, onIslandEverywhere, "island-everywhere-switch") }
        // The island's height at rest: from the camera's own height to the most the screen allows. The preview above shows it as it moves.
        if (appearance.island) row { CustomizationSlider("Height", if (appearance.islandHeight < .01f) "Camera" else "${(appearance.islandHeight * 100).toInt()}%",
            appearance.islandHeight, 0f..1f, tag = "island-height-slider", onChange = onIslandHeight) }
        // Off, the island is only the camera until it has something to show (music, a timer, a call, a notification) and grows out of it.
        if (appearance.island && extras != null) row { SettingsSwitch("Pill at Rest", !extras.store.state.islandCameraOnly,
            { extras.store.setIslandCameraOnly(!it); islandPreview?.show(com.jake.duolauncher.island.PreviewScene.IDLE) }, "island-pill-switch") }
        if (appearance.island) row { NavRow("Line Up with Status Bar", "customization-status-grid") { onPage(CustomizationPage.STATUS_GRID) } }
        if (appearance.island) row { NavRow("Style", "customization-island-style", value = IslandThemes.active.name) { onPage(CustomizationPage.ISLAND_STYLE) } }
    }
    // The rest of the island's settings, by subject: one long page of fifteen groups was hard to find anything on.
    if (appearance.island && extras != null) SettingsGroup(footer = "What It Shows: live updates, scores, navigation, calls, paused media and the timer. Notifications: the cards that drop down, a switch for each app, and when the island steps aside. Widget: a widget inside the island.") {
        row { NavRow("What It Shows", "customization-island-shows") { onPage(CustomizationPage.ISLAND_SHOWS) } }
        row { NavRow("Notifications", "customization-island-notifications", value = if (extras.store.state.notificationPeek) "On" else "Off") { onPage(CustomizationPage.ISLAND_NOTIFICATIONS) } }
        row { NavRow("Widget", "customization-island-extras") { onPage(CustomizationPage.ISLAND_EXTRAS) } }
    }
    if (extras != null) IslandSettingsGroups(extras, apps, IslandPart.MAIN)
}

@Composable
private fun LauncherHelp(
    isDefaultHome: Boolean,
    onHomeSettings: () -> Unit,
    onAddWidget: () -> Unit,
    onShadeSetup: () -> Unit,
) {
    SettingsGroup(header = "Help", footer = "Swipe up anywhere on Home to open these settings, or long-press empty space. If a page is full, long-press the slim area at its left edge.") {
        row { HelpSection(Icons.Rounded.Home, "Home app",
            if (isDefaultHome) "Uno Launcher is your Home app. You can switch launchers in Android’s Home settings."
            else "Choose Uno Launcher in Android’s Home settings to use it when you press Home.") }
        row { ActionRow(if (isDefaultHome) "Change Home App" else "Set Uno Launcher as Home", "help-home-settings", onClick = onHomeSettings) }
        row { HelpSection(Icons.Rounded.Widgets, "Widgets", "Add Android widgets to empty Home cells. Hold a widget to move or remove it.") }
        row { ActionRow("Add Widget to This Page", "help-add-widget", onClick = onAddWidget) }
        row { HelpSection(Icons.Rounded.SwipeDown, "Notifications and Quick Settings",
            "Optional. Swiping down on Home can open the system panels, but Android only allows that through an accessibility service you turn on yourself. It can’t read your screen or see other apps, and you can turn it off any time in Settings › Accessibility. If you decline, swiping down on Home just does nothing.") }
        row { ActionRow("Set Up Shade Gestures", "help-shade-setup", onClick = onShadeSetup) }
        row { HelpSection(Icons.Rounded.Explore, "My Feed",
            "Swipe right from the first Home page for your own news: the feeds you add under My Feed in Settings, and nothing else. Uno Launcher fetches only those, and only when you open the page or refresh it.") }
    }
}

@Composable
private fun HelpSection(icon: ImageVector, title: String, detail: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = Space.M.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, null, Modifier.padding(top = 2.dp).size(22.dp), tint = SettingsAccent)
        Spacer(Modifier.width(Space.M.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = UnoType.body.copy(fontWeight = FontWeight.SemiBold))
            Text(detail, style = UnoType.footnote, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * A small Home screen: the background (the photo being previewed, or [builtin] when a built-in scene is being looked at, otherwise the current
 * background) under the person's own icons and dock. [aspect] is width over height; the photo editor passes the phone's own, so the preview is
 * cropped exactly as the screen will be. [modifier] goes on the picture, for the editor's drag and pinch.
 */
@Composable private fun MiniHomePreview(stagedBitmap: android.graphics.Bitmap?, state: LauncherState,
    previewHeight: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier, builtin: BuiltinBackground? = null, dark: Boolean = false,
    aspect: Float = .632f) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val backgroundRevision = LauncherBackgroundCache.revision.intValue
    val committedBitmap = remember(backgroundRevision) { cachedLauncherBackground(context) }
    val bitmap = stagedBitmap ?: committedBitmap.takeIf { builtin == null }
    val apps = remember(state.apps) { state.apps.associateBy { it.id } }
    val homeIcons = state.homeSlots.mapNotNull { id -> id?.let(apps::get) }.take(8)
    val dockIcons = state.dock.mapNotNull { id -> id?.let(apps::get) }.take(5)
    val scale = previewHeight.value * aspect / 250f
    fun unit(value: Float) = (value * scale).dp
    val homePreviewLabel = androidx.compose.ui.res.stringResource(com.jake.duolauncher.R.string.home_preview_label)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.height(previewHeight).width(previewHeight * aspect).clip(ContinuousShape(unit(24f)))
            .testTag("customization-home-preview")
            .semantics { contentDescription = homePreviewLabel }.then(modifier)) {
            if (builtin != null) BuiltinPreview(builtin, dark) else DuneWallpaper()
            bitmap?.let { Image(it.asImageBitmap(), null, Modifier.matchParentSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop) }
            Column(Modifier.fillMaxSize().padding(start = unit(16f), top = unit(18f), end = unit(54f)),
                verticalArrangement = Arrangement.spacedBy(unit(10f))) {
                Box(Modifier.fillMaxWidth().height(unit(42f)).background(MaterialTheme.colorScheme.surface.copy(alpha = .38f), ContinuousShape(unit(12f))))
                homeIcons.chunked(4).forEach { row -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    row.forEach { app -> Image(app.image, null, Modifier.size(unit(24f)).clip(Corner.icon)) }
                } }
            }
            Column(Modifier.align(Alignment.CenterEnd).padding(end = unit(10f)).width(unit(36f))
                .background(MaterialTheme.colorScheme.surface.copy(alpha = .42f), ContinuousShape(unit(18f)))
                .padding(vertical = unit(8f)), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(unit(8f))) {
                dockIcons.forEach { app -> Image(app.image, null, Modifier.size(unit(22f)).clip(Corner.icon)) }
            }
        }
    }
}

/**
 * Appearance's wallpaper groups: a phone-shaped preview of Home (tap it to edit the photo), then choosing a photo or a built-in scene, and
 * Android's own wallpaper. Choosing either opens the full-screen editor ([WallpaperEditor]); nothing changes until Done there.
 */
@Composable private fun WallpaperGroups(backgrounds: LauncherBackgroundController, state: LauncherState, dark: Boolean, onWallpaperPreview: () -> Unit,
    onChange: () -> Unit) {
    MiniHomePreview(null, state, 264.dp, dark = dark, modifier = Modifier.clickable(enabled = backgrounds.photoSelected && !backgrounds.loading,
        role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "Edit photo", onClick = backgrounds::adjustCurrent))
    if (backgrounds.loading && !backgrounds.previewPending) LinearProgressIndicator(Modifier.fillMaxWidth().testTag("background-loading"), color = SettingsAccent)
    (backgrounds.errorMessage ?: backgrounds.successMessage)?.takeIf { !backgrounds.previewPending }?.let { message ->
        GlassButton(onClick = backgrounds::clearMessage, modifier = Modifier.fillMaxWidth().testTag("background-message")) { Text(message) }
    }
    // As on a Galaxy: what you have now, one button to change it, and the picking on a page of its own.
    Text(when { !backgrounds.photoSelected -> backgrounds.builtin.label; backgrounds.systemSync -> "Home and lock screen"; else -> "Home screen" },
        Modifier.fillMaxWidth().testTag("wallpaper-current"), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        style = UnoType.footnote, color = MaterialTheme.colorScheme.onSurfaceVariant)
    GlassButton("Change Wallpaper", onChange, Modifier.fillMaxWidth(), prominent = true, tag = "wallpaper-change")
    if (backgrounds.photoSelected) SettingsGroup(footer = "Edit reframes the picture and changes its style, blur and brightness. Remove goes back to ${backgrounds.builtin.label}.") {
        row { ActionRow("Edit Wallpaper", "background-adjust", enabled = !backgrounds.loading, onClick = backgrounds::adjustCurrent) }
        row { ActionRow("Remove Wallpaper", "background-reset", destructive = true, onClick = backgrounds::reset) }
    }
    SettingsGroup(footer = "Lock Screen Too also sets the phone's own Home and lock screen to the picture you choose here, replacing what is there. Nothing leaves the phone.") {
        row { SettingsSwitch("Lock Screen Too", backgrounds.systemSync, backgrounds::chooseSystemSync, "system-wallpaper-sync-switch") }
        row { ActionRow("Open Android Wallpaper", "wallpaper-preview", onClick = onWallpaperPreview) }
    }
}

/**
 * Folders of wallpapers the person added with Android's folder picker ([WallpaperFolders]): each folder's pictures, three to a row like the
 * built-in scenes, then Add Folder. Tapping a picture opens it in the wallpaper editor, as a photo from the picker does. Uno reads only these
 * folders, and gives a folder's access back when it is removed.
 */
@Composable internal fun WallpaperFolderGroups(backgrounds: LauncherBackgroundController) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var revision by remember { mutableIntStateOf(0) }
    val folders by produceState(emptyList<Pair<WallpaperFolder, List<WallpaperImage>>>(), revision) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            WallpaperFolders.folders(context).map { it to WallpaperFolders.images(context, it.tree) }
        }
    }
    var refused by remember { mutableStateOf(false) }
    val pickFolder = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) { refused = !WallpaperFolders.add(context, tree); revision++ }
    }
    folders.forEach { (folder, images) ->
        SettingsGroup(header = folder.name, footer = if (images.isEmpty()) "No pictures directly in this folder."
            else if (images.size >= WallpaperFolders.MAX_IMAGES) "The first ${WallpaperFolders.MAX_IMAGES} pictures, by name." else null) {
            if (images.isNotEmpty()) row { Box(Modifier.padding(vertical = Space.M.dp)) {
                WallpaperFolderPictures(images, enabled = !backgrounds.loading, onSelect = { backgrounds.choosePicture(it.uri) })
            } }
            row { ActionRow("Remove Folder", "wallpaper-folder-remove", destructive = true, onClick = {
                WallpaperFolders.remove(context, folder.tree); revision++
            }) }
        }
    }
    SettingsGroup(header = if (folders.isEmpty()) "Folders" else null,
        footer = if (refused) "Android didn't allow Uno to keep reading that folder. Try another one."
            else "Add folders of wallpapers from your phone or a memory card. Uno reads only the folders you add, and only to show their pictures here; removing a folder gives the access back.") {
        row { ActionRow("Add Folder", "wallpaper-folder-add", onClick = {
            refused = false
            runCatching { pickFolder.launch(null) }.onFailure { refused = true }
        }) }
    }
}

/** A folder's pictures, three to a row, each its own thumbnail loaded off the main thread. */
@Composable private fun WallpaperFolderPictures(images: List<WallpaperImage>, enabled: Boolean, onSelect: (WallpaperImage) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        images.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { image ->
                    val thumbnail by produceState<android.graphics.Bitmap?>(null, image.uri) {
                        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            with(density) { WallpaperFolders.thumbnail(context, image.uri, 112.dp.roundToPx(), 200.dp.roundToPx()) }
                        }
                    }
                    Surface(onClick = { onSelect(image) }, enabled = enabled,
                        modifier = Modifier.weight(1f).height(160.dp).testTag("wallpaper-folder-picture").semantics { contentDescription = image.name },
                        shape = Corner.medium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .08f)) {
                        Box(Modifier.padding(6.dp).fillMaxSize().clip(Corner.inside(Corner.MEDIUM_DP.dp, 6.dp))) {
                            thumbnail?.let { Image(it.asImageBitmap(), null, Modifier.matchParentSize(),
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop) }
                        }
                    }
                }
                // Keep the last row's tiles the width of the others.
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** The built-in scenes, three to a row; [selected] (null while a photo is the background) is ringed in the accent. Tiles nest concentrically:
 *  a small-cornered tile, and the scene inside it inset 6 dp with its radius 6 dp less. */
@Composable internal fun BuiltInBackgroundPicker(selected: BuiltinBackground?, onSelect: (BuiltinBackground) -> Unit, dark: Boolean) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Three to a row, each tall enough to show the scene itself.
        BuiltinBackground.entries.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { builtin ->
                    val active = builtin == selected
                    // The chosen wallpaper wears the launcher's one accent (it was Material's lavender container and a teal ring).
                    val accent = SettingsAccent
                    Surface(onClick = { onSelect(builtin) },
                        modifier = Modifier.weight(1f).heightIn(min = 148.dp).testTag("builtin-${builtin.name.lowercase()}"),
                        shape = Corner.medium,
                        color = if (active) accent.copy(alpha = .16f)
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = .08f),
                        border = if (active) BorderStroke(2.dp, accent) else null) {
                        Column(Modifier.padding(6.dp)) {
                            Box(Modifier.fillMaxWidth().height(112.dp).clip(Corner.inside(Corner.MEDIUM_DP.dp, 6.dp))) { BuiltinPreview(builtin, dark) }
                            // Two lines, so "Dune glass" and "Dune range" stay distinct at large text sizes.
                            Text(builtin.label, Modifier.fillMaxWidth().padding(top = 4.dp), maxLines = 2,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                // Keeps a short last row's cards the same width as the others.
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable private fun BuiltinPreview(builtin: BuiltinBackground, dark: Boolean, modifier: Modifier = Modifier) {
    // Fills the card: a Canvas with no size draws nothing, which left every thumbnail empty.
    Canvas(modifier.fillMaxSize()) { drawBuiltin(builtin, dark) }
}

/**
 * Home Screen: the layout (Uno's side dock, which suits foldables and wide screens, or the iPhone's), the pinned apps and labels, the side
 * dock's measurements when it is in use, and the widgets on this page.
 */
@Composable private fun HomeLayoutSettings(state: LauncherState, wide: Boolean, onWide: (Boolean) -> Unit,
    model: LauncherModel, homePage: Int, onEditPins: () -> Unit, onWidget: (Int) -> Unit,
    onAddWidget: (Int) -> Unit, onRemoveWidget: (Int) -> Unit, homeStyle: HomeStyle = HomeStyle.SIDE, onHomeStyle: (HomeStyle) -> Unit = {}) {
    val p = if (wide) state.expanded else state.compact
    val listContext = androidx.compose.ui.platform.LocalContext.current
    SettingsGroup(header = "Screen", footer = "A foldable has a layout for each screen. The inner screen always uses the side dock.") {
        row { SegmentRow(listOf(false, true), wide, { if (it) "Inner" else "Cover" }, { if (it) "home-screen-inner" else "home-screen-cover" }, onWide) }
    }
    // The phone screen's layout: Uno's side dock, or the iPhone's (see HomeStyle). The inner screen always has the side dock.
    if (!wide) SettingsGroup(header = "Layout", footer = if (homeStyle == HomeStyle.IOS)
            "iPhone: a strict iOS grid with Small, Medium and Large widgets, and the dock along the bottom with Search above it. The status bar shows instead of the status rail."
            else "Side Dock: four apps in a column on the right, under the status rail. Good on foldables and wide screens.") {
        row { SegmentRow(listOf(HomeStyle.SIDE, HomeStyle.IOS), homeStyle, { if (it == HomeStyle.IOS) "iPhone" else "Side Dock" },
            { if (it == HomeStyle.IOS) "home-layout-ios" else "home-layout-side" }, onHomeStyle) }
    }
    SettingsGroup {
        row { NavRow("Pinned Apps", "home-pinned-apps", onClick = onEditPins) }
        row { SettingsSwitch("Show App Names", state.labels, model::setLabels, "label-switch") }
        // Draws the icons smaller or larger inside the same grid: the rows, the widgets and the dock do not move.
        row { CustomizationSlider("Icon Size", "${(p.iconSize / 66f * 100f).toInt()}%", p.iconSize, 40f..ICON_SIZE_MAX, tag = "icon-size-slider") { model.setPreset(wide, p.copy(iconSize = it)) } }
    }
    // The iOS grid sets its own icon size, spacing and dock; these are for the side layout.
    if (homeStyle != HomeStyle.IOS || wide) SettingsGroup(header = "Side Dock") {
        row { CustomizationSlider("Row Spacing", "${p.rowGap.toInt()} dp", p.rowGap, 0f..28f) { model.setPreset(wide, p.copy(rowGap = it)) } }
        row { CustomizationSlider("Dock Width", "${p.dockWidth.toInt()} dp", p.dockWidth, 56f..84f) { model.setPreset(wide, p.copy(dockWidth = it)) } }
        row { SettingsSwitch("Align Dock with Rows", p.dockAlignToGrid, { model.setPreset(wide, p.copy(dockAlignToGrid = it)) }) }
        if (!p.dockAlignToGrid) row { CustomizationSlider("Dock Position", "${(p.dockPosition * 100).toInt()}%", p.dockPosition, .25f.. .75f) { model.setPreset(wide, p.copy(dockPosition = it)) } }
        row { ActionRow("Reset Layout", "home-reset-layout") { model.setPreset(wide, LayoutPreset()) } }
    }
    val habitContext = androidx.compose.ui.platform.LocalContext.current
    remember { HomeHabits.init(habitContext); true }
    val learned = remember(HomeHabits.revision, HomeHabits.learning) { HomeHabits.learned() }
    SettingsGroup(header = "Smarter Home", footer = "While this is on, Uno counts which apps you open from it in each hour of the day, and which widget of a " +
        "stack you turn to when. The Suggested apps widget then offers the apps you usually open about now, and a stack set to Smart Rotate (in its " +
        "options) turns itself to the widget you usually look at. The counts fade over a few weeks, stay on this phone, are in no backup, and are " +
        "gone when you forget them here. Hidden apps, and apps Focus is hiding, are never suggested.") {
        row { SettingsSwitch("Learn from How You Use Home", HomeHabits.learning, { HomeHabits.setLearning(habitContext, it) }, "home-learn-switch") }
        if (learned > 0) row { ActionRow("Forget What Home Has Learned", "home-learn-forget", destructive = true) { HomeHabits.forget() } }
    }
    val placements = state.widgetPlacements.filter { it.page == homePage || (wide && it.page == -1) }
    SettingsGroup(header = "Widgets · Page ${homePage + 1}") {
        placements.forEach { placement -> row {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                // The widget's own name first: two widgets on a row were both "2 × 2 · Row 1", with nothing to tell them apart.
                val widgetName = remember(placement.id) { WidgetNames.of(listContext, placement.id) }
                Column(Modifier.weight(1f)) {
                    Text(widgetName, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(if (placement.page == -1) "Wide-screen page" else "${placement.spanX} × ${placement.spanY} · Row ${placement.row + 1}",
                        style = UnoType.footnote, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                Text(stringResource(com.jake.duolauncher.R.string.replace), Modifier.heightIn(min = 44.dp).clip(Corner.small).clickable { onWidget(placement.slot) }.padding(8.dp).wrapContentHeight(),
                    color = SettingsAccentText)
                IconButton(onClick = { onRemoveWidget(placement.slot) }, modifier = Modifier.semantics { contentDescription = if (placement.page == -1) "Remove widget from Wide-screen page" else "Remove widget" }) {
                    Icon(Icons.Rounded.RemoveCircle, null, tint = Color(0xFFFF3B30)) }
            }
        } }
        row { ActionRow("Add Widget", "home-add-widget") { onAddWidget(homePage) } }
    }
}

@Composable internal fun SettingsSwitch(label: String, checked: Boolean, onChecked: (Boolean) -> Unit, tag: String? = null) {
    val glass = LocalPageGlass.current
    // The label and the switch are one control for a screen reader ("label, on, switch"), and the switch has a 48 dp touch target.
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        LiquidSwitchControl(checked, onChecked, glass, Modifier.then(if (tag != null) Modifier.testTag(tag) else Modifier))
    }
}

@Composable internal fun CustomizationSlider(label: String, valueLabel: String, value: Float,
    range: ClosedFloatingPointRange<Float>, tag: String? = null, onChange: (Float) -> Unit) {
    val glass = LocalPageGlass.current
    Column(Modifier.padding(top = Space.M.dp, bottom = Space.XS.dp).then(if (tag != null) Modifier.testTag(tag) else Modifier)) {
        Row { Text(label, Modifier.weight(1f)); Text(valueLabel, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        LiquidSliderControl(value, range, onChange, glass, Modifier.semantics { contentDescription = label })
    }
}


/** The Dynamic island's own shape (a capsule), for its row in settings: a plain circle said nothing about it. */
private val IslandPillIcon: ImageVector = ImageVector.Builder("IslandPill", 24.dp, 24.dp, 24f, 24f).path(fill = androidx.compose.ui.graphics.SolidColor(Color.Black)) {
    moveTo(8f, 8.5f); horizontalLineTo(16f)
    arcTo(3.5f, 3.5f, 0f, false, true, 16f, 15.5f)
    horizontalLineTo(8f)
    arcTo(3.5f, 3.5f, 0f, false, true, 8f, 8.5f)
    close()
}.build()
