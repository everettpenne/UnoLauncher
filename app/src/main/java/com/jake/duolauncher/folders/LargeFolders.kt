package com.jake.duolauncher.folders

import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.res.stringResource
import com.jake.duolauncher.island.*
import com.jake.duolauncher.appearance.*

import com.jake.duolauncher.*
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

/** A large folder, as in HyperOS: a folder that takes several Home cells and shows its apps on the face, so they launch without
 * opening it. It is placed as a built-in widget (FOLDER_WIDGET), so placing, moving, resizing, paging and removing it all use the
 * widget machinery, and its contents live here.
 */
internal data class LargeFolder(val title: String = "Folder", val appIds: List<String> = emptyList())

/** Pure rules for large folders, so they are unit-tested apart from storage and drawing. */
internal object LargeFolderRules {
    const val MAX_APPS = 24
    const val MAX_TITLE = 24

    fun parse(raw: String?): Map<Int, LargeFolder> = runCatching {
        val root = JSONObject(raw ?: return emptyMap())
        buildMap {
            root.keys().forEach { key ->
                val slot = key.toIntOrNull() ?: return@forEach
                val item = root.optJSONObject(key) ?: return@forEach
                val ids = item.optJSONArray("a") ?: JSONArray()
                val apps = List(ids.length()) { ids.optString(it) }.filter { it.isNotBlank() }.distinct().take(MAX_APPS)
                put(slot, LargeFolder(item.optString("t", "Folder").trim().take(MAX_TITLE).ifBlank { "Folder" }, apps))
            }
        }
    }.getOrDefault(emptyMap())

    fun serialize(folders: Map<Int, LargeFolder>): String = JSONObject().also { root ->
        folders.forEach { (slot, folder) ->
            root.put(slot.toString(), JSONObject().put("t", folder.title).put("a", JSONArray(folder.appIds)))
        }
    }.toString()

    /** Adds the app, or takes it out when it is already there. A full folder refuses (null: nothing changed). */
    fun toggle(folder: LargeFolder, appId: String): LargeFolder? = when {
        appId in folder.appIds -> folder.copy(appIds = folder.appIds - appId)
        folder.appIds.size >= MAX_APPS -> null
        else -> folder.copy(appIds = folder.appIds + appId)
    }

    fun rename(folder: LargeFolder, title: String) = folder.copy(title = title.take(MAX_TITLE))

    /** Keeps only the folders whose Home widget still exists, so a slot reused by something else never inherits old contents. */
    fun prune(folders: Map<Int, LargeFolder>, placedSlots: Set<Int>) = folders.filterKeys { it in placedSlots }

    /** Icon and cell sizes (dp) for a face: roomy ones normally, compact ones on a thin face (2 x 1, 1 x 2) so a few icons still fit,
     * and whether the face has room for its title.
     */
    data class Metrics(val icon: Float, val cellW: Float, val cellH: Float, val titled: Boolean)

    fun metrics(widthDp: Float, heightDp: Float): Metrics =
        if (minOf(widthDp, heightDp) < 130f) Metrics(32f, 40f, 40f, false)
        else Metrics(44f, 56f, 62f, heightDp >= 130f)

    /** A large folder's corner on a tile [widthDp] by [heightDp]: a widget's corner, so a folder beside a widget is the same tile; on a
     *  tile one icon wide or tall, an icon's corner for that side, so it reads as a small folder's tile stretched. */
    fun cornerDp(widthDp: Float, heightDp: Float): Float = minOf(Corner.WIDGET_DP, minOf(widthDp, heightDp) * Corner.ICON_FRACTION)
    fun shape(widthDp: Float, heightDp: Float) = ContinuousShape(cornerDp(widthDp, heightDp).dp)

    /** The margin inside a large folder's tile round its places, as a share of Home's icon size. */
    const val PAD_FRACTION = .12f
    /** Home's icon size, set by the grid, so a large folder's icons are Home's own size. */
    var homeIconDp by mutableFloatStateOf(60f)

