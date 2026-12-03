package com.jake.duolauncher.widgets

import com.jake.duolauncher.island.*

import com.jake.duolauncher.*
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*

/**
 * The library of Uno's own widgets. Each is a built-in widget (a negative id) drawn by the launcher itself: no provider app, no
 * permission, nothing read beyond the date, the battery level and what you type into it, and nothing sent anywhere. They are placed,
 * moved, resized and removed like any widget; the ones with something to type (countdown, note, counter) keep it in
 * [WidgetData], in the app's private storage.
 */
internal data class UnoWidgetDef(
    val id: Int, val label: String, val blurb: String, val spanX: Int, val spanY: Int,
    val face: @Composable (slot: Int, onOptions: () -> Unit) -> Unit,
)

internal object UnoWidgets {
    const val BATTERY = -20
    const val MONTH = -21
    const val PROGRESS = -22
    const val MOON = -23
    const val COUNTDOWN = -24
    const val NOTE = -25
    const val COUNTER = -26
    const val TIMERS = -27
    const val SUN = -28
    const val ANALOG_CLOCK = -29
    const val NEXT_ALARM = -30
    const val WORLD_CLOCK = -31
    const val PHOTOS = -32
    const val MEDIA_PLAYER = -34
    const val GLANCE = -35
    const val LIQUID_BATTERY = -36
    const val CONSOLE = -37
    const val CHECKLIST = -38
    const val SCREEN_TIME = -39
    const val LOCK_CLOCK = -40
    const val SUGGESTIONS = -41
    const val STOPWATCH = -42
    const val HABIT = -43
    const val WATER = -44
    const val BREATHE = -45
    const val YEAR_DOTS = -46
    const val DICE = -47
    const val STORAGE = -48
    const val TORCH = -49
    const val BLOB = -50

    // A label names the widget wherever it is named, in title case. A widget in a family (WidgetFamilies: the Analog Clock is a face of
    // Clock) is named by its family instead, with its face's name beside it; its label here is then what a search in the picker still
    // finds it by ("analog", "water"), so it keeps the widget's old name.
    val all: List<UnoWidgetDef> = listOf(
        UnoWidgetDef(BATTERY, "Battery", "A ring for the charge level, and time to full while charging.", 2, 2) { s, o -> BatteryFace(s, o) },
        UnoWidgetDef(MONTH, "Month", "This month's calendar, with today marked. Reads no calendar app.", 2, 2) { s, o -> MonthFace(s, o) },
        UnoWidgetDef(PROGRESS, "Progress", "How far through each you are, and the days left in the year.", 2, 2) { s, o -> ProgressFace(s, o) },
        UnoWidgetDef(MOON, "Moon Phase", "Today's moon, drawn from the date alone.", 2, 2) { s, o -> MoonFace(s, o) },
        UnoWidgetDef(COUNTDOWN, "Countdown", "Days until (or since) a date and a name you choose. Tap to set it.", 2, 2) { s, o -> CountdownFace(s, o) },
        UnoWidgetDef(NOTE, "Note", "A short note kept on this phone. Tap to write.", 2, 2) { s, o -> NoteFace(s, o) },
        UnoWidgetDef(COUNTER, "Counter", "Tap to add one; a small button takes one away. Tap the name to rename or reset.", 2, 2) { s, o -> CounterFace(s, o) },
        UnoWidgetDef(TIMERS, "Timers", "One tap starts a 5, 10, 25 or 45 minute timer in the island.", 2, 2) { s, o -> TimersFace(s, o) },
        UnoWidgetDef(SUN, "Sunrise and Sunset", "Today's times for the place you set in Appearance. Worked out on the phone.", 2, 2) { s, o -> SunFace(s, o) },
        UnoWidgetDef(ANALOG_CLOCK, "Analog Clock", "A dial with hour and minute hands, and today's date. Moves once a minute.", 2, 2) { s, o -> AnalogClockFace(s, o) },
        UnoWidgetDef(NEXT_ALARM, "Next Alarm", "When your next clock-app alarm rings, and how long until it. Tap to open the clock app.", 2, 2) { s, o -> NextAlarmFace(s, o) },
        UnoWidgetDef(WORLD_CLOCK, "World Clock", "The time in up to four places you choose. Tap to pick them.", 2, 2) { s, o -> WorldClockFace(s, o) },
        UnoWidgetDef(PHOTOS, "Photos", "Your photos or an album, changing on a schedule you set. Tap to preview.", 2, 2) { s, o -> PhotosFace(s, o) },
        UnoWidgetDef(MEDIA_PLAYER, "Media Player", "Now playing, with play, pause, skip and a seek bar. Track details need notification access.", 2, 2) { s, o -> MediaPlayerFace(s, o) },
        UnoWidgetDef(GLANCE, "Glance", "Time, date, your next alarm, and today's sunrise and sunset.", 2, 2) { s, o -> GlanceFace(s, o) },
        UnoWidgetDef(LIQUID_BATTERY, "Liquid Battery", "Battery as a liquid that ripples and tilts with the phone.", 2, 2) { s, o -> LiquidBatteryFace(s, o) },
        UnoWidgetDef(CONSOLE, "Console", "A live console of device events: screen, charging, audio, VPN, and more.", 2, 2) { s, o -> ConsoleFace(s, o) },
        UnoWidgetDef(CHECKLIST, "Checklist", "A to-do list kept on this phone. Tap a task to tick it, tap the card to add.", 2, 2) { s, o -> ChecklistFace(s, o) },
        UnoWidgetDef(LOCK_CLOCK, "Lock Screen Clock", "Today's date over a large time, straight on the wallpaper. Its layout, typeface and colour are in Customize.", 4, 2) { s, o -> LockClockFace(s, o) },
        UnoWidgetDef(SUGGESTIONS, "Suggested Apps", "The apps you usually open about now, then the ones you open most. Learns the hours only if you turn that on.", 4, 2) { s, o -> SuggestionsFace(s, o) },
        UnoWidgetDef(SCREEN_TIME, "Screen Time", "Today's screen time and top apps, toward a daily goal you set. Needs Usage access.", 2, 2) { s, o -> ScreenTimeFace(s, o) },
        UnoWidgetDef(STOPWATCH, "Stopwatch", "Tap to start and pause. Keeps time while the phone sleeps.", 2, 2) { s, o -> StopwatchFace(s, o) },
        UnoWidgetDef(HABIT, "Habit", "One thing a day: tap when it's done, and watch the streak grow.", 2, 2) { s, o -> HabitFace(s, o) },
        UnoWidgetDef(WATER, "Water", "Glasses drunk today toward a goal you set. Tap for each glass.", 2, 2) { s, o -> WaterFace(s, o) },
        UnoWidgetDef(BREATHE, "Breathe", "Tap for a minute of slow box breathing, in time with a circle.", 2, 2) { s, o -> BreatheFace(s, o) },
        UnoWidgetDef(YEAR_DOTS, "Year in Dots", "A dot for every day of the year, the days gone filled in.", 2, 2) { s, o -> YearDotsFace(s, o) },
        UnoWidgetDef(DICE, "Dice", "Two dice. Tap to roll.", 2, 2) { s, o -> DiceFace(s, o) },
        UnoWidgetDef(STORAGE, "Storage", "How full the phone is and what's free. Tap for storage settings.", 2, 2) { s, o -> StorageFace(s, o) },
        UnoWidgetDef(TORCH, "Torch", "The phone's light, on and off with a tap.", 2, 2) { s, o -> TorchFace(s, o) },
        UnoWidgetDef(BLOB, "Assistant", "A small creature that shows what the assistant is doing: thinking, answering, done, or asleep. Tap to ask.", 2, 2) { s, o -> BlobFace(s, o) },
    )

