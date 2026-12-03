package com.jake.duolauncher.widgets

import com.jake.duolauncher.R
import androidx.compose.ui.res.stringResource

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

/** The Year in dots widget: a dot for each day of the year, the days gone filled and today in the accent. */
@Composable
internal fun YearDotsFace(slot: Int, onOptions: () -> Unit) {
    val onScreen = rememberOnScreen()
    val today = rememberAlignedNow(TickUnit.Midnight, onScreen.visible).toLocalDate()
    val days = today.lengthOfYear()
    val gone = today.dayOfYear
    val described = stringResource(R.string.w_year_dots_described, gone, days)
    GlassCard(onClick = onOptions, modifier = Modifier.testTag("uno-year-dots-$slot").onScreen(onScreen)) {
        val ink = LocalGlassInk.current
        val accent = widgetAccent(WidgetColors.Violet)
        CardTitle(Icons.Rounded.CalendarMonth, today.year.toString(), accent)
        Canvas(Modifier.weight(1f).fillMaxWidth().padding(vertical = 6.dp).semantics { contentDescription = described }) {
            val cols = YearDotsLogic.columns(days, size.width, size.height)
            val rows = (days + cols - 1) / cols
            val cell = minOf(size.width / cols, size.height / rows)
            val r = cell * .32f
            val ox = (size.width - cell * cols) / 2f; val oy = (size.height - cell * rows) / 2f
            for (i in 0 until days) {
                val c = Offset(ox + (i % cols + .5f) * cell, oy + (i / cols + .5f) * cell)
                drawCircle(when { i + 1 == gone -> accent; i + 1 < gone -> ink.primary.copy(alpha = .75f); else -> ink.soft(.2f) }, if (i + 1 == gone) r * 1.3f else r, c)
            }
        }
        Text(androidx.compose.ui.res.pluralStringResource(R.plurals.w_year_dots_caption, days - gone, gone, days - gone), color = ink.soft(), style = WidgetType.caption, maxLines = 1)
    }
}
