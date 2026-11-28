package com.jake.duolauncher.widgets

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
    val today = rememberNow(60 * 60_000L).toLocalDate()
    val count = WaterLogic.today(WidgetData.get(slot, "date"), WidgetData.getInt(slot, "count"), today)
    val goal = WidgetData.get(slot, "goal").toIntOrNull() ?: WaterLogic.DEFAULT_GOAL
    fun save(n: Int) { WidgetData.set(slot, "date", today.toString()); WidgetData.set(slot, "count", n.toString()) }
    var editing by remember { mutableStateOf(false) }
    GlassCard(onClick = { save(WaterLogic.add(count, 1)) }, modifier = Modifier.testTag("uno-water-$slot")) {
        val ink = LocalGlassInk.current
        val accent = widgetAccent(WidgetColors.Blue)
        Box(Modifier.fillMaxWidth()) {
            Box(Modifier.padding(end = 30.dp).clip(Corner.small).clickable { editing = true }) { CardTitle(Icons.Rounded.WaterDrop, "Water", accent) }
            Box(Modifier.align(Alignment.CenterEnd).size(26.dp).clip(CircleShape).background(ink.soft(.18f))
                .clickable { save(WaterLogic.add(count, -1)) }.semantics { contentDescription = "One glass fewer" }.testTag("water-minus"),
                contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Remove, null, tint = ink.primary, modifier = Modifier.size(16.dp)) }
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(count.toString(), color = ink.primary, style = WidgetType.hero, maxLines = 1, modifier = Modifier.testTag("water-count"))
            Text(" of $goal", color = ink.soft(), style = WidgetType.unit, modifier = Modifier.padding(bottom = 6.dp))
        }
        // A bar that fills toward the goal, and stays full past it.
        Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(ink.soft(.16f))) {
            Box(Modifier.fillMaxWidth((count.toFloat() / goal).coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(accent))
        }
        Text(if (count >= goal) "Goal reached" else "Tap for a glass", color = ink.soft(), style = WidgetType.caption, maxLines = 1)
    }
    if (editing) GlassDialog(onDismissRequest = { editing = false }, title = "Daily goal", actions = {
        GlassButton("Reset today", { save(0); editing = false }); GlassButton("Done", { editing = false }, prominent = true)
    }) {
        GlassChips(WaterLogic.GOALS, goal, { "$it glasses" }, { WidgetData.set(slot, "goal", it.toString()) })
    }
}
