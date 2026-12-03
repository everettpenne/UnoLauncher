package com.jake.duolauncher.widgets

import com.jake.duolauncher.R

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
import androidx.compose.ui.res.stringResource

private data class StorageReading(val free: Long, val total: Long)
private val SAMPLE_STORAGE = StorageReading(72_000_000_000L, 128_000_000_000L)

/** The Storage widget: how full the phone is, as a ring, and what is free at hero size inside it. Read every half hour off the main thread
 *  while Home is in front and the widget on screen (and at once on each return); tap for storage settings. */
@Composable
internal fun StorageFace(slot: Int, onOptions: () -> Unit) {
    val onScreen = rememberOnScreen()
    val live by rememberWhileResumed<StorageReading?>(null, 30 * 60_000L, active = onScreen.visible) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { android.os.StatFs(android.os.Environment.getDataDirectory().path).let { StorageReading(it.availableBytes, it.totalBytes) } }.getOrNull()
        }
    }
    val reading = if (LocalWidgetPreview.current) SAMPLE_STORAGE else live
    GlassCard(onClick = onOptions, modifier = Modifier.testTag("uno-storage-$slot").onScreen(onScreen)) {
        val used = reading?.let { StorageLogic.usedFraction(it.free, it.total) } ?: 0f
        val tint = if (used > .9f) widgetAccent(WidgetColors.Warm) else widgetAccent(WidgetColors.Teal)
        CardTitle(Icons.Rounded.Storage, stringResource(R.string.w_storage_title), tint)
        // The free space is the figure people look for; the ring shows how much is used.
        RingGaugeBody(reading?.let { used }, tint, reading?.let { StorageLogic.gb(it.free) } ?: "—",
            reading?.let { stringResource(R.string.w_storage_free_of, StorageLogic.gb(it.total)) } ?: stringResource(R.string.w_storage_reading),
            extra = reading?.let { listOf(stringResource(R.string.w_storage_used_percent, (used * 100).toInt())) }.orEmpty(),
            figureDescription = reading?.let { stringResource(R.string.w_storage_described, StorageLogic.gb(it.free), StorageLogic.gb(it.total)) })
    }
}
