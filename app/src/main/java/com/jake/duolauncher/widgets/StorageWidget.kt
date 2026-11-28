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

private data class StorageReading(val free: Long, val total: Long)
private val SAMPLE_STORAGE = StorageReading(72_000_000_000L, 128_000_000_000L)

/** The Storage widget: how full the phone is, as a ring, and what is free. Read every half hour off the main thread; tap for storage settings. */
@Composable
internal fun StorageFace(slot: Int, onOptions: () -> Unit) {
    val live by produceState<StorageReading?>(null) {
        while (true) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { android.os.StatFs(android.os.Environment.getDataDirectory().path).let { StorageReading(it.availableBytes, it.totalBytes) } }.getOrNull()
            }
            kotlinx.coroutines.delay(30 * 60_000L)
        }
    }
    val reading = if (LocalWidgetPreview.current) SAMPLE_STORAGE else live
    GlassCard(onClick = onOptions, modifier = Modifier.testTag("uno-storage-$slot")) {
        val ink = LocalGlassInk.current
        val used = reading?.let { StorageLogic.usedFraction(it.free, it.total) } ?: 0f
        val tint = if (used > .9f) widgetAccent(WidgetColors.Warm) else widgetAccent(WidgetColors.Teal)
        CardTitle(Icons.Rounded.Storage, "Storage", tint)
        Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxHeight().aspectRatio(1f)) {
                val stroke = 7.dp.toPx(); val inset = stroke * .9f
                val arc = Size(size.width - inset * 2f, size.height - inset * 2f)
                drawArc(ink.soft(.20f), -90f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke))
                if (reading != null) drawArc(tint, -90f, 360f * used, false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            Text(reading?.let { "${(used * 100).toInt()}%" } ?: "—", color = ink.primary, style = WidgetType.number(20.sp))
        }
        Text(reading?.let { "${StorageLogic.gb(it.free)} free of ${StorageLogic.gb(it.total)}" } ?: "Reading…", color = ink.soft(), style = WidgetType.caption,
            maxLines = 1, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}
