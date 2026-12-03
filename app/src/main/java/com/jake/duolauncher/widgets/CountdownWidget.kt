package com.jake.duolauncher.widgets

import com.jake.duolauncher.R

import androidx.compose.ui.res.stringResource
import com.jake.duolauncher.island.*
import com.jake.duolauncher.appearance.*

import com.jake.duolauncher.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** The Countdown widget: its face (the drawing) and its own helpers. Registered in [UnoWidgets]. */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CountdownFace(slot: Int, onOptions: () -> Unit) {
    // Days only change at midnight.
    val onScreen = rememberOnScreen()
    val today = rememberAlignedNow(TickUnit.Midnight, onScreen.visible).toLocalDate()
    val fallbackName = stringResource(R.string.w_countdown_title)
    val name = WidgetData.get(slot, "name").ifBlank { fallbackName }
    val set = Countdown.parse(WidgetData.get(slot, "date"))
    val yearly = WidgetData.get(slot, "yearly") == "1"
    // A yearly countdown (a birthday) rolls on to the next time its day comes round; the date shown is that next one.
    val target = set?.let { Countdown.target(today, it, yearly) }
    var editing by remember { mutableStateOf(false) }
    GlassCard(onClick = { editing = true }, modifier = Modifier.testTag("uno-countdown-$slot").onScreen(onScreen)) {
        val ink = LocalGlassInk.current
        CardTitle(Icons.Rounded.Event, name, widgetAccent(WidgetColors.Warm))
        if (target == null) Text(stringResource(com.jake.duolauncher.R.string.tap_to_set_a_date), color = ink.soft(), style = UnoType.footnote)
        else {
            val (big, unit) = Countdown.label(today, target)
            // The number in the ink, as every widget's big number is (the accent is the header's), with its unit on its baseline.
            Row {
                // Figure by figure, so they hop (or swell) on a touch and when a day passes.
                LivelyFigures(big, WidgetType.hero.copy(color = ink.primary), modifier = Modifier.alignByBaseline(), fidget = rememberFidget())
                if (unit.isNotEmpty()) { Spacer(Modifier.width(5.dp)); Text(unit, color = ink.soft(), style = WidgetType.unit, maxLines = 1, modifier = Modifier.alignByBaseline()) }
            }
            Text(target.format(DateTimeFormatter.ofPattern("EEE, MMM d, yyyy")) + if (yearly) " · " + stringResource(R.string.w_countdown_every_year) else "", color = ink.soft(), style = WidgetType.caption, maxLines = 1)
        }
    }
    if (editing) {
        var draftName by remember { mutableStateOf(name) }
        var draftDate by remember { mutableStateOf(set) }
        var draftYearly by remember { mutableStateOf(yearly) }
        var picking by remember { mutableStateOf(false) }
        GlassDialog(onDismissRequest = { editing = false }, title = fallbackName, actions = {
            GlassButton(stringResource(R.string.w_cancel), { editing = false })
            GlassButton(stringResource(R.string.w_save), {
                WidgetData.set(slot, "name", draftName.ifBlank { fallbackName })
                WidgetData.set(slot, "date", draftDate?.toString().orEmpty())
                WidgetData.set(slot, "yearly", if (draftYearly) "1" else "")
                editing = false
            }, prominent = true, tag = "countdown-save")
        }) {
            GlassTextField(draftName, { draftName = WidgetText.name(it) }, placeholder = stringResource(R.string.w_name), singleLine = true, tag = "countdown-name")
            GlassButton(draftDate?.format(DateTimeFormatter.ofPattern("EEE, MMM d, yyyy")) ?: stringResource(R.string.w_countdown_choose_date), { picking = true },
                Modifier.fillMaxWidth(), tag = "countdown-date")
            GlassSwitchRow(stringResource(R.string.w_countdown_yearly), draftYearly, { draftYearly = it }, tag = "countdown-yearly")
        }
        if (picking) GlassDatePickerDialog(initial = draftDate ?: today, onPicked = { draftDate = it; picking = false }, onDismiss = { picking = false })
    }
}
