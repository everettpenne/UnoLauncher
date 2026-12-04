package com.jake.duolauncher

import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import com.jake.duolauncher.island.*
import com.jake.duolauncher.feed.*
import com.jake.duolauncher.search.*
import com.jake.duolauncher.panel.*
import com.jake.duolauncher.appearance.*
import com.jake.duolauncher.folders.*
import com.jake.duolauncher.widgets.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput

@Composable
internal fun AppPicker(apps: List<AppEntry>, dockSlot: Int?, onSelect: (AppEntry) -> Unit, onClear: () -> Unit,
    onLongClick: (AppEntry) -> Unit, canSelect: (AppEntry) -> Boolean = { true }, blockedHint: String? = null,
    title: String? = null) {
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = remember(apps, query) { apps.filter { it.label.contains(query.trim(), ignoreCase = true) } }
    Column(Modifier.fillMaxWidth().fillMaxHeight(.88f).padding(horizontal = 24.dp).imePadding()) {
        Text(title ?: if (dockSlot == null) "Your apps" else "Dock position ${dockSlot + 1}", style = com.jake.duolauncher.appearance.Heads.sheet)
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(vertical = 16.dp).testTag("search-field"),
            placeholder = { Text(stringResource(com.jake.duolauncher.R.string.search_apps)) }, leadingIcon = { Icon(Icons.Rounded.Search, null) }, singleLine = true,
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear search") } }, shape = Corner.medium)
        if (dockSlot != null) GlassButton(onClick = onClear) { Text(stringResource(com.jake.duolauncher.R.string.leave_this_position_empty)) }
        if (blockedHint != null) Text(blockedHint, color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp).testTag("dock-full-guidance"))
        LazyColumn(Modifier.weight(1f)) {
            if (filtered.isEmpty()) item { Text(stringResource(com.jake.duolauncher.R.string.no_apps_found), Modifier.padding(vertical = 24.dp)) }
            items(filtered, key = { it.id }) { app ->
                val enabled = canSelect(app)
                Row(Modifier.fillMaxWidth().testTag("picker-app-${app.id}")
                    .combinedClickable(enabled = enabled, onClick = { onSelect(app) }, onLongClick = { onLongClick(app) })
                    .alpha(if (enabled) 1f else .45f)
                    .padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(app.image, null, Modifier.size(44.dp).clip(Corner.icon))
                    Text(app.label, Modifier.padding(start = 16.dp).weight(1f), maxLines = 2)
                    if (dockSlot != null && enabled) Icon(Icons.Rounded.Add, "Choose ${app.label}")
                }
            }
        }
    }
}

@Composable
internal fun SettingSlider(label: String, valueLabel: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(Modifier.padding(top = 16.dp)) {
        Row { Text(label, Modifier.weight(1f)); Text(valueLabel, color = MaterialTheme.colorScheme.secondary) }
        Slider(value, onChange, valueRange = range, modifier = Modifier.semantics { contentDescription = label })
    }
}

