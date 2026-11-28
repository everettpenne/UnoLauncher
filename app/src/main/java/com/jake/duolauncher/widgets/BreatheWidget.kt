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

/** The Breathe widget: tap for a minute of box breathing, a circle that opens and closes with the breath. Still at rest; animates only while running. */
@Composable
internal fun BreatheFace(slot: Int, onOptions: () -> Unit) {
    var startedAt by remember { mutableStateOf<Long?>(null) }
    var t by remember { mutableLongStateOf(0L) }
    LaunchedEffect(startedAt) {
        val start = startedAt ?: return@LaunchedEffect
        while (true) {
            withFrameMillis { }
            t = android.os.SystemClock.uptimeMillis() - start
            if (t >= BreatheLogic.SESSION_MS) { startedAt = null; t = 0L; break }
        }
    }
    val running = startedAt != null
    val (step, open) = if (running) BreatheLogic.at(t) else BreatheLogic.Step.IN to .35f
    GlassCard(onClick = { startedAt = if (running) null else android.os.SystemClock.uptimeMillis() }, modifier = Modifier.testTag("uno-breathe-$slot")) {
        val ink = LocalGlassInk.current
        val accent = widgetAccent(WidgetColors.Teal)
        CardTitle(Icons.Rounded.Air, "Breathe", accent)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxHeight().aspectRatio(1f)) {
                val r = size.minDimension / 2f
                drawCircle(accent.copy(alpha = .14f), r)
                drawCircle(accent.copy(alpha = .55f), r * (.35f + .6f * open))
            }
        }
        Text(if (running) step.label else "Tap for a minute", color = ink.soft(), style = WidgetType.caption, maxLines = 1,
            modifier = Modifier.align(Alignment.CenterHorizontally).semantics { contentDescription = if (running) step.label else "Breathe; tap to start" })
    }
}
