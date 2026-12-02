package com.jake.duolauncher.search

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.jake.duolauncher.AppEntry
import org.json.JSONArray

/**
 * The App Library's Categories view as the reference shows it: a grid of category tiles, two across, each the face of a 2 by 2 large folder.
 * A tile is held and dragged to put it elsewhere (the others re-flow, and the order is kept), or taken to Home, where it becomes a large
 * folder of that category's apps. The rules here are pure, so they are unit-tested.
 */
internal object LibraryCategoryRules {
    const val COLUMNS = 2

    /** The categories in the order the person left them: the saved ones still there first, as saved, then any new ones in [natural] order. */
    fun order(natural: List<String>, saved: List<String>): List<String> {
        val present = natural.toSet()
        val kept = saved.distinct().filter { it in present }
        return kept + natural.filter { it !in kept }
    }

    /** [order] with [key] taken out and put back at [index] (held within the list). Unchanged when [key] is not in it. */
    fun move(order: List<String>, key: String, index: Int): List<String> {
        if (key !in order) return order
        val without = order - key
        return without.toMutableList().apply { add(index.coerceIn(0, without.size), key) }
    }

    /**
     * Where a dragged tile would go, for the finger at [point]: the index of the place whose centre is nearest, among [places] (each place's
     * bounds, in order, with the dragged tile's own place still among them). Null when there are none.
     */
    fun slotUnder(point: Offset, places: List<Rect>): Int? =
        places.indices.minByOrNull { (places[it].center - point).getDistanceSquared() }

    fun parse(raw: String?): List<String> = runCatching {
        val array = JSONArray(raw ?: return emptyList())
        List(array.length()) { array.optString(it) }.filter { it.isNotBlank() }.distinct()
    }.getOrDefault(emptyList())

    fun serialize(order: List<String>): String = JSONArray(order).toString()
}

/** The order the person gave the category tiles, kept on the phone. */
internal object LibraryCategoryOrder {
    private var prefs: android.content.SharedPreferences? = null
    var saved by mutableStateOf<List<String>>(emptyList()); private set

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences("library_categories", Context.MODE_PRIVATE)
        saved = LibraryCategoryRules.parse(runCatching { prefs?.getString("order", null) }.getOrNull())
    }

    fun save(order: List<String>) {
        if (order == saved) return
        saved = order
        prefs?.edit()?.putString("order", LibraryCategoryRules.serialize(order))?.apply()
    }
}

/**
 * A category tile being dragged: the library publishes its categories (each one's apps, in order) and the order it would have if the tile were
 * let go now; the launcher screen reads them to draw the tile under the finger, to save the order on a drop in the library, and to make the
 * large folder on a drop on Home.
 */
internal object LibraryCategoryDrag {
    var groups by mutableStateOf<Map<String, List<AppEntry>>>(emptyMap())
    var previewOrder by mutableStateOf<List<String>?>(null)
}
