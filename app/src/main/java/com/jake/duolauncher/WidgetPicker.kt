package com.jake.duolauncher

import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import com.jake.duolauncher.island.*
import com.jake.duolauncher.appearance.*

import com.jake.duolauncher.widgets.*

import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.pm.LauncherApps
import android.os.Process
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.widget.RemoteViews
import android.appwidget.AppWidgetManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.LinkedHashMap

internal data class WidgetCatalogEntry(
    val provider: AppWidgetProviderInfo,
    val providerLabel: String,
    val appLabel: String,
    val description: String,
    val userSerial: Long = 0,
    val profileLabel: String = "Personal",
    val isWork: Boolean = false,
)

internal data class WidgetPickerSession(
    val provider: AppWidgetProviderInfo?,
    val slot: Int,
    val span: WidgetSpan,
    val pointer: Offset,
    val dragging: Boolean,
    val targetIndex: Int? = null,
    val candidate: WidgetPlacement? = null,
    val builtinId: Int? = null,
)

internal fun widgetCatalog(context: Context, providers: List<AppWidgetProviderInfo>, profile: AppProfile): List<WidgetCatalogEntry> {
    val pm = context.packageManager
    val launcherApps = context.getSystemService(LauncherApps::class.java)
    return providers.map { provider ->
        val packageName = provider.provider.packageName
        val appLabel = runCatching {
            launcherApps.getApplicationInfo(packageName, 0, provider.profile).loadLabel(pm).toString()
        }.recoverCatching {
            if (provider.profile != Process.myUserHandle()) throw it
            pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
        }
            .getOrDefault(packageName)
        val providerLabel = provider.loadLabel(pm).toString()
        val description = runCatching { provider.loadDescription(context)?.toString().orEmpty() }.getOrDefault("")
        WidgetCatalogEntry(provider, providerLabel, appLabel, description, profile.userSerial, profile.label, profile.isWork)
    }.sortedWith(compareBy({ it.appLabel.lowercase() }, { it.providerLabel.lowercase() }))
}

private sealed interface CatalogPreview {
    data class Remote(val views: RemoteViews) : CatalogPreview
    data class Picture(val bitmap: Bitmap) : CatalogPreview
    data object Missing : CatalogPreview
}

private object WidgetPreviewCache {
    private const val MAX_BYTES = 16 * 1024 * 1024
    private val values = object : LinkedHashMap<String, CatalogPreview>(16, .75f, true) {}
    private var bytes = 0
    @Synchronized fun get(key: String) = values[key]
    @Synchronized fun put(key: String, value: CatalogPreview) {
        values.remove(key)?.let { bytes -= it.cost }
        values[key] = value; bytes += value.cost
        val iterator = values.entries.iterator()
        while (bytes > MAX_BYTES && iterator.hasNext()) { bytes -= iterator.next().value.cost; iterator.remove() }
    }
    private val CatalogPreview.cost get() = when (this) {
        is CatalogPreview.Picture -> bitmap.allocationByteCount
        is CatalogPreview.Remote -> 64 * 1024
        CatalogPreview.Missing -> 1
    }
}

private suspend fun loadWidgetPreview(context: Context, provider: AppWidgetProviderInfo, span: WidgetSpan): CatalogPreview {
    val density = context.resources.displayMetrics.densityDpi
    val key = "${provider.provider.flattenToString()}|${provider.profile.hashCode()}|$density|${span.width}x${span.height}"
    WidgetPreviewCache.get(key)?.let { return it }
    val loaded = withContext(Dispatchers.IO) {
        val manager = AppWidgetManager.getInstance(context)
        var remote: RemoteViews? = null
        if (android.os.Build.VERSION.SDK_INT >= 35 &&
            provider.generatedPreviewCategories and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0) {
            remote = runCatching { manager.getWidgetPreview(provider.provider, provider.profile,
                AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) }.getOrNull()
        }
        if (remote == null && provider.previewLayout != 0)
            remote = runCatching { RemoteViews(provider.provider.packageName, provider.previewLayout) }.getOrNull()
        remote?.let(CatalogPreview::Remote) ?: run {
            val drawable = runCatching { provider.loadPreviewImage(context, density) }.getOrNull()
                ?: runCatching { provider.loadIcon(context, density) }.getOrNull()
            drawable
        }
    }
    // Drawable.draw may touch theme/view state. Convert it on Compose's UI thread; only resource
    // discovery and generated-preview IPC belong on the worker dispatcher.
    val result = when (loaded) {
        is CatalogPreview -> loaded
        is Drawable -> CatalogPreview.Picture(loaded.catalogBitmap())
        else -> CatalogPreview.Missing
    }
    WidgetPreviewCache.put(key, result)
    return result
}

