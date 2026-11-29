package com.jake.duolauncher.island

import android.app.Notification
import android.app.NotificationManager
import android.content.Context

/**
 * Keeps the island's card from stacking on top of Android's own pop-up for the same notification.
 *
 * Android drops a notification down from the top ("pops it on screen") when its channel is High importance and nothing has suppressed the
 * peek (Do Not Disturb suppresses it for what it silences). In that case the island leaves it to Android. When the person turns a channel's
 * "Pop on screen" off in Android's settings, the channel drops to Default importance: Android keeps the sound and vibration but no longer
 * drops it down, and the island shows it instead. Calls and alarms keep Android's own pop-up and full screen.
 *
 * Pure: the listener reads the notification's ranking and hands the facts in.
 */
internal object PopupGuard {
    /**
     * Whether Android will show its own pop-up for a notification. [importance] and [suppressedEffects] come from its ranking; null when
     * the ranking could not be read, which counts as a pop-up (better a missing card than two). [headsUpOn] is Android's global pop-up
     * switch (`heads_up_notifications_enabled`, readable without a permission), off only if someone turned it off over adb.
     */
    fun systemPopsUp(importance: Int?, suppressedEffects: Int?, headsUpOn: Boolean): Boolean = when {
        !headsUpOn -> false
        importance == null || suppressedEffects == null -> true
        importance < NotificationManager.IMPORTANCE_HIGH -> false
        suppressedEffects and NotificationManager.Policy.SUPPRESSED_EFFECT_PEEK != 0 -> false
        else -> true
    }

    /** Calls and alarms are meant to keep Android's pop-up and full screen, so they are never offered for handing to the island. */
    fun handable(category: String?): Boolean = category != Notification.CATEGORY_CALL && category != Notification.CATEGORY_ALARM &&
        category != Notification.CATEGORY_MISSED_CALL

    fun headsUpOn(context: Context): Boolean =
        runCatching { android.provider.Settings.Global.getInt(context.contentResolver, HEADS_UP, 1) != 0 }.getOrDefault(true)

    const val HEADS_UP = "heads_up_notifications_enabled"
}

/**
 * The channels whose notifications recently popped up over the island (Island settings › Notifications › Pop-ups to Hand to the Island),
 * so the person can turn their "Pop on screen" off. Only the app's package, the channel's id and name, its profile and when it was last
 * seen are kept: never a notification's words. A channel leaves the list once one of its notifications arrives without popping up, or after
 * [KEEP_MS] without being seen.
 */
internal object PopupChannels {
    data class Entry(val packageName: String, val channelId: String, val channelName: String, val userSerial: Long?, val lastSeen: Long) {
        val key: String get() = "$packageName|$channelId|${userSerial ?: ""}"
    }

    const val MAX = 12
    const val KEEP_MS = 14L * 24 * 60 * 60 * 1000
    private const val PREFS = "popup_channels"
    private const val KEY = "entries"
    private const val SEP = "\u001F"

    fun parse(raw: String?): List<Entry> = raw.orEmpty().lines().mapNotNull { line ->
        val f = line.split(SEP)
        if (f.size != 5) return@mapNotNull null
        val seen = f[4].toLongOrNull() ?: return@mapNotNull null
        if (f[0].isBlank() || f[1].isBlank()) null else Entry(f[0], f[1], f[2], f[3].toLongOrNull(), seen)
    }

    fun serialize(entries: List<Entry>): String = entries.joinToString("\n") {
        listOf(it.packageName, it.channelId, it.channelName.replace(SEP, " ").replace("\n", " ").take(60), it.userSerial?.toString().orEmpty(),
            it.lastSeen.toString()).joinToString(SEP)
    }

    /** The list after a notification from [entry]'s channel arrived: kept (newest first) if it [poppedUp], else taken off. */
    fun seen(entries: List<Entry>, entry: Entry, poppedUp: Boolean, now: Long): List<Entry> {
        val rest = entries.filter { it.key != entry.key && now - it.lastSeen < KEEP_MS }
        return if (poppedUp) (listOf(entry.copy(lastSeen = now)) + rest).take(MAX) else rest
    }

    fun read(context: Context, now: Long = System.currentTimeMillis()): List<Entry> =
        parse(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)).filter { now - it.lastSeen < KEEP_MS }

    /** Records [entry]; only writes when the list changes. Separate preferences, so the listener's own settings watcher isn't woken. */
    fun record(context: Context, entry: Entry, poppedUp: Boolean, now: Long = System.currentTimeMillis()) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val before = parse(prefs.getString(KEY, null))
        if (!poppedUp && before.none { it.key == entry.key }) return
        val after = seen(before, entry, poppedUp, now)
        if (after != before) prefs.edit().putString(KEY, serialize(after)).apply()
    }

    fun forget(context: Context, entry: Entry) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY, serialize(parse(prefs.getString(KEY, null)).filter { it.key != entry.key })).apply()
    }
}
