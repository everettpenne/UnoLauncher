package com.jake.duolauncher.widgets

import com.jake.duolauncher.*
import com.jake.duolauncher.appearance.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import com.jake.duolauncher.R
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.cos
import kotlin.math.sin

/** The Analog clock widget: a dial with an hour hand and a minute hand, and today's date. Registered in [UnoWidgets]. */

@Composable
internal fun AnalogClockFace(slot: Int, onOptions: () -> Unit) {
    // Widget options › Look › Inflated: its own face.
    LocalWidgetLook.current?.let { InflatedClockFace(slot, it, onOptions); return }
    // Redraws on the minute, when the minute hand moves; there is no seconds hand to keep redrawing.
    // Only while Home is in front and the clock is on screen.
    val onScreen = rememberOnScreen()
    val now = rememberAlignedNow(TickUnit.Minute, onScreen.visible)
    val dial = AnalogDial.Kind.of(WidgetData.get(slot, "dial"))
    GlassCard(onClick = onOptions, modifier = Modifier.testTag("uno-analog-clock-$slot").onScreen(onScreen)) {
        val ink = LocalGlassInk.current
        CardTitle(Icons.Rounded.Schedule, androidx.compose.ui.res.stringResource(com.jake.duolauncher.R.string.w_clock_title), widgetAccent(WidgetColors.Warm))
        Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
            val hour = AnalogClock.hourAngle(now.toLocalTime())
            val minute = AnalogClock.minuteAngle(now.toLocalTime())
            // The one splash of colour, deepened on pale glass so a gold or teal centre still reads.
            val accentColor = WidgetType.legibleAccent(widgetAccent(WidgetColors.Warm), ink.primary,
                LocalWidgetStyle.current == WidgetStyle.CARD)
            val hourColor = ink.primary
            // With no marks to carry the accent, the minimal dial's minute hand does.
            val minuteColor = if (dial == AnalogDial.Kind.MINIMAL) accentColor else ink.primary
            val tick = ink.soft(.6f); val rim = ink.soft(.35f)
            val marks = remember(dial) { AnalogDial.marks(dial) }
            // Numerals in the persona's typeface (or the launcher's), built once per face and kept by WidgetTypefaces.
            val persona = LocalWidgetPersona.current
            val context = androidx.compose.ui.platform.LocalContext.current
            val numeralPaint = remember(dial, persona.typeface, persona.axes) {
                if (!AnalogDial.hasNumerals(dial)) null
                else android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = WidgetTypefaces.typeface(context, persona.typeface, persona.axes)
                    // Twelve figures are the dial's whole look, so they are set heavy.
                    isFakeBoldText = dial == AnalogDial.Kind.HOURS
                    textAlign = android.graphics.Paint.Align.CENTER
                }
            }
            // A dial says nothing to a screen reader by itself: it is read as the time it shows.
            val is24 = android.text.format.DateFormat.is24HourFormat(context)
            val spoken = stringResource(R.string.w_clock_described, now.format(DateTimeFormatter.ofPattern(if (is24) "H:mm" else "h:mm a")))
            Canvas(Modifier.fillMaxHeight().aspectRatio(1f).semantics { contentDescription = spoken }) {
                val r = size.minDimension / 2f
                val c = Offset(size.width / 2f, size.height / 2f)
                drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(listOf(ink.soft(.16f), ink.soft(.06f)), c - Offset(r * .3f, r * .35f), r * 1.5f), r, c)
                if (dial != AnalogDial.Kind.MINIMAL) drawCircle(rim, r, c, style = Stroke(1.dp.toPx()))
                fun at(degrees: Float, radius: Float): Offset {
                    val a = Math.toRadians(degrees - 90.0)
                    return Offset(c.x + cos(a).toFloat() * radius, c.y + sin(a).toFloat() * radius)
                }
                marks.forEach { mark ->
                    val colour = if (mark.accent) accentColor else if (mark.major && dial == AnalogDial.Kind.DOTS) ink.primary.copy(alpha = .8f) else tick
                    when {
                        mark.numeral != null && numeralPaint != null -> {
                            // A Colour of its own (Customize) colours the numerals; with none they are the tile's ink, as before.
                            numeralPaint.color = (if (persona.accent != AccentChoice.Default) accentColor else ink.primary).toArgb()
                            numeralPaint.textSize = r * AnalogDial.numeralSize(dial)
                            val p = at(mark.degrees, r * AnalogDial.numeralRadius(dial))
                            // Centred on its point: the baseline sits half the figure's height below it.
                            val fm = numeralPaint.fontMetrics
                            drawContext.canvas.nativeCanvas.drawText(mark.numeral, p.x, p.y - (fm.ascent + fm.descent) / 2f, numeralPaint)
                        }
                        mark.dot > 0f -> drawCircle(colour, r * mark.dot, at(mark.degrees, r * .86f))
                        mark.length > 0f -> drawLine(colour, at(mark.degrees, r * (.95f - mark.length)), at(mark.degrees, r * .95f),
                            strokeWidth = (if (mark.major) 2.dp else 1.dp).toPx(), cap = StrokeCap.Round)
                    }
                }
                fun hand(angle: Float, length: Float, width: Float, color: androidx.compose.ui.graphics.Color) {
                    drawLine(color, c, at(angle, r * length), strokeWidth = width, cap = StrokeCap.Round)
                }
                hand(hour, if (dial == AnalogDial.Kind.HOURS) .42f else .5f, 4.dp.toPx(), hourColor)
                hand(minute, if (AnalogDial.hasNumerals(dial)) .62f else .74f, 2.5.dp.toPx(), minuteColor)
                drawCircle(accentColor, 4.dp.toPx(), c)
                drawCircle(onInk(GlassInk(accentColor)).copy(alpha = .9f), 1.5.dp.toPx(), c)
            }
        }
        Text(now.format(DateTimeFormatter.ofPattern("EEE, MMM d")), color = ink.soft(), style = WidgetType.caption, maxLines = 1,
            modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

/** The Analog clock's own choice, for the widget's Customize sheet: its dial (ticks, the four numerals, none, or twelve dots). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AnalogChoices(slot: Int) {
    val dial = AnalogDial.Kind.of(WidgetData.get(slot, "dial"))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("analog-choices")) {
        GlassHeading(stringResource(R.string.w_choices_dial))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AnalogDial.Kind.entries.forEach { option ->
                GlassChip(option == dial, {
                    if (option == AnalogDial.Kind.TICKS) WidgetData.remove(slot, "dial") else WidgetData.set(slot, "dial", option.key)
                }, { Text(stringResource(when (option) {
                    AnalogDial.Kind.TICKS -> R.string.w_dial_ticks; AnalogDial.Kind.NUMERALS -> R.string.w_dial_numerals; AnalogDial.Kind.HOURS -> R.string.w_dial_hours
                    AnalogDial.Kind.MINIMAL -> R.string.w_dial_minimal; AnalogDial.Kind.DOTS -> R.string.w_dial_dots }), maxLines = 1) },
                    Modifier.testTag("analog-dial-${option.key}"))
            }
        }
    }
}