private fun Drawable.catalogBitmap(): Bitmap {
    val sourceWidth = intrinsicWidth.takeIf { it > 0 } ?: 144
    val sourceHeight = intrinsicHeight.takeIf { it > 0 } ?: 144
    val scale = minOf(1f, 720f / sourceWidth, 480f / sourceHeight)
    val w = (sourceWidth * scale).toInt().coerceAtLeast(1)
    val h = (sourceHeight * scale).toInt().coerceAtLeast(1)
    return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bitmap ->
        val canvas = android.graphics.Canvas(bitmap)
        setBounds(0, 0, w, h)
        draw(canvas)
    }
}

@Composable
internal fun WidgetProviderPreview(entry: WidgetCatalogEntry, span: WidgetSpan, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val preview by produceState<CatalogPreview?>(null, entry.provider, span, androidx.compose.ui.platform.LocalResources.current.displayMetrics.densityDpi) {
        value = loadWidgetPreview(context, entry.provider, span)
    }
    Box(modifier.background(Glass.copy(alpha = .38f)), contentAlignment = Alignment.Center) {
        when (val value = preview) {
            is CatalogPreview.Remote -> AndroidView(factory = { previewContext ->
                object : android.widget.FrameLayout(previewContext) {
                    override fun dispatchTouchEvent(event: android.view.MotionEvent?): Boolean = false
                }.apply {
                    importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    isFocusable = false
                    isClickable = false
                    runCatching { addView(value.views.apply(previewContext, this)) }
                        .onFailure { addView(android.widget.TextView(previewContext).apply { text = entry.providerLabel }) }
                }
            }, modifier = Modifier.fillMaxSize().padding(6.dp))
            is CatalogPreview.Picture -> Image(value.bitmap.asImageBitmap(), null, Modifier.fillMaxSize().padding(8.dp),
                contentScale = ContentScale.Fit)
            CatalogPreview.Missing -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(entry.providerLabel, style = MaterialTheme.typography.bodySmall)
                Text("${span.width} × ${span.height}", style = MaterialTheme.typography.labelSmall)
            }
            null -> CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 3.dp)
        }
    }
}

/** One widget the sheet offers: an app's (its [entry]) or one of Uno's own (its [builtinId]), with what the sheet shows for it. */
private class PickItem(
    val key: String, val label: String, val sizeLine: String, val description: String, val ratio: Float, val tag: String, val previewTag: String?,
    val entry: WidgetCatalogEntry?, val builtinId: Int?, val fits: Boolean,
    /** More words a search finds it by: a family's faces and the old names of the widgets in it ("analog", "water"). */
    val keywords: List<String> = emptyList(),
    val face: @Composable () -> Unit,
)

/** One app in the sheet: its name, its icon and its widgets. Uno's own widgets are an app like any other ([UNO_WIDGET_PACKAGE]). */
private class PickApp(val key: String, val name: String, val icon: @Composable () -> androidx.compose.ui.graphics.ImageBitmap?, val items: List<PickItem>)

/**
 * The widgets sheet, as Pixel's: a search field, a Suggested row, then every app with widgets as a row (its icon, its name and how many);
 * tapping a row opens its widgets in place, tapping a widget selects it and shows Add, and holding one drags it onto Home. Uno's own widgets
 * are one of the apps. On a wide screen the apps are listed on the left and the open one's widgets shown on the right.
 */
