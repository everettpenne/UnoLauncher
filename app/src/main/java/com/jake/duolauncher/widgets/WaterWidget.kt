package com.jake.duolauncher.widgets

import com.jake.duolauncher.R
import androidx.compose.ui.res.stringResource

import com.jake.duolauncher.appearance.*
import com.jake.duolauncher.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

/** The Water widget: glasses drunk today toward a goal. Tap to add a glass; the small button takes one away; tap the title to set the goal. */
@Composable
internal fun WaterFace(slot: Int, onOptions: () -> Unit) {
    // Wakes at local midnight (and reads the date afresh each time Home comes back), so yesterday's glasses never show as today's.
    val onScreen = rememberOnScreen()
    val today = rememberAlignedNow(TickUnit.Midnight, onScreen.visible).toLocalDate()
    // Water's figures are under its own keys (TrackerKeys), since a Count or Streak face switched in place shares this slot; data saved
    // before that is read where it was and moved on first sight.
    val data = TrackerKeys.water { WidgetData.get(slot, it) }
    val count = WaterLogic.today(data.date, data.count, today)
    val goal = data.goal.toIntOrNull() ?: WaterLogic.DEFAULT_GOAL
    LaunchedEffect(slot) { moveOldWaterKeys(slot) }
    val fallbackName = stringResource(R.string.w_water_title)
    val name = trackerName(slot, fallbackName)
    // A tap reads the date itself, so one just after midnight starts the new day even before the face has redrawn.
    fun save(by: Int) {
        moveOldWaterKeys(slot)
        val now = java.time.LocalDate.now()
        val saved = TrackerKeys.water { WidgetData.get(slot, it) }
        val base = WaterLogic.today(saved.date, saved.count, now)
        WidgetData.set(slot, TrackerKeys.DATE, now.toString()); WidgetData.set(slot, TrackerKeys.COUNT, WaterLogic.add(base, by).toString())
    }
    var editing by remember { mutableStateOf(false) }
    GlassCard(onClick = { save(1) }, modifier = Modifier.testTag("uno-water-$slot").onScreen(onScreen)) {
        val ink = LocalGlassInk.current
        val accent = widgetAccent(WidgetColors.Blue)
        Box(Modifier.fillMaxWidth()) {
            Box(Modifier.padding(end = 30.dp).clip(Corner.small).clickable { editing = true }) { CardTitle(Icons.Rounded.WaterDrop, name, accent) }
            // A full 44 dp touch area round the small circle, without making the header taller.
            val fewer = stringResource(R.string.w_water_fewer)
            Box(Modifier.align(Alignment.CenterEnd).touchArea(26.dp).clip(CircleShape)
                .clickable { save(-1) }.semantics { contentDescription = fewer }.testTag("water-minus"),
                contentAlignment = Alignment.Center) {
                Box(Modifier.size(26.dp).clip(CircleShape).background(ink.soft(.18f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Remove, null, tint = ink.primary, modifier = Modifier.size(16.dp))
                }
            }
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(count.toString(), color = ink.primary, style = WidgetType.hero, maxLines = 1, modifier = Modifier.testTag("water-count"))
            Text(stringResource(R.string.w_water_of_goal, goal), color = ink.soft(), style = WidgetType.unit, modifier = Modifier.padding(bottom = 6.dp))
        }
        // A bar that fills toward the goal, and stays full past it.
        Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(ink.soft(.16f))) {
            Box(Modifier.fillMaxWidth((count.toFloat() / goal).coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(accent))
        }
        Text(stringResource(if (count >= goal) R.string.w_water_goal_reached else R.string.w_water_tap), color = ink.soft(), style = WidgetType.caption, maxLines = 1)
    }
    if (editing) {
        var draft by remember { mutableStateOf(if (name == fallbackName) "" else name) }
        fun keepName() = TrackerKeys.nameToSave(draft, fallbackName).let { if (it == null) WidgetData.remove(slot, TrackerKeys.NAME) else WidgetData.set(slot, TrackerKeys.NAME, it) }
        GlassDialog(onDismissRequest = { editing = false }, title = stringResource(R.string.w_daily_goal), actions = {
            GlassButton(stringResource(R.string.w_water_reset), {
                moveOldWaterKeys(slot)
                WidgetData.set(slot, TrackerKeys.DATE, java.time.LocalDate.now().toString()); WidgetData.set(slot, TrackerKeys.COUNT, "0"); editing = false })
            GlassButton(stringResource(R.string.w_done), { keepName(); editing = false }, prominent = true)
        }) {
            // The tracker's name, shared with the Count and Streak faces: blank keeps "Water".
            GlassTextField(draft, { draft = WidgetText.name(it) }, placeholder = fallbackName, singleLine = true)
            val labels = WaterLogic.GOALS.associateWith { androidx.compose.ui.res.pluralStringResource(R.plurals.w_water_glasses, it, it) }
            GlassChips(WaterLogic.GOALS, goal, { labels.getValue(it) }, { moveOldWaterKeys(slot); WidgetData.set(slot, TrackerKeys.GOAL, it.toString()) })
        }
    }
}

/** Moves Water's data saved under its old keys to its own ([TrackerKeys.migration]); nothing when there is none. Never while drawing. */
private fun moveOldWaterKeys(slot: Int) {
    TrackerKeys.migration { WidgetData.get(slot, it) }.forEach { (key, value) ->
        if (value == null) WidgetData.remove(slot, key) else WidgetData.set(slot, key, value)
    }
}