    /** The columns and rows of places on a face whose inside (within its margin) is [widthDp] by [heightDp], for icons of [iconDp]: as many
     *  as fit with a fifth of an icon between them. A 2 by 2 folder, whose inside spans one cell and an icon each way, gets two by two, its
     *  icons where Home's would be; a 4 by 1 row gets five or so, as the iPhone packs a row. */
    fun grid(widthDp: Float, heightDp: Float, iconDp: Float = 52f): Pair<Int, Int> {
        val pitch = iconDp * 1.2f
        // A single row or column is packed closer, with smaller icons, as the iPhone packs a 4 by 1 folder (six across).
        val line = iconDp * .88f
        return when {
            heightDp < iconDp * 1.6f -> ((widthDp + iconDp * .15f) / line).toInt().coerceIn(1, 8) to 1
            widthDp < iconDp * 1.6f -> 1 to ((heightDp + iconDp * .15f) / line).toInt().coerceIn(1, 8)
            else -> ((widthDp + iconDp * .2f) / pitch).toInt().coerceIn(1, 8) to ((heightDp + iconDp * .2f) / pitch).toInt().coerceIn(1, 8)
        }
    }

    /** A tile one icon wide or tall, [longDp] along its length, holding icons of [iconDp]: how many places it has and the space between them,
     *  which is also the space before the first and after the last, so the row reads as evenly set rather than two icons pushed to the ends. */
    fun line(longDp: Float, iconDp: Float): Pair<Int, Float> {
        val least = iconDp * .1f
        val places = ((longDp - least) / (iconDp + least)).toInt().coerceIn(1, 8)
        return places to (longDp - places * iconDp) / (places + 1)
    }

    /** The size of each icon on a face with [columns] by [rows] places in an inside of [widthDp] by [heightDp]: Home's own when there is
     *  room, smaller in a packed row or column, so neighbours never touch. */
    fun iconFor(widthDp: Float, heightDp: Float, columns: Int, rows: Int, homeIconDp: Float): Float =
        minOf(homeIconDp, widthDp / columns * (if (columns > 2) .82f else 1f), heightDp / rows * (if (rows > 2) .82f else 1f))

    /** The columns and how many app icons fit on a face of this size. */
    fun capacity(widthDp: Float, heightDp: Float): Pair<Int, Int> {
        val m = metrics(widthDp, heightDp)
        val columns = ((widthDp - 16f) / m.cellW).toInt().coerceAtLeast(1)
        val rows = ((heightDp - (if (m.titled) 36f else 8f)) / m.cellH).toInt().coerceAtLeast(1)
        return columns to columns * rows
    }
}

internal object LargeFolders {
    private var prefs: android.content.SharedPreferences? = null
    var folders by mutableStateOf<Map<Int, LargeFolder>>(emptyMap()); private set

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences("large_folders", Context.MODE_PRIVATE)
        folders = LargeFolderRules.parse(runCatching { prefs?.getString("folders", null) }.getOrNull())
    }

    /** Re-reads everything (after a settings restore). */
    fun reload() { folders = LargeFolderRules.parse(runCatching { prefs?.getString("folders", null) }.getOrNull()) }

    /** A large folder Home is only showing for now: a folder whose corner is being dragged out, before the finger lifts. Never saved. */
    var previewing by mutableStateOf<Map<Int, LargeFolder>>(emptyMap())

    fun of(slot: Int): LargeFolder = folders[slot] ?: previewing[slot] ?: LargeFolder()

    /** Sets a large folder's contents outright (a folder grown into one). */
    fun put(slot: Int, folder: LargeFolder) = commit(folders + (slot to folder))

    /** Large folders whose widget went away just now, with where that widget was: Undo puts the widget back in the same place, and its apps
     *  come back with it. Kept in memory only, and only for a widget restored to exactly that frame. */
    private val stash = mutableMapOf<Int, Pair<String, LargeFolder>>()

    /** Puts the app in, if it is not there and there is room. True when it is in afterwards. */
    fun add(slot: Int, appId: String): Boolean {
        if (appId in of(slot).appIds) return true
        val next = LargeFolderRules.toggle(of(slot), appId) ?: return false
        commit(folders + (slot to next)); return true
    }

    fun toggle(slot: Int, appId: String) { LargeFolderRules.toggle(of(slot), appId)?.let { commit(folders + (slot to it)) } }
    /** Takes the app out, if it is there (an app moved out of the folder's open panel). Unlike [toggle], never puts it in. */
    fun remove(slot: Int, appId: String) { of(slot).let { if (appId in it.appIds) commit(folders + (slot to it.copy(appIds = it.appIds - appId))) } }
    /** The folder's apps in [order] (the installed ones, as its panel shows them); any it holds that are not in [order] keep their places after. */
    fun reorder(slot: Int, order: List<String>) {
        val folder = of(slot); val known = order.filter { it in folder.appIds }
        if (known.isNotEmpty()) commit(folders + (slot to folder.copy(appIds = known + folder.appIds.filter { it !in known })))
    }
    fun rename(slot: Int, title: String) { commit(folders + (slot to LargeFolderRules.rename(of(slot), title))) }
    /** [placed] is each large folder widget's slot and a signature of its frame (page, cell and size). */
    fun prune(placed: Map<Int, String>) {
        val restored = placed.filter { (slot, frame) -> slot !in folders && stash[slot]?.first == frame }.mapValues { stash.getValue(it.key).second }
        val kept = LargeFolderRules.prune(folders, placed.keys)
        (folders.keys - kept.keys).forEach { slot -> stash[slot] = (lastFrames[slot] ?: "") to folders.getValue(slot) }
        lastFrames.clear(); lastFrames.putAll(placed)
        val next = kept + restored
        restored.keys.forEach(stash::remove)
        if (next != folders) commit(next)
    }
    private val lastFrames = mutableMapOf<Int, String>()

    private fun commit(next: Map<Int, LargeFolder>) {
        folders = next
        prefs?.edit()?.putString("folders", LargeFolderRules.serialize(next))?.apply()
    }
}