@Composable
internal fun VisualWidgetPicker(
    entries: List<WidgetCatalogEntry>?,
    profiles: List<AppProfile>,
    selectedProfile: AppProfile,
    onSelectProfile: (AppProfile) -> Unit,
    onTurnOnWork: (Long) -> Unit,
    hiddenForDrag: Boolean,
    footprint: (AppWidgetProviderInfo) -> WidgetSpan?,
    onBack: () -> Unit,
    onTap: (AppWidgetProviderInfo) -> Unit,
    onBuiltin: (Int) -> Unit,
    onDragStart: (AppWidgetProviderInfo, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDrop: () -> Unit,
    onCancelDrag: () -> Unit,
    glass: PageGlass? = null,
    /** What the preview tiles are drawn with: the wallpaper-only glass the Home widgets use, so a preview shows the wallpaper through it and not the icons behind the picker. */
    previewGlass: PageGlass? = glass,
    /** Packages of the apps on Home, first: their widgets are the Suggested ones after Uno's. */
    suggestedPackages: List<String> = emptyList(),
    /** The app to open on arriving (a widget's "Widgets", or an app's): its package, or [UNO_WIDGET_PACKAGE]. */
    openApp: String? = null,
    /** Holding one of Uno's widgets drags it onto Home, as an app's does. */
    onBuiltinDragStart: (Int, Offset) -> Unit = { _, _ -> },
    /** True on the iOS layout, where an Uno widget comes at the nearest iOS size. */
    iosSizes: Boolean = false,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable(openApp) { mutableStateOf(openApp) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val latestDragStart by rememberUpdatedState(onDragStart)
    val latestDrag by rememberUpdatedState(onDrag)
    val latestDrop by rememberUpdatedState(onDrop)
    val latestCancelDrag by rememberUpdatedState(onCancelDrag)
    val latestBuiltinDragStart by rememberUpdatedState(onBuiltinDragStart)
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val words = query.trim().lowercase()
    val unoName = stringResource(com.jake.duolauncher.R.string.uno_launcher)
    fun size(w: Int, h: Int) = if (iosSizes) IosWidgetSizes.snap(WidgetSpan(w, h)) else WidgetSpan(w, h)
    // Every widget on offer, grouped by app. Uno's: each family once (its leader's face, the family's name; its other faces are chosen in
    // Customize), every widget in no family, and one large folder. The widget panel and the wide and tall large folders (-7, -8) are no
    // longer offered, but are still drawn and decoded wherever they are placed.
    val apps = remember(entries, selectedProfile.isPersonal, iosSizes, openApp) {
        val uno = if (!selectedProfile.isPersonal) emptyList() else buildList {
            fun builtin(id: Int, label: String, blurb: String, span: WidgetSpan, keywords: List<String> = emptyList()) = add(PickItem("uno:$id", label,
                "${span.width} × ${span.height}", blurb, span.width.toFloat() / span.height, "widget-builtin-$id", null, null, id, true, keywords) {
                PlacementBuiltinFace(id, label, span) })
            UnoPickerRules.ids().forEach { id ->
                val family = WidgetFamilies.of(id)
                val def = UnoWidgets.byId(id)
                when {
                    family != null -> builtin(id, context.getString(family.nameRes), context.getString(family.blurbRes),
                        // The leader's own size: a new Clock is the card's 2 × 2, whatever size its other faces default to.
                        size(def?.spanX ?: 2, def?.spanY ?: 2),
                        WidgetFamilies.searchTerms(id) { UnoWidgets.byId(it)?.label } + family.faces.map { context.getString(it.nameRes) })
                    id == FOLDER_WIDGET -> builtin(id, context.getString(com.jake.duolauncher.R.string.widget_large_folder),
                        context.getString(com.jake.duolauncher.R.string.widget_large_folder_blurb), WidgetSpan(2, 2))
                    def != null -> builtin(id, def.label, def.blurb, size(def.spanX, def.spanY))
                }
            }
        }
        val unoApp = uno.takeIf { it.isNotEmpty() }?.let { items ->
            PickApp(UNO_WIDGET_PACKAGE, unoName, { remember { runCatching { context.packageManager.getApplicationIcon(context.packageName)
                .catalogBitmap().asImageBitmap() }.getOrNull() } }, items)
        }
        val others = entries.orEmpty().groupBy { it.provider.provider.packageName }.map { (pkg, group) ->
            val first = group.first()
            PickApp(pkg, first.appLabel, { remember(first.provider) { runCatching { first.provider.loadIcon(context, 0)?.catalogBitmap()?.asImageBitmap() }.getOrNull() } },
                group.map { entry ->
                    val span = footprint(entry.provider)
                    val suffix = if (entry.isWork) "-profile-${entry.userSerial}" else ""
                    PickItem("app:${entry.provider.provider.flattenToString()}$suffix", entry.providerLabel,
                        span?.let { "${it.width} × ${it.height}" } ?: "Doesn’t fit this layout", entry.description,
                        span?.let { it.width.toFloat() / it.height } ?: 1.5f, "widget-provider-${entry.provider.provider.flattenToString()}$suffix",
                        "widget-preview-${entry.provider.provider.flattenToString()}$suffix", entry, null, span != null) {
                        WidgetProviderPreview(entry, span ?: WidgetSpan(2, 2), Modifier.fillMaxSize())
                    }
                })
        }
        (listOfNotNull(unoApp) + others).sortedBy { it.name.lowercase() }
            // Opened for one app (a widget's or an app's Widgets), the sheet shows that app alone.
            .let { all -> if (openApp == null) all else all.filter { it.key == openApp }.ifEmpty { all } }
    }
    val suggested = remember(apps, suggestedPackages) {
        val uno = apps.firstOrNull { it.key == UNO_WIDGET_PACKAGE }?.items.orEmpty()
            .filter { it.builtinId in setOf(CLOCK_WIDGET, DATE_WIDGET, UnoWidgets.MEDIA_PLAYER, UnoWidgets.BATTERY) }
        val fromHome = suggestedPackages.distinct().mapNotNull { pkg -> apps.firstOrNull { it.key == pkg }?.items?.firstOrNull { it.fits } }.take(4)
        uno + fromHome
    }
    val matches = remember(apps, words) {
        if (words.isEmpty()) emptyList() else apps.flatMap { app -> app.items.filter { item ->
            (listOf(app.name, item.label, item.description, item.entry?.provider?.provider?.packageName.orEmpty()) + item.keywords)
                .any { it.lowercase().contains(words) } } }
    }
    val add: (PickItem) -> Unit = { item ->
        focusManager.clearFocus(); keyboard?.hide()
        item.entry?.let { onTap(it.provider) } ?: item.builtinId?.let(onBuiltin)
    }
    // A tile: the widget's own face, its name and size; a tap selects it (and shows Add), a second tap or Add puts it on Home.
    // [where] tells a widget in Suggested from the same one in its app's row, so only the one tapped is selected.
    val tile: @Composable (PickItem, Modifier, String) -> Unit = { item, modifier, where ->
        val selectKey = where + item.key
        val addLabel = stringResource(com.jake.duolauncher.R.string.add_to_home)
        val isSelected = selected == selectKey
        var origin by remember { mutableStateOf(Offset.Zero) }
        val faceShape = if (isSelected) SelectedFaceShape else Corner.widget
        Column(modifier) {
            Box(Modifier.fillMaxWidth().aspectRatio(item.ratio.coerceIn(.5f, 2.2f))
                .then(if (isSelected) Modifier.border(3.dp, launcherAccent().first, Corner.widget) else Modifier).padding(if (isSelected) 4.dp else 0.dp)) {
                CompositionLocalProvider(LocalWidgetPreview provides true, LocalPageGlass provides previewGlass,
                    LocalWidgetStyle provides (previewGlass?.widgetStyle ?: WidgetStyle.CARD)) {
                    Box(Modifier.fillMaxSize().clip(faceShape).then(item.previewTag?.takeIf { where != SUGGESTED }?.let { Modifier.testTag(it) } ?: Modifier)) { item.face() }
                }
                // The tap catcher sits above the face, so the face itself never sees the touch. Held, an app's widget is dragged onto Home.
                Box(Modifier.matchParentSize().clip(faceShape)
                    .onGloballyPositioned { origin = it.boundsInRoot().topLeft }
                    .then(if (!item.fits) Modifier else Modifier.pointerInput(item.key) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { point -> focusManager.clearFocus(); keyboard?.hide()
                                item.entry?.let { latestDragStart(it.provider, origin + point) } ?: item.builtinId?.let { latestBuiltinDragStart(it, origin + point) } },
                            onDrag = { change, _ -> change.consume(); latestDrag(origin + change.position) },
                            onDragEnd = { latestDrop() }, onDragCancel = { latestCancelDrag() })
                    })
                    .clickable(enabled = item.fits, onClickLabel = if (isSelected) "Add to Home screen" else "Select") {
                        if (isSelected) add(item) else selected = selectKey
                    }
                    // A screen reader can add it in one step, without finding the Add button that a tap reveals.
                    .semantics { contentDescription = "${item.label}, ${item.sizeLine}"; this.selected = isSelected
                        if (item.fits) customActions = listOf(CustomAccessibilityAction(addLabel) { add(item); true }) }
                    // A widget is in Suggested and in its app's row: the suggested one has its own tag, so each is found once.
                    .testTag(if (where == SUGGESTED) "widget-suggested-${item.key}" else item.tag))
            }
            Text(item.label, Modifier.padding(top = 8.dp, start = 2.dp), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(item.sizeLine, Modifier.padding(start = 2.dp), style = MaterialTheme.typography.labelSmall,
                color = if (item.fits) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
            if (isSelected) {
                if (item.description.isNotBlank()) Text(item.description, Modifier.padding(start = 2.dp, top = 2.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                GlassButton(prominent = true, onClick = { add(item) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("widget-add-${item.key}")) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(com.jake.duolauncher.R.string.add))
                }
            }
        }
    }
    // One row of two tiles. Each row is its own lazy item, so a long list (Uno's own widgets, every live face) is drawn as it scrolls in.
    val tileRow: @Composable (List<PickItem>) -> Unit = { row ->
        Row(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
            row.forEach { tile(it, Modifier.weight(1f), "grid:") }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Surface(Modifier.fillMaxHeight().widthIn(max = 980.dp).fillMaxWidth().alpha(if (hiddenForDrag) 0f else 1f)
        .then(if (hiddenForDrag) Modifier.clearAndSetSemantics { }.focusProperties { canFocus = false } else Modifier)
        .then(if (glass != null) Modifier.statusBarsPadding().navigationBarsPadding().padding(8.dp)
            .liquidGlass(glass.backdrop, Corner.xlarge, glass.tint, kind = GlassKind.REGULAR, settings = glass.settings)
            // No glass: the plain card every panel is without it (see Aesthetic).
            else Modifier.cardSurface(androidx.compose.ui.graphics.RectangleShape, Glass, depth = false))
        .testTag("visual-widget-picker"),
        color = Color.Transparent) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 640.dp
        Column(Modifier.fillMaxSize().then(if (glass != null) Modifier.padding(top = 8.dp) else Modifier.statusBarsPadding().navigationBarsPadding())
            .padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(com.jake.duolauncher.R.string.widgets), Modifier.weight(1f).padding(start = 4.dp),
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                // The finger gets a 44 dp target; the eye keeps the 36 dp circle centred in it.
                Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onBack)
                    .semantics { contentDescription = "Close widgets" }.testTag("widget-picker-close"), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(Ink.copy(alpha = .10f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Close, null, tint = Ink.copy(alpha = .7f), modifier = Modifier.size(20.dp))
                    }
                }
            }
            GlassField(query, { query = it; selected = null }, Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp)
                .testTag("widget-catalog-search"), singleLine = true, placeholder = { Text(stringResource(com.jake.duolauncher.R.string.search_widgets)) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) })
            Text(stringResource(com.jake.duolauncher.R.string.widget_picker_hint), Modifier.padding(start = 4.dp, bottom = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // Personal and Work as tabs, as Pixel's sheet has them.
            if (profiles.any { it.isWork }) androidx.compose.material3.PrimaryTabRow(profiles.indexOfFirst { it.userSerial == selectedProfile.userSerial }.coerceAtLeast(0),
                Modifier.fillMaxWidth().padding(bottom = 8.dp), containerColor = Color.Transparent) {
                profiles.forEach { profile ->
                    androidx.compose.material3.Tab(profile.userSerial == selectedProfile.userSerial, onClick = { selected = null; onSelectProfile(profile) },
                        text = { Text(profile.label) }, modifier = Modifier.testTag("widget-profile-${profile.userSerial}"))
                }
            }
            if (!selectedProfile.available || !selectedProfile.unlocked || selectedProfile.quiet) {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (selectedProfile.quiet) "${selectedProfile.label} apps are paused"
                        else "${selectedProfile.label} profile is unavailable")
                    if (selectedProfile.isWork) GlassButton(prominent = true, onClick = { onTurnOnWork(selectedProfile.userSerial) },
                        modifier = Modifier.padding(top = 12.dp)) { Text(stringResource(com.jake.duolauncher.R.string.turn_on)) }
                }
            }
            val openGroup = apps.firstOrNull { it.key == expanded }
            val appRow: @Composable (PickApp, Boolean) -> Unit = { app, open ->
                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(Corner.inPanel)
                    .background(if (open) Ink.copy(alpha = .07f) else Color.Transparent)
                    .clickable { focusManager.clearFocus(); keyboard?.hide(); selected = null; expanded = if (open && !wide) null else app.key }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .semantics { contentDescription = "${app.name}, ${app.items.size} widgets"; stateDescription = if (open) "Expanded" else "Collapsed" }
                    .testTag("widget-app-${app.key}"), verticalAlignment = Alignment.CenterVertically) {
                    val icon = app.icon()
                    Box(Modifier.size(40.dp).clip(Corner.icon).background(Ink.copy(alpha = .08f))) {
                        if (icon != null) Image(icon, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(app.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(if (app.items.size == 1) com.jake.duolauncher.R.string.widget_count_one else com.jake.duolauncher.R.string.widget_count_many, app.items.size),
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, label = "chevron")
                    Icon(if (wide) Icons.Rounded.ChevronRight else Icons.Rounded.ExpandMore, null, tint = Ink.copy(alpha = .5f),
                        modifier = Modifier.graphicsLayer { rotationZ = if (wide) 0f else turn })
                }
            }
            if (wide && words.isEmpty()) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                // Two panes: the apps, and the open app's widgets (the suggestions until one is opened).
                LazyColumn(Modifier.weight(.42f).fillMaxHeight().testTag("widget-catalog-list"), contentPadding = PaddingValues(bottom = 24.dp)) {
                    if (entries == null) item("loading") { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                    items(apps, key = { it.key }) { app -> appRow(app, app.key == expanded) }
                }
                LazyColumn(Modifier.weight(.58f).fillMaxHeight(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    item("pane-title") { PickerSection(openGroup?.name ?: stringResource(com.jake.duolauncher.R.string.widget_suggested)) }
                    item("pane-gap") { Spacer(Modifier.height(12.dp)) }
                    items((openGroup?.items ?: suggested).chunked(2), key = { "pane-" + it.first().key }) { tileRow(it) }
                }
            } else LazyColumn(Modifier.fillMaxSize().testTag("widget-catalog-list"), verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(bottom = 24.dp)) {
                if (entries == null && words.isEmpty()) item("catalog-loading") {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
                if (words.isNotEmpty()) {
                    item("results-gap") { Spacer(Modifier.height(8.dp)) }
                    items(matches.chunked(2), key = { "match-" + it.first().key }) { tileRow(it) }
                    if (matches.isEmpty() && entries != null) item("none") { Text(stringResource(com.jake.duolauncher.R.string.no_widgets_found), Modifier.padding(16.dp)) }
                } else {
                    // Opened for one app (a widget's or an app's Widgets), the sheet shows that app alone, as Pixel's does.
                    if (suggested.isNotEmpty() && openApp == null) {
                        item("suggested-title") { PickerSection(stringResource(com.jake.duolauncher.R.string.widget_suggested)) }
                        item("suggested") {
                            androidx.compose.foundation.lazy.LazyRow(Modifier.padding(top = 8.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(suggested, key = { "s-" + it.key }) { tile(it, Modifier.width(150.dp), SUGGESTED) }
                            }
                        }
                    }
                    item("apps-title") { PickerSection(stringResource(com.jake.duolauncher.R.string.widget_apps)) }
                    apps.forEach { app ->
                        val open = app.key == expanded
                        item("app-" + app.key) { appRow(app, open) }
                        if (open) {
                            item("open-gap-" + app.key) { Spacer(Modifier.height(8.dp)) }
                            items(app.items.chunked(2), key = { "open-" + it.first().key }) { tileRow(it) }
                        }
                    }
                }
            }
        }
        }
    }
    }
}

/** One widget in the picker: its real face as a preview at Home size, its name, and what it does. The preview is not interactive: a
 *  tap on it places the widget. */
@Composable
private fun PreviewTile(label: String, detail: String, ratio: Float, tag: String, glass: PageGlass?, onPick: () -> Unit, modifier: Modifier,
    sizeLine: String? = null, preview: @Composable () -> Unit) {
    Column(modifier) {
        Box(Modifier.fillMaxWidth().aspectRatio(ratio)) {
            CompositionLocalProvider(LocalWidgetPreview provides true, LocalPageGlass provides glass,
                LocalWidgetStyle provides (glass?.widgetStyle ?: WidgetStyle.CARD)) {
                Box(Modifier.fillMaxSize()) { preview() }
            }
            // The tap catcher sits above the face, so the face itself never sees the touch.
            Box(Modifier.matchParentSize().clip(Corner.widget).clickable(onClick = onPick)
                .semantics { contentDescription = "Place $label" }.testTag(tag))
            Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) { PlusBadge() }
        }
        Text(label, Modifier.padding(top = 8.dp, start = 2.dp), style = MaterialTheme.typography.titleSmall)
        Text(sizeLine ?: detail, Modifier.padding(start = 2.dp), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (sizeLine != null) Text(detail, Modifier.padding(start = 2.dp, top = 2.dp), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

/** A section's title in the gallery: large and semibold, as iOS's section headings are. */
@Composable
private fun PickerSection(text: String) {
    Text(text, Modifier.padding(top = 16.dp, start = 4.dp), style = if (com.jake.duolauncher.appearance.Expression.now.displayHeads) com.jake.duolauncher.appearance.Heads.title else MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold))
}

/** The small round plus on a widget in the gallery: the one affordance that says a tap adds it. */
@Composable
private fun PlusBadge() {
    val (accent, onAccent) = launcherAccent()
    Box(Modifier.size(26.dp).clip(CircleShape).background(accent), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Add, null, tint = onAccent, modifier = Modifier.size(17.dp))
    }
}

/** Which of Uno's own widgets the picker lists, in order. Pure, so it is unit-tested. */
internal object UnoPickerRules {
    /** Clock and Calendar first (their leaders, -2 and -3), then the library in its order without the faces that are not their family's
     *  leader (WidgetFamilies.hiddenFromPicker), then one large folder. */
    fun ids(): List<Int> = listOf(CLOCK_WIDGET, DATE_WIDGET) +
        UnoWidgets.all.map { it.id }.filterNot(WidgetFamilies::hiddenFromPicker) + FOLDER_WIDGET
}

/** The picker's key for Uno's own widgets, where an app widget's is its package: opening the picker on it expands Uno's row. */
internal const val UNO_WIDGET_PACKAGE = "uno:widgets"
private const val SUGGESTED = "suggested:"

/** A selected tile's face sits 4 dp inside its 3 dp ring, so its corner is concentric with the ring's rather than the same radius. */
private val SelectedFaceShape = Corner.inside(Corner.WIDGET_DP.dp, 4.dp)
