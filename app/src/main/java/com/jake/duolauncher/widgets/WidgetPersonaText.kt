package com.jake.duolauncher.widgets

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.isSpecified

/**
 * [style] in the widget's persona typeface (its axes, figures of one width), at the same size and line, when the persona names a typeface
 * this phone has; [style] untouched otherwise, so a widget with no persona looks exactly as it did. For the small figures a widget sets
 * among its own words (a sunrise time, a percentage, a city's time), which are not big enough for [WidgetType.number].
 */
@Composable
internal fun personaFigures(style: TextStyle): TextStyle {
    val persona = LocalWidgetPersona.current
    val face = WidgetTypefaces.find(persona.typeface) ?: return style
    if (!style.fontSize.isSpecified) return style
    return style.merge(WidgetType.figureStyle(face, persona.axes, style.fontSize).copy(lineHeight = style.lineHeight))
}

/**
 * The colour for a widget's own headline that is not a [CardTitle] (the Month widget's month): the persona's colour, made legible on this
 * glass, when the persona chose one; [fallback] (the widget's own) otherwise.
 */
@Composable
internal fun personaHeadline(fallback: Color, ink: Color, card: Boolean): Color =
    personaAccent(LocalWidgetPersona.current.accent)?.let { WidgetType.legibleAccent(it, ink, card) } ?: fallback

/**
 * The tracker's name as the Count, Daily Goal and Streak faces show it (they share it, see [TrackerKeys]): the saved name, or [fallback]
 * (this face's own title) when there is none or the saved one is a face's default title.
 */
@Composable
internal fun trackerName(slot: Int, fallback: String): String {
    val defaults = listOf(androidx.compose.ui.res.stringResource(com.jake.duolauncher.R.string.w_counter_title),
        androidx.compose.ui.res.stringResource(com.jake.duolauncher.R.string.w_water_title),
        androidx.compose.ui.res.stringResource(com.jake.duolauncher.R.string.w_habit_title))
    return TrackerKeys.shownName(WidgetData.get(slot, TrackerKeys.NAME), defaults) ?: fallback
}