/** What the folder face needs from the launcher screen to start an app or open the folder: set by LauncherScreen each composition. */
internal object HomeAppsBridge {
    var apps by mutableStateOf<Map<String, AppEntry>>(emptyMap())
    var launch: (AppEntry, android.graphics.Rect?) -> Unit = { _, _ -> }
    /** Opens the large folder in [slot] as a panel of all its apps, growing out of its face at [bounds] (root px), as a small folder opens. */
    var openFolder: (slot: Int, bounds: androidx.compose.ui.geometry.Rect?) -> Unit = { _, _ -> }
    /** The large folder whose panel is open (or opening or closing): its icons step aside so the panel reads as the face grown. */
    var openSlot by mutableStateOf<Int?>(null)
}

private const val LARGE_FOLDER_PANEL_PREFIX = "large-folder:"

/** The id the open panel of the large folder in [slot] goes by. It is not a folder of Home's layout ([isFolderId] is false for it), so
 *  nothing that looks a folder up in the layout finds it; it only names the panel and the drag regions of the apps on it. */
internal fun largeFolderPanelId(slot: Int) = LARGE_FOLDER_PANEL_PREFIX + slot

/** The slot of the large folder whose panel goes by [id], or null for any other id (a small folder's). */
internal fun largeFolderPanelSlot(id: String): Int? = id.takeIf { it.startsWith(LARGE_FOLDER_PANEL_PREFIX) }?.removePrefix(LARGE_FOLDER_PANEL_PREFIX)?.toIntOrNull()

/** How far the frame round a large folder's face is being pulled past its size (a corner held, see HomeResize): the face lays its icons out
 *  for the size without it, so they stay on Home's grid while the glass stretches. */
internal val LocalFaceStretch = androidx.compose.runtime.staticCompositionLocalOf { androidx.compose.ui.unit.DpSize.Zero }

/** The face of a large folder on Home: its title and as many app icons as fit, each opening its app directly. Anything that is
 * not a full-size icon (the small cluster of the rest, the empty space) opens the folder as a panel of all its apps, as a small folder
 * opens, so the apps that have no icon of their own on the face can be reached. LauncherScreen decides what that does (an empty folder
 * opens its app chooser instead; nothing happens under a sheet, such as Customize's preview of the folder).
 */
@Composable
internal fun LargeFolderFace(slot: Int) {
    val apps = HomeAppsBridge.apps
    val folder = LargeFolders.of(slot)
    var bounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    // While its panel is open the icons step aside (a quick fade, as a small folder's tile does), so the panel reads as the face grown.
    val iconsGone by androidx.compose.animation.core.animateFloatAsState(if (HomeAppsBridge.openSlot == slot) 1f else 0f,
        androidx.compose.animation.core.tween(120), label = "large folder icons")
    // Its own Style from Customize, when it chose one; else the launcher-wide tile, as every folder's.
    LargeFolderTile(folder.appIds.mapNotNull(apps::get), Modifier.fillMaxSize().onGloballyPositioned { bounds = it.boundsInRoot() }
        .testTag("large-folder-$slot"), title = folder.title, iconsAlpha = { 1f - iconsGone }, ownStyle = FolderStyles.shownLarge(slot)) { HomeAppsBridge.openFolder(slot, bounds) }
}