@Composable
internal fun WidgetActions(
    placement: WidgetPlacement,
    constraints: WidgetSpanConstraints?,
    /** The iOS layout: the widget is resized by choosing Small, Medium or Large (see IosWidgetSizes), not cell by cell. */
    iosSizes: Boolean = false,
    canConfigure: Boolean,
    onConfigure: () -> Unit,
    isValid: (Int, Int) -> Boolean,
    onResize: (Int, Int) -> Unit,
    onStartResize: (Int, Int) -> Unit,
    onMoveToPage: (Int) -> Boolean,
    homePages: Int,
    onReplace: () -> Unit,
    onRemove: () -> Unit,
    onClose: () -> Unit,
    /** The widget's own style (null: it follows [defaultStyle]) and how to change it. */
    ownStyle: WidgetStyle? = null,
    defaultStyle: WidgetStyle = WidgetStyle.CARD,
    onStyle: ((WidgetStyle?) -> Unit)? = null,
    stackMembers: List<Pair<Int, String>> = emptyList(),
    onStackWith: (() -> Unit)? = null,
    onRemoveFromStack: (Int) -> Unit = {},
    onEditFolder: (() -> Unit)? = null,
    /** The widget drawn as it is on Home, at the top of the sheet. */
    preview: (@Composable () -> Unit)? = null,
    /** The widget's name, under the title, so it is clear which widget is being changed. */
    widgetName: String = "",
    /** The face it shows, for a widget in a family (WidgetFamilies): a line under its name ("Clock", then "Analog"). */
    faceName: String = "",
    /** Switches the widget on a page (0: the widget itself, or a stack's first; then each stacked widget) to another face of its family. */
    onFace: ((page: Int, newId: Int) -> Unit)? = null,
) {
    val sheetMaxHeight = with(LocalDensity.current) {
        (LocalWindowInfo.current.containerSize.height * .88f).toDp()
    }
    var width by remember(placement.slot, placement.spanX) { mutableIntStateOf(placement.spanX) }
    var height by remember(placement.slot, placement.spanY) { mutableIntStateOf(placement.spanY) }
    val minWidth = constraints?.minimum?.width ?: 2
    val minHeight = constraints?.minimum?.height ?: 2
    val maxWidth = minOf(GRID_COLUMNS - placement.column, constraints?.maximum?.width ?: GRID_COLUMNS)
    val maxHeight = minOf(GRID_ROWS - placement.row, constraints?.maximum?.height ?: GRID_ROWS)
    val feasible = placement.page >= -1 && placement.row in 0 until GRID_ROWS &&
        !(placement.id >= 0 && constraints == null) && minWidth <= maxWidth && minHeight <= maxHeight
    val valid = feasible && isValid(width, height)
    val lookContext = androidx.compose.ui.platform.LocalContext.current
    remember { com.jake.duolauncher.widgets.WidgetLooks.load(lookContext); true }
    val inflatable = com.jake.duolauncher.widgets.WidgetLookRules.eligible(placement.id) && stackMembers.isEmpty()
    // A stack's pages choose their looks below (Looks); the stack itself has one tile, its Style, whatever its first widget's look.
    val inflated = stackMembers.isEmpty() && com.jake.duolauncher.widgets.WidgetLooks.resolve(placement.slot, placement.id) != null
    // Three tabs, as a phone's widget editor groups it: how it looks, how big it is, and where it sits. The widget stays in view above them.
    var tab by rememberSaveable(placement.slot) { mutableStateOf(CustomizeTab.LOOK) }
    Column(Modifier.fillMaxWidth().heightIn(max = sheetMaxHeight).padding(horizontal = 24.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
                Text(stringResource(com.jake.duolauncher.R.string.widget_options), style = com.jake.duolauncher.appearance.Heads.sheet)
                if (widgetName.isNotBlank()) Text(widgetName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("widget-customize-name"))
                if (faceName.isNotBlank()) Text(faceName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("widget-customize-face"))
            }
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Close Customize") }
        }
        // The widget itself, live, pinned above the choices: every choice changes it here at once. A screen reader hears what it is.
        val previewLabel = stringResource(com.jake.duolauncher.R.string.customize_preview, if (faceName.isBlank()) widgetName else "$widgetName, $faceName")
        preview?.let { Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).clearAndSetSemantics { contentDescription = previewLabel }
            .testTag("widget-customize-preview"), contentAlignment = Alignment.Center) { it() } }
        SegmentRow(CustomizeTab.entries, tab, { it.label }, { "widget-customize-tab-${it.name.lowercase()}" }) { tab = it }
        // A steady height whatever tab is open, so the sheet does not jump as tabs change.
        Column(Modifier.weight(1f, fill = false).heightIn(min = 300.dp).verticalScroll(rememberScrollState()).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (tab) {
                CustomizeTab.LOOK -> {
                    // First, which face it shows, for a widget in a family: the rest of the sheet (its look, tile, shape, persona) follows the
                    // face chosen, since choosing one changes the widget's id and keeps everything else.
                    onFace?.let { FaceChoices(placement, stackMembers, widgetName, it) }
                    if (inflatable) InflatedLookChoices(placement.slot, "${placement.slot}", lookContext)
                    // What the widget sits on: pictures of each tile, not their names alone.
                    if (inflated) {
                        val tile = com.jake.duolauncher.widgets.WidgetLooks.tile(placement.slot)
                        CustomizeHeading(stringResource(com.jake.duolauncher.R.string.widget_style), "What the widget sits on.")
                        SwatchGrid(Modifier.testTag("widget-tile-${placement.slot}")) {
                            SwatchTile(stringResource(com.jake.duolauncher.R.string.widget_style_plate), tile == null, "widget-tile-plate-${placement.slot}",
                                { com.jake.duolauncher.widgets.WidgetLooks.setTile(lookContext, placement.slot, null) }, it) { StyleSample(null) }
                            widgetStyleChoices().forEach { style ->
                                SwatchTile(widgetStyleName(style), tile == style, "widget-tile-${style.name.lowercase()}-${placement.slot}",
                                    { com.jake.duolauncher.widgets.WidgetLooks.setTile(lookContext, placement.slot, style) }, it) { StyleSample(style) }
                            }
                        }
                    } else onStyle?.let { change ->
                        CustomizeHeading(stringResource(com.jake.duolauncher.R.string.widget_style), "What the widget sits on.")
                        // Default is named and drawn as Home draws it: with Reduce Transparency a glass default is a card, and below Android 13
                        // Hyper Glass is glass (as WidgetSlot resolves it), not the launcher-wide setting as it is saved.
                        val drawnDefault = WidgetStyleRules.available(defaultStyle, com.jake.duolauncher.appearance.UnoAesthetic.glass,
                            com.jake.duolauncher.appearance.UnoAesthetic.hyperAvailable)
                        SwatchGrid(Modifier.testTag("widget-style-${placement.slot}")) {
                            SwatchTile(stringResource(com.jake.duolauncher.R.string.widget_style_default, widgetStyleName(drawnDefault)), ownStyle == null,
                                "widget-style-default-${placement.slot}", { change(null) }, it) { StyleSample(drawnDefault) }
                            // A large folder needs a container (folderSurface draws No tile as Frosted), so it is not offered No tile.
                            widgetStyleChoices().filter { placement.id != FOLDER_WIDGET || it != WidgetStyle.NONE }.forEach { style ->
                                SwatchTile(widgetStyleName(style), ownStyle == style, "widget-style-${style.name.lowercase()}-${placement.slot}", { change(style) }, it) { StyleSample(style) }
                            }
                        }
                    }
                    // A Material shape for a small square Uno widget; where it can't have one, say why instead of hiding the choice without a word.
                    if (WidgetShapeRules.eligible(placement.id) && stackMembers.isEmpty()) {
                        val shapeContext = androidx.compose.ui.platform.LocalContext.current
                        val ownShape = WidgetShapes.own(placement.slot) ?: WidgetShape.DEFAULT
                        val reason = when {
                            !com.jake.duolauncher.appearance.Expression.now.widgetShapes -> "Shapes come with Appearance › Style set to Balanced or Expressive."
                            placement.spanX != placement.spanY -> "Shapes are for square widgets. Make it square under Size to choose one."
                            else -> null
                        }
                        CustomizeHeading(stringResource(com.jake.duolauncher.R.string.widget_shape), reason)
                        if (reason == null) SwatchGrid(Modifier.testTag("widget-shape-${placement.slot}")) {
                            WidgetShape.entries.forEach { shape ->
                                SwatchTile(shape.label, ownShape == shape, "widget-shape-${shape.name.lowercase()}-${placement.slot}",
                                    { WidgetShapes.set(shapeContext, placement.slot, shape) }, it) { ShapeSample(shape) }
                            }
                        }
                    }
                    // The assistant's blob: where its moods take their colours from.
                    if (placement.id == com.jake.duolauncher.widgets.UnoWidgets.BLOB && stackMembers.isEmpty()) {
                        val look = com.jake.duolauncher.widgets.BlobLook.of(com.jake.duolauncher.widgets.WidgetData.get(placement.slot, "look"))
                        CustomizeHeading("Form", "The dithered creature, or a smooth orb of drifting colour. Both show the same moods, eyes, sleep and reactions; the orb asks less of the processor.")
                        SwatchGrid(Modifier.testTag("blob-look-${placement.slot}")) {
                            com.jake.duolauncher.widgets.BlobLook.entries.forEach { kind ->
                                SwatchTile(kind.label, look == kind, "blob-look-${kind.name.lowercase()}-${placement.slot}",
                                    { com.jake.duolauncher.widgets.WidgetData.set(placement.slot, "look", kind.name) }, it) { BlobLookSample(kind) }
                            }
                        }
                        val chosen = com.jake.duolauncher.widgets.BlobColourSource.of(com.jake.duolauncher.widgets.WidgetData.get(placement.slot, "colours"))
                        CustomizeHeading("Colours", "Where its moods take their colours from: its own, the phone's Material You colours, or your wallpaper's. Something going wrong is always red.")
                        SwatchGrid(Modifier.testTag("blob-colours-${placement.slot}")) {
                            com.jake.duolauncher.widgets.BlobColourSource.entries.forEach { source ->
                                SwatchTile(source.label, chosen == source, "blob-colours-${source.name.lowercase()}-${placement.slot}",
                                    { com.jake.duolauncher.widgets.WidgetData.set(placement.slot, "colours", source.name) }, it) { BlobColourSample(source) }
                            }
                        }
                    }
                    // A stack: a look for each of its widgets that has an inflated face, kept with it as it joins or leaves the stack. Its figures
                    // are drawn on the stack's one tile (its Style, above), so no plate or tile is chosen here.
                    if (stackMembers.isNotEmpty()) {
                        val codes = stackMembers.map { it.first }
                        val lookPages = (listOf(widgetName.ifBlank { "First widget" }) + stackMembers.map { it.second }).withIndex()
                            .filter { (page, _) -> com.jake.duolauncher.widgets.WidgetLookRules.eligible(WidgetShapeRules.stackWidgetId(placement.id, page, codes)) }
                        if (lookPages.isNotEmpty()) {
                            CustomizeHeading(stringResource(com.jake.duolauncher.R.string.widget_stack_looks), stringResource(com.jake.duolauncher.R.string.widget_stack_looks_detail))
                            lookPages.forEach { (page, name) ->
                                Text(name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                InflatedLookChoices(WidgetShapeRules.stackKey(placement.slot, page, codes), "${placement.slot}-$page", lookContext)
                            }
                        }
                    }
                    // A stack: a shape for each of its widgets that can have one. The stack takes the shape of the widget it shows, and
                    // morphs from one to the next as it turns.
                    if (stackMembers.isNotEmpty()) {
                        val shapeContext = androidx.compose.ui.platform.LocalContext.current
                        val codes = stackMembers.map { it.first }
                        val pages = (listOf(widgetName.ifBlank { "First widget" }) + stackMembers.map { it.second }).withIndex()
                            .filter { (page, _) -> WidgetShapeRules.eligible(WidgetShapeRules.stackWidgetId(placement.id, page, codes)) }
                        if (pages.isNotEmpty()) {
                            val reason = when {
                                !com.jake.duolauncher.appearance.Expression.now.widgetShapes -> "Shapes come with Appearance › Style set to Balanced or Expressive."
                                placement.spanX != placement.spanY -> "Shapes are for square widgets. Make the stack square under Size to choose them."
                                else -> null
                            }
                            CustomizeHeading("Shapes", reason ?: "Each widget in the stack can have its own. The stack changes shape as it turns from one to the next.")
                            if (reason == null) pages.forEach { (page, name) ->
                                val key = WidgetShapeRules.stackKey(placement.slot, page, codes)
                                val own = WidgetShapes.own(key) ?: WidgetShape.DEFAULT
                                Text(name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                SwatchGrid(Modifier.testTag("widget-stack-shape-${placement.slot}-$page")) {
                                    WidgetShape.entries.forEach { shape ->
                                        SwatchTile(shape.label, own == shape, "widget-stack-shape-${shape.name.lowercase()}-${placement.slot}-$page",
                                            { WidgetShapes.set(shapeContext, key, shape) }, it) { ShapeSample(shape) }
                                    }
                                }
                            }
                        }
                    }
                    // Its persona: typeface, colour, title and lively figures (widgets/WidgetPersonaEditor.kt). A widget on its own only, for now.
                    if (com.jake.duolauncher.widgets.WidgetPersonas.keepsData(placement.id) && stackMembers.isEmpty()) {
                        // What only this widget has to choose (a clock's layout, a dial, dice, a breathing pattern), above what every widget has.
                        if (com.jake.duolauncher.widgets.hasOwnChoices(placement.id)) com.jake.duolauncher.widgets.WidgetOwnChoices(placement.slot, placement.id)
                        com.jake.duolauncher.widgets.WidgetPersonaSection(placement.slot, placement.id)
                    }
                    // A stack: each of its widgets has its own choices and its own persona, kept under that widget's own data. The Big Type
                    // clock's layout and colour used to be in a dialog a tap opened; with that gone, a clock in a stack had no editor at all.
                    if (stackMembers.isNotEmpty()) {
                        val codes = stackMembers.map { it.first }
                        (listOf(widgetName.ifBlank { "First widget" }) + stackMembers.map { it.second }).forEachIndexed { page, name ->
                            val pageId = WidgetShapeRules.stackWidgetId(placement.id, page, codes)
                            val dataSlot = if (page == 0) placement.slot else codes.getOrNull(page - 1)?.takeIf(StackRules::isUno)?.let(StackRules::unoSlot)
                            if (dataSlot != null && com.jake.duolauncher.widgets.WidgetPersonas.keepsData(pageId)) {
                                Text(name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1,
                                    modifier = Modifier.padding(top = 8.dp))
                                if (com.jake.duolauncher.widgets.hasOwnChoices(pageId)) com.jake.duolauncher.widgets.WidgetOwnChoices(dataSlot, pageId)
                                com.jake.duolauncher.widgets.WidgetPersonaSection(dataSlot, pageId)
                            }
                        }
                    }
                    if (onStyle != null || inflatable) GlassButton(onClick = {
                        onStyle?.invoke(null); WidgetShapes.set(lookContext, placement.slot, null); com.jake.duolauncher.widgets.WidgetLooks.clear(lookContext, placement.slot)
                        com.jake.duolauncher.widgets.WidgetPersonas.clear(placement.slot)
                        // And each stacked widget's own shape and look, kept under its stack key. Only Uno's: an app's widget's key is its
                        // Android id, which may be another widget's slot number.
                        stackMembers.map { it.first }.filter(StackRules::isUno).forEach { code ->
                            WidgetShapes.set(lookContext, code, null); com.jake.duolauncher.widgets.WidgetLooks.clear(lookContext, code)
                            com.jake.duolauncher.widgets.WidgetPersonas.clear(StackRules.unoSlot(code))
                        }
                    }, modifier = Modifier.fillMaxWidth().testTag("widget-reset-look-${placement.slot}")) { Text(stringResource(com.jake.duolauncher.R.string.customize_reset_look)) }
                }
                CustomizeTab.SIZE -> {
                    if (iosSizes) {
                        // The iOS sizes this widget allows, in the room it has from where it sits, as pictures of their size; one tap applies.
                        val room = WidgetSpanConstraints(WidgetSpan(minWidth, minHeight), WidgetSpan(minWidth, minHeight), WidgetSpan(maxWidth, maxHeight), true, true)
                        val sizes = IosWidgetSizes.allowed(room)
                        CustomizeHeading(stringResource(com.jake.duolauncher.R.string.resize), "Greyed sizes don't fit where it sits.")
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.selectableGroup().testTag("widget-ios-sizes")) {
                            IosWidgetSizes.ALL.forEach { size ->
                                val current = size.width == placement.spanX && size.height == placement.spanY
                                val possible = feasible && size in sizes && (current || isValid(size.width, size.height))
                                SwatchTile("${IosWidgetSizes.label(size)} · ${size.width}×${size.height}", current, "widget-ios-size-${size.width}x${size.height}",
                                    { if (possible && !current) { onResize(size.width, size.height); onClose() } }, Modifier.weight(1f), enabled = possible) { SizeSample(size.width, size.height) }
                            }
                        }
                        if (sizes.isEmpty()) Text(stringResource(com.jake.duolauncher.R.string.widget_no_ios_size), style = MaterialTheme.typography.bodySmall)
                    } else {
                        CustomizeHeading(stringResource(com.jake.duolauncher.R.string.resize), "Drag its corner on Home, or set the cells here.")
                        GlassButton(enabled = feasible, prominent = true, onClick = { onStartResize(width, height) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(stringResource(com.jake.duolauncher.R.string.resize_on_home))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) { SizeSample(width, height) }
                            Column(Modifier.weight(1f)) {
                                SizeStepper(stringResource(com.jake.duolauncher.R.string.width), "$width columns", constraints?.canResizeHorizontally != false && feasible,
                                    { width = (width - 1).coerceAtLeast(minWidth) }, { width = (width + 1).coerceAtMost(maxWidth) }, "widget width")
                                SizeStepper(stringResource(com.jake.duolauncher.R.string.height), "$height rows", constraints?.canResizeVertically != false && feasible,
                                    { height = (height - 1).coerceAtLeast(minHeight) }, { height = (height + 1).coerceAtMost(maxHeight) }, "widget height")
                            }
                        }
                        if (!valid) Text(stringResource(com.jake.duolauncher.R.string.that_size_overlaps_another_item_or), color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall)
                        GlassButton(enabled = valid && (width != placement.spanX || height != placement.spanY), onClick = { onResize(width, height); onClose() },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(com.jake.duolauncher.R.string.apply_size)) }
                    }
                    if (!feasible) Text(stringResource(com.jake.duolauncher.R.string.move_this_widget_into_the_six), color = MaterialTheme.colorScheme.error)
                    Text(stringResource(com.jake.duolauncher.R.string.sizes_that_overlap_another_item_are), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                CustomizeTab.ARRANGE -> {
                    CustomizeHeading("Page", "Moves it to the first space that fits on that page.")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(homePages) { page ->
                            GlassChip(placement.page == page, onClick = { if (placement.page != page) onMoveToPage(page) }, label = { Text("Page ${page + 1}") },
                                modifier = Modifier.testTag("widget-move-${placement.slot}-page-$page"))
                        }
                    }
                    onEditFolder?.let { ActionRow(Icons.Rounded.Folder, "Choose folder apps", it, Modifier.testTag("widget-folder-apps-${placement.slot}")) }
                    if (canConfigure) ActionRow(Icons.Rounded.Settings, "Widget settings", onConfigure, Modifier.testTag("widget-settings-${placement.slot}"))
                    if (onStackWith != null || stackMembers.isNotEmpty()) CustomizeHeading("Stack", "Swipe up or down on a stack to change widget.")
                    onStackWith?.let { ActionRow(Icons.Rounded.Layers, "Stack another widget here", it, Modifier.testTag("widget-stack-${placement.slot}")) }
                    // A stack can turn itself to the widget usually looked at about now. It learns from the turns made by hand, so switching it on
                    // also switches Home's learning on (Home Screen settings says what that keeps, and forgets it).
                    if (stackMembers.isNotEmpty()) {
                        val smartContext = androidx.compose.ui.platform.LocalContext.current
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("widget-smart-${placement.slot}")) {
                            val smart = placement.slot in WidgetStacks.smart
                            GlassChip(smart, onClick = {
                                WidgetStacks.setSmart(placement.slot, !smart)
                                if (!smart && !HomeHabits.learning) HomeHabits.setLearning(smartContext, true)
                            }, label = { Text(stringResource(com.jake.duolauncher.R.string.stack_smart_rotate)) }, modifier = Modifier.testTag("widget-smart-chip-${placement.slot}"))
                        }
                        Text(stringResource(com.jake.duolauncher.R.string.stack_smart_rotate_detail),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    stackMembers.forEach { (memberId, label) ->
                        ActionRow(Icons.Rounded.RemoveCircleOutline, "Remove $label from this stack", { onRemoveFromStack(memberId) },
                            Modifier.testTag("widget-unstack-$memberId"), tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        // Always in reach, whatever tab is open.
        HorizontalDivider(Modifier.padding(top = 8.dp))
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassButton(onClick = onReplace, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Icon(Icons.Rounded.FindReplace, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(com.jake.duolauncher.R.string.replace))
            }
            GlassButton(onClick = onRemove, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("widget-remove-${placement.slot}")) {
                Icon(Icons.Rounded.DeleteOutline, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error); Spacer(Modifier.width(6.dp))
                Text(stringResource(com.jake.duolauncher.R.string.remove), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/**
 * Customize › Look › Face: a tile for each face of the widget's family, drawn as its real face on sample data, the one it shows selected. A
 * stack gets a row for each of its widgets that is in a family, as its Shapes do (page 0 is its first widget, then each one stacked on it).
 */
@Composable
private fun FaceChoices(placement: WidgetPlacement, stackMembers: List<Pair<Int, String>>, widgetName: String, onFace: (Int, Int) -> Unit) {
    val codes = stackMembers.map { it.first }
    val pages = (listOf(widgetName) + stackMembers.map { it.second }).withIndex().mapNotNull { (page, name) ->
        val id = WidgetShapeRules.stackWidgetId(placement.id, page, codes)
        WidgetFamilies.of(id)?.let { Triple(page, name, id) }
    }
    if (pages.isEmpty()) return
    if (stackMembers.isEmpty()) CustomizeHeading(stringResource(com.jake.duolauncher.R.string.widget_face_heading),
        stringResource(com.jake.duolauncher.R.string.widget_face_detail))
    else CustomizeHeading(stringResource(com.jake.duolauncher.R.string.widget_faces_heading), stringResource(com.jake.duolauncher.R.string.widget_faces_detail))
    pages.forEach { (page, name, id) ->
        if (stackMembers.isNotEmpty()) Text(name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        SwatchGrid(Modifier.testTag("widget-faces-${placement.slot}-$page")) {
            WidgetFamilies.faces(id).forEach { face ->
                SwatchTile(stringResource(face.nameRes), face.id == id, "widget-face-${face.id}-${placement.slot}-$page",
                    { if (face.id != id) onFace(page, face.id) }, it, height = 96.dp) { FaceSample(face.id) }
            }
        }
    }
}

/** A face drawn small: its real face, as the widget picker draws it (sample data, no taps), at a card's size and scaled down to the tile. */
@Composable
private fun FaceSample(id: Int) {
    // As big as the tile's picture allows, square, so a narrow phone's three-across tiles do not cut its edges off.
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    val side = 150.dp; val shown = minOf(maxWidth, maxHeight, 76.dp)
    Box(Modifier.size(shown).clip(Corner.small).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Box(Modifier.requiredSize(side).graphicsLayer { scaleX = shown / side; scaleY = shown / side }) {
            PlacementBuiltinFace(id, null, WidgetSpan(2, 2))
        }
        // Above the face, so a touch is the tile's (choose this face) and never reaches a button drawn inside the face.
        Box(Modifier.matchParentSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } })
    }
    }
}

/** Look (Standard or Inflated) and, once inflated, its colour and lettering, for the widget whose look is kept under [key]: a widget's slot,
 *  or a stack member's stack key. [tag] ends the test tags. */
@Composable
private fun InflatedLookChoices(key: Int, tag: String, lookContext: android.content.Context) {
    run {
        CustomizeHeading(stringResource(com.jake.duolauncher.R.string.widget_look), "Inflated gives it big, puffy figures.")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.selectableGroup().testTag("widget-look-$tag")) {
            com.jake.duolauncher.widgets.WidgetLook.entries.forEach { look ->
                val isInflated = look == com.jake.duolauncher.widgets.WidgetLook.INFLATED
                SwatchTile(stringResource(if (isInflated) com.jake.duolauncher.R.string.widget_look_inflated else com.jake.duolauncher.R.string.widget_look_standard),
                    com.jake.duolauncher.widgets.WidgetLooks.look(key) == look, "widget-look-${look.name.lowercase()}-$tag",
                    { com.jake.duolauncher.widgets.WidgetLooks.setLook(lookContext, key, look) }, Modifier.weight(1f), height = 64.dp) {
                    LookSample(isInflated, com.jake.duolauncher.widgets.WidgetLooks.palette(key))
                }
            }
        }
    }
    if (com.jake.duolauncher.widgets.WidgetLooks.look(key) == com.jake.duolauncher.widgets.WidgetLook.INFLATED) {
        CustomizeHeading(stringResource(com.jake.duolauncher.R.string.widget_look_colour))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.horizontalScroll(rememberScrollState()).selectableGroup().testTag("widget-palette-$tag")) {
            com.jake.duolauncher.widgets.InflatedPalette.entries.forEach { palette ->
                val on = com.jake.duolauncher.widgets.WidgetLooks.palette(key) == palette
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clip(Corner.medium)
                    .selectable(on, role = Role.RadioButton) { com.jake.duolauncher.widgets.WidgetLooks.setPalette(lookContext, key, palette) }
                    .semantics(mergeDescendants = true) { }
                    .testTag("widget-palette-${palette.name.lowercase()}-$tag").padding(4.dp)) {
                    Box(Modifier.size(44.dp).border(if (on) 3.dp else 0.dp, launcherAccent().first, CircleShape).padding(if (on) 5.dp else 0.dp)
                        .clip(CircleShape).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(palette.deepColor, palette.paleColor))))
                    Text(palette.label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        CustomizeHeading(stringResource(com.jake.duolauncher.R.string.widget_look_lettering), "How the figures sit together.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("widget-lettering-$tag")) {
            com.jake.duolauncher.widgets.InflatedLettering.entries.forEach { lettering ->
                GlassChip(com.jake.duolauncher.widgets.WidgetLooks.lettering(key) == lettering,
                    onClick = { com.jake.duolauncher.widgets.WidgetLooks.setLettering(lookContext, key, lettering) },
                    label = { Text(lettering.label) },
                    modifier = Modifier.testTag("widget-lettering-${lettering.name.lowercase()}-$tag"))
            }
        }
    }
}

/** Customize's tabs. */
internal enum class CustomizeTab(val label: String) { LOOK("Look"), SIZE("Size"), ARRANGE("Arrange") }

/**
 * A folder's Style: the tile it is drawn on, for this folder alone. Default follows the launcher-wide tile (Appearance), as every folder does
 * until it chooses; No tile is not offered, since a folder needs a container.
 */
@Composable
internal fun FolderStyleSheet(name: String, ownStyle: WidgetStyle?, defaultStyle: WidgetStyle, onStyle: (WidgetStyle?) -> Unit, onClose: () -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(com.jake.duolauncher.R.string.folder_style), style = com.jake.duolauncher.appearance.Heads.sheet,
                    modifier = Modifier.semantics { heading() })
                Text(name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            GlassButton(onClick = onClose, modifier = Modifier.testTag("folder-style-done")) { Text(stringResource(com.jake.duolauncher.R.string.done)) }
        }
        Text(stringResource(com.jake.duolauncher.R.string.folder_style_detail), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        // Default is named and drawn as Home draws it (see the widget's Style above); No tile is a folder's Frosted.
        val drawnDefault = WidgetStyleRules.available(defaultStyle, com.jake.duolauncher.appearance.UnoAesthetic.glass,
            com.jake.duolauncher.appearance.UnoAesthetic.hyperAvailable).let { if (it == WidgetStyle.NONE) WidgetStyle.FROSTED else it }
        SwatchGrid(Modifier.testTag("folder-style")) {
            SwatchTile(stringResource(com.jake.duolauncher.R.string.widget_style_default, widgetStyleName(drawnDefault)), ownStyle == null,
                "folder-style-default", { onStyle(null) }, it) { StyleSample(drawnDefault) }
            widgetStyleChoices().filter { style -> style != WidgetStyle.NONE }.forEach { style ->
                SwatchTile(widgetStyleName(style), ownStyle == style, "folder-style-${style.name.lowercase()}", { onStyle(style) }, it) { StyleSample(style) }
            }
        }
    }
}

/** A section's name in Customize, with a line saying what it does (or why it can't be used now). */
@Composable
internal fun CustomizeHeading(title: String, detail: String? = null) {
    Column(Modifier.padding(top = 6.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** A small picture of a look: the creature's lumpy, square-pixelled body, or the orb's smooth one. */
@Composable
private fun BlobLookSample(look: com.jake.duolauncher.widgets.BlobLook) {
    androidx.compose.foundation.Canvas(Modifier.size(30.dp)) {
        val teal = Color(0xFF1AA3B8); val pale = Color(0xFF7FE3DC); val deep = Color(0xFF12507A)
        if (look == com.jake.duolauncher.widgets.BlobLook.ORB) {
            drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(listOf(pale, teal, deep), center = androidx.compose.ui.geometry.Offset(size.width * .36f, size.height * .32f), radius = size.width * .8f), size.width * .46f)
        } else {
            val cell = size.width / 8f
            for (y in 0 until 8) for (x in 0 until 8) {
                val dx = x - 3.5f; val dy = y - 3.5f
                if (dx * dx + dy * dy > 14.5f) continue
                drawRect(if ((x + y) % 2 == 0 && x + y < 7) pale else if (x + y > 9) deep else teal, androidx.compose.ui.geometry.Offset(x * cell, y * cell), androidx.compose.ui.geometry.Size(cell, cell))
            }
        }
    }
}

/** Three discs of the colours a blob colour choice draws on: its own teal, violet and orange, the phone's three accents, or the launcher's accent. */
@Composable
private fun BlobColourSample(source: com.jake.duolauncher.widgets.BlobColourSource) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val colours = when (source) {
        com.jake.duolauncher.widgets.BlobColourSource.OWN -> listOf(Color(0xFF1AA3B8), Color(0xFF8A4DFF), Color(0xFFFF8A1F))
        com.jake.duolauncher.widgets.BlobColourSource.MATERIAL -> if (android.os.Build.VERSION.SDK_INT >= 31) listOf(android.R.color.system_accent1_400,
            android.R.color.system_accent2_400, android.R.color.system_accent3_400).map { Color(context.getColor(it)) } else listOf(Color.Gray, Color.Gray, Color.Gray)
        com.jake.duolauncher.widgets.BlobColourSource.WALLPAPER -> launcherAccent().first.let { listOf(it, it.copy(alpha = .7f), it.copy(alpha = .45f)) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { colours.forEach { Box(Modifier.size(14.dp).clip(CircleShape).background(it)) } }
}

/** Swatches three to a row, each given the [Modifier] that sizes it. */
@Composable
internal fun SwatchGrid(modifier: Modifier, content: @Composable (Modifier) -> Unit) {
    // FlowRow with a fixed share each: three across on a phone, so a label of two words fits under its picture.
    BoxWithConstraints(modifier.fillMaxWidth().selectableGroup()) {
        val each = (maxWidth - 24.dp) / 3
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content(Modifier.width(each)) }
    }
}

/** One choice drawn as a picture of itself, its name under it; the chosen one has the accent's ring. */
@Composable
internal fun SwatchTile(label: String, selected: Boolean, tag: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, height: androidx.compose.ui.unit.Dp = 72.dp, picture: @Composable () -> Unit) {
    val accent = launcherAccent().first
    val unavailable = stringResource(com.jake.duolauncher.R.string.customize_does_not_fit)
    // A choice among several, as a screen reader should hear it: its name, whether it is the one chosen, and, when greyed, why.
    Column(modifier.clip(Corner.medium).selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
        .semantics(mergeDescendants = true) { contentDescription = label; if (!enabled) stateDescription = unavailable }
        .testTag(tag).alpha(if (enabled) 1f else .4f).padding(2.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(height).clip(Corner.medium).background(MaterialTheme.colorScheme.onSurface.copy(alpha = .06f))
            .border(if (selected) 3.dp else 1.dp, if (selected) accent else MaterialTheme.colorScheme.onSurface.copy(alpha = .10f), Corner.medium)
            .padding(10.dp), contentAlignment = Alignment.Center) { picture() }
        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2,
            fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold else null, modifier = Modifier.padding(top = 4.dp))
    }
}

/** A tiny tile in a style ([style]; null is an inflated widget's black plate), over a strip of sky so glass reads as glass. */
@Composable
private fun StyleSample(style: WidgetStyle?) {
    val dark = com.jake.duolauncher.appearance.DuoAppearanceRuntime.dark
    Box(Modifier.fillMaxSize().clip(Corner.small).background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF6FA8DC), Color(0xFFE3C79A)))),
        contentAlignment = Alignment.Center) {
        val tile = Modifier.fillMaxSize(.72f)
        when (style) {
            null -> Box(tile.clip(Corner.small).background(Color(0xFF050608)).border(1.dp, Color.White.copy(alpha = .25f), Corner.small))
            WidgetStyle.CARD -> Box(tile.clip(Corner.small).background(if (dark) Color(0xFF1E1E20) else Color.White))
            WidgetStyle.FROSTED -> Box(tile.clip(Corner.small).background(Color.White.copy(alpha = .45f)).border(1.dp, Color.White.copy(alpha = .8f), Corner.small))
            WidgetStyle.GLASS -> Box(tile.clip(Corner.small).background(Color.White.copy(alpha = .14f)).border(1.5.dp, Color.White.copy(alpha = .9f), Corner.small))
            WidgetStyle.HYPER -> Box(tile.clip(Corner.small).background(Color.White.copy(alpha = .10f))
                .border(2.dp, androidx.compose.ui.graphics.Brush.sweepGradient(listOf(Color(0xFFFF5E8A), Color(0xFF3AA6FF), Color(0xFF34C759), Color(0xFFFF5E8A))), Corner.small))
            WidgetStyle.NONE -> Text(stringResource(com.jake.duolauncher.R.string.sample_text), color = Color.White, style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** A Material shape's outline, filled softly. */
@Composable
private fun ShapeSample(shape: WidgetShape) {
    val outline = WidgetShapeRules.outline(shape)?.shape ?: Corner.medium
    Box(Modifier.aspectRatio(1f).fillMaxHeight().clip(outline).background(launcherAccent().first.copy(alpha = .55f)))
}

/** Standard or inflated, as two figures. */
@Composable
private fun LookSample(inflated: Boolean, palette: com.jake.duolauncher.widgets.InflatedPalette) {
    if (inflated) Text(stringResource(com.jake.duolauncher.R.string.sample_figures), style = androidx.compose.ui.text.TextStyle(fontSize = 30.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Black,
        brush = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(palette.deepColor, palette.paleColor))))
    else Text(stringResource(com.jake.duolauncher.R.string.sample_figures), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
}

/** A size as its block on a little grid of cells. */
@Composable
private fun SizeSample(w: Int, h: Int) {
    val ink = MaterialTheme.colorScheme.onSurface
    val accent = launcherAccent().first
    androidx.compose.foundation.Canvas(Modifier.aspectRatio(1f).fillMaxHeight()) {
        val cell = size.minDimension / GRID_COLUMNS
        for (r in 0 until GRID_COLUMNS) for (c in 0 until GRID_COLUMNS)
            drawPath(com.jake.duolauncher.appearance.continuousPath(c * cell + 1.5f, r * cell + 1.5f, cell - 3f, cell - 3f, cell * .2f), ink.copy(alpha = .12f))
        drawPath(com.jake.duolauncher.appearance.continuousPath(1.5f, 1.5f, minOf(w, GRID_COLUMNS) * cell - 3f, minOf(h, GRID_COLUMNS) * cell - 3f, cell * .3f), accent)
    }
}

/** A labelled minus and plus. */
@Composable
private fun SizeStepper(label: String, value: String, enabled: Boolean, onLess: () -> Unit, onMore: () -> Unit, what: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        IconButton(enabled = enabled, onClick = onLess) { Icon(Icons.Rounded.Remove, "Decrease $what") }
        Text(value, Modifier.width(88.dp), textAlign = TextAlign.Center)
        IconButton(enabled = enabled, onClick = onMore) { Icon(Icons.Rounded.Add, "Increase $what") }
    }
}

/** Whether [app] ships with the phone and has not been updated, so Android would refuse to uninstall it. */
internal fun isSystemApp(context: android.content.Context, app: AppEntry): Boolean = runCatching {
    val flags = context.packageManager.getApplicationInfo(app.packageName, 0).flags
    (flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0 && (flags and android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
}.getOrDefault(!app.isWork)

/** The styles a widget can choose for itself, in the order its options show them: Hyper Glass only on Android 13 or later. */
internal fun widgetStyleChoices(): List<WidgetStyle> = listOf(WidgetStyle.CARD, WidgetStyle.FROSTED, WidgetStyle.GLASS, WidgetStyle.HYPER, WidgetStyle.NONE)
    .filter { it != WidgetStyle.HYPER || android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU }

@Composable
internal fun widgetStyleName(style: WidgetStyle): String = stringResource(when (style) {
    WidgetStyle.CARD -> com.jake.duolauncher.R.string.widget_style_card
    WidgetStyle.GLASS -> com.jake.duolauncher.R.string.widget_style_glass
    WidgetStyle.HYPER -> com.jake.duolauncher.R.string.widget_style_hyper
    WidgetStyle.FROSTED -> com.jake.duolauncher.R.string.widget_style_frosted
    WidgetStyle.NONE -> com.jake.duolauncher.R.string.widget_style_none
})
