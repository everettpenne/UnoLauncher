package com.jake.duolauncher.widgets

import com.jake.duolauncher.appearance.*
import com.jake.duolauncher.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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

/** The Habit widget: one thing to do each day. Tap to tick today; the streak and the last seven days show how it is going. Tap its name to rename. */
@Composable
internal fun HabitFace(slot: Int, onOptions: () -> Unit) {
    val today = rememberNow(60 * 60_000L).toLocalDate()
    val days = HabitLogic.parse(WidgetData.get(slot, "days"))
    val name = WidgetData.get(slot, "name", "Habit")
    val done = today in days
    val streak = HabitLogic.streak(days, today)
    var editing by remember { mutableStateOf(false) }
    GlassCard(onClick = { WidgetData.set(slot, "days", HabitLogic.save(HabitLogic.toggle(days, today))) }, modifier = Modifier.testTag("uno-habit-$slot")) {
        val ink = LocalGlassInk.current
        val accent = widgetAccent(WidgetColors.Green)
        Box(Modifier.clip(Corner.small).clickable { editing = true }.testTag("habit-name")) { CardTitle(Icons.Rounded.CheckCircle, name, accent) }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(streak.toString(), color = ink.primary, style = WidgetType.hero, maxLines = 1)
            Text(if (streak == 1) " day" else " days", color = ink.soft(), style = WidgetType.unit, modifier = Modifier.padding(bottom = 6.dp))
        }
        // The last seven days, today last and ringed.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            HabitLogic.week(days, today).forEachIndexed { i, did ->
                // Today, not yet done, is ringed in the accent: the one dot a tap changes.
                Box(Modifier.size(14.dp).clip(CircleShape).background(if (did) accent else ink.soft(.16f))
                    .then(if (i == 6 && !did) Modifier.border(2.dp, accent, CircleShape) else Modifier))
            }
        }
        Text(if (done) "Done today" else "Tap when done today", color = ink.soft(), style = WidgetType.caption, maxLines = 1)
    }
    if (editing) {
        var draft by remember { mutableStateOf(name) }
        GlassDialog(onDismissRequest = { editing = false }, title = "Habit", actions = {
            GlassButton("Start over", { WidgetData.set(slot, "days", ""); editing = false })
            GlassButton("Cancel", { editing = false })
            GlassButton("Save", { WidgetData.set(slot, "name", draft.ifBlank { "Habit" }); editing = false }, prominent = true)
        }) { GlassTextField(draft, { draft = WidgetText.name(it) }, placeholder = "Read, stretch, walk…", singleLine = true) }
    }
}
