@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.jake.duolauncher.search

import androidx.compose.ui.res.stringResource
import com.jake.duolauncher.island.*
import com.jake.duolauncher.appearance.*

import com.jake.duolauncher.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription

@Composable
internal fun AppLibrary(
    state: LauncherState, query: String, onQuery: (String) -> Unit,
    onLaunch: (AppEntry) -> Unit, onPin: (String, Boolean) -> Unit, onActions: (AppEntry) -> Unit,
    modifier: Modifier = Modifier, editing: Boolean = false,
    drag: HomeDragState? = null, page: Int? = null,
    onLaunchFrom: (AppEntry, android.graphics.Rect?) -> Unit = { app, _ -> onLaunch(app) },
    onTurnOnWork: (Long) -> Unit = {},
    contacts: List<ContactResult> = emptyList(),
    onContact: (ContactResult) -> Unit = {},
    handoff: HandoffResolver? = null,
) {
    val glass = !editing
    val libraryAccent = com.jake.duolauncher.appearance.LocalWallpaperAccent.current?.accent ?: com.jake.duolauncher.panel.IosOrange
    val expression = com.jake.duolauncher.appearance.Expression.now
    val calmDark = LocalDuoPalette.current.dark
    val ink = if (glass) Ink else MaterialTheme.colorScheme.onSurface
    val pinned = remember(state.homeSlots, state.leadingSlots) {
        (state.homeSlots.asSequence() + state.leadingSlots.asSequence()).filterNotNull().toSet()
    }
    val hasWork = state.profiles.any { it.isWork } || state.visibleApps.any { it.isWork }
    // A sum or a unit conversion typed into search is answered on the spot (nothing leaves the device).
    val smart = remember(query, editing) { if (editing) null else SearchSmarts.answer(query) }
    val clipboard = androidx.compose.ui.platform.LocalClipboard.current
    val clipScope = rememberCoroutineScope()
    val toastContext = androidx.compose.ui.platform.LocalContext.current
    var showWork by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    // iOS-style rubber-banding at the list's ends. The 0.70.0 motion pass reached the feed but not All apps;
    // the shared modifier below both draws the resisted offset and springs it back (snapping with animations off).
    val animationsOn = remember {
        android.provider.Settings.Global.getFloat(toastContext.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }
    val elastic = rememberElasticOverscrollState(animationsOn)
    val selectedProfile = if (showWork) state.profiles.firstOrNull { it.isWork } else state.profiles.firstOrNull { it.isPersonal }
    LaunchedEffect(showWork, selectedProfile?.available, selectedProfile?.quiet) {
        listState.scrollToItem(0)
    }
    val visibleApps = remember(state.apps, state.hiddenApps, query, showWork, hasWork, editing) {
        // Hidden apps are out of the list; typing one's exact name (not while choosing Home apps) brings it back.
        HiddenApps.shown(state.apps, state.hiddenApps, if (editing) "" else query, { it.id }, { it.label }).filter { app ->
            (!hasWork || app.isWork == showWork) &&
                (app.label.contains(query.trim(), true) || SpotlightRank.matchesAlias(app.description, query))
        }
    }
    // A to Z, or by the category each app declares (Games, Social, Maps & Navigation...), as iOS's App Library groups them. Categories are
    // read from the installed apps themselves (ApplicationInfo.category) and named by Android, on the phone; a search is always A to Z.
    var byCategory by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val categorize = byCategory && !editing && query.isBlank()
    val categories by produceState<Map<String, Int>?>(null, categorize, state.apps.size) {
        if (categorize) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            state.apps.map { it.packageName }.distinct().associateWith { pkg ->
                runCatching { toastContext.packageManager.getApplicationInfo(pkg, 0).category }.getOrDefault(android.content.pm.ApplicationInfo.CATEGORY_UNDEFINED)
            }
        }
    }
    val otherLabel = stringResource(com.jake.duolauncher.R.string.library_other)
    // Categories are a grid of tiles (see CategoryGrid); tapping a tile's glass opens that category as a list, as a folder opens.
    var openCategory by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(categorize) { if (!categorize) openCategory = null }
    val groups = remember(visibleApps, categorize, categories, otherLabel) {
        val known = categories
        if (categorize && known != null) AppCategories.group(visibleApps, { known[it.packageName] ?: android.content.pm.ApplicationInfo.CATEGORY_UNDEFINED },
            { c -> android.content.pm.ApplicationInfo.getCategoryTitle(toastContext, c)?.toString() }, { it.label }, otherLabel)
        else visibleApps.groupBy {
            it.label.firstOrNull()?.takeIf(Char::isLetter)?.uppercaseChar()?.toString() ?: "#"
        }
    }
    val tileGrid = categorize && categories != null && openCategory == null
    val savedOrder = LibraryCategoryOrder.saved
    val tileOrder = remember(groups, savedOrder, tileGrid) { if (tileGrid) LibraryCategoryRules.order(groups.keys.toList(), savedOrder) else emptyList() }
    SideEffect { if (tileGrid) LibraryCategoryDrag.groups = groups }
    val listed = when {
        tileGrid -> emptyMap()
        categorize && openCategory != null -> groups.filterKeys { it == openCategory }
        else -> groups
    }
    // On Home the library is a liquid-glass panel over the wallpaper. Heavier blur than the
    // dock keeps the long list legible; the lens still bends the panel's rim.
    val liquid = LocalPageGlass.current?.takeIf { glass }
    CompositionLocalProvider(LocalKitInk provides ink) {
    // A big panel that moves with the page is frosted glass (the wallpaper blurred once, see FrostedGlass), not live glass redone every frame.
    // The same panel as My feed on the other side of Home: a floating container (Corner.xlarge), a page title, and its count under the
    // title as the feed's "Updated" line is. It was a 24 dp corner, a sheet title and a bare number at the right.
    Surface(modifier.then(if (liquid != null) Modifier.frostedGlass(Corner.xlarge, liquid.tint.copy(alpha = GlassKind.REGULAR.tintAlpha), split = true) {
            liquidGlass(liquid.backdrop, Corner.xlarge, liquid.tint, kind = GlassKind.REGULAR, settings = liquid.settings) } else Modifier),
        shape = Corner.xlarge,
        color = if (liquid != null) Color.Transparent else if (glass) Glass.copy(alpha = .48f) else MaterialTheme.colorScheme.surface,
        contentColor = ink,
        border = if (glass && liquid == null) BorderStroke(1.dp, Color.White.copy(alpha = .38f)) else null) {
        Column(Modifier.then(if (glass) Modifier.background(GlassFinish.PanelSheen) else Modifier)
            .padding(horizontal = 16.dp).padding(top = 16.dp)) {
            Text(if (editing) "Choose home apps" else "App Library", style = if (glass && expression.displayTitles) com.jake.duolauncher.appearance.Expressive.pageTitle else MaterialTheme.typography.headlineMedium, maxLines = 1)
            Spacer(Modifier.height(4.dp))
            Text(if (editing) "${pinned.size} pinned" else "${visibleApps.size} apps", color = ink.copy(alpha = .74f), style = UnoType.caption1)
            if (hasWork) Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassChip(selected = !showWork, onClick = { showWork = false }, label = { Text(stringResource(com.jake.duolauncher.R.string.personal)) })
                GlassChip(selected = showWork, onClick = { showWork = true }, label = { Text(stringResource(com.jake.duolauncher.R.string.work)) })
            }
            if (!editing) Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassChip(selected = !byCategory, onClick = { byCategory = false }, label = { Text(stringResource(com.jake.duolauncher.R.string.library_a_to_z)) },
                    modifier = Modifier.testTag("library-a-z"))
                GlassChip(selected = byCategory, onClick = { byCategory = true }, label = { Text(stringResource(com.jake.duolauncher.R.string.library_categories)) },
                    modifier = Modifier.testTag("library-categories"))
            }
            GlassField(query, onQuery, Modifier.fillMaxWidth().padding(vertical = 12.dp).testTag(if (editing) "pin-search" else "library-search"),
                placeholder = { Text(stringResource(com.jake.duolauncher.R.string.search_apps)) }, singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Rounded.Close, "Clear search") } })
            // Asking which browsers and stores are installed (and loading their icons) is a trip to the package manager, so it is done when
            // the search changes, not each time the list's content is rebuilt.
            val suggestions = remember(editing, handoff, query, visibleApps.size, smart != null) {
                if (editing || handoff == null) emptyList() else handoff.targets(query, visibleApps.size, smart != null)
            }
            LazyColumn(Modifier.weight(1f).testTag("all-apps-list")
                .elasticVerticalEdges(elastic, atStart = { !listState.canScrollBackward }, atEnd = { !listState.canScrollForward }),
                state = listState,
                contentPadding = PaddingValues(bottom = 12.dp)) {
                if (smart != null) item("smart-answer") {
                    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(LibraryRowShape).background(ink.copy(alpha = .10f))
                        .clickable {
                            clipScope.launch { clipboard.setClipEntry(androidx.compose.ui.platform.ClipEntry(android.content.ClipData.newPlainText("", smart.text))) }
                            android.widget.Toast.makeText(toastContext, "Copied ${smart.text}", android.widget.Toast.LENGTH_SHORT).show()
                        }.padding(horizontal = 16.dp, vertical = 12.dp).testTag("smart-answer")) {
                        Text(smart.detail, color = ink.copy(alpha = .7f), style = UnoType.caption1)
                        Text(smart.text, color = ink, style = UnoType.title2)
                        Text(stringResource(com.jake.duolauncher.R.string.tap_to_copy), color = ink.copy(alpha = .55f), style = UnoType.caption2)
                    }
                }
                if (showWork && selectedProfile?.available == false) item("work-paused") {
                    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (selectedProfile.quiet) "Work apps are paused" else "Work profile is unavailable")
                        if (selectedProfile.quiet) GlassButton(onClick = { onTurnOnWork(selectedProfile.userSerial) }, prominent = true,
                            modifier = Modifier.padding(top = 12.dp).testTag("turn-on-work")) { Text(stringResource(com.jake.duolauncher.R.string.turn_on_work_apps)) }
                    }
                }
                if (groups.isEmpty() && contacts.isEmpty() && smart == null) item {
                    if (state.loading) SkeletonRows(6, Modifier.testTag("library-loading"))
                    else if (!tileGrid) StateMessage(androidx.compose.material.icons.Icons.Rounded.SearchOff, stringResource(com.jake.duolauncher.R.string.library_none_title),
                        stringResource(com.jake.duolauncher.R.string.library_none_message), tag = "library-none")
                }
                // Each group's header is an opaque badge of one colour from the accent's ramp, turning through the ramp group by group: a big
                // letter in a scalloped badge for A to Z, the category's name and count in a tonal pill for categories. Opaque, so the rows
                // scrolling under the sticky header never show through it.
                val accent = libraryAccent
                if (categorize && openCategory != null) item("category-back") {
                    GlassChip(selected = false, onClick = { openCategory = null }, label = { Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.ChevronLeft, null, Modifier.size(18.dp)); Text(stringResource(com.jake.duolauncher.R.string.library_categories)) } },
                        modifier = Modifier.padding(bottom = 4.dp).testTag("library-category-back"))
                }
                if (tileGrid && groups.isNotEmpty()) item("category-grid") {
                    CategoryGrid(tileOrder, groups, drag, page, ink, onOpen = { openCategory = it })
                }
                listed.entries.forEachIndexed { groupIndex, (letter, entries) ->
                    val tone = com.jake.duolauncher.appearance.TonalRamp.tone(accent, dark = false, index = groupIndex)
                    val heading: @Composable () -> Unit = {
                        Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (!glass || !expression.shapedBadges) Box(Modifier.widthIn(min = 32.dp).height(28.dp).background(
                                if (!glass) MaterialTheme.colorScheme.secondaryContainer else if (calmDark) Color(0xFF314852) else Color(0xFFB7CBD3), Corner.small),
                                contentAlignment = Alignment.Center) {
                                Text(letter, Modifier.padding(horizontal = if (letter.length > 1) 10.dp else 0.dp), color = ink,
                                    style = UnoType.caption1.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
                            }
                            else if (letter.length == 1) Box(Modifier.size(40.dp).clip(com.jake.duolauncher.appearance.SoftShapes.Cookie9).background(tone.container),
                                contentAlignment = Alignment.Center) {
                                Text(letter, color = tone.onContainer, style = com.jake.duolauncher.appearance.Expressive.badge, maxLines = 1)
                            }
                            else Row(Modifier.height(34.dp).clip(Corner.pill).background(tone.container).padding(start = 14.dp, end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(letter, color = tone.onContainer, style = UnoType.subheadline.copy(fontWeight = FontWeight.Bold), maxLines = 1)
                                Spacer(Modifier.width(8.dp))
                                Box(Modifier.size(24.dp).clip(androidx.compose.foundation.shape.CircleShape).background(tone.onContainer), contentAlignment = Alignment.Center) {
                                    Text("${entries.size}", color = tone.container, style = UnoType.caption2.copy(fontWeight = FontWeight.Bold), maxLines = 1)
                                }
                            }
                            if (glass) HorizontalDivider(Modifier.weight(1f).padding(start = 12.dp), color = Color.White.copy(alpha = .18f))
                        }
                    
                    }
                    // On glass the header scrolls with its rows: only its badge is opaque, so pinned to the top the rows passing under it showed
                    // round the badge (an icon's top edge above "Productivity"). Off glass the panel is solid and the header stays pinned.
                    if (glass) item(key = "heading-$letter") { heading() } else stickyHeader(key = "heading-$letter") { heading() }
                    items(entries, key = { it.id }) { app ->
                        val isPinned = app.id in pinned
                        val launchBounds = remember { android.graphics.Rect() }
                        val dragModifier = if (drag != null) Modifier.dropRegion(drag, DropTarget.Library(app.id), app.id, page) else Modifier
                        val click = { if (editing) onPin(app.id, !isPinned) else onLaunchFrom(app, launchBounds) }
                        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).then(dragModifier).clip(LibraryRowShape).testTag("library-app-${app.id}")
                            .then(if (drag == null) Modifier.combinedClickable(onClick = click, onLongClick = { onActions(app) })
                                else Modifier.clickable(onClick = click).semantics { onLongClick("App options") { onActions(app); true } })
                            .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Image(app.image, null, Modifier.size(40.dp)
                                .onGloballyPositioned { launchBounds.set(it.boundsInWindow().toAndroidBounds()) }.glassIcon(lift = false).clip(Corner.icon))
                            // The Dune name, then the app's own one-line description: "Mentat" alone tells a new person nothing.
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(app.label, maxLines = 2, overflow = TextOverflow.Ellipsis, style = UnoType.subheadline)
                                app.description?.let {
                                    Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, color = ink.copy(alpha = .55f), style = UnoType.caption1)
                                }
                            }
                            if (editing) IconButton(onClick = { onPin(app.id, !isPinned) }, Modifier.testTag("pin-${app.id}")) {
                                Icon(if (isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                                    if (isPinned) "Remove ${app.label} from home" else "Pin ${app.label} to home",
                                    tint = if (isPinned) MaterialTheme.colorScheme.primary else ink.copy(alpha = .5f),
                                    modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
                if (suggestions.isNotEmpty()) {
                    item("handoff-header") {
                        Text(stringResource(com.jake.duolauncher.R.string.look_elsewhere), Modifier.padding(top = 12.dp, bottom = 4.dp), color = ink.copy(alpha = .6f), style = UnoType.caption1.copy(fontWeight = FontWeight.SemiBold))
                    }
                    items(suggestions, key = { "handoff-${it.kind}-${it.packageName}" }) { target ->
                        HandoffRow(target, ink, Modifier.clickable { handoff?.open(target, query) })
                    }
                }
                if (contacts.isNotEmpty()) {
                    item("contacts-header") {
                        Text(stringResource(com.jake.duolauncher.R.string.contacts), Modifier.padding(top = 12.dp, bottom = 4.dp),
                            color = ink.copy(alpha = .6f), style = UnoType.caption1.copy(fontWeight = FontWeight.SemiBold))
                    }
                    items(contacts, key = { "contact-${it.id}" }) { contact ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(LibraryRowShape).clickable { onContact(contact) }
                            .testTag("contact-${contact.id}").padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(40.dp).background(ink.copy(alpha = .14f), androidx.compose.foundation.shape.CircleShape),
                                contentAlignment = Alignment.Center) {
                                Text(contact.name.firstOrNull()?.uppercase() ?: "?", color = ink, fontWeight = FontWeight.SemiBold)
                            }
                            Text(contact.name, Modifier.weight(1f).padding(start = 12.dp), maxLines = 1, style = UnoType.subheadline)
                        }
                    }
                }
            }
        }
    }
    }
}