    fun byId(id: Int): UnoWidgetDef? = all.firstOrNull { it.id == id }
}

/** What the typed widgets remember, per Home slot, in private storage. */
internal object WidgetData {
    private var prefs: android.content.SharedPreferences? = null
    var values by mutableStateOf<Map<String, String>>(emptyMap()); private set

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences("uno_widget_data", Context.MODE_PRIVATE)
        reload()
    }

    /** Re-reads everything (after a settings restore). */
    fun reload() { values = prefs?.all?.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }?.toMap().orEmpty() }

    private fun key(slot: Int, field: String) = "${slot}_$field"
    fun get(slot: Int, field: String, default: String = ""): String =
        if (PreviewSamples.isPreview(slot)) PreviewSamples.get(slot, field) ?: default else values[key(slot, field)] ?: default
    fun getInt(slot: Int, field: String): Int = get(slot, field, "0").toIntOrNull() ?: 0

    fun set(slot: Int, field: String, value: String) {
        if (PreviewSamples.isPreview(slot)) return
        values = values + (key(slot, field) to value)
        prefs?.edit()?.putString(key(slot, field), value)?.apply()
    }

    /** Forgets one field, so a choice set back to its default stores nothing (a backup section holds at most 200 keys). */
    fun remove(slot: Int, field: String) {
        if (PreviewSamples.isPreview(slot) || key(slot, field) !in values) return
        values = values - key(slot, field)
        prefs?.edit()?.remove(key(slot, field))?.apply()
    }

    /** Forgets everything the widget in [slot] saved: it was replaced by another widget, which must not inherit it. */
    fun clear(slot: Int) {
        val gone = values.keys.filter { it.substringBefore('_').toIntOrNull() == slot }
        if (gone.isEmpty()) return
        val editor = prefs?.edit()
        gone.forEach { editor?.remove(it) }
        editor?.apply()
        values = values - gone.toSet()
    }

    /** Forgets the data of widgets that are no longer on Home, so a reused slot never inherits an old note. */
    fun prune(placedSlots: Set<Int>) {
        val keep = values.filterKeys { k -> k.substringBefore('_').toIntOrNull() in placedSlots }
        if (keep.size != values.size) {
            val editor = prefs?.edit()
            values.keys.filterNot { it in keep }.forEach { editor?.remove(it) }
            editor?.apply()
            values = keep
        }
    }
}
