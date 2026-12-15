package com.jake.duolauncher.widgets

import com.jake.duolauncher.R

import com.jake.duolauncher.island.*
import com.jake.duolauncher.appearance.*

import com.jake.duolauncher.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale

/** The Month widget: its face (the drawing) and its own helpers. Registered in [UnoWidgets]. */

@Composable
internal fun MonthFace(slot: Int, onOptions: () -> Unit) {
    // Today's ring moves at midnight; nothing else on the face changes.
    val onScreen = rememberOnScreen()
    val today = rememberAlignedNow(TickUnit.Midnight, onScreen.visible).toLocalDate()
    val month = YearMonth.from(today)
    val first = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    val style = MonthGrid.Style.of(WidgetData.get(slot, "style"))
    val big = style == MonthGrid.Style.BIG_DAY
    val cells = remember(month, first, big) { if (big) MonthGrid.filled(month, first) else MonthGrid.cells(month, first).map { it?.let { d -> MonthGrid.Day(d, true) } } }
    GlassCard(onClick = onOptions, padding = 12.dp, modifier = Modifier.testTag("uno-month-$slot").onScreen(onScreen)) {
        val ink = LocalGlassInk.current
        val accent = widgetAccent(WidgetColors.Rose)
        // The month is the title, so the persona's Title switch hides it as it hides a CardTitle: keeping its space, unseen and unheard.
        val titleShown = LocalWidgetPersona.current.showTitle
        Row(verticalAlignment = Alignment.Bottom, modifier = if (titleShown) Modifier else Modifier.alpha(0f).clearAndSetSemantics { }) {
            // The month is this widget's title: in the persona's typeface and colour when it has them, as a CardTitle would be.
            Text(month.format(DateTimeFormatter.ofPattern("MMMM")), color = personaHeadline(ink.primary, ink.primary, LocalWidgetStyle.current == WidgetStyle.CARD),
                style = UnoType.footnote.copy(fontWeight = FontWeight.SemiBold, fontFamily = WidgetType.personaFamily() ?: UnoType.footnote.fontFamily), maxLines = 1)
            Text("\u00A0${month.year}", color = ink.soft(), style = UnoType.caption2, maxLines = 1)
        }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
            MonthGrid.headers(first).forEach { day ->
                val weekend = day == java.time.DayOfWeek.SATURDAY || day == java.time.DayOfWeek.SUNDAY
                Text(day.getDisplayName(java.time.format.TextStyle.NARROW, Locale.getDefault()), color = ink.soft(if (weekend) .45f else .7f), fontSize = 11.sp, maxLines = 1,
                    textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
        // Big Day: today's number behind the grid, as tall as the grid, in the accent and faint enough that the days over it still read.
        if (big) BoxWithConstraints(Modifier.fillMaxSize().clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
            val size = with(androidx.compose.ui.platform.LocalDensity.current) { (maxHeight * 1.02f).toSp() }
            Text(today.dayOfMonth.toString(), color = accent.copy(alpha = .34f), maxLines = 1, softWrap = false,
                style = WidgetType.number(size).copy(lineHeight = size, fontWeight = FontWeight.Bold,
                    platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)),
                modifier = Modifier.wrapContentSize(unbounded = true).testTag("month-big-day"))
        }
        Column(Modifier.fillMaxSize()) {
            cells.chunked(7).forEach { week ->
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    week.forEach { day ->
                        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                            if (day != null) {
                                val isToday = day.inMonth && day.day == today.dayOfMonth
                                Box(Modifier.size(17.dp).then(if (isToday) Modifier.background(accent, CircleShape) else Modifier),
                                    contentAlignment = Alignment.Center) {
                                    // Today's number takes the colour that reads on the accent: white was lost on a pale one.
                                    Text(day.day.toString(), color = if (isToday) onInk(GlassInk(accent)) else if (day.inMonth) ink.primary else ink.soft(.4f),
                                        fontSize = 11.sp, lineHeight = 11.sp,
                                        fontWeight = if (isToday || big) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1,
                                        // A day of another month is there to fill the grid, not to be read out as part of this one.
                                        modifier = if (day.inMonth) Modifier else Modifier.clearAndSetSemantics { })
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

/** The Month widget's own choice, for its Customize sheet: the plain grid, or today's number large behind it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MonthChoices(slot: Int) {
    val style = MonthGrid.Style.of(WidgetData.get(slot, "style"))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("month-choices")) {
        GlassHeading(stringResource(R.string.w_choices_month))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MonthGrid.Style.entries.forEach { option ->
                GlassChip(option == style, {
                    if (option == MonthGrid.Style.GRID) WidgetData.remove(slot, "style") else WidgetData.set(slot, "style", option.key)
                }, { Text(stringResource(if (option == MonthGrid.Style.GRID) R.string.w_month_grid else R.string.w_month_big), maxLines = 1) },
                    Modifier.testTag("month-style-${option.key}"))
            }
        }
    }
}
