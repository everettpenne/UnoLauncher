package com.jake.duolauncher.widgets

import com.jake.duolauncher.R
import androidx.compose.ui.graphics.luminance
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
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.graphicsLayer

/** The Dice widget: two dice (or one, a twenty-sided die, a coin, or a yes-or-no answer, by its `kind`); tap to throw. Kept between visits, so
 *  the last throw is still there. */
@Composable
internal fun DiceFace(slot: Int, onOptions: () -> Unit) {
    val kind = DiceLogic.Kind.of(WidgetData.get(slot, "kind"))
    val a = DiceLogic.saved(kind, WidgetData.get(slot, "a"), 5)
    val b = DiceLogic.saved(kind, WidgetData.get(slot, "b"), 3)
    val values = if (kind.count == 2) listOf(a, b) else listOf(a)
    val tumble = remember { androidx.compose.animation.core.Animatable(0f) }
    val scope = rememberCoroutineScope()
    val words = DiceLogic.Word.entries.associateWith { stringResource(diceWordRes(it)) }
    val described = when {
        kind == DiceLogic.Kind.PAIR -> stringResource(R.string.w_dice_pair_described, a, b, a + b)
        kind.pips || kind == DiceLogic.Kind.D20 -> stringResource(R.string.w_dice_one_described, a)
        else -> words.getValue(DiceLogic.word(kind, a)!!)
    }
    GlassCard(onClick = {
        val throwN = DiceLogic.roll(kind)
        WidgetData.set(slot, "a", throwN[0].toString()); if (throwN.size > 1) WidgetData.set(slot, "b", throwN[1].toString())
        scope.launch { tumble.snapTo(0f); tumble.animateTo(1f, androidx.compose.animation.core.tween(380)) }
    }, modifier = Modifier.testTag("uno-dice-$slot")) {
        val ink = LocalGlassInk.current
        val accent = widgetAccent(WidgetColors.Rose)
        // The throw is drawn in the widget's accent, legible on the glass it sits on.
        val mark = WidgetType.legibleAccent(accent, ink.primary)
        CardTitle(Icons.Rounded.Casino, stringResource(when (kind) {
            DiceLogic.Kind.COIN -> R.string.w_dice_coin_title; DiceLogic.Kind.YES_NO -> R.string.w_dice_yesno_title; else -> R.string.w_dice_title }), accent)
        Row(Modifier.weight(1f).fillMaxWidth().semantics { contentDescription = described },
            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            values.forEachIndexed { i, n ->
                val side = if (i == 0 && values.size > 1) -1f else 1f
                // Each die in an equal share, as big as its share allows, so two are always the same size.
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    val turn = Modifier.fillMaxSize(.82f).aspectRatio(1f, matchHeightConstraintsFirst = true).graphicsLayerRotation(side * 360f * tumble.value)
                    when {
                        kind.pips -> Canvas(turn) {
                            val s = size.minDimension
                            drawPath(continuousPath(0f, 0f, s, s, s * .22f), ink.primary.copy(alpha = .92f))
                            // Pips in the accent, unless it is too close in lightness to the die to read on it (a pale accent on a white die).
                            val die = ink.primary
                            val pip = if (kotlin.math.abs(accent.luminance() - die.luminance()) > .2f) accent else onInk(GlassInk(die))
                            DiceLogic.pips(n).forEach { (cx, cy) -> drawCircle(pip, s * .09f, Offset(s * (.24f + cx * .26f), s * (.24f + cy * .26f))) }
                        }
                        kind == DiceLogic.Kind.D20 -> Box(turn, contentAlignment = Alignment.Center) {
                            Canvas(Modifier.fillMaxSize()) {
                                val s = size.minDimension
                                drawPath(continuousPath(0f, 0f, s, s, s * .22f), ink.soft(.16f))
                            }
                            Text(n.toString(), color = mark, style = WidgetType.hero, maxLines = 1)
                        }
                        else -> Box(Modifier.fillMaxSize().graphicsLayerRotation(side * 360f * tumble.value), contentAlignment = Alignment.Center) {
                            // A coin is a disc with its face's word; a yes or no is just the word, large.
                            if (kind == DiceLogic.Kind.COIN) Canvas(Modifier.fillMaxSize(.82f).aspectRatio(1f, matchHeightConstraintsFirst = true)) {
                                drawCircle(mark.copy(alpha = .16f)); drawCircle(mark, style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
                            }
                            FittedHero(words.getValue(DiceLogic.word(kind, n)!!), mark, if (kind == DiceLogic.Kind.COIN) 92.dp else 160.dp, units = false)
                        }
                    }
                }
            }
        }
        if (kind == DiceLogic.Kind.PAIR) Text("${a + b}", color = ink.soft(), style = WidgetType.caption, maxLines = 1, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

private fun diceWordRes(word: DiceLogic.Word): Int = when (word) {
    DiceLogic.Word.HEADS -> R.string.w_dice_heads; DiceLogic.Word.TAILS -> R.string.w_dice_tails
    DiceLogic.Word.YES -> R.string.w_dice_yes; DiceLogic.Word.NO -> R.string.w_dice_no
}

/**
 * The choice of what the Dice widget throws, as chips, for the widget's Customize sheet to show (it is not placed there yet). Changing it keeps
 * the last throw in range for the new kind.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DiceKindChoices(slot: Int) {
    val kind = DiceLogic.Kind.of(WidgetData.get(slot, "kind"))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("dice-kind")) {
        DiceLogic.Kind.entries.forEach { option ->
            GlassChip(option == kind, {
                WidgetData.set(slot, "kind", option.key)
                WidgetData.set(slot, "a", DiceLogic.saved(option, WidgetData.get(slot, "a"), 1).toString())
                WidgetData.set(slot, "b", DiceLogic.saved(option, WidgetData.get(slot, "b"), 1).toString())
            }, { Text(stringResource(when (option) {
                DiceLogic.Kind.PAIR -> R.string.w_dice_kind_pair; DiceLogic.Kind.ONE -> R.string.w_dice_kind_one
                DiceLogic.Kind.D20 -> R.string.w_dice_kind_d20; DiceLogic.Kind.COIN -> R.string.w_dice_kind_coin
                DiceLogic.Kind.YES_NO -> R.string.w_dice_kind_yesno }), maxLines = 1) }, Modifier.testTag("dice-kind-${option.key}"))
        }
    }
}

private fun Modifier.graphicsLayerRotation(degrees: Float): Modifier = this.graphicsLayer { rotationZ = degrees }
