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

    /** A large folder's corner: an icon's corner grown by its margin, so the tile's curve runs parallel to its icons'. */
    fun shape() = ContinuousShape((homeIconDp * (.23f + PAD_FRACTION)).dp)

    /** The margin round a large folder's places, as a share of Home's icon size. */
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

/** What the folder face needs from the launcher screen to start an app: set by LauncherScreen each composition. */
internal object HomeAppsBridge {
    var apps by mutableStateOf<Map<String, AppEntry>>(emptyMap())
    var launch: (AppEntry, android.graphics.Rect?) -> Unit = { _, _ -> }
}

/** How far the frame round a large folder's face is being pulled past its size (a corner held, see HomeResize): the face lays its icons out
 *  for the size without it, so they stay on Home's grid while the glass stretches. */
internal val LocalFaceStretch = androidx.compose.runtime.staticCompositionLocalOf { androidx.compose.ui.unit.DpSize.Zero }

/** The face of a large folder on Home: its title and as many app icons as fit, each opening its app directly. Anything that is
 * not an icon (the title, the empty space) goes to [onOpenOptions].
 */
@Composable
internal fun LargeFolderFace(slot: Int, onOpenOptions: () -> Unit) {
    val apps = HomeAppsBridge.apps
    LargeFolderTile(LargeFolders.of(slot).appIds.mapNotNull(apps::get), Modifier.fillMaxSize().testTag("large-folder-$slot"), onOpenOptions)
}

/** A large folder's face for [all] (in order): its glass tile and as many icons as fit, the rest in a small cluster in the last place. Home's
 *  large folders and the App Library's category tiles are both drawn with it. */
@Composable
internal fun LargeFolderTile(all: List<AppEntry>, modifier: Modifier, onOpenOptions: () -> Unit) {
    val dark = DuoAppearanceRuntime.dark
    val glass = LocalPageGlass.current
    // The same frosted glass as a folder's small tile (the blurred wallpaper, a faint tint and a fine bright rim), so a folder grown large
    // reads as the same folder, bigger. Its icons are Home's size; its name is drawn under the tile by the grid, as an app's label is.
    Box(modifier
        .frostedGlass(LargeFolderRules.shape(), if (dark) Color.Black.copy(alpha = .22f) else Color.White.copy(alpha = .26f), elevated = false, card = false) {
            this.then(if (glass != null) Modifier.clip(LargeFolderRules.shape()).background(GlassFinish.tint(glass.tint.copy(alpha = GlassKind.CLEAR.tintAlpha)))
                .background(GlassFinish.Sheen) else Modifier.clip(LargeFolderRules.shape()).background(Glass.copy(alpha = .62f)))
        }
        .border(.75.dp, androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color.White.copy(alpha = .6f), Color.White.copy(alpha = .08f),
            Color.White.copy(alpha = .28f))), LargeFolderRules.shape())
        .clickable(onClick = onOpenOptions)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Home's icon size, and the same margin the grid gave the tile round its places, so the top-left icon is where an app's would be.
            val homeIcon = LargeFolderRules.homeIconDp
            val pad = (homeIcon * LargeFolderRules.PAD_FRACTION).coerceAtMost(minOf(maxWidth.value, maxHeight.value) / 4f)
            val stretch = LocalFaceStretch.current
            val innerW = maxWidth.value - stretch.width.value - 2 * pad; val innerH = maxHeight.value - stretch.height.value - 2 * pad
            val (columns, rows) = LargeFolderRules.grid(innerW, innerH, homeIcon)
            val capacity = columns * rows
            val icon = LargeFolderRules.iconFor(innerW, innerH, columns, rows, homeIcon)
            // More apps than room: the last place holds a little grid of the next four, as an iPhone's large folder does.
            val overflow = all.size > capacity && capacity > 1
            val shown = all.take(if (overflow) capacity - 1 else capacity)
            val rest = if (overflow) all.drop(capacity - 1).take(4) else emptyList()
            if (shown.isEmpty()) Text(stringResource(com.jake.duolauncher.R.string.large_folder_choose_apps), color = Color.White.copy(alpha = .8f),
                style = UnoType.caption1, modifier = Modifier.padding(pad.dp))
            val places: List<Any> = shown + (if (rest.isNotEmpty()) listOf(rest) else emptyList())
            // Places spread evenly from the first icon's spot to the last's, so on a 2 by 2 folder they sit on Home's own columns and rows.
            val stepX = if (columns > 1) (innerW - icon) / (columns - 1) else 0f
            val stepY = if (rows > 1) (innerH - icon) / (rows - 1) else 0f
            places.forEachIndexed { i, place ->
                val cx = pad + (i % columns) * stepX + (if (columns == 1) (innerW - icon) / 2 else 0f)
                val cy = pad + (i / columns) * stepY + (if (rows == 1) (innerH - icon) / 2 else 0f)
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
                pair.forEach { app -> Image(app.image, app.label, Modifier.size(small.dp).clip(Corner.icon)) }
            }
        }
    }
}

