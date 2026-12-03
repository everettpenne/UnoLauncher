package com.jake.duolauncher.widgets

import com.jake.duolauncher.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource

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
    // Wakes at local midnight (and reads the date afresh each time Home comes back), so a tap after midnight never ticks yesterday.
    val onScreen = rememberOnScreen()
    val today = rememberAlignedNow(TickUnit.Midnight, onScreen.visible).toLocalDate()
    val days = HabitLogic.parse(WidgetData.get(slot, "days"))
    val fallbackName = stringResource(R.string.w_habit_title)
    val name = trackerName(slot, fallbackName)
    val done = today in days
    val streak = HabitLogic.streak(days, today)
    var editing by remember { mutableStateOf(false) }
    // The tap reads the date itself, so it ticks the day it is, whatever the face last drew.
    GlassCard(onClick = { val now = java.time.LocalDate.now(); WidgetData.set(slot, "days", HabitLogic.save(HabitLogic.toggle(HabitLogic.parse(WidgetData.get(slot, "days")), now))) },
        modifier = Modifier.testTag("uno-habit-$slot").onScreen(onScreen)) {
        val ink = LocalGlassInk.current
        val accent = widgetAccent(WidgetColors.Rose)
        Box(Modifier.clip(Corner.small).clickable { editing = true }.testTag("habit-name")) { CardTitle(Icons.Rounded.CheckCircle, name, accent) }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(streak.toString(), color = ink.primary, style = WidgetType.hero, maxLines = 1)
            Text(pluralStringResource(R.plurals.w_habit_days, streak), color = ink.soft(), style = WidgetType.unit, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
        }
        // The last seven days, today last and ringed.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            HabitLogic.week(days, today).forEachIndexed { i, did ->
                // Today, not yet done, is ringed in the accent: the one dot a tap changes.
                Box(Modifier.size(14.dp).clip(CircleShape).background(if (did) accent else ink.soft(.16f))
                    .then(if (i == 6 && !did) Modifier.border(2.dp, accent, CircleShape) else Modifier))
            }
        }
        Text(stringResource(if (done) R.string.w_habit_done_today else R.string.w_habit_tap), color = ink.soft(), style = WidgetType.caption, maxLines = 1)
    }
    if (editing) {
        var draft by remember { mutableStateOf(name) }
        GlassDialog(onDismissRequest = { editing = false }, title = fallbackName, actions = {
            GlassButton(stringResource(R.string.w_habit_start_over), { WidgetData.set(slot, "days", ""); editing = false })
            GlassButton(stringResource(R.string.w_cancel), { editing = false })
            GlassButton(stringResource(R.string.w_save), { TrackerKeys.nameToSave(draft, fallbackName).let { if (it == null) WidgetData.remove(slot, TrackerKeys.NAME) else WidgetData.set(slot, TrackerKeys.NAME, it) }; editing = false }, prominent = true)
        }) { GlassTextField(draft, { draft = WidgetText.name(it) }, placeholder = stringResource(R.string.w_habit_hint), singleLine = true) }
    }
}
