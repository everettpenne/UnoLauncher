package com.jake.duolauncher.widgets

import android.app.ActivityOptions
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.view.View

/** The app an Uno widget is about, which a tap on it opens (as a tap on a Pixel widget opens its app). */
internal enum class OpenTarget(val label: String) { CLOCK("Clock"), CALENDAR("Calendar"), BATTERY("Battery"), STORAGE("Storage") }

/**
 * What tapping one of Uno's own widgets opens. Only widgets whose tap has nothing of its own to do are here: a Counter still counts,
 * a Note still opens its editor. A widget with nothing to open (the moon, the console) opens Customize instead. Pure but for [launch].
 */
internal object WidgetOpen {
    fun target(id: Int): OpenTarget? = when (id) {
        com.jake.duolauncher.CLOCK_WIDGET, UnoWidgets.ANALOG_CLOCK, UnoWidgets.LOCK_CLOCK -> OpenTarget.CLOCK
        com.jake.duolauncher.DATE_WIDGET, UnoWidgets.MONTH, UnoWidgets.PROGRESS, UnoWidgets.GLANCE, UnoWidgets.YEAR_DOTS -> OpenTarget.CALENDAR
        UnoWidgets.BATTERY, UnoWidgets.LIQUID_BATTERY -> OpenTarget.BATTERY
        UnoWidgets.STORAGE -> OpenTarget.STORAGE
        else -> null
    }

    /** What a screen reader says a tap does. */
    fun actionLabel(id: Int): String = target(id)?.let { "Open ${it.label}" } ?: "Customize widget"

    fun intent(target: OpenTarget, nowMillis: Long): Intent = when (target) {
        OpenTarget.CLOCK -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
        // Today in the calendar app, as a tap on Pixel's date opens it.
        OpenTarget.CALENDAR -> Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(nowMillis.toString()).build())
        OpenTarget.BATTERY -> Intent(Intent.ACTION_POWER_USAGE_SUMMARY)
        OpenTarget.STORAGE -> Intent(android.provider.Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
    }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * Opens what widget [id] is about, its window growing out of the widget's [bounds] (in the window), as an app opens from its icon.
     * False when there is nothing to open, or no app answers: the caller then opens Customize.
     */
    fun launch(context: Context, view: View, id: Int, bounds: Rect?): Boolean {
        val target = target(id) ?: return false
        val intent = intent(target, System.currentTimeMillis())
        val screen = bounds?.takeUnless { it.isEmpty }?.let { b ->
            val at = IntArray(2).also(view.rootView::getLocationOnScreen); Rect(b).apply { offset(at[0], at[1]) }
        }
        intent.sourceBounds = screen
        val options = bounds?.takeUnless { it.isEmpty }?.let { ActivityOptions.makeScaleUpAnimation(view.rootView, it.left, it.top, it.width(), it.height()).toBundle() }
        return try { context.startActivity(intent, options); true }
        catch (_: ActivityNotFoundException) { false }
        catch (_: SecurityException) { false }
    }
}
