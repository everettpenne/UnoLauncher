package com.jake.duolauncher.widgets

import androidx.annotation.StringRes
import com.jake.duolauncher.CLOCK_WIDGET
import com.jake.duolauncher.DATE_WIDGET
import com.jake.duolauncher.HomeLayout
import com.jake.duolauncher.R

/**
 * Widgets that are alternates of one another (a card clock and an analog one, a battery ring and a liquid one) are one widget to the
 * person: the picker shows the family once, and Customize › Look › Face switches between its faces. Every face keeps its own id, so a
 * saved layout, a backup and every rule keyed by id (what a tap opens, which can be inflated or shaped, a default tile, the assistant's
 * lookups) work as they always did: switching a face changes the placed widget's id to its sibling's, and keeps everything else about the
 * slot (its data, persona, tile, shape, look, place and size). See docs/widget-development.md, "Families and faces".
 *
 * Only constant ids are referenced here (never UnoWidgets.all), so this object never depends on the registry being built first.
 */
internal data class WidgetFace(val id: Int, @StringRes val nameRes: Int, /** The English name, for code that has no Context. */ val name: String)

internal data class WidgetFamily(
    val key: String,
    @StringRes val nameRes: Int,
    /** The English name, for the places a widget is named without a Context (WidgetNames, widgetLabel). Matches [nameRes]. */
    val name: String,
    /** The picker's line for the family: what it shows, and its faces. */
    @StringRes val blurbRes: Int,
    /** Its faces, the leader first: the one the picker draws and places. */
    val faces: List<WidgetFace>,
) {
    val leader: Int get() = faces.first().id
    val ids: List<Int> get() = faces.map { it.id }
    fun face(id: Int): WidgetFace? = faces.firstOrNull { it.id == id }
}

internal object WidgetFamilies {
    val all: List<WidgetFamily> = listOf(
        WidgetFamily("clock", R.string.widget_family_clock, "Clock", R.string.widget_family_clock_blurb, listOf(
            WidgetFace(CLOCK_WIDGET, R.string.widget_face_card, "Card"),
            WidgetFace(UnoWidgets.ANALOG_CLOCK, R.string.widget_face_analog, "Analog"),
            WidgetFace(UnoWidgets.LOCK_CLOCK, R.string.widget_face_big_type, "Big Type"))),
        WidgetFamily("calendar", R.string.widget_family_calendar, "Calendar", R.string.widget_family_calendar_blurb, listOf(
            WidgetFace(DATE_WIDGET, R.string.widget_face_date, "Date"),
            WidgetFace(UnoWidgets.MONTH, R.string.widget_face_month, "Month"),
            WidgetFace(UnoWidgets.YEAR_DOTS, R.string.widget_face_year_dots, "Year in Dots"),
            WidgetFace(UnoWidgets.PROGRESS, R.string.widget_face_progress, "Progress"))),
        WidgetFamily("battery", R.string.widget_family_battery, "Battery", R.string.widget_family_battery_blurb, listOf(
            WidgetFace(UnoWidgets.BATTERY, R.string.widget_face_ring, "Ring"),
            WidgetFace(UnoWidgets.LIQUID_BATTERY, R.string.widget_face_liquid, "Liquid"))),
        WidgetFamily("notes", R.string.widget_family_notes, "Notes", R.string.widget_family_notes_blurb, listOf(
            WidgetFace(UnoWidgets.NOTE, R.string.widget_face_note, "Note"),
            WidgetFace(UnoWidgets.CHECKLIST, R.string.widget_face_checklist, "Checklist"))),
        WidgetFamily("tracker", R.string.widget_family_tracker, "Tracker", R.string.widget_family_tracker_blurb, listOf(
            WidgetFace(UnoWidgets.COUNTER, R.string.widget_face_count, "Count"),
            WidgetFace(UnoWidgets.WATER, R.string.widget_face_daily_goal, "Daily Goal"),
            WidgetFace(UnoWidgets.HABIT, R.string.widget_face_streak, "Streak"))),
        WidgetFamily("sky", R.string.widget_family_sky, "Sky", R.string.widget_family_sky_blurb, listOf(
            WidgetFace(UnoWidgets.SUN, R.string.widget_face_sunrise, "Sunrise"),
            WidgetFace(UnoWidgets.MOON, R.string.widget_face_moon, "Moon"))),
        WidgetFamily("timer", R.string.widget_family_timer, "Timer", R.string.widget_family_timer_blurb, listOf(
            WidgetFace(UnoWidgets.TIMERS, R.string.widget_face_presets, "Presets"),
            WidgetFace(UnoWidgets.STOPWATCH, R.string.widget_face_stopwatch, "Stopwatch"))),
    )

    private val byId: Map<Int, WidgetFamily> = all.flatMap { family -> family.faces.map { it.id to family } }.toMap()

    fun of(id: Int): WidgetFamily? = byId[id]

    /** The face [id] is, or null for a widget in no family. */
    fun face(id: Int): WidgetFace? = of(id)?.face(id)

    /** The family's leader for a member, or [id] itself for a widget in no family. */
    fun leader(id: Int): Int = of(id)?.leader ?: id

    /** The faces [id] can switch between (itself among them), or none for a widget in no family. */
    fun faces(id: Int): List<WidgetFace> = of(id)?.faces.orEmpty()

    /** Whether [a] and [b] are faces of one family (a face is in its own). */
    fun sameFamily(a: Int, b: Int): Boolean = of(a)?.let { it == of(b) } ?: false

    /** A member that is not its family's leader: the picker does not list it on its own (it is found through the family). Still
     *  registered, still drawn wherever it is placed, still decoded from any layout or backup. */
    fun hiddenFromPicker(id: Int): Boolean = of(id)?.let { it.leader != id } ?: false

    /**
     * What a search in the picker matches a family's entry by, besides its name and blurb: every face's name and every member's own
     * registry name, so "analog", "moon", "stopwatch" or "water" still finds the family that widget now lives in. [label] gives a
     * member's registry name (UnoWidgets.byId(id)?.label; passed in so this object never reads the registry while it is built).
     */
    fun searchTerms(id: Int, label: (Int) -> String?): List<String> {
        val family = of(id) ?: return emptyList()
        return (listOf(family.name) + family.faces.map { it.name } + family.ids.mapNotNull(label)).distinct()
    }

    /**
     * The layout with the widget in [slot] switched to [newId], another face of its family: only the placement's id changes, never its
     * place or size. Null when there is no widget there, or [newId] is the same face or not one of its family's. Pure, so it is unit-tested.
     */
    fun retype(layout: HomeLayout, slot: Int, newId: Int): HomeLayout? {
        val placed = layout.widgetPlacements.firstOrNull { it.slot == slot } ?: return null
        if (placed.id == newId || !sameFamily(placed.id, newId)) return null
        return layout.copy(widgetPlacements = layout.widgetPlacements.map { if (it.slot == slot) it.copy(id = newId) else it })
    }
}
