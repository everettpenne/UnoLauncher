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
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.graphicsLayer

/** The Dice widget: two dice; tap to roll them. Kept between visits, so the last roll is still there. */
@Composable
internal fun DiceFace(slot: Int, onOptions: () -> Unit) {
    val a = WidgetData.get(slot, "a").toIntOrNull()?.coerceIn(1, 6) ?: 5
    val b = WidgetData.get(slot, "b").toIntOrNull()?.coerceIn(1, 6) ?: 3
    val tumble = remember { androidx.compose.animation.core.Animatable(0f) }
    val scope = rememberCoroutineScope()
    GlassCard(onClick = {
        WidgetData.set(slot, "a", (1..6).random().toString()); WidgetData.set(slot, "b", (1..6).random().toString())
        scope.launch { tumble.snapTo(0f); tumble.animateTo(1f, androidx.compose.animation.core.tween(380)) }
    }, modifier = Modifier.testTag("uno-dice-$slot")) {
        val ink = LocalGlassInk.current
        CardTitle(Icons.Rounded.Casino, "Dice", widgetAccent(WidgetColors.Rose))
        Row(Modifier.weight(1f).fillMaxWidth().semantics { contentDescription = "Dice: $a and $b, ${a + b} in all" },
            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            listOf(a to -1f, b to 1f).forEach { (n, side) ->
                // Each die in an equal half, as big as its half allows, so the two are always the same size.
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize(.82f).aspectRatio(1f, matchHeightConstraintsFirst = true).graphicsLayerRotation(side * 360f * tumble.value)) {
                    val s = size.minDimension
                    drawRoundRect(ink.primary.copy(alpha = .92f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * .22f))
                    val pip = onInk(GlassInk(ink.primary))
                    DiceLogic.pips(n).forEach { (cx, cy) -> drawCircle(pip, s * .09f, Offset(s * (.24f + cx * .26f), s * (.24f + cy * .26f))) }
                }
                }
            }
        }
        Text("${a + b}", color = ink.soft(), style = WidgetType.caption, maxLines = 1, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

private fun Modifier.graphicsLayerRotation(degrees: Float): Modifier = this.graphicsLayer { rotationZ = degrees }
