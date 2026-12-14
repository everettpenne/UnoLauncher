package com.jake.duolauncher

import androidx.compose.ui.focus.onFocusChanged
import com.jake.duolauncher.island.PreviewScene

import androidx.compose.ui.res.stringResource
import com.jake.duolauncher.island.*
import com.jake.duolauncher.search.*
import com.jake.duolauncher.panel.*
import com.jake.duolauncher.appearance.*

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** Which part of the extras a Customize page shows (each is its own page, reached from the overview). */
/** [PRIVACY] is notifications and Focus; [SENSORS] the camera and microphone log; [ASSISTANT] everything about Qwen, apart from search's own. */
internal enum class ExtrasSection { KEYBOARD, GESTURES, ICONS, SEARCH, ASSISTANT, PRIVACY, SENSORS }

/** Which of the island's groups a page shows: what it shows, its notifications, its widget and apps, or the rest (its main page). */
internal enum class IslandPart { MAIN, SHOWS, NOTIFICATIONS, EXTRAS }

/** One of the extras pages of the Customize sheet, as grouped lists (see SettingsGroup): short names, the detail in each group's footer. */
@Composable
internal fun ExtrasSettingsPage(actions: ExtrasActions, apps: List<AppEntry>, section: ExtrasSection) {
    val store = actions.store
    val s = store.state
    when (section) {
        ExtrasSection.KEYBOARD -> KeyboardPage(store, s)
        ExtrasSection.GESTURES -> GesturesGroups(store, s, apps)
        ExtrasSection.ICONS -> IconGroups(store, s)
        ExtrasSection.SEARCH -> SearchGroups(actions, store, s)
        ExtrasSection.ASSISTANT -> AssistantGroups(actions, store, s)
        ExtrasSection.SENSORS -> SensorLogGroup(store, s)
        ExtrasSection.PRIVACY -> PrivacyGroups(actions, store, s, apps)
    }
}

@Composable
private fun GesturesGroups(store: ExtrasStore, s: ExtrasState, apps: List<AppEntry>) {
    SettingsGroup(header = stringResource(com.jake.duolauncher.R.string.pulling_down_on_home),
        footer = "Like iOS: from the top edge, notifications on the left and the control panel on the right; from lower down, search.") {
        row { DropdownRow("Pull Down", listOf(PullDown.SMART, PullDown.NOTIFICATIONS, PullDown.SEARCH), s.pullDown,
            { when (it) { PullDown.SMART -> "Like iOS"; PullDown.NOTIFICATIONS -> "Notifications on the Left"; else -> "Search on the Left" } }, "pull-down",
            optionTag = { when (it) { PullDown.SMART -> "pull-smart"; PullDown.NOTIFICATIONS -> "pull-notifications"; else -> "pull-search" } }, onSelect = store::setPullDown) }
    }
    SettingsGroup(header = "Right Side",
        footer = "Android Mode opens Android's own Quick Settings in place of Uno's control panel. It needs the optional shade accessibility service.") {
        row { SegmentRow(listOf(RightSwipe.PANEL, RightSwipe.SYSTEM), s.rightSwipe, { if (it == RightSwipe.SYSTEM) "Android Mode" else "Control Panel" },
            { if (it == RightSwipe.SYSTEM) "swipe-system" else "swipe-panel" }, store::setRightSwipe) }
    }
    SettingsGroup(footer = "Double-tap an empty spot on Home to lock the screen. Android allows this only through Uno's accessibility service, which you turn on yourself.") {
        row { SettingsSwitch("Double-Tap to Lock", s.doubleTapLock, store::setDoubleTapLock, "double-tap-lock-switch") }
    }
    SettingsGroup(header = stringResource(com.jake.duolauncher.R.string.feel_and_sound),
        footer = "Haptics tick on page changes, sliders and the control panel. Sounds are Android's own touch sounds and follow its volume and silent mode.") {
        row { SettingsSwitch("Haptics", s.haptics, store::setHaptics, "haptics-switch") }
        row { SettingsSwitch("Sounds", s.sounds, store::setSounds, "sounds-switch") }
    }
    SettingsGroup(header = stringResource(com.jake.duolauncher.R.string.control_panel_tiles), footer = "Switch a tile off to hide it; the arrows change the order.") {
        s.tileOrder.forEachIndexed { index, tile -> row {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tile.label, Modifier.weight(1f))
                IconButton(onClick = { store.moveTile(tile, -1) }, enabled = index > 0, modifier = Modifier.testTag("tile-up-${tile.name}")) {
                    Icon(Icons.Rounded.KeyboardArrowUp, "Move ${tile.label} up") }
                IconButton(onClick = { store.moveTile(tile, 1) }, enabled = index < s.tileOrder.lastIndex, modifier = Modifier.testTag("tile-down-${tile.name}")) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Move ${tile.label} down") }
                LiquidSwitchControl(tile !in s.hiddenTiles, { store.setTileHidden(tile, !it) }, LocalPageGlass.current,
                    Modifier.testTag("tile-switch-${tile.name}"))
            }
        } }
    }
    val shortcutsOpen = rememberChecklistOpen("shortcut")
    SettingsGroup(header = stringResource(com.jake.duolauncher.R.string.shortcuts_in_the_panel),
        footer = "Up to ${PanelLayout.MAX_SHORTCUTS} apps; choosing another replaces the oldest.") {
        appChecklist(shortcutsOpen, apps, s.shortcuts.toSet(), "shortcut") { store.toggleShortcut(it.id) }
    }
}

@Composable
private fun IconGroups(store: ExtrasStore, s: ExtrasState) {
    SettingsGroup(header = "App Icons", footer = "Icon Shape cuts every app's icon to a circle or one of Material's shapes, as on Pixel, or with Mixed gives each app its own; an icon pack's icons keep their own outlines. Themed uses each app's own one-colour icon where it has one. Tinted takes its colour from your wallpaper. Dark puts each app's colours on a near-black tile, and Auto does that while Uno is dark. Hyper Glass is an experiment: each app's picture, without its plate, inside glass whose edge bends it. Choose it, then Hyper Glass Look for the picture and the card: white or the app's own colours (a white logo takes back the colour of the plate it was on), on black, white, your accent, or clear glass, which has no card and on Home bends the wallpaper behind it. Icon Lighting gives original icons a soft lit edge, like iOS.") {
        // Two short menus, so every choice is seen without scrolling: the style, and for Hyper Glass its look.
        row { DropdownRow("Icon Style", IconStyleMenu.styles, IconStyleMenu.styleOf(s.iconStyle), { iconStyleName(it) },
            "icons-style", optionTag = { when (it) { IconStyle.ORIGINAL -> "icons-original"; IconStyle.THEMED -> "icons-themed"; IconStyle.TINTED -> "icons-tinted"; IconStyle.DARK -> "icons-dark"; IconStyle.AUTOMATIC -> "icons-auto"
                else -> "icons-hyper-glass" } },
            onSelect = { store.setIconStyle(IconStyleMenu.chosen(it, s.iconStyle)) }) }
        if (s.iconStyle.hyper) row { DropdownRow("Hyper Glass Look", IconStyleMenu.looks, s.iconStyle, { hyperLookName(it) },
            "icons-hyper-look", optionTag = { when (it) { IconStyle.HYPER_LIGHT -> "icons-hyper-light"; IconStyle.HYPER_ACCENT -> "icons-hyper-accent"; IconStyle.HYPER_COLOR -> "icons-hyper-color"
                IconStyle.HYPER_CLEAR -> "icons-hyper-clear"; IconStyle.HYPER_CLEAR_COLOR -> "icons-hyper-clear-color"
                IconStyle.HYPER_LIGHT_COLOR -> "icons-hyper-light-color"; else -> "icons-hyper" } },
            onSelect = store::setIconStyle) }
        row { DropdownRow("Icon Shape", AppIconShape.entries, s.iconShape, { it.label }, "icons-shape", optionTag = { "icons-shape-${it.name.lowercase()}" },
            onSelect = store::setIconShape) }
        row { SettingsSwitch("Icon Lighting", s.iconLighting, store::setIconLighting, "icons-lit") }
    }
    if (com.jake.duolauncher.appearance.IconAccentRules.applies(s.iconStyle) && s.iconPack.isEmpty()) IconAccentGroup(s.iconAccent, s.iconStyle, store::setIconAccent)
    IconPackSettings(s.iconPack, store::setIconPack)
}