/**
 * The tile a folder is drawn on, small or large: the material of Home's widgets, taken from the launcher-wide widget tile (Appearance ›
 * Widgets, which Appearance › Look sets), so a folder beside a widget is made of the same thing; a large folder may choose its own [own] in
 * Customize, as a widget may (a small one-cell folder always follows the launcher-wide tile). Card is the
 * widget card; Frosted the frosted widget; Hyper Glass the hyper widget; Glass the widget's clear glass. No tile would leave a folder with no
 * container, so it is Frosted. With Reduce Transparency every folder is the card, as every widget is. Only the material follows the widget:
 * [shape] is the folder's own.
 *
 * [live] is whether the tile may sample the wallpaper's backdrop (a lens, as a glass widget does): true for a large folder, of which a page has
 * few. A small folder's tile does not (a lens on every small folder tile crashed the view tree when it was torn down): where a widget would
 * draw live glass, it draws the clear material in plain fills, with the same tint and sheen.
 */
@Composable
internal fun Modifier.folderSurface(shape: androidx.compose.ui.graphics.Shape, live: Boolean,
    /** A large folder's own Style (Customize), or null to follow the launcher-wide tile, as a small folder always does. */
    own: WidgetStyle? = null): Modifier {
    val glass = LocalPageGlass.current
    val dark = DuoAppearanceRuntime.dark
    // The frosted tint of a frosted widget (WidgetSlots' frostedWidget, which is private there): the same values.
    val frostTint = if (dark) Color.Black.copy(alpha = .22f) else Color.White.copy(alpha = .26f)
    val style = folderTileStyle(glass, own)
    if (glass == null) {
        // Reduce Transparency: the card, as a widget is.
        if (style == WidgetStyle.CARD) return widgetCard(shape)
        // Glass is on but this is drawn outside Home's pages (a folder carried under the finger, or landing): no page glass to take a widget
        // tile from, so it stays as it was, frosted where the blurred wallpaper is at hand, else the plain see-through fill.
        return frostedGlass(shape, frostTint, elevated = false, card = false) { clearFolderFill(shape, null) }
    }
    val clearSurface = GlassFinish.tint(glass.tint.copy(alpha = GlassKind.CLEAR.tintAlpha))
    return when (style) {
        WidgetStyle.CARD -> widgetCard(shape)
        // As WidgetSlots' frostedWidget draws a widget in any outline: the blurred wallpaper picture; until it is ready, frosted live glass.
        WidgetStyle.FROSTED -> frostedGlass(shape, frostTint, elevated = false, card = false) {
            if (live) shapedGlass(glass, shape, surface = GlassFinish.tint(glass.tint.copy(alpha = GlassKind.REGULAR.tintAlpha)))
            else clearFolderFill(shape, glass)
        }
        // As a hyper widget in a shape; its clear glass until the wallpaper's picture is ready.
        WidgetStyle.HYPER -> hyperWidget(shape, glass.tint) {
            if (live) shapedGlass(glass, shape, surface = clearSurface) else clearFolderFill(shape, glass)
        }
        // Glass: the clear liquid glass a glass widget is drawn in.
        else -> if (live) liquidGlass(glass.backdrop, shape, glass.tint, kind = GlassKind.CLEAR, settings = glass.settings, fixed = true)
            else clearFolderFill(shape, glass)
    }
}

/** The widget tile a folder takes under [glass] (see [folderSurface]): the card with Reduce Transparency, null outside Home's pages with glass on
 *  (no page glass to take it from), else a large folder's [own] Style or the launcher-wide widget tile, with No tile as Frosted (a folder
 *  needs a container). */
private fun folderTileStyle(glass: PageGlass?, own: WidgetStyle? = null): WidgetStyle? {
    if (glass == null) return if (!UnoAesthetic.glass) WidgetStyle.CARD else null
    val hyperAvailable = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
    return WidgetStyleRules.resolve(own, glass.widgetStyle, glassAvailable = true, hyperAvailable = hyperAvailable)
        .let { if (it == WidgetStyle.NONE) WidgetStyle.FROSTED else it }
}

/** The clear material in plain fills (no backdrop): the glass's own tint and sheen with a fine fading rim; with no page glass, a see-through
 *  tile with a soft rim. What a folder tile was drawn in before it followed the widget tile. */