/** Rows and cards in the library nest in its panel: the panel's 32 dp corner less the 16 dp they sit in from its edge. */
private val LibraryRowShape = Corner.inside(32.dp, 16.dp)

/**
 * The Categories view: a tile for each category, two across, each the face of a 2 by 2 large folder (its first apps at full size, the rest
 * in a small cluster) with the category's name under it. A tile held and dragged is carried by the launcher's own drag (see LauncherScreen):
 * here the other tiles make room where it would go, gliding on Home's spring, and the order is saved when it is let go here. Taken to the left
 * edge, the page turns to Home, where it lands as a large folder.
 */
@Composable
private fun CategoryGrid(order: List<String>, groups: Map<String, List<AppEntry>>, drag: HomeDragState?, page: Int?, ink: Color, onOpen: (String) -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    BoxWithConstraints(Modifier.fillMaxWidth().onGloballyPositioned { origin = it.positionInRoot() }.testTag("library-category-grid")) {
        val gap = 14.dp
        val tileW = (maxWidth - gap) / LibraryCategoryRules.COLUMNS
        val rowH = tileW + 26.dp + gap
        val tilePx = with(density) { tileW.toPx() }; val gapPx = with(density) { gap.toPx() }; val rowPx = with(density) { rowH.toPx() }
        fun place(index: Int) = androidx.compose.ui.geometry.Offset((index % LibraryCategoryRules.COLUMNS) * (tilePx + gapPx), (index / LibraryCategoryRules.COLUMNS) * rowPx)
        val dragged = drag?.source?.category?.takeIf { drag.active && it in order }
        // Where the held tile would go: the place nearest the finger. Read in derived state, so only a change of place recomposes the grid.
        val shown by remember(order, dragged, drag) { derivedStateOf {
            if (dragged == null || drag?.moved != true) order
            else LibraryCategoryRules.slotUnder(drag.pointer - origin, order.indices.map { i ->
                androidx.compose.ui.geometry.Rect(place(i), androidx.compose.ui.geometry.Size(tilePx, tilePx)) })
                ?.let { LibraryCategoryRules.move(order, dragged, it) } ?: order
        } }
        SideEffect { LibraryCategoryDrag.previewOrder = if (dragged != null) shown else null }
        Box(Modifier.fillMaxWidth().height(rowH * ((order.size + 1) / LibraryCategoryRules.COLUMNS))) {
            order.forEach { name ->
                val apps = groups[name] ?: return@forEach
                key(name) {
                    val at = place(shown.indexOf(name).coerceAtLeast(0))
                    val offset by androidx.compose.animation.core.animateIntOffsetAsState(
                        androidx.compose.ui.unit.IntOffset(at.x.toInt(), at.y.toInt()), HomeMotion.offset, label = "category tile")
                    Column(Modifier.offset { offset }.width(tileW).alpha(if (name == dragged && drag?.moved == true) 0f else 1f),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        com.jake.duolauncher.folders.LargeFolderTile(apps, Modifier.fillMaxWidth().aspectRatio(1f)
                            .then(if (drag != null) Modifier.dropRegion(drag, DropTarget.Library("category:$name"), page = page, category = name) else Modifier)
                            .semantics { contentDescription = name }.testTag("library-category-$name"), onOpenOptions = { onOpen(name) })
                        Text(name, Modifier.padding(top = 6.dp), color = ink, style = UnoType.caption1, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