@Composable
private fun SearchGroups(actions: ExtrasActions, store: ExtrasStore, s: ExtrasState) {
    val resolver = rememberHandoffResolver(s)
    SettingsGroup(footer = "When no app on the phone matches, search offers app stores and a web search.") {
        row { SettingsSwitch("App & Web Suggestions", s.handoff, store::setHandoff, "handoff-switch") }
    }
    if (s.handoff) {
        SettingsGroup(header = stringResource(com.jake.duolauncher.R.string.app_stores)) {
            HandoffLogic.KNOWN_STORES.forEach { storeInfo -> row {
                val present = resolver.isStoreInstalled(storeInfo)
                ToggleCheckRow(storeInfo.label, storeInfo.id in s.handoffStores, "handoff-store-${storeInfo.id}", enabled = present,
                    detail = if (present) null else stringResource(com.jake.duolauncher.R.string.not_installed)) { store.toggleHandoffStore(storeInfo.id) }
            } }
        }
        SettingsGroup(header = "Web Search", footer = "Automatic uses Vanadium if it is installed, otherwise any browser.") {
            val browsers = listOf<Pair<String?, String>>(null to "Automatic") + resolver.installedBrowsers().map { (pkg, label) -> pkg to label }
            row { DropdownRow("Browser", browsers, browsers.firstOrNull { it.first == s.webPackage }, { it.second }, "web-browser",
                optionTag = { it.first?.let { pkg -> "web-$pkg" } ?: "web-auto" }) { store.setWebPackage(it.first) } }
        }
    }
    SettingsGroup(footer = "The App Library also finds people. Asks for Android's contacts permission; names stay on the phone.") {
        row { SettingsSwitch("Contacts", s.contactSearch, { on ->
            if (on) { store.setContactSearch(true); if (!actions.hasContactsPermission()) actions.requestContacts() }
            else store.setContactSearch(false)
        }, "contact-search-switch") }
    }
}

/** The assistant's own page: switching Qwen on, what it may do, what is kept of it, and what it is told about the phone. */
@Composable
private fun AssistantGroups(actions: ExtrasActions, store: ExtrasStore, s: ExtrasState) {
    // Only when Uno Lab (signed with its own key) is installed: without it there is nothing to switch on.
    val context = androidx.compose.ui.platform.LocalContext.current
    val labPresent = remember { com.jake.duolauncher.search.LocalAssistant.isAvailable(context) }
    if (!labPresent) SettingsGroup(footer = "The assistant is Qwen, a model that runs on this phone inside Uno Lab, a separate app. Uno Lab is not installed, so there is nothing to switch on here yet.") {}
    if (labPresent) SettingsGroup(footer = "Adds an Ask Qwen row to search for questions nothing else answers. Only when you tap it, the words you typed go to Uno Lab, which answers on this phone with no network (or to a remote model of your own, only if you set one up below). A suggested action runs only when you tap it.") {
        row { SettingsSwitch("Local assistant (Uno Lab)", s.localAssistant, store::setLocalAssistant, "local-assistant-switch") }
    }
    if (labPresent && s.localAssistant) SettingsGroup(footer = "When you ask for something to be done (a timer, a note, opening an app), Qwen does it and says what it did, with Undo where it can be taken back. Anything that leaves the phone, such as a reply to a message, shows exactly what will be sent and waits for your tap. Needs Uno Lab 0.3.9 or later.") {
        row { SettingsSwitch("Let Qwen do tasks", s.agentTasks, store::setAgentTasks, "agent-tasks-switch") }
        if (s.agentTasks) row { SettingsSwitch("Ask before every action", s.agentAskFirst, store::setAgentAskFirst, "agent-ask-first-switch") }
    }
    if (labPresent && s.localAssistant) {
        com.jake.duolauncher.search.ChatStore.load(context)
        val kept = com.jake.duolauncher.search.ChatLog.listed(com.jake.duolauncher.search.ChatStore.chats).size
        SettingsGroup(footer = "What you ask and what Qwen answers or does is kept on this phone, so a conversation can be read back and carried on: pull down under an answer in search. It is never backed up. The conversation you are in goes with your next message to the model that answers it: the last three exchanges to Uno Lab on this phone, or, if you set up a remote model, its last half hour including what was done; nothing else of it is sent anywhere. Delete one conversation there, or all of them here. The assistant log below, if you keep one, is separate and has its own delete.") {
            row { ValueRow("Conversations kept", kept.toString(), "chat-count") }
            row { ActionRow("Delete all conversations", "chat-delete-all", enabled = kept > 0, destructive = true) { com.jake.duolauncher.search.ChatStore.deleteAll(context) } }
        }
    }
    if (labPresent && s.localAssistant) RemoteModelGroup()
    if (labPresent && s.localAssistant) MemoriesGroup()
    if (labPresent && s.localAssistant) AssistantLogGroup()
    if (labPresent && s.localAssistant) AssistantContextGroups(actions, store, s)
}

/**
 * The assistant log (search.AssistantLog): its switch, how much it holds, saving it to a file, and deleting it. Off until switched on.
 */
@Composable
private fun AssistantLogGroup() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val log = com.jake.duolauncher.search.AssistantLog
    LaunchedEffect(Unit) { log.load(context) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var saved by remember { mutableStateOf<String?>(null) }
    val save = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/x-ndjson")) { uri ->
        if (uri != null) scope.launch(kotlinx.coroutines.Dispatchers.Main) {
            val text = log.exported(context)
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } }.isSuccess
            }
            saved = if (ok) "Saved" else "Couldn't save"
        }
    }
    var armed by remember { mutableStateOf(false) }
    val count = log.entries.size
    val rated = log.entries.count { it.rating != 0 }
    SettingsGroup(header = "Assistant log", footer = "For improving the assistant. While this is on, every response is written down whole: what you said, " +
        "the facts from this phone that went with it, exactly what Qwen wrote, each tool it used with what it did, and how it ended. A thumbs-up " +
        "and thumbs-down appear under each response in search and in the conversation: up for one that did the right or helpful thing, down for " +
        "one that was not what you meant. The log stays in the launcher's private storage, is in no backup, and leaves the phone only when you " +
        "save it to a file here. It is separate from your conversations: deleting those does not delete it. The newest " +
        "${com.jake.duolauncher.search.AssistantLogRules.MAX_ENTRIES} responses are kept.") {
        row { SettingsSwitch("Keep an assistant log", log.on, { log.setOn(context, it); armed = false }, "assistant-log-switch") }
        if (log.on || count > 0) {
            row { ValueRow("Responses logged", if (rated > 0) "$count · $rated rated" else count.toString(), "assistant-log-count") }
            row { ActionRow(saved?.let { "Save log to a file · $it" } ?: "Save log to a file", "assistant-log-export", enabled = count > 0) {
                saved = null
                save.launch("uno-assistant-log-${java.time.LocalDate.now()}.jsonl")
            } }
            row { ActionRow(if (armed) "Delete $count logged responses?" else "Delete log", "assistant-log-delete", enabled = count > 0, destructive = true) {
                if (armed) { log.deleteAll(context); armed = false; saved = null } else armed = true
            } }
        }
    }
}