@Composable
private fun Modifier.clearFolderFill(shape: androidx.compose.ui.graphics.Shape, glass: PageGlass?): Modifier =
    if (glass != null) clip(shape)
        .background(GlassFinish.tint(glass.tint.copy(alpha = GlassKind.CLEAR.tintAlpha)))
        .background(GlassFinish.Sheen)
        .border(.75.dp, androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color.White.copy(alpha = .6f), Color.White.copy(alpha = .08f),
            Color.White.copy(alpha = .28f))), shape)
    else clip(shape).background(Glass.copy(alpha = .72f)).border(1.dp, Color.White.copy(alpha = .55f), shape)

/** A large folder's face for [all] (in order): its glass tile and as many icons as fit, the rest in a small cluster in the last place.
 *  [title] names it to a screen reader; [iconsAlpha] fades the icons (not the tile) while the folder's panel is open. */
@Composable
internal fun LargeFolderTile(all: List<AppEntry>, modifier: Modifier, title: String = "", iconsAlpha: () -> Float = { 1f },
    /** Its own Style (see [folderSurface]); null follows the launcher-wide tile. */
    ownStyle: WidgetStyle? = null, onOpenOptions: () -> Unit) {
    // A screen reader hears what a tap on the tile does: the folder opens, with how many apps are in it. The cluster's small icons carry no
    // names of their own, so they are not read out as part of this. An empty folder's prompt ("Tap to choose apps") already says it.
    val description = if (all.isEmpty()) null
        else androidx.compose.ui.res.pluralStringResource(com.jake.duolauncher.R.plurals.large_folder_open_description, all.size, title, all.size)
    // The same material as Home's widgets and a folder's small tile (see folderSurface), so a folder grown large reads as the same folder,
    // bigger, and a folder beside a widget is made of what the widget is, framed as the widget is (HomeGrid). Its icons are Home's size
    // where there is room, set inside the tile's own margin; its name is drawn under the tile by the grid, as an app's label is.
    BoxWithConstraints(modifier) {
    val tileShape = remember(maxWidth, maxHeight) { LargeFolderRules.shape(maxWidth.value, maxHeight.value) }
    Box(Modifier.fillMaxSize()
        .folderSurface(tileShape, live = true, own = ownStyle)
        .clickable(onClick = onOpenOptions)
        .semantics { description?.let { contentDescription = it } }) {
        BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { alpha = iconsAlpha() }) {
            // Home's icon size, inside the tile's own margin (the tile is a widget's frame, so its icons are a little in from Home's columns).
            val homeIcon = LargeFolderRules.homeIconDp
            // On a tile one small icon wide or tall (Icon Size turned down) the margin gives way first, so its icons stay 28 dp or more.
            val pad = (homeIcon * LargeFolderRules.PAD_FRACTION).coerceAtMost(minOf(maxWidth.value, maxHeight.value) / 4f)
                .coerceAtMost(((minOf(maxWidth.value, maxHeight.value) - 28f) / 2f).coerceAtLeast(2f))
            val stretch = LocalFaceStretch.current
            val innerW = maxWidth.value - stretch.width.value - 2 * pad; val innerH = maxHeight.value - stretch.height.value - 2 * pad
            // A tile one icon tall or wide is a line of places, evenly set along it; anything bigger is a grid of them.
            val across = innerH < homeIcon * 1.6f; val down = !across && innerW < homeIcon * 1.6f
            val lineIcon = minOf(homeIcon, if (across) innerH else innerW)
            val (linePlaces, lineGap) = LargeFolderRules.line((if (across) innerW else innerH) + 2 * pad, lineIcon)
            val (columns, rows) = when { across -> linePlaces to 1; down -> 1 to linePlaces; else -> LargeFolderRules.grid(innerW, innerH, homeIcon) }
            val capacity = columns * rows
            val icon = if (across || down) lineIcon else LargeFolderRules.iconFor(innerW, innerH, columns, rows, homeIcon)
            // More apps than room: the last place holds a little grid of the next four, as an iPhone's large folder does.
            val overflow = all.size > capacity && capacity > 1
            val shown = all.take(if (overflow) capacity - 1 else capacity)
            val rest = if (overflow) all.drop(capacity - 1).take(4) else emptyList()
            // On the card (near-white in light mode) the prompt takes the card's ink; on glass it is white.
            val onCard = folderTileStyle(LocalPageGlass.current, ownStyle) == WidgetStyle.CARD
            if (shown.isEmpty()) Text(stringResource(com.jake.duolauncher.R.string.large_folder_choose_apps),
                color = (if (onCard) cardInk().color else Color.White).copy(alpha = .8f),
                style = UnoType.caption1, modifier = Modifier.padding(pad.dp))
            val places: List<Any> = shown + (if (rest.isNotEmpty()) listOf(rest) else emptyList())
            // In a grid, places spread evenly from the first icon's spot (the margin in) to the last's.
            val stepX = if (columns > 1) (innerW - icon) / (columns - 1) else 0f
            val stepY = if (rows > 1) (innerH - icon) / (rows - 1) else 0f
            places.forEachIndexed { i, place ->
                val cx = if (across) lineGap + i * (icon + lineGap) else pad + (i % columns) * stepX + (if (columns == 1) (innerW - icon) / 2 else 0f)
                val cy = if (down) lineGap + i * (icon + lineGap) else pad + (i / columns) * stepY + (if (rows == 1) (innerH - icon) / 2 else 0f)
                // Each icon glides to its new place when the face is re-laid for another size, as Home's own icons do.
                key(if (place is AppEntry) place.id else "more") {
                val x by androidx.compose.animation.core.animateDpAsState(cx.dp, HomeMotion.dp, label = "folder icon x")
                val y by androidx.compose.animation.core.animateDpAsState(cy.dp, HomeMotion.dp, label = "folder icon y")
                val size by androidx.compose.animation.core.animateDpAsState(icon.dp, HomeMotion.dp, label = "folder icon size")
                Box(Modifier.offset(x, y).size(size), contentAlignment = Alignment.Center) {
                    if (place is List<*>) {
                        @Suppress("UNCHECKED_CAST") MiniCluster(place as List<AppEntry>, icon)
                    } else {
                        val app = place as AppEntry
                        Image(app.image, null, Modifier.fillMaxSize().clip(Corner.icon)
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                HomeAppsBridge.launch(app, null)
                            }.semantics { contentDescription = app.label }.testTag("large-folder-app-${app.id}"))
                    }
                }
                }
            }
        }
    }
    }
}

