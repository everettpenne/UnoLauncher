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

    /** The columns and rows of places on a face [widthDp] by [heightDp] (inside its padding): about one place per [PLACE_DP], at least one.
     *  A 2 by 2 folder (about 120 dp inside) gets four places, as an iPhone's large folder does. */
    fun grid(widthDp: Float, heightDp: Float): Pair<Int, Int> =
        (widthDp / PLACE_DP).toInt().coerceIn(1, 8) to (heightDp / PLACE_DP).toInt().coerceIn(1, 8)
    const val PLACE_DP = 52f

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

/** The face of a large folder on Home: its title and as many app icons as fit, each opening its app directly. Anything that is
 * not an icon (the title, the empty space) goes to [onOpenOptions].
 */
@Composable
internal fun LargeFolderFace(slot: Int, onOpenOptions: () -> Unit) {
    val folder = LargeFolders.of(slot)
    val apps = HomeAppsBridge.apps
    val dark = DuoAppearanceRuntime.dark
    val glass = LocalPageGlass.current
    // The same frosted glass as a folder's small tile (the blurred wallpaper, a faint tint and a fine bright rim), so a folder grown large
    // reads as the same folder, bigger. The apps share the space evenly at Home's icon size or less; the name sits along the bottom.
    Box(Modifier.fillMaxSize().testTag("large-folder-$slot")
        .frostedGlass(Corner.large, if (dark) Color.Black.copy(alpha = .22f) else Color.White.copy(alpha = .26f), elevated = false, card = false) {
            this.then(if (glass != null) Modifier.clip(Corner.large).background(GlassFinish.tint(glass.tint.copy(alpha = GlassKind.CLEAR.tintAlpha)))
                .background(GlassFinish.Sheen) else Modifier.clip(Corner.large).background(Glass.copy(alpha = .62f)))
        }
        .border(.75.dp, androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color.White.copy(alpha = .6f), Color.White.copy(alpha = .08f),
            Color.White.copy(alpha = .28f))), Corner.large)
        .clickable(onClick = onOpenOptions)) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 10.dp)) {
            val titled = maxHeight.value >= 120f
            val titleRoom = if (titled) 14f else 0f
            val (columns, rows) = LargeFolderRules.grid(maxWidth.value, maxHeight.value - titleRoom)
            val capacity = columns * rows
            val cellW = maxWidth.value / columns
            val cellH = (maxHeight.value - titleRoom) / rows
            val icon = (minOf(cellW, cellH) * .82f).coerceAtMost(64f)
            val all = folder.appIds.mapNotNull(apps::get)
            // More apps than room: the last place holds a little grid of the next four, as an ordinary folder's tile does.
            val overflow = all.size > capacity && capacity > 1
            val shown = all.take(if (overflow) capacity - 1 else capacity)
            val rest = if (overflow) all.drop(capacity - 1).take(4) else emptyList()
            Column(Modifier.fillMaxSize()) {
                if (shown.isEmpty()) Text(stringResource(com.jake.duolauncher.R.string.large_folder_choose_apps), color = Color.White.copy(alpha = .8f), style = UnoType.caption1, modifier = Modifier.padding(4.dp))
                val places: List<Any> = shown + (if (rest.isNotEmpty()) listOf(rest) else emptyList())
                places.chunked(columns).forEach { row ->
                    Row(Modifier.fillMaxWidth().height(cellH.dp)) {
                        row.forEach { place ->
                            Box(Modifier.width(cellW.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                                if (place is List<*>) {
                                    @Suppress("UNCHECKED_CAST") MiniCluster(place as List<AppEntry>, icon)
                                } else {
                                    val app = place as AppEntry
                                    Image(app.image, null, Modifier.size(icon.dp).clip(Corner.icon)
                                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                            HomeAppsBridge.launch(app, null)
                                        }.semantics { contentDescription = app.label }.testTag("large-folder-app-${app.id}"))
                                }
                            }
                        }
                    }
                }
            }
            if (titled) Text(folder.title, color = Color.White, style = UnoType.caption1, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().testTag("large-folder-title"))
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