/**
 * What Qwen can see: every kind of fact the phone can give the assistant with a question, each with its own switch, all on by default. Only
 * the ones a question points at are sent, with that question, to Uno Lab on the phone; nothing is kept. Sources that need access Android has
 * not given yet say so, and ask when tapped.
 */
@Composable
private fun AssistantContextGroups(actions: ExtrasActions, store: ExtrasStore, s: ExtrasState) {
    var expanded by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val sources = com.jake.duolauncher.search.context.PhoneContext.sources
    SettingsGroup(footer = "With each question, Uno sends Qwen the facts it points at, read from this phone at that moment: the date and time " +
        "always, and, for example, your battery or calendar only for a question about them. They go to Uno Lab, on this phone (or to your remote model, if you have set one up), for that question only, and are " +
        "never stored or sent over the network. Messages, headlines, the clipboard and — when Uno Lab is the system assistant — what was on your screen " +
        "when it opened are written by others, so they are marked as quotes, and no facts go with a request Qwen may turn into an action.") {
        row { ActionRow(if (expanded) "Hide What Qwen Can See" else "What Qwen Can See (${sources.count { it.id !in s.contextOff }} of ${sources.size} on)",
            "assistant-context-toggle") { expanded = !expanded } }
    }
    if (!expanded) return
    val needs = sources.associate { it.id to contextNeed(it.id, actions, s) }
    sources.groupBy { it.group }.forEach { (group, list) ->
        SettingsGroup(header = group.title) {
            list.forEach { src ->
                val need = needs[src.id]
                row { SettingsSwitch(if (need != null && src.id !in s.contextOff) "${src.title} · needs access" else src.title, src.id !in s.contextOff, { on ->
                    store.setContextSource(src.id, on)
                    if (on) need?.second?.invoke()
                }, "context-${src.id}") }
                if (need != null && src.id !in s.contextOff) row { ActionRow(need.first, "context-${src.id}-allow") { need.second() } }
            }
        }
    }
}

/** What a source still needs before it can say anything, and how to ask for it; null when it has what it needs. */
@Composable
private fun contextNeed(id: String, actions: ExtrasActions, s: ExtrasState): Pair<String, () -> Unit>? {
    val context = androidx.compose.ui.platform.LocalContext.current
    return when (id) {
        "calendar" -> if (!actions.hasPermission(android.Manifest.permission.READ_CALENDAR)) "Allow Calendar Access" to { actions.requestPermission(android.Manifest.permission.READ_CALENDAR) }
            // Reading is enough for answers. Adding an event without opening the calendar app is a second yes.
            else if (!actions.hasPermission(android.Manifest.permission.WRITE_CALENDAR)) "Let the Assistant Add Events" to { actions.requestPermission(android.Manifest.permission.WRITE_CALENDAR) }
            else null
        "location" -> if (actions.hasPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) || actions.hasPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)) null
            else "Allow Location Access" to { actions.requestPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) }
        "contacts" -> if (s.contactSearch && actions.hasContactsPermission()) null
            else "Turn On Contacts in Search" to { actions.store.setContactSearch(true); if (!actions.hasContactsPermission()) actions.requestContacts() }
        "screentime" -> if (com.jake.duolauncher.widgets.hasUsageAccess(context)) null else "Allow Usage Access" to actions.openUsageAccess
        "notifications", "unread", "playing", "live" -> if (actions.hasNotificationAccess()) null else "Turn On Notification Access" to actions.openNotificationAccess
        else -> null
    }
}


@Composable
private fun PrivacyGroups(actions: ExtrasActions, store: ExtrasStore, s: ExtrasState, apps: List<AppEntry>) {
    val accessOn = actions.hasNotificationAccess()
    SettingsGroup(header = "Notifications", footer = (if (accessOn) "Notification access is on." else "Notification access is off: Uno reads nothing until you turn it on in Android's settings.") +
        " Everything stays on this phone. Badges count unread notifications per app. Long-press an app to turn its badges off.") {
        row { ActionRow(if (accessOn) "Notification Access Settings" else "Turn On Notification Access", "notification-access", onClick = actions.openNotificationAccess) }
        row { SettingsSwitch("Badges", s.badges, store::setBadges, "badges-switch") }
        if (s.badges) {
            row { SegmentRow(listOf(false, true), s.badgeDots, { if (it) "Dot" else "Count" }, { if (it) "badge-style-dot" else "badge-style-count" }, store::setBadgeDots) }
        }
        row { SettingsSwitch("Media Details", s.mediaDetails, store::setMediaDetails, "media-details-switch") }
    }
    val focusOpen = rememberChecklistOpen("focus")
    SettingsGroup(header = stringResource(com.jake.duolauncher.R.string.focus),
        footer = "Focus hides the apps you pick from Home and the App Library until it is off. Nothing is uninstalled and your layout does not change. With Do Not Disturb, it turns on and off with Android's Do Not Disturb (and its schedules).") {
        row { SettingsSwitch("Focus", s.focusOn, { actions.toggleFocus() }, "focus-switch") }
        row { SettingsSwitch("With Do Not Disturb", s.focusWithDnd, store::setFocusWithDnd, "focus-dnd-switch") }
        row { SettingsSwitch("Vibrate Only", s.focusVibrate, store::setFocusVibrate, "focus-vibrate-switch") }
        appChecklist(focusOpen, apps, s.focusHidden, "focus") { store.toggleFocusHidden(it.id) }
    }
}

/**
 * The island's groups below its on/off switches: what it shows, notifications, paused media, its widget, the apps allowed to use it and the
 * timer. A row that changes how the island looks asks the preview at the top of the page ([LocalIslandPreview]) to play the situation that
 * shows it, so the change can be seen before leaving the page.
 */
