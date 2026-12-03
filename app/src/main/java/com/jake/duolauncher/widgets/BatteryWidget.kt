package com.jake.duolauncher.widgets

import com.jake.duolauncher.R

import com.jake.duolauncher.island.*
import com.jake.duolauncher.appearance.*

import com.jake.duolauncher.*
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.withContext

/** The Battery widget: its face (the drawing) and its own helpers. Registered in [UnoWidgets]. */

private data class BatteryReading(val level: Int, val charging: Boolean, val toFull: String?)

/** A steady sample for the picker's preview, rather than whatever the phone happens to be at. */
private val SAMPLE_READING = BatteryReading(78, charging = true, toFull = "1 h 12 min to full")

private fun readBattery(context: Context): BatteryReading {
    val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
    val toFull = if (charging && status != BatteryManager.BATTERY_STATUS_FULL)
        runCatching { ChargeText.toFull(context.getSystemService(BatteryManager::class.java).computeChargeTimeRemaining()) }.getOrNull() else null
    return BatteryReading(percent, charging, toFull)
}

@Composable
internal fun BatteryFace(slot: Int, onOptions: () -> Unit) {
    val context = LocalContext.current
    val onScreen = rememberOnScreen()
    // Read off the main thread, every half minute while Home is in front and the widget is on screen; at once on each return.
    val live by rememberWhileResumed(BatteryReading(-1, false, null), 30_000L, active = onScreen.visible) {
        withContext(Dispatchers.Default) { readBattery(context) }
    }
    val reading = if (LocalWidgetPreview.current) SAMPLE_READING else live
    val status = reading.toFull ?: stringResource(if (reading.charging) R.string.w_battery_charging else R.string.w_battery_on_battery)
    // Widget options › Look › Inflated: its own face.
    LocalWidgetLook.current?.let { InflatedBatteryFace(slot, reading, status, it, onOptions, Modifier.onScreen(onScreen)); return }
    GlassCard(onClick = onOptions, modifier = Modifier.testTag("uno-battery-$slot").onScreen(onScreen)) {
        val ink = LocalGlassInk.current
        val low = !reading.charging && reading.level in 0..20
        // The colours mean something here: green while charging, red when low; otherwise the ring is in the ink.
        val tint = when { reading.charging -> widgetAccent(WidgetColors.Green); low -> WidgetColors.Red; else -> ink.primary }
        CardTitle(if (reading.charging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd, stringResource(R.string.battery_widget_title),
            if (low) WidgetColors.Red else widgetAccent(WidgetColors.Green))
        // As iOS's Batteries widget, with the percentage at hero size inside the ring.
        RingGaugeBody(if (reading.level >= 0) reading.level / 100f else null, tint, if (reading.level >= 0) "${reading.level}%" else "—", status,
            glow = reading.charging || low, figureDescription = if (reading.level >= 0) stringResource(R.string.w_battery_described, reading.level) else null)
    }
}

/**
 * The Battery widget, inflated: the charge as a ring, its percentage in big figures inside that flatten a little as it runs down, and a bolt over
 * them while charging. Low (20 % or less, not charging), the ring turns warm.
 */
@Composable
private fun InflatedBatteryFace(slot: Int, reading: BatteryReading, status: String, palette: InflatedPalette, onOptions: () -> Unit, modifier: Modifier) {
    val described = if (reading.level >= 0) stringResource(R.string.w_battery_described, reading.level) else null
    val chargingWord = stringResource(R.string.w_battery_charging)
    GlassCard(onClick = onOptions, padding = 10.dp, modifier = modifier.testTag("uno-battery-$slot")) {
        Box(Modifier.weight(1f).fillMaxWidth().inflatedPress(), contentAlignment = Alignment.Center) {
            val low = !reading.charging && reading.level in 0..20
            val ink = LocalGlassInk.current.primary
            Canvas(Modifier.fillMaxHeight().aspectRatio(1f)) {
                inflatedRing(reading.level.coerceAtLeast(0) / 100f, palette, 6.dp.toPx(), ink, if (low) androidx.compose.ui.graphics.Color(0xFFFF7A45) else ink)
            }
            Box(Modifier.fillMaxHeight().aspectRatio(1f), contentAlignment = Alignment.Center) {
                InflatedFigures(if (reading.level >= 0) "${reading.level}%" else "", palette, Modifier.fillMaxWidth(.66f).fillMaxHeight(.4f),
                    fit = "100%", squashY = WidgetLookRules.squash(reading.level.coerceAtLeast(0)),
                    description = described)
                if (reading.charging) Icon(Icons.Rounded.Bolt, chargingWord, tint = ink,
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxHeight(.2f).aspectRatio(1f).offset(y = 12.dp))
            }
        }
        InflatedCaption(status, Modifier.align(Alignment.CenterHorizontally))
    }
}
