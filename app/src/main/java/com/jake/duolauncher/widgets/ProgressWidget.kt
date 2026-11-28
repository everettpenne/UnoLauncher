package com.jake.duolauncher.widgets

import androidx.compose.foundation.background
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Alignment
import com.jake.duolauncher.island.*
import com.jake.duolauncher.appearance.*

import com.jake.duolauncher.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.time.LocalDate

/** The Day, month and year widget: its face (the drawing) and its own helpers. Registered in [UnoWidgets]. */

@Composable
internal fun ProgressFace(slot: Int, onOptions: () -> Unit) {
    val today = rememberNow(60_000)
    val progress = TimeProgress.of(today)
    // Widget options › Look › Inflated: the day as a ring, with month and year under it.
    LocalWidgetLook.current?.let { palette ->
        GlassCard(onClick = onOptions, padding = 10.dp, modifier = Modifier.testTag("uno-progress-$slot")) {
            Box(Modifier.weight(1f).fillMaxWidth().inflatedPress(), contentAlignment = Alignment.Center) {
                val ink = LocalGlassInk.current.primary
                androidx.compose.foundation.Canvas(Modifier.fillMaxHeight().aspectRatio(1f)) { inflatedRing(progress.day, palette, 6.dp.toPx(), ink) }
                Box(Modifier.fillMaxHeight().aspectRatio(1f), contentAlignment = Alignment.Center) {
                    val percent = (progress.day * 100).toInt()
                    InflatedFigures("$percent%", palette, Modifier.fillMaxWidth(.66f).fillMaxHeight(.4f), fit = "00%",
                        description = "$percent% of the day")
                    InflatedCaption("Today", Modifier.align(Alignment.TopCenter).padding(top = 22.dp))
                }
            }
                        // The month and the year by name, so the line fits a small widget: "NOV 91% · 2026 92%".
            InflatedCaption("${today.format(java.time.format.DateTimeFormatter.ofPattern("MMM"))} ${(progress.month * 100).toInt()}% · ${today.year} ${(progress.year * 100).toInt()}%",
                Modifier.align(Alignment.CenterHorizontally))
        }
        return
    }
    GlassCard(onClick = onOptions, modifier = Modifier.testTag("uno-progress-$slot")) {
        val ink = LocalGlassInk.current
        CardTitle(Icons.Rounded.Timelapse, "${progress.daysLeftInYear} days left", widgetAccent(WidgetColors.Teal))
        Column(verticalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterVertically), modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 4.dp)) {
            listOf(Triple("Day", progress.day, WidgetColors.Warm), Triple("Month", progress.month, WidgetColors.Teal),
                Triple("Year", progress.year, WidgetColors.Violet)).forEach { (label, fraction, hue) ->
                val colour = widgetAccent(hue).let { if (LocalWallpaperAccent.current != null) hue else it }
                Column {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(label, color = ink.primary, style = UnoType.caption2.copy(fontWeight = FontWeight.Medium), modifier = Modifier.weight(1f))
                        Text("${(fraction * 100).toInt()}%", color = ink.soft(), style = UnoType.caption2)
                    }
                    Box(Modifier.padding(top = 3.dp).fillMaxWidth().height(7.dp).clip(Corner.pill).background(ink.soft(.2f))) {
                        Box(Modifier.fillMaxWidth(fraction.coerceIn(.02f, 1f)).fillMaxHeight().clip(Corner.pill)
                            .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(colour.copy(alpha = .55f), colour))))
                    }
                }
            }
        }
    }
}