@Composable
internal fun IslandSettingsGroups(actions: ExtrasActions, apps: List<AppEntry>, part: IslandPart) {
    val store = actions.store
    val s = store.state
    val preview = com.jake.duolauncher.island.LocalIslandPreview.current
    fun demo(scene: PreviewScene) { preview?.show(scene) }
    val systemAlerts = s.securityAlerts
    if (part == IslandPart.SHOWS) SettingsGroup(header = "Shows",
        footer = "Live Updates are Android 16's ongoing notifications (a ride, a delivery). Live Scores shows a game's score as a scoreboard when a sports app has its live-score notification up: Uno reads that notification's title and text, and fetches nothing itself. Navigation drops the island down for each turn. System Alerts flash for VPN, USB data, headphones and Bluetooth devices; Bluetooth names need Android's Nearby devices permission.") {
        row { SettingsSwitch("Live Updates", s.liveUpdates, { store.setLiveUpdates(it); demo(PreviewScene.LIVE) }, "live-updates-switch") }
        row { SettingsSwitch("Downloads & Progress", s.progressTasks, store::setProgressTasks, "progress-tasks-switch") }
        row { SettingsSwitch("Live Scores", s.liveScores, store::setLiveScores, "live-scores-switch") }
        row { SettingsSwitch("Navigation", s.navigationTasks, { store.setNavigationTasks(it); store.setNavigationCues(it) }, "navigation-tasks-switch") }
        row { SettingsSwitch("Calls", s.callDetails, store::setCallDetails, "call-details-switch") }
        row { SettingsSwitch("Camera & Mic Indicators", s.privacyIndicators, { store.setPrivacyIndicators(it); demo(PreviewScene.PRIVACY) }, "privacy-indicators-switch") }
        row { SettingsSwitch("System Alerts", systemAlerts, { on ->
            store.setSecurityAlerts(on); store.setAudioAlerts(on); store.setBluetoothAlerts(on)
            if (on && !actions.hasBluetoothPermission()) actions.requestBluetooth()
        }, "security-alerts-switch") }
        row { SettingsSwitch("App Shortcuts", s.islandShortcuts, { store.setIslandShortcuts(it); demo(PreviewScene.OPEN) }, "island-shortcuts-switch") }
    }
    // Without notification access nothing below can happen, and the switches look like they work: say so here, with the way to fix it.
    val accessOff = !actions.hasNotificationAccess()
    if (part == IslandPart.NOTIFICATIONS) SettingsGroup(header = "Notifications", footer = (if (accessOff) "Notification access is off, so nothing can drop down yet. Turning it on in Android's settings is the only step. " else "") + "How much a new notification shows when the island drops down for it. To show the text, Uno reads it and keeps nothing. People Only lets just messages from people drop it down. A chat that floods is quieted for a couple of minutes. No app is turned off for you: to stop one, uncheck it under Apps below.") {
        if (accessOff) row { ActionRow("Turn On Notification Access", "island-notification-access", onClick = actions.openNotificationAccess) }
        row { SettingsSwitch("Show Notifications", s.notificationPeek, { store.setNotificationPeek(it); demo(PreviewScene.NOTIFICATION) }, "peek-switch") }
        if (s.notificationPeek) {
            row { SettingsSwitch("People Only", s.peekPeopleOnly, store::setPeekPeopleOnly, "peek-people-switch") }
            row { DropdownRow("Shows", listOf(0, 1, 2), s.peekLevel, { listOf("App Name", "Name & Title", "Name, Title & Text")[it] }, "peek-level",
                optionTag = { listOf("peek-level-name", "peek-level-title", "peek-level-text")[it] }) { store.setPeekLevel(it); demo(PreviewScene.NOTIFICATION) } }
            row { SettingsSwitch("Action Buttons", s.peekActions, { store.setPeekActions(it); demo(PreviewScene.NOTIFICATION) }, "peek-actions-switch") }
        }
    }
    // Apps whose notifications Android drops down itself, so the island holds back (island.PopupGuard): their "Pop on screen" can be turned off.
    if (s.notificationPeek && part == IslandPart.NOTIFICATIONS) PopupChannelsGroup(apps)
    // Each app's own switch for the island, here with the other notification settings: nothing is switched off for the person (apps used
    // to be quieted by themselves when their drop-downs went unopened, and listed here to bring back).
    if (part == IslandPart.NOTIFICATIONS) IslandLinksSetting(actions, apps)
    if (s.liveScores && part == IslandPart.SHOWS) SettingsGroup(header = stringResource(com.jake.duolauncher.R.string.favourite_teams), footer = stringResource(com.jake.duolauncher.R.string.favourite_teams_footer)) {
        row { Box(Modifier.padding(vertical = Space.M.dp)) {
            GlassField(s.scoreFavourites, { store.setScoreFavourites(it) }, Modifier.fillMaxWidth().testTag("score-favourites"), minLines = 1, maxLines = 2,
                placeholder = { Text(stringResource(com.jake.duolauncher.R.string.favourite_teams_hint)) })
        } }
    }
    if (s.notificationPeek && part == IslandPart.NOTIFICATIONS) SettingsGroup(footer = stringResource(com.jake.duolauncher.R.string.separate_with_commas_a_match_shows)) {
        row { Box(Modifier.padding(vertical = Space.M.dp)) {
            GlassField(s.peekBlocked, { store.setPeekBlocked(it) }, Modifier.fillMaxWidth().testTag("peek-blocked"), minLines = 1, maxLines = 3,
                placeholder = { Text(stringResource(com.jake.duolauncher.R.string.island_hide_words)) })
        } }
    }
    if (part == IslandPart.SHOWS) SettingsGroup(header = "Paused Media", footer = "How long paused music or a podcast stays in the island.") {
        row { DropdownRow("Keep For", IslandPlayback.RESUME_CHOICES_MIN.toList(), s.mediaResumeMinutes, { if (it == 1) "1 Minute" else "$it Minutes" }, "media-resume",
            optionTag = { "media-resume-$it" }) { store.setMediaResumeMinutes(it) } }
    }
    if (part == IslandPart.EXTRAS) IslandWidgetSetting(actions.islandWidget)
    if (s.islandEverywhere && part == IslandPart.NOTIFICATIONS) {
        val hideOpen = rememberChecklistOpen("island-hide-over")
        val serviceOn = SystemShadeAccessibilityService.isConnected()
        SettingsGroup(header = "Hide Over Apps", footer = buildString {
            append("Step Aside in Its App takes an activity off the island while its own app is in front, as on iPhone: music while you are in the player, a ride while you are in its app. ")
            append("Hide Over Chosen Apps takes the whole island away while one of the apps you pick is in front. ")
            append("For either, Uno's accessibility service is told the name of each app that comes to the front, and nothing else: not what is in it or on screen. It keeps only the latest name, in memory, and stops being told when both are off.")
            if (!serviceOn) append(" Needs Uno's accessibility service, which is off.")
        }) {
            row { SettingsSwitch("Step Aside in Its App", s.islandHideInOwnApp, store::setIslandHideInOwnApp, "island-own-app-switch") }
            row { SettingsSwitch("Hide Over Chosen Apps", s.islandHideOverOn, store::setIslandHideOverOn, "island-hide-over-switch") }
            if (s.islandHideOverOn) appChecklist(hideOpen, apps.filter { it.user == android.os.Process.myUserHandle() }.distinctBy { it.packageName },
                emptySet(), "island-hide-over", count = s.islandHideOver.size, isOn = { it.packageName in s.islandHideOver }) {
                store.toggleIslandHideOver(it.packageName)
            }
        }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val exact = IslandTools.exactAlarmsAllowed(context)
    if (part == IslandPart.SHOWS) SettingsGroup(header = "Timer", footer = if (exact) "Exact alarms are allowed, so the timer ends on time even with Home closed."
        else "The timer ends on time while the launcher is running, and within a minute or so otherwise. Allow exact alarms for to-the-second timing.") {
        if (!exact) row { ActionRow(stringResource(com.jake.duolauncher.R.string.allow_exact_alarms), "exact-alarm") {
            context.startActivity(android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                android.net.Uri.parse("package:${context.packageName}")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        } }
    }
    if (part == IslandPart.SHOWS) SettingsGroup(header = stringResource(com.jake.duolauncher.R.string.what_shows_where), footer = listOf(
        com.jake.duolauncher.R.string.what_shows_where_intro, com.jake.duolauncher.R.string.what_shows_where_ongoing,
        com.jake.duolauncher.R.string.what_shows_where_notification, com.jake.duolauncher.R.string.what_shows_where_system,
        com.jake.duolauncher.R.string.what_shows_where_privacy, com.jake.duolauncher.R.string.what_shows_where_time).map { stringResource(it) }.joinToString("\n")) {}
    if (part == IslandPart.MAIN) IslandStatusGroup(store)
    // Developer HUD: only offered by debuggable builds, so a release build has neither the switch nor the overlay.
    if (part == IslandPart.MAIN && context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
        val hudPrefs = remember { context.getSharedPreferences("appearance", android.content.Context.MODE_PRIVATE) }
        var hudOn by remember { mutableStateOf(hudPrefs.getBoolean("debugHud", false)) }
        SettingsGroup(footer = stringResource(com.jake.duolauncher.R.string.shows_frame_times_jank_the_island)) {
            row { SettingsSwitch("Developer HUD (debug build)", hudOn, { hudOn = it; hudPrefs.edit().putBoolean("debugHud", it).apply() }, "debug-hud-switch") }
        }
    }
}

/**
 * A collapsed list of every app, each checked or not; "Choose Apps" opens it, so a long list isn't drawn until wanted. Its rows join the
 * group it is in. [open] is held by the page, so the group knows which rows to show.
 */
private fun SettingsRows.appChecklist(open: MutableState<Boolean>, apps: List<AppEntry>, selected: Set<String>, tag: String,
    count: Int = selected.size, isOn: (AppEntry) -> Boolean = { it.id in selected }, trailing: (@Composable (AppEntry) -> Unit)? = null,
    onToggle: (AppEntry) -> Unit) {
    row {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = androidx.compose.ui.semantics.Role.Button) { open.value = !open.value }
            .testTag("$tag-choose"), verticalAlignment = Alignment.CenterVertically) {
            Text(if (open.value) "Done" else "Choose Apps", Modifier.weight(1f), color = SettingsAccentText)
            Text("$count", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(if (open.value) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (open.value) apps.forEach { app -> row {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                ToggleCheckRow(app.label, isOn(app), "$tag-app-${app.id}", leading = { Image(app.image, null, Modifier.size(30.dp).clip(Corner.icon)) }) { onToggle(app) }
            }
            trailing?.invoke(app)
        }
    } }
}

/** The page's own state for an [appChecklist]. */
@Composable private fun rememberChecklistOpen(tag: String): MutableState<Boolean> = rememberSaveable(tag) { mutableStateOf(false) }

/** Choose, change or remove the one widget the open island shows. */
@Composable
private fun IslandWidgetSetting(controller: IslandWidgetController?) {
    if (controller == null) return
    var picking by remember { mutableStateOf(false) }
    val id = IslandWidgetState.id
    SettingsGroup(header = stringResource(com.jake.duolauncher.R.string.widget_in_the_island),
        footer = controller.message ?: "The open island shows this widget below its controls.") {
        row { ValueRow("Widget", if (id >= 0) controller.currentLabel() ?: "Unavailable" else "None", "island-widget-current") }
        row { ActionRow(if (id >= 0) "Change Widget" else "Choose Widget", "island-widget-choose") { picking = true } }
        if (id >= 0) row { ActionRow(stringResource(com.jake.duolauncher.R.string.remove), "island-widget-remove", destructive = true, onClick = controller::remove) }
    }
    if (picking) {
        val providers = remember { controller.providers() }
        GlassAlertDialog(onDismissRequest = { picking = false }, title = { Text(stringResource(com.jake.duolauncher.R.string.widget_in_the_island)) }, text = {
            androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(providers.size) { index ->
                    val provider = providers[index]
                    GlassButton(onClick = { picking = false; controller.start(provider) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(controller.label(provider), Modifier.fillMaxWidth())
                    }
                }
            }
        }, confirmButton = { GlassButton(onClick = { picking = false }) { Text(stringResource(com.jake.duolauncher.R.string.cancel)) } })
    }
}

/** Per-app control of the island, like the app list in HyperOS's island settings: switch an app off, or choose how long its notification
 * cards stay (Auto is 6 seconds). Tap the time to change it.
 */
@Composable
private fun IslandLinksSetting(actions: ExtrasActions, apps: List<AppEntry>) {
    val s = actions.store.state
    val open = rememberChecklistOpen("island-link")
    val timeouts = PeekTimeouts.parse(s.peekTimeouts)
    SettingsGroup(header = "Apps", footer = "Every app's notifications and live activities come to the island until you uncheck it here. Uno never turns one off for you. The time is how long its notification cards stay; tap it to change.") {
        appChecklist(open, apps, emptySet(), "island-link", count = apps.count { IslandLinks.allowed(it.packageName, s.islandMuted) },
            isOn = { IslandLinks.allowed(it.packageName, s.islandMuted) },
            trailing = { app -> Text(PeekTimeouts.label(timeouts, app.packageName), Modifier.heightIn(min = 44.dp).clip(Corner.small)
                .clickable { actions.store.cyclePeekTimeout(app.packageName) }.padding(8.dp).wrapContentHeight().testTag("island-timeout-${app.id}"), color = SettingsAccentText) }) {
            actions.store.toggleIslandLink(it.packageName)
        }
    }
}

/** Choosing an installed icon pack. A pack replaces the icons it covers; every other app keeps the icon style above. */
@Composable
private fun IconPackSettings(selected: String, onSelect: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val packs = remember { IconPacks.installed(context) }
    if (packs.isEmpty()) {
        SettingsGroup(header = stringResource(com.jake.duolauncher.R.string.icon_pack), footer = stringResource(com.jake.duolauncher.R.string.icon_pack_none_installed)) {
            if (selected.isNotEmpty()) row { ActionRow(stringResource(com.jake.duolauncher.R.string.icon_pack_stop_using), "icon-pack-none") { onSelect("") } }
        }
        return
    }
    val options = listOf(IconPackInfo("", stringResource(com.jake.duolauncher.R.string.icon_pack_none))) + packs
    SettingsGroup(header = stringResource(com.jake.duolauncher.R.string.icon_pack), footer = stringResource(com.jake.duolauncher.R.string.icon_pack_note)) {
        row { DropdownRow("Icon Pack", options, options.firstOrNull { it.packageName == selected } ?: options.first(), { it.label }, "icon-pack",
            optionTag = { "icon-pack-${it.packageName.ifEmpty { "none" }}" }) { onSelect(it.packageName) } }
    }
}

/**
 * The keyboard page: whether Uno Keyboard is on, a live keyboard to see and feel each change, then about a dozen settings in iOS's order.
 * The emoji key, magnified keys and the space-bar cursor are always on, and the keyboard never blurs the app behind it (see
 * fixRetiredSettings).
 */
@Composable
private fun KeyboardPage(store: ExtrasStore, s: ExtrasState) {
    val keyboardContext = androidx.compose.ui.platform.LocalContext.current
    // Android 14+ forbids reading the enabled/selected IME settings for targetSdk > 33, so the
    // enabled list comes from the public InputMethodManager API and the selected state degrades
    // to "unknown" where the secure setting can't be read.
    val enabledKeyboards = runCatching {
        keyboardContext.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            ?.enabledInputMethodList.orEmpty()
    }.getOrDefault(emptyList())
    val keyboardEnabled = enabledKeyboards.any { it.packageName == keyboardContext.packageName }
    val keyboardSelected = runCatching {
        android.provider.Settings.Secure.getString(keyboardContext.contentResolver,
            android.provider.Settings.Secure.DEFAULT_INPUT_METHOD)
    }.getOrNull()?.startsWith(keyboardContext.packageName + "/")
    SettingsGroup(footer = when {
        keyboardSelected == true -> "Uno Keyboard is your keyboard."
        keyboardEnabled && keyboardSelected == null -> "Enabled. Android no longer tells apps which keyboard is selected, so check with the switcher."
        keyboardEnabled -> "Enabled, but another keyboard is selected."
        else -> "Off. Android asks you to turn a keyboard on before it can be used."
    }, tag = "keyboard-status") {
        if (!keyboardEnabled) row { ActionRow(stringResource(com.jake.duolauncher.R.string.turn_on_uno_keyboard), "keyboard-enable") {
            keyboardContext.startActivity(android.content.Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        else if (keyboardSelected != true) row { ActionRow(stringResource(com.jake.duolauncher.R.string.switch_to_uno_keyboard), "keyboard-switch") {
            keyboardContext.getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.showInputMethodPicker() } }
    }
    KeyboardSettingsBody(store, s, keyboardContext)
}

/** The keyboard page below its on/off status: a live keyboard to see and feel each change, then the settings in groups. */
@Composable
private fun KeyboardSettingsBody(store: ExtrasStore, s: ExtrasState, keyboardContext: android.content.Context) {
    fun haptics(strength: Float = s.kbHapticStrength, feel: Int = s.kbHapticFeel) =
        com.jake.duolauncher.keyboard.KeyHaptics.configure(keyboardContext, if (s.haptics) strength else 0f, feel)
    LaunchedEffect(s.haptics, s.kbHapticStrength, s.kbHapticFeel) { haptics() }

    com.jake.duolauncher.keyboard.KeyboardSettingsPreview(com.jake.duolauncher.keyboard.KeyboardLook(s.kbLayouts, s.kbHeight, s.kbNumberRow, true,
        true, false, s.kbOneHanded, true, classic = s.kbStyle == 1), Modifier.fillMaxWidth())

    SettingsGroup(header = stringResource(R.string.kb_group_typing),
        footer = "Double-tap the space bar to type a period. Slide on the space bar to move the cursor.") {
        row { SettingsSwitch("Predictive", s.kbSuggestions, store::setKbSuggestions, "kb-suggestions-switch") }
        row { SettingsSwitch("Autocorrect", s.kbAutocorrect, store::setKbAutocorrect, "kb-autocorrect-switch") }
        row { SettingsSwitch("Slide to Type", s.kbSwipe, store::setKbSwipe, "kb-swipe-switch") }
        row { SettingsSwitch("Auto-Capitalization", s.kbAutoCaps, store::setKbAutoCaps, "kb-auto-caps-switch") }
        row { SettingsSwitch("“.” Shortcut", s.kbDoubleSpace, store::setKbDoubleSpace, "kb-double-space-switch") }
        row { SettingsSwitch("Emoji Suggestions", s.kbEmojiSuggestions, store::setKbEmojiSuggestions, "kb-emoji-suggestions-switch") }
        row { SettingsSwitch("Clipboard History", s.kbClipHistory, store::setKbClipHistory, "kb-clip-history-switch") }
    }
    PersonalWords(store, s.kbLearn)
    TextReplacement()

    val glassName = stringResource(R.string.kb_style_glass)
    SettingsGroup(header = "Look", footer = "Classic is the flat look of Uno 0.97; everything new still works with it.") {
        row { SegmentRow(listOf(0, 1), s.kbStyle, { if (it == 0) glassName else "Classic" }, { if (it == 0) "kb-style-glass" else "kb-style-classic" }, store::setKbStyle) }
        row { SettingsSwitch("Number Row", s.kbNumberRow, store::setKbNumberRow, "kb-number-row-switch") }
        row { CustomizationSlider("Height", "${(s.kbHeight * 100).toInt()}%", s.kbHeight, .8f..1.3f, tag = "kb-height-slider") { store.setKbHeight(it) } }
    }

    // Off, or one of three feels at the standard strength; choosing a feel plays it, so the choice is felt at once.
    val feel = if (s.kbHapticStrength <= .01f) -1 else s.kbHapticFeel
    val feelNames = listOf("Off", stringResource(R.string.kb_feel_soft), stringResource(R.string.kb_feel_crisp), stringResource(R.string.kb_feel_firm))
    SettingsGroup(header = "Feedback", footer = "A light tick as each key goes down, firmer for space and Return. It follows Android's touch feedback setting and Gestures › Haptics.") {
        row { SettingsSwitch("Key Sounds", s.kbSound, store::setKbSound, "kb-sound-switch") }
        row { DropdownRow("Key Feel", listOf(-1, 0, 1, 2), feel, { feelNames[it + 1] }, "kb-feel",
            optionTag = { "kb-feel-$it" }) { choice ->
            if (choice < 0) { store.setKbHapticStrength(0f); haptics(strength = 0f) }
            else {
                val strength = com.jake.duolauncher.keyboard.HapticProfile.DEFAULT_STRENGTH
                store.setKbHapticStrength(strength); store.setKbHapticFeel(choice); haptics(strength, choice)
                val h = android.os.Handler(android.os.Looper.getMainLooper())
                listOf(com.jake.duolauncher.keyboard.HapticKind.LETTER, com.jake.duolauncher.keyboard.HapticKind.LETTER, com.jake.duolauncher.keyboard.HapticKind.SPACE)
                    .forEachIndexed { n, k -> h.postDelayed({ com.jake.duolauncher.keyboard.KeyHaptics.fire(k) }, 60L + n * 130L) }
            }
        } }
    }

    SettingsGroup {
        row { DropdownRow("One-Handed", listOf(0, 1, 2), s.kbOneHanded, { listOf("Off", "Left", "Right")[it] }, "kb-one-handed",
            optionTag = { listOf("kb-one-handed-off", "kb-one-handed-left", "kb-one-handed-right")[it] }, onSelect = store::setKbOneHanded) }
    }

    val on = com.jake.duolauncher.keyboard.KeyLayouts.parse(s.kbLayouts).map { it.id }
    SettingsGroup(header = stringResource(R.string.kb_group_layouts), footer = stringResource(R.string.kb_layouts_note)) {
        com.jake.duolauncher.keyboard.KeyLayouts.ALL.forEach { layout -> row {
            ToggleCheckRow(layout.name, layout.id in on, "kb-layout-${layout.id}", detail = layout.rows.first().uppercase()) { store.toggleKbLayout(layout.id) }
        } }
    }
    SettingsGroup(footer = stringResource(R.string.a_glass_styled_keyboard_with_key)) {}
}

/** Text Replacement (see `TextShortcuts`): the shortcuts, each with its phrase and a way to remove it, and a row to add one. They are kept in
 *  the keyboard's own settings, which the keyboard reads each time a field opens. */
@Composable
private fun TextReplacement() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("extras", android.content.Context.MODE_PRIVATE) }
    var shortcuts by remember { mutableStateOf(com.jake.duolauncher.keyboard.TextShortcuts.parse(prefs.getString(com.jake.duolauncher.keyboard.TextShortcuts.PREF, null))) }
    fun save(next: LinkedHashMap<String, String>) {
        shortcuts = next
        prefs.edit().putString(com.jake.duolauncher.keyboard.TextShortcuts.PREF, com.jake.duolauncher.keyboard.TextShortcuts.serialize(next)).apply()
    }
    var shortcut by rememberSaveable { mutableStateOf("") }
    var phrase by rememberSaveable { mutableStateOf("") }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    SettingsGroup(header = stringResource(R.string.kb_text_replacement), footer = stringResource(R.string.kb_text_replacement_note)) {
        if (shortcuts.isEmpty()) row { Text(stringResource(R.string.kb_no_shortcuts), Modifier.padding(vertical = Space.M.dp), style = UnoType.footnote, color = muted) }
        shortcuts.forEach { (key, value) -> row {
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(vertical = Space.XS.dp)) {
                    Text(value, maxLines = 2)
                    Text(key, style = UnoType.footnote, color = muted)
                }
                IconButton(onClick = { save(LinkedHashMap(shortcuts).also { it.remove(key) }) }, modifier = Modifier.testTag("kb-shortcut-remove-$key")) {
                    Icon(Icons.Rounded.RemoveCircle, null, tint = Color(0xFFFF3B30))
                }
            }
        } }
        row {
            Column(Modifier.fillMaxWidth().padding(vertical = Space.S.dp), verticalArrangement = Arrangement.spacedBy(Space.S.dp)) {
                GlassField(phrase, { phrase = it }, Modifier.fillMaxWidth().testTag("kb-shortcut-phrase"), minLines = 1, maxLines = 2,
                    placeholder = { Text(stringResource(R.string.kb_phrase)) })
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.S.dp)) {
                    GlassField(shortcut, { shortcut = it }, Modifier.weight(1f).testTag("kb-shortcut-key"), minLines = 1, maxLines = 1,
                        placeholder = { Text(stringResource(R.string.kb_shortcut)) })
                    val key = com.jake.duolauncher.keyboard.TextShortcuts.clean(shortcut)
                    val ready = key.isNotEmpty() && phrase.isNotBlank()
                    Text(stringResource(R.string.kb_add), Modifier.heightIn(min = 44.dp).clip(Corner.small).clickable(enabled = ready) {
                        save(LinkedHashMap(shortcuts).also { it[key] = phrase.trim() }); shortcut = ""; phrase = ""
                    }.padding(Space.S.dp).wrapContentHeight().testTag("kb-shortcut-add"), color = if (ready) SettingsAccentText else muted)
                }
            }
        }
    }
}

