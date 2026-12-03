package com.jake.duolauncher.widgets

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Gives a small control a full touch target without making the row it sits in any taller: what follows this modifier (the clickable and
 * the visual inside it) is measured at [touch] square, but the layout takes only [visual] square, with the touch area centred over it.
 * A 26 dp minus button in a widget's header keeps the header the height of every other widget's, and is still easy to hit.
 */
internal fun Modifier.touchArea(visual: Dp, touch: Dp = 44.dp): Modifier = layout { measurable, _ ->
    val t = touch.roundToPx(); val v = visual.roundToPx()
    val placeable = measurable.measure(Constraints.fixed(t, t))
    layout(v, v) { placeable.place((v - t) / 2, (v - t) / 2) }
}
