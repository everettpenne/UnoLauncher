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

/** The Breathe widget: tap for a few rounds of paced breathing (box 4-4-4-4 by default, or 4-7-8, or 5 in and 5 out, by its `pattern`; how many
 *  by its `rounds`), a circle that opens and closes with the breath and a light tick at each change. Still at rest; animates only while running,
 *  on screen, with Home in front: it pauses where it is otherwise and carries on when it is seen again. */
@Composable
internal fun BreatheFace(slot: Int, onOptions: () -> Unit) {
    val pattern = BreatheLogic.Pattern.of(WidgetData.get(slot, "pattern"))
    val sessionMs = BreatheLogic.sessionMs(pattern, BreatheLogic.rounds(WidgetData.get(slot, "rounds")))
    var running by remember { mutableStateOf(false) }
    var t by remember { mutableLongStateOf(0L) }
    val onScreen = rememberOnScreen()
    val resumed = rememberResumed()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    LaunchedEffect(running, onScreen.visible, resumed, pattern, sessionMs) {
        if (!running || !onScreen.visible || !resumed) return@LaunchedEffect
        // Counted on from where it paused.
        val start = android.os.SystemClock.uptimeMillis() - t
        var phase = BreatheLogic.phaseIndex(t, pattern)
        while (true) {
            withFrameMillis { }
            t = android.os.SystemClock.uptimeMillis() - start
            if (t >= sessionMs) { running = false; t = 0L; break }
            val now = BreatheLogic.phaseIndex(t, pattern)
            // A light tick as the breath turns (the Haptics switch in the settings decides whether it is felt).
            if (now != phase) { phase = now; UnoFeedback.play(Cue.TICK, haptic) }
        }
    }
    val (step, open) = if (running) BreatheLogic.at(t, pattern) else BreatheLogic.Step.IN to .35f
    val stepLabel = stringResource(when (step) {
        BreatheLogic.Step.IN -> R.string.w_breathe_in; BreatheLogic.Step.OUT -> R.string.w_breathe_out; else -> R.string.w_breathe_hold })
    val startDescribed = stringResource(R.string.w_breathe_start_described)
    GlassCard(onClick = { if (running) { running = false; t = 0L } else { t = 0L; running = true; UnoFeedback.play(Cue.TICK, haptic) } },
        modifier = Modifier.testTag("uno-breathe-$slot").onScreen(onScreen)) {
        val ink = LocalGlassInk.current
        val accent = widgetAccent(WidgetColors.Teal)
        CardTitle(Icons.Rounded.Air, stringResource(R.string.w_breathe_title), accent)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxHeight().aspectRatio(1f)) {
                val r = size.minDimension / 2f
                drawCircle(accent.copy(alpha = .14f), r)
                drawCircle(accent.copy(alpha = .55f), r * (.35f + .6f * open))
            }
        }
        Text(if (running) stepLabel else stringResource(R.string.w_breathe_start), color = ink.soft(), style = WidgetType.caption, maxLines = 1,
            modifier = Modifier.align(Alignment.CenterHorizontally).semantics { contentDescription = if (running) stepLabel else startDescribed })
    }
}

/** The Breathe widget's choices (the pattern, and how many rounds), as chips, for the widget's Customize sheet to show (it is not placed
 *  there yet). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BreatheChoices(slot: Int) {
    val pattern = BreatheLogic.Pattern.of(WidgetData.get(slot, "pattern"))
    val rounds = BreatheLogic.rounds(WidgetData.get(slot, "rounds"))
    val roundLabels = BreatheLogic.ROUNDS.associateWith { androidx.compose.ui.res.pluralStringResource(R.plurals.w_breathe_rounds, it, it) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("breathe-pattern")) {
            BreatheLogic.Pattern.entries.forEach { option ->
                GlassChip(option == pattern, { WidgetData.set(slot, "pattern", option.key) }, {
                    Text(stringResource(when (option) {
                        BreatheLogic.Pattern.BOX -> R.string.w_breathe_pattern_box; BreatheLogic.Pattern.RELAX -> R.string.w_breathe_pattern_relax
                        BreatheLogic.Pattern.CALM -> R.string.w_breathe_pattern_calm }), maxLines = 1)
                }, Modifier.testTag("breathe-pattern-${option.key}"))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("breathe-rounds")) {
            BreatheLogic.ROUNDS.forEach { n ->
                GlassChip(n == rounds, { WidgetData.set(slot, "rounds", n.toString()) }, { Text(roundLabels.getValue(n), maxLines = 1) },
                    Modifier.testTag("breathe-rounds-$n"))
            }
        }
    }
}