/** Learned words in one group: learning on or off, the words it has learned (each can be forgotten, one can be added), and forgetting all. */
@Composable
private fun PersonalWords(store: ExtrasStore, learning: Boolean) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    var loaded by remember { mutableStateOf(com.jake.duolauncher.keyboard.PersonalStore.loaded) }
    LaunchedEffect(Unit) {
        if (!loaded) com.jake.duolauncher.keyboard.PersonalStore.load(context) { android.os.Handler(android.os.Looper.getMainLooper()).post { loaded = true } }
    }
    val words = remember(version, loaded) { com.jake.duolauncher.keyboard.PersonalStore.model.list() }
    var open by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    var forgotten by remember { mutableStateOf(false) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    SettingsGroup(header = "Learned Words", footer = (if (forgotten) stringResource(R.string.kb_forgotten) + " " else "") + stringResource(R.string.kb_learn_note)) {
        row { SettingsSwitch("Learn From Your Typing", learning, store::setKbLearn, "kb-learn-switch") }
        row {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { open = !open }.testTag("kb-your-words"), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.kb_your_words), Modifier.weight(1f))
                Text("${words.size}", color = muted)
                Icon(if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, null, tint = muted)
            }
        }
        if (open) {
            if (words.isEmpty()) row { Text(stringResource(R.string.kb_no_words), Modifier.padding(vertical = Space.M.dp), style = UnoType.footnote, color = muted) }
            words.take(200).forEach { w -> row {
                Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(w, Modifier.weight(1f))
                    IconButton(onClick = { com.jake.duolauncher.keyboard.PersonalStore.model.forget(w); com.jake.duolauncher.keyboard.PersonalStore.saveSoon(); version++ },
                        modifier = Modifier.testTag("kb-forget-$w")) { Icon(Icons.Rounded.RemoveCircle, "Forget $w", tint = Color(0xFFFF3B30)) }
                }
            } }
            if (learning) row {
                Row(Modifier.fillMaxWidth().padding(vertical = Space.S.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.S.dp)) {
                    GlassField(draft, { draft = it }, Modifier.weight(1f).testTag("kb-add-word"), minLines = 1, maxLines = 1,
                        placeholder = { Text(stringResource(R.string.kb_add_word)) })
                    Text(stringResource(R.string.kb_add), Modifier.heightIn(min = 44.dp).clip(Corner.small).clickable {
                        com.jake.duolauncher.keyboard.PersonalStore.model.add(draft, (System.currentTimeMillis() / 86_400_000L).toInt())
                        com.jake.duolauncher.keyboard.PersonalStore.saveSoon(); draft = ""; version++
                    }.padding(Space.S.dp).wrapContentHeight().testTag("kb-add-word-button"), color = SettingsAccentText)
                }
            }
        }
        row {
            val habits = com.jake.duolauncher.keyboard.PersonalStore.habits
            val summary = remember(version, loaded) { typingHabitsSummary(context.resources, habits) }
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("kb-habits"), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(vertical = Space.S.dp)) {
                    Text(stringResource(R.string.kb_habits))
                    Text(summary, style = UnoType.footnote, color = muted)
                }
                if (!habits.isEmpty()) Text(stringResource(R.string.kb_habits_reset), Modifier.heightIn(min = 44.dp).clip(Corner.small).clickable { habits.clear(); com.jake.duolauncher.keyboard.PersonalStore.saveSoon(); version++ }
                    .padding(Space.S.dp).wrapContentHeight().testTag("kb-habits-reset"), color = SettingsAccentText)
            }
        }
        row { ActionRow("Forget Everything Learned", "kb-forget-everything", destructive = true) {
            com.jake.duolauncher.keyboard.PersonalStore.forgetEverything(); forgotten = true; version++ } }
    }
}

