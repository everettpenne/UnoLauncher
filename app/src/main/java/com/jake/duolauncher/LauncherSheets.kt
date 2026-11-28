package com.jake.duolauncher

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
    Column(Modifier.fillMaxWidth().heightIn(max = sheetMaxHeight).verticalScroll(rememberScrollState())
        .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(com.jake.duolauncher.R.string.widget_options), Modifier.weight(1f), style = com.jake.duolauncher.appearance.Heads.sheet)
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Close Customize") }
        }
        // The widget itself, live, as Pixel's customize screen shows it: every choice below changes it here at once.
        preview?.let { Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("widget-customize-preview"), contentAlignment = Alignment.Center) { it() } }
        onEditFolder?.let { ActionRow(Icons.Rounded.Folder, "Choose folder apps", it, Modifier.testTag("widget-folder-apps-${placement.slot}")) }
        // Look: a widget with an inflated face can take it (and a colour for it). An inflated widget sits on its own black plate, or a tile it chooses.
        val lookContext = androidx.compose.ui.platform.LocalContext.current
        remember { com.jake.duolauncher.widgets.WidgetLooks.load(lookContext); true }
        val inflated = com.jake.duolauncher.widgets.WidgetLooks.resolve(placement.slot, placement.id, stackMembers.isNotEmpty()) != null
        if (com.jake.duolauncher.widgets.WidgetLookRules.eligible(placement.id) && stackMembers.isEmpty()) {
            Text(stringResource(com.jake.duolauncher.R.string.widget_look), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("widget-look-${placement.slot}")) {
                com.jake.duolauncher.widgets.WidgetLook.entries.forEach { look ->
                    GlassChip(com.jake.duolauncher.widgets.WidgetLooks.look(placement.slot) == look,
                        onClick = { com.jake.duolauncher.widgets.WidgetLooks.setLook(lookContext, placement.slot, look) },
                        label = { Text(stringResource(if (look == com.jake.duolauncher.widgets.WidgetLook.INFLATED) com.jake.duolauncher.R.string.widget_look_inflated
                            else com.jake.duolauncher.R.string.widget_look_standard)) },
                        modifier = Modifier.testTag("widget-look-${look.name.lowercase()}-${placement.slot}"))
                }
            }
            if (inflated) {
                Text(stringResource(com.jake.duolauncher.R.string.widget_look_colour), style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("widget-palette-${placement.slot}")) {
                    com.jake.duolauncher.widgets.InflatedPalette.entries.forEach { palette ->
                        GlassChip(com.jake.duolauncher.widgets.WidgetLooks.palette(placement.slot) == palette,
                            onClick = { com.jake.duolauncher.widgets.WidgetLooks.setPalette(lookContext, placement.slot, palette) },
                            label = { Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(14.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(palette.deepColor, palette.paleColor))))
                                Spacer(Modifier.width(6.dp)); Text(palette.label)
                            } },
                            modifier = Modifier.testTag("widget-palette-${palette.name.lowercase()}-${placement.slot}"))
                    }
                }
                Text(stringResource(com.jake.duolauncher.R.string.widget_look_lettering), style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("widget-lettering-${placement.slot}")) {
                    com.jake.duolauncher.widgets.InflatedLettering.entries.forEach { lettering ->
                        GlassChip(com.jake.duolauncher.widgets.WidgetLooks.lettering(placement.slot) == lettering,
                            onClick = { com.jake.duolauncher.widgets.WidgetLooks.setLettering(lookContext, placement.slot, lettering) },
                            label = { Text(lettering.label) },
                            modifier = Modifier.testTag("widget-lettering-${lettering.name.lowercase()}-${placement.slot}"))
                    }
                }
            }
        }
        if (inflated) {
            // An inflated widget's tile, kept apart from its standard style: its plate, or any style, or none.
            val tile = com.jake.duolauncher.widgets.WidgetLooks.tile(placement.slot)
            Text(stringResource(com.jake.duolauncher.R.string.widget_style), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("widget-tile-${placement.slot}")) {
                GlassChip(tile == null, onClick = { com.jake.duolauncher.widgets.WidgetLooks.setTile(lookContext, placement.slot, null) },
                    label = { Text(stringResource(com.jake.duolauncher.R.string.widget_style_plate)) }, modifier = Modifier.testTag("widget-tile-plate-${placement.slot}"))
                widgetStyleChoices().forEach { style ->
                    GlassChip(tile == style, onClick = { com.jake.duolauncher.widgets.WidgetLooks.setTile(lookContext, placement.slot, style) },
                        label = { Text(widgetStyleName(style)) }, modifier = Modifier.testTag("widget-tile-${style.name.lowercase()}-${placement.slot}"))
                }
            }
        }
        if (!inflated) onStyle?.let { change ->
            Text(stringResource(com.jake.duolauncher.R.string.widget_style), style = MaterialTheme.typography.titleMedium)
            // Wrapped, not scrolled sideways: with four styles the last was hidden past the sheet's edge.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("widget-style-${placement.slot}")) {
                GlassChip(ownStyle == null, onClick = { change(null) },
                    label = { Text(stringResource(com.jake.duolauncher.R.string.widget_style_default, WidgetStyleRules.label(defaultStyle))) },
                    modifier = Modifier.testTag("widget-style-default-${placement.slot}"))
                widgetStyleChoices().forEach { style ->
                    GlassChip(ownStyle == style, onClick = { change(style) }, label = { Text(widgetStyleName(style)) },
                        modifier = Modifier.testTag("widget-style-${style.name.lowercase()}-${placement.slot}"))
                }
            }
        }
        // A Material shape for a small square Uno widget (Appearance › Style at Balanced or Expressive). Kept here, with the widget's own
        // style: the slot reads it and draws the widget in it.
        if (com.jake.duolauncher.appearance.Expression.now.widgetShapes && WidgetShapeRules.eligible(placement.id) &&
            placement.spanX == placement.spanY && stackMembers.isEmpty()) {
            val shapeContext = androidx.compose.ui.platform.LocalContext.current
            val ownShape = WidgetShapes.own(placement.slot) ?: WidgetShape.DEFAULT
            Text(stringResource(com.jake.duolauncher.R.string.widget_shape), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("widget-shape-${placement.slot}")) {
                WidgetShape.entries.forEach { shape ->
                    GlassChip(ownShape == shape, onClick = { WidgetShapes.set(shapeContext, placement.slot, shape) }, label = { Text(shape.label) },
                        modifier = Modifier.testTag("widget-shape-${shape.name.lowercase()}-${placement.slot}"))
                }
            }
        }
        if (canConfigure) ActionRow(Icons.Rounded.Settings, "Widget settings", onConfigure,
            Modifier.testTag("widget-settings-${placement.slot}"))
        Text(stringResource(com.jake.duolauncher.R.string.resize), style = MaterialTheme.typography.titleMedium)
        if (iosSizes) {
            // The iOS sizes this widget allows, in the room it has from where it sits; one tap applies.
            val room = WidgetSpanConstraints(WidgetSpan(minWidth, minHeight), WidgetSpan(minWidth, minHeight), WidgetSpan(maxWidth, maxHeight), true, true)
            val sizes = IosWidgetSizes.allowed(room)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState()).testTag("widget-ios-sizes")) {
                IosWidgetSizes.ALL.forEach { size ->
                    val current = size.width == placement.spanX && size.height == placement.spanY
                    GlassChip(current, onClick = {
                        if (feasible && size in sizes && isValid(size.width, size.height)) { onResize(size.width, size.height); onClose() }
                    }, enabled = feasible && size in sizes && (current || isValid(size.width, size.height)),
                        label = { Text("${IosWidgetSizes.label(size)} · ${size.width}×${size.height}") },
                        modifier = Modifier.testTag("widget-ios-size-${size.width}x${size.height}"))
                }
            }
            if (sizes.isEmpty()) Text(stringResource(com.jake.duolauncher.R.string.widget_no_ios_size), style = MaterialTheme.typography.bodySmall)
        }
        if (!iosSizes) GlassButton(enabled = feasible, onClick = { onStartResize(width, height) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(com.jake.duolauncher.R.string.resize_on_home)) }
        if (!feasible) Text(stringResource(com.jake.duolauncher.R.string.move_this_widget_into_the_six), color = MaterialTheme.colorScheme.error)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            repeat(homePages) { page -> GlassButton(onClick = { onMoveToPage(page) },
                modifier = Modifier.testTag("widget-move-${placement.slot}-page-$page")) { Text("Move to page ${page + 1}") } }
        }
        if (!iosSizes) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(com.jake.duolauncher.R.string.width), Modifier.weight(1f))
            IconButton(enabled = constraints?.canResizeHorizontally != false,
                onClick = { if (feasible) width = (width - 1).coerceAtLeast(minWidth) }) {
                Icon(Icons.Rounded.Remove, "Decrease widget width")
            }
            Text("$width columns", Modifier.width(88.dp), textAlign = TextAlign.Center)
            IconButton(enabled = constraints?.canResizeHorizontally != false,
                onClick = { if (feasible) width = (width + 1).coerceAtMost(maxWidth) }) {
                Icon(Icons.Rounded.Add, "Increase widget width")
            }
        }
        if (!iosSizes) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(com.jake.duolauncher.R.string.height), Modifier.weight(1f))
            IconButton(enabled = constraints?.canResizeVertically != false,
                onClick = { if (feasible) height = (height - 1).coerceAtLeast(minHeight) }) {
                Icon(Icons.Rounded.Remove, "Decrease widget height")
            }
            Text("$height rows", Modifier.width(88.dp), textAlign = TextAlign.Center)
            IconButton(enabled = constraints?.canResizeVertically != false,
                onClick = { if (feasible) height = (height + 1).coerceAtMost(maxHeight) }) {
                Icon(Icons.Rounded.Add, "Increase widget height")
            }
        }
        Text(stringResource(com.jake.duolauncher.R.string.sizes_that_overlap_another_item_are), style = MaterialTheme.typography.bodySmall)
        if (!iosSizes) {
            if (!valid) Text(stringResource(com.jake.duolauncher.R.string.that_size_overlaps_another_item_or), color = MaterialTheme.colorScheme.error)
            GlassButton(enabled = valid, onClick = { onResize(width, height); onClose() },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(com.jake.duolauncher.R.string.apply_size)) }
        }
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
        ActionRow(Icons.Rounded.FindReplace, "Replace", onReplace)
        HorizontalDivider()
        ActionRow(Icons.Rounded.DeleteOutline, "Remove", onRemove, tint = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(12.dp))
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