/** Choose the apps (and the name) of a large folder. */
@Composable
internal fun LargeFolderEditor(slot: Int, apps: List<AppEntry>, onClose: () -> Unit) {
    val folder = LargeFolders.of(slot)
    Column(Modifier.fillMaxWidth().fillMaxHeight(.88f).padding(horizontal = 24.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(com.jake.duolauncher.R.string.large_folder), Modifier.weight(1f), style = com.jake.duolauncher.appearance.Heads.sheet)
            GlassButton(onClick = onClose, modifier = Modifier.testTag("large-folder-done")) { Text(stringResource(com.jake.duolauncher.R.string.done)) }
        }
        GlassField(folder.title, { LargeFolders.rename(slot, it) }, Modifier.fillMaxWidth().testTag("large-folder-name"),
            singleLine = true, label = { Text(stringResource(com.jake.duolauncher.R.string.name)) })
        Text("${folder.appIds.size} of ${LargeFolderRules.MAX_APPS} apps. Resize it on Home to show more icons at once.",
            Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.weight(1f)) {
            items(apps, key = { it.id }) { app ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(Corner.medium)
                    .toggleable(value = app.id in folder.appIds, role = androidx.compose.ui.semantics.Role.Checkbox) { LargeFolders.toggle(slot, app.id) }
                    .testTag("large-folder-pick-${app.id}"),
                    verticalAlignment = Alignment.CenterVertically) {
                    GlassCheckbox(app.id in folder.appIds, null)
                    Image(app.image, null, Modifier.size(32.dp).clip(Corner.icon))
                    Text(app.label, Modifier.padding(start = 12.dp), maxLines = 1)
                }
            }
        }
    }
}

/** Four apps small in the space of one icon: what is left of a large folder that has more apps than room. */
@Composable
private fun MiniCluster(apps: List<AppEntry>, iconDp: Float) {
    val gap = iconDp * .08f
    val small = (iconDp - gap) / 2f
    Column(Modifier.size(iconDp.dp).testTag("large-folder-more"), verticalArrangement = Arrangement.spacedBy(gap.dp)) {
        apps.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap.dp)) {
                // No names here: the cluster is part of the tile, which a screen reader announces as the folder to open.
                pair.forEach { app -> Image(app.image, null, Modifier.size(small.dp).clip(Corner.icon)) }
            }
        }
    }
}