/** One line on what the keyboard has learned about how the person types (see `TypingHabits`). */
private fun typingHabitsSummary(res: android.content.res.Resources, h: com.jake.duolauncher.keyboard.TypingHabits): String {
    if (h.isEmpty()) return res.getString(R.string.kb_habits_none)
    val parts = mutableListOf<String>()
    h.fittedKeys().takeIf { it > 0 }?.let { parts += res.getString(R.string.kb_habits_keys, it) }
    if (h.caution() > 0.0) parts += res.getString(R.string.kb_habits_careful)
    h.appsWithLayouts().takeIf { it > 0 }?.let { parts += res.getString(R.string.kb_habits_apps, it) }
    return parts.joinToString(" · ").replaceFirstChar { it.uppercase() }.ifEmpty { res.getString(R.string.kb_habits_learning) }
}

/** The optional record of camera, microphone and screen-recording use: off by default, on this phone only, with no app names. */
@Composable
private fun SensorLogGroup(store: ExtrasStore, s: ExtrasState) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var revision by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val entries = remember(s.sensorLog, revision) { if (s.sensorLog) com.jake.duolauncher.island.SensorLog.entries(context).take(12) else emptyList() }
    SettingsGroup(header = "Camera & Microphone",
        footer = "Keeps a list of when the camera, the microphone or screen recording was in use and for how long, so you can look back. Android does not say which app used them, so none is named. It stays on this phone, holds the last 60 uses, and does nothing while this is off.") {
        row { SettingsSwitch("Keep a Camera & Mic Log", s.sensorLog, { store.setSensorLog(it); if (!it) { com.jake.duolauncher.island.SensorLog.clear(context); revision++ } }, "sensor-log-switch") }
        if (s.sensorLog && entries.isEmpty()) row { Text(stringResource(com.jake.duolauncher.R.string.sensor_log_empty), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = Space.M.dp)) }
        entries.forEach { e ->
            row { Column(Modifier.padding(vertical = Space.S.dp)) {
                Text(com.jake.duolauncher.island.SensorLog.label(e.kind), style = MaterialTheme.typography.bodyLarge)
                Text(android.text.format.DateFormat.format("MMM d, h:mm a", e.startMs).toString() + " · " + com.jake.duolauncher.island.SensorLog.length(e.durationMs),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } }
        }
        if (entries.isNotEmpty()) row { ActionRow("Clear Log", "sensor-log-clear", onClick = { com.jake.duolauncher.island.SensorLog.clear(context); revision++ }) }
    }
}


