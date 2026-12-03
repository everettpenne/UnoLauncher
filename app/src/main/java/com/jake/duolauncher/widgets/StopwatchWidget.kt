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

/** The Stopwatch widget: tap to start and pause; a small button resets it. It keeps going while the phone sleeps or the launcher restarts. */
@Composable
internal fun StopwatchFace(slot: Int, onOptions: () -> Unit) {
    val startedAt = WidgetData.get(slot, "start").toLongOrNull()
    val banked = WidgetData.get(slot, "banked").toLongOrNull() ?: 0L
    val running = startedAt != null
    // Ticks once a second only while it runs.
    val now by produceState(System.currentTimeMillis(), running) {
        value = System.currentTimeMillis()
        while (running) { kotlinx.coroutines.delay(1_000L - System.currentTimeMillis() % 1_000L); value = System.currentTimeMillis() }
    }
    val elapsed = StopwatchLogic.elapsed(startedAt, banked, now)
    GlassCard(onClick = {
        val t = System.currentTimeMillis()
        if (running) { WidgetData.set(slot, "banked", StopwatchLogic.elapsed(startedAt, banked, t).toString()); WidgetData.set(slot, "start", "") }
        else WidgetData.set(slot, "start", t.toString())
    }, modifier = Modifier.testTag("uno-stopwatch-$slot")) {
        val ink = LocalGlassInk.current
        Box(Modifier.fillMaxWidth()) {
            CardTitle(Icons.Rounded.Timer, "Stopwatch", widgetAccent(WidgetColors.Warm))
            if (!running && elapsed > 0) Box(Modifier.align(Alignment.CenterEnd).size(26.dp).clip(CircleShape).background(ink.soft(.18f))
                .clickable { WidgetData.set(slot, "banked", "0") }.semantics { contentDescription = "Reset stopwatch" }.testTag("stopwatch-reset"),
                contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Refresh, null, tint = ink.primary, modifier = Modifier.size(16.dp)) }
        }
        // In even cells, so a persona's typeface without tabular figures does not jitter as it counts.
        TabularFigures(StopwatchLogic.format(elapsed), WidgetType.number(if (elapsed >= 3_600_000) 28.sp else 38.sp).copy(color = ink.primary),
            modifier = Modifier.align(Alignment.CenterHorizontally).testTag("stopwatch-time"))
        Text(if (running) "Tap to pause" else if (elapsed > 0) "Paused · tap to go on" else "Tap to start", color = ink.soft(), style = WidgetType.caption,
            maxLines = 1, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}
