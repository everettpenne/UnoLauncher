package com.jake.duolauncher.widgets

import com.jake.duolauncher.R

import com.jake.duolauncher.appearance.*

import com.jake.duolauncher.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The Checklist widget: its face (the drawing) and its own helpers. Registered in [UnoWidgets].
 *
 * A small to-do list kept on this phone. Tap a task to tick it off (done ones are struck through and can be cleared
 * from the add sheet); tap anywhere else to add one. The list lives in [WidgetData], is pruned when the widget leaves
 * Home, and travels with settings backups. Nothing is read or sent anywhere.
 */
@Composable
internal fun ChecklistFace(slot: Int, onOptions: () -> Unit) {
    val items = Checklist.parse(WidgetData.get(slot, "items"))
    val listName = WidgetData.get(slot, "listName")
    var adding by remember { mutableStateOf(false) }
    val accent = widgetAccent(WidgetColors.Red)
    val title = listName.ifBlank { stringResource(R.string.w_checklist_title) }
    GlassCard(onClick = { adding = true }, modifier = Modifier.testTag("uno-checklist-$slot")) {
        val ink = LocalGlassInk.current
        val (done, total) = Checklist.doneCount(items)
        // The name, and how far through the list it is on the same line, so the rows get the height.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { CardTitle(Icons.Rounded.CheckCircle, title, accent) }
            if (items.isNotEmpty()) Text(stringResource(R.string.w_checklist_progress, done, total), color = ink.soft(), style = WidgetType.caption, maxLines = 1)
        }
        if (items.isEmpty()) {
            Text(stringResource(com.jake.duolauncher.R.string.tap_to_add_a_task), color = ink.soft(), style = UnoType.footnote,
                modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 4.dp))
        } else {
            val doneWord = stringResource(R.string.w_checklist_done)
            val openWord = stringResource(R.string.w_checklist_not_done)
            // As many rows as the height holds, each a full touch target, with room kept for "+N more" so it is never cut off.
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(top = 2.dp)) {
                val shown = Checklist.rowsThatFit(maxHeight.value, items.size)
                Column(Modifier.fillMaxSize()) {
                    items.take(shown).forEachIndexed { index, item ->
                        Row(Modifier.fillMaxWidth().height(Checklist.ROW_DP.dp).clip(Corner.medium)
                            .clickable { WidgetData.set(slot, "items", Checklist.serialize(Checklist.toggle(items, index))) }
                            .padding(horizontal = 2.dp).testTag("checklist-item-$index"),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (item.done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                if (item.done) doneWord else openWord,
                                tint = if (item.done) accent else ink.soft(), modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(7.dp))
                            Text(item.text, color = if (item.done) ink.soft() else ink.primary, style = UnoType.footnote, maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textDecoration = if (item.done) TextDecoration.LineThrough else null,
                                modifier = Modifier.weight(1f))
                        }
                    }
                    if (items.size > shown) {
                        Text(androidx.compose.ui.res.pluralStringResource(R.plurals.w_checklist_more, items.size - shown, items.size - shown), color = ink.soft(), fontSize = 11.sp, maxLines = 1,
                            modifier = Modifier.height(Checklist.MORE_DP.dp).testTag("checklist-more"))
                    }
                }
            }
        }
    }
    if (adding) {
        var text by remember { mutableStateOf("") }
        var name by remember { mutableStateOf(listName) }
        val close = { WidgetData.set(slot, "listName", name.trim()); adding = false }
        GlassDialog(onDismissRequest = close, title = title, actions = {
            GlassButton(stringResource(R.string.w_done), close, prominent = true, tag = "checklist-done")
        }) {
            GlassTextField(name, { name = WidgetText.name(it) }, placeholder = stringResource(R.string.w_checklist_name_hint), singleLine = true,
                tag = "checklist-name")
            GlassTextField(text, { text = it }, placeholder = stringResource(R.string.w_checklist_new_task), singleLine = true, tag = "checklist-new-task")
            GlassButton(stringResource(R.string.w_add), {
                val next = Checklist.add(items, text)
                if (next != items) { WidgetData.set(slot, "items", Checklist.serialize(next)); text = "" }
            }, enabled = text.isNotBlank(), tag = "checklist-add")
            if (items.any { it.done }) GlassRow(stringResource(R.string.w_checklist_clear_done), onClick = {
                WidgetData.set(slot, "items", Checklist.serialize(Checklist.clearDone(items)))
            }, modifier = Modifier.testTag("checklist-clear-done"))
        }
    }
}

/** The Checklist widget's rules, kept apart from the drawing so each is unit-tested. */
internal object Checklist {
    const val MAX_ITEMS = 12
    /** The most rows a widget shows, however tall it is. */
    const val SHOWN = 8
    /** A row's height: 28 dp, the smallest comfortable target, so a 2 by 2 widget still shows three tasks. At 44 dp it showed two, where
     *  it used to show six (too small to tap, and cut off at the bottom). */
    const val ROW_DP = 28f
    /** The "+N more" line. */
    const val MORE_DP = 16f

    /** How many of [count] tasks fit in [heightDp]: every one when they all fit (at most [SHOWN]), otherwise as many as leave room for the
     *  "+N more" line under them. At least one, so a very short widget still shows the first task. */
    fun rowsThatFit(heightDp: Float, count: Int): Int {
        val all = minOf(count, SHOWN)
        if (all * ROW_DP <= heightDp && count <= SHOWN) return all
        return ((heightDp - MORE_DP) / ROW_DP).toInt().coerceIn(1, all.coerceAtLeast(1))
    }
    const val MAX_TEXT = 40

    /** One task: its words and whether it is done. */
    data class Item(val text: String, val done: Boolean)

    /** "1|Done task\n0|Open task" style storage: the first character is the done flag, then a bar, then the words.
     *  Malformed and blank lines are skipped, and the list never holds more than [MAX_ITEMS]. */
    fun parse(raw: String?): List<Item> = raw.orEmpty().split('\n').mapNotNull { line ->
        if (line.length < 3 || line[1] != '|' || line[0] !in "01") return@mapNotNull null
        val text = line.substring(2).take(MAX_TEXT).trim()
        if (text.isEmpty()) null else Item(text, line[0] == '1')
    }.take(MAX_ITEMS)

    fun serialize(items: List<Item>): String = items.joinToString("\n") { (if (it.done) "1" else "0") + "|" + it.text }

    private fun clean(text: String): String = text.replace("\n", " ").replace("|", " ").trim().take(MAX_TEXT)

    fun toggle(items: List<Item>, index: Int): List<Item> =
        if (index in items.indices) items.mapIndexed { i, item -> if (i == index) item.copy(done = !item.done) else item } else items

    /** Adds a task, unless it is blank, a repeat, or the list is full; the words are tidied of newlines and bars first. */
    fun add(items: List<Item>, text: String): List<Item> {
        val cleaned = clean(text)
        if (cleaned.isEmpty() || items.size >= MAX_ITEMS || items.any { it.text.equals(cleaned, ignoreCase = true) }) return items
        return items + Item(cleaned, done = false)
    }

    fun removeAt(items: List<Item>, index: Int): List<Item> =
        if (index in items.indices) items.toMutableList().also { it.removeAt(index) } else items

    fun clearDone(items: List<Item>): List<Item> = items.filter { !it.done }

    /** (done, total), for the "3 of 5 done" line. */
    fun doneCount(items: List<Item>): Pair<Int, Int> = items.count { it.done } to items.size
}