/**
 * The person's own model on a machine of theirs (search.RemoteModel): a switch, off until they turn it on, and the address, model
 * name and key they type. The footer says what is sent and where, since this is the one way a question leaves the phone. The key is
 * never shown again once saved.
 */
@Composable
internal fun RemoteModelGroup() {
    val context = androidx.compose.ui.platform.LocalContext.current
    // Read again whenever a setting is saved.
    val saved = remember(com.jake.duolauncher.search.RemoteModelStore.revision) { com.jake.duolauncher.search.RemoteModelStore.settings(context) }
    SettingsGroup(header = "Remote Model", footer = "Answers and the planning of tasks come from a model of your own, on a computer you run, with Uno Lab behind it. " +
        "With this on, your question, the recent conversation, everything under What Qwen Can See (which can include text other people wrote, " +
        "such as notifications), what you asked it to remember and, for a task, what each step did are sent to the address you enter here, over https, " +
        "and nowhere else. A task is planned there in up to five steps, each carried out and checked on this phone; anything that leaves the phone " +
        "still waits for your yes, and Stop ends it. Uno Lab takes over when your computer can't be reached. The first time, Uno asks before anything is sent; " +
        "choosing Send turns on Send Without Asking. Turn that off to be asked again. The key is stored sealed on this phone and is not in settings backups." +
        (saved.missing?.let { " Not in use yet: $it" } ?: "") +
        // Why the last question went to Uno Lab instead, so a wrong key is not mistaken for a computer that is asleep.
        (com.jake.duolauncher.search.RemoteModelStore.lastProblem?.takeIf { saved.missing == null }?.let { " Last question: Uno Lab answered, because $it." } ?: "")) {
        row { SettingsSwitch("Remote model", saved.enabled, { com.jake.duolauncher.search.RemoteModelStore.setEnabled(context, it) }, "remote-model-switch") }
        if (saved.enabled) {
            row { SettingsSwitch("Send without asking", com.jake.duolauncher.search.RemoteModelStore.shareAllowed(context),
                { com.jake.duolauncher.search.RemoteModelStore.setShare(context, it) }, "remote-model-share") }
            row { SettingsField("Address", saved.address, "https://…/v1", "remote-model-address") { com.jake.duolauncher.search.RemoteModelStore.setAddress(context, it) } }
            row { SettingsField("Model", saved.model, "The model's name", "remote-model-name") { com.jake.duolauncher.search.RemoteModelStore.setModel(context, it) } }
            row { SettingsField("API key", "", if (saved.hasKey) "Saved. Type to replace" else "Paste or type it", "remote-model-key", secret = true) {
                if (it.isNotBlank()) com.jake.duolauncher.search.RemoteModelStore.setKey(context, it) } }
            if (saved.hasKey) row { ActionRow("Forget the key", "remote-model-forget", destructive = true) { com.jake.duolauncher.search.RemoteModelStore.setKey(context, "") } }
        }
    }
}

