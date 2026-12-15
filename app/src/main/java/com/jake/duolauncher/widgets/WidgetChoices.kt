package com.jake.duolauncher.widgets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jake.duolauncher.R
import com.jake.duolauncher.appearance.GlassHeading

/**
 * The one door from the Customize sheet to a widget's own choices (a clock's layout, a dial, a note's sticker, what the dice throw): the
 * sheet asks [hasOwnChoices] whether to show a section for the widget [id] placed in [slot], and draws it with [WidgetOwnChoices]. Each
 * section writes straight to the widget's WidgetData, so the widget on Home changes as a chip is tapped.
 */
internal object WidgetChoices {
    /** The widgets with choices of their own. A face of a family keeps its own: switching faces shows the new face's section. */
    val ids: Set<Int> = setOf(UnoWidgets.LOCK_CLOCK, UnoWidgets.ANALOG_CLOCK, UnoWidgets.MONTH, com.jake.duolauncher.DATE_WIDGET, UnoWidgets.NOTE,
        UnoWidgets.DICE, UnoWidgets.BREATHE)
}

/** Whether the widget [id] has a section of its own choices in Customize. */
internal fun hasOwnChoices(id: Int): Boolean = id in WidgetChoices.ids

/** The section of the widget [id]'s own choices, for the widget placed in [slot]; nothing for a widget without any ([hasOwnChoices]). */
@Composable
internal fun WidgetOwnChoices(slot: Int, id: Int) {
    if (!hasOwnChoices(id)) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("widget-own-choices")) {
        when (id) {
            UnoWidgets.LOCK_CLOCK -> LockClockChoices(slot)
            UnoWidgets.ANALOG_CLOCK -> AnalogChoices(slot)
            UnoWidgets.MONTH -> MonthChoices(slot)
            com.jake.duolauncher.DATE_WIDGET -> com.jake.duolauncher.DateChoices(slot)
            UnoWidgets.NOTE -> NoteChoices(slot)
            UnoWidgets.DICE -> { GlassHeading(stringResource(R.string.w_choices_dice)); DiceKindChoices(slot) }
            UnoWidgets.BREATHE -> { GlassHeading(stringResource(R.string.w_choices_breathe)); BreatheChoices(slot) }
        }
    }
}