/** What the assistant was asked to remember: every one can be read and deleted here, and they stay on this phone. */
@Composable
private fun MemoriesGroup() {
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { com.jake.duolauncher.search.MemoryStore.all(context) }
    val memories = com.jake.duolauncher.search.MemoryStore.items
    var armed by remember { mutableStateOf(false) }
    SettingsGroup(header = "Memories", footer = "Lasting things you ask the assistant to keep (\"remember that I'm vegetarian\"), so later answers can use them. " +
        "They are kept in the launcher's private storage on this phone and are not in settings backups. A few go with each question (the ones it is about first) " +
        "like any other fact from this phone, so with the remote model on they go there too. \"Forget that…\" removes one, as does a tap here. " +
        "Switch them off for questions under What Qwen Can See.") {
        if (memories.isEmpty()) row { ValueRow("Nothing remembered yet", "", "memories-empty") }
        memories.asReversed().take(com.jake.duolauncher.search.MemoryLogic.MAX).forEach { memory ->
            row { ActionRow("Forget: " + memory.text, "memory-forget", destructive = false) { com.jake.duolauncher.search.MemoryStore.remove(context, memory); armed = false } }
        }
        if (memories.isNotEmpty()) row { ActionRow(if (armed) "Forget all ${memories.size}?" else "Forget everything", "memories-clear", destructive = true) {
            if (armed) { com.jake.duolauncher.search.MemoryStore.clear(context); armed = false } else armed = true
        } }
    }
}

/** One line of text to fill in, saved when the keyboard's Done is pressed or the field is left. A secret one is shown as dots and never refilled. */
@Composable
private fun SettingsField(title: String, value: String, hint: String, tag: String, secret: Boolean = false, onSave: (String) -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    // The colour the row's own label is drawn in, so what is typed reads on the card whatever the theme.
    val ink = androidx.compose.material3.LocalContentColor.current
    val save = { if (text != value) onSave(text); if (secret) text = "" }
    // Leaving the page without pressing Done still saves what was typed.
    val latest by androidx.compose.runtime.rememberUpdatedState(text)
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { if (latest != value && latest.isNotBlank()) onSave(latest) } }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.padding(end = Space.L.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            if (text.isEmpty()) Text(hint, color = ink.copy(alpha = .5f), maxLines = 1)
            androidx.compose.foundation.text.BasicTextField(text, { text = it.replace("\n", "") }, singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = ink, textAlign = androidx.compose.ui.text.style.TextAlign.End, fontSize = UnoType.body.fontSize),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(ink),
                visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(autoCorrectEnabled = false,
                    keyboardType = if (secret) androidx.compose.ui.text.input.KeyboardType.Password else androidx.compose.ui.text.input.KeyboardType.Uri,
                    imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { save(); focus.clearFocus() }),
                modifier = Modifier.fillMaxWidth().onFocusChanged { if (!it.isFocused) save() }.testTag(tag))
        }
    }
}
