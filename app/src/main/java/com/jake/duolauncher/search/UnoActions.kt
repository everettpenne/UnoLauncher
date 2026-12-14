package com.jake.duolauncher.search

import com.jake.duolauncher.*
import com.jake.duolauncher.island.*
import com.jake.duolauncher.widgets.*
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** What a contact action does: show the dialer, or open the messages app. */
internal enum class ContactActionKind { DIAL, TEXT }

/** A contact with a phone number, ready to dial or text. */
internal data class ContactPhone(val name: String, val number: String)

/** An Android intent described without Android types, so the pure parts are unit-tested. */
internal data class ActionIntent(
    val action: String,
    val dataUri: String? = null,
    val hour: Int? = null,
    val minute: Int? = null,
    val longExtras: List<Pair<String, Long>> = emptyList(),
    val stringExtras: List<Pair<String, String>> = emptyList(),
)

/** The pure parts of running a typed action: the intents to build and the alarm arithmetic. */
internal object ActionLogic {
    // The action strings are Android's Intent.ACTION_* / AlarmClock constants, written out so this stays testable without Android.
    const val ACTION_DIAL = "android.intent.action.DIAL"
    const val ACTION_SENDTO = "android.intent.action.SENDTO"
    const val ACTION_SET_ALARM = "android.intent.action.SET_ALARM"
    const val ACTION_VIEW = "android.intent.action.VIEW"
    const val ACTION_INSERT = "android.intent.action.INSERT"
    const val ACTION_WEB_SEARCH = "android.intent.action.WEB_SEARCH"

    // Android's own names, written out so this file stays testable without Android.
    const val CALENDAR_EVENTS_URI = "content://com.android.calendar/events"
    const val EXTRA_BEGIN_TIME = "beginTime"   // CalendarContract.EXTRA_EVENT_BEGIN_TIME
    const val EXTRA_END_TIME = "endTime"       // CalendarContract.EXTRA_EVENT_END_TIME
    const val EXTRA_TITLE = "title"            // CalendarContract.Events.TITLE
    const val EXTRA_QUERY = "query"            // SearchManager.QUERY

    /** Only the characters a tel: or smsto: URI understands, so a number stored with spaces or dashes still dials. */
    fun phoneNumber(raw: String): String = raw.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }

    fun dialIntent(number: String) = ActionIntent(ACTION_DIAL, "tel:" + phoneNumber(number))
    fun smsIntent(number: String) = ActionIntent(ACTION_SENDTO, "smsto:" + phoneNumber(number))
    /** The same with [text] typed in, not sent: the messages app's own send button is the confirmation. */
    fun smsIntent(number: String, text: String) =
        if (text.isBlank()) smsIntent(number) else smsIntent(number).copy(stringExtras = listOf("sms_body" to text))
    fun alarmIntent(hour: Int, minute: Int) = ActionIntent(ACTION_SET_ALARM, null, hour, minute)
    fun viewIntent(url: String) = ActionIntent(ACTION_VIEW, url)

    /** A prefilled calendar event; the app's own editor is the confirmation, so nothing is written here. */
    fun calendarIntent(title: String, beginMs: Long, endMs: Long) = ActionIntent(
        ACTION_INSERT, CALENDAR_EVENTS_URI,
        longExtras = listOf(EXTRA_BEGIN_TIME to beginMs, EXTRA_END_TIME to endMs),
        stringExtras = listOf(EXTRA_TITLE to title))

    /** Hands the query to the browser's own search, as pressing Enter in it does. */
    fun webSearchIntent(query: String) = ActionIntent(ACTION_WEB_SEARCH, null, stringExtras = listOf(EXTRA_QUERY to query))

    /** A page of Android's settings, for the switches an app cannot flip itself (Wi-Fi, Bluetooth, airplane mode). */
    fun settingsIntent(action: String) = ActionIntent(action)

    /** When a calendar event starting [inMinutes] from [nowMs] and lasting [durationMinutes] begins and ends. */
    fun calendarSpan(nowMs: Long, inMinutes: Int, durationMinutes: Int): Pair<Long, Long> {
        val start = nowMs + inMinutes.coerceAtLeast(0) * 60_000L
        return start to start + durationMinutes.coerceAtLeast(1) * 60_000L
    }

    /** The alarm clock time for "in [minutes] minutes" from [nowHour]:[nowMinute], wrapped past midnight. */
    fun alarmAt(minutes: Int, nowHour: Int, nowMinute: Int): Pair<Int, Int> {
        val total = Math.floorMod(nowHour * 60 + nowMinute + minutes, 24 * 60)
        return (total / 60) to (total % 60)
    }
}

/** Finds contacts with a phone number for "call <name>" and "text <name>". Only while the user has turned
 * contact search on and granted Android's contacts permission; reads names and numbers, caches nothing.
 */
internal object ContactActions {
    fun search(context: Context, query: String, limit: Int = ContactMatch.MAX_RESULTS): List<ContactPhone> {
        val q = query.trim()
        if (q.length < ContactMatch.MIN_QUERY) return emptyList()
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return emptyList()
        val first = q.substringBefore(' ')
        val found = mutableListOf<ContactPhone>()
        val seen = HashSet<Long>()
        runCatching {
            context.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?", arrayOf("%$first%"),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} COLLATE LOCALIZED ASC")?.use { cursor ->
                while (cursor.moveToNext() && found.size < limit) {
                    val id = cursor.getLong(0)
                    if (!seen.add(id)) continue
                    val name = cursor.getString(1) ?: continue
                    val number = cursor.getString(2) ?: continue
                    if (ContactMatch.matches(name, q)) found += ContactPhone(name, number)
                }
            }
        }
        return found
    }
}

/** Runs a typed action. Everything goes through the launcher's own machinery (the island's timer, stopwatch and
 * torch, Focus, the Note widget) or a standard Android intent handed to another app; nothing is sent anywhere.
 * An action Uno Lab's assistant suggested runs here too, and only when its row is tapped.
 */
internal class ActionResolver(
    private val context: Context,
    private val noteSlot: Int?,
) {
    /** Runs [action]. Focus needs the current state to know whether "focus on"/"focus off" is already done. */
    fun run(action: QuickAction, focusOn: Boolean, toggleFocus: () -> Unit) {
        when (action) {
            is QuickAction.Timer -> IslandTools.startTimer(context, action.seconds * 1000L)
            is QuickAction.Stopwatch -> IslandTools.toggleStopwatch(context)
            is QuickAction.Note -> noteSlot?.let { WidgetData.set(it, "note", WidgetText.note(action.text)) }
            is QuickAction.Alarm -> openAlarm(action.target)
            is QuickAction.Torch -> IslandTools.toggleTorch(context)
            is QuickAction.Focus -> {
                val on = action.desired ?: !focusOn
                if (on != focusOn) toggleFocus()
            }
            // Resolved by Spotlight first (to a contact, an installed app, the browser), then run from there.
            is QuickAction.Call, is QuickAction.Text, is QuickAction.OpenApp, is QuickAction.WebSearch -> Unit
            is QuickAction.Dial -> openContact(ContactActionKind.DIAL, action.number)
            is QuickAction.OpenLink -> open(ActionLogic.viewIntent(action.url))
        }
    }

    private fun openAlarm(target: AlarmTarget) {
        val now = java.time.LocalTime.now()
        val (hour, minute) = when (target) {
            is AlarmTarget.At -> target.hour to target.minute
            is AlarmTarget.In -> ActionLogic.alarmAt(target.minutes, now.hour, now.minute)
        }
        open(ActionLogic.alarmIntent(hour, minute))
    }

    /** Starts [spec] if some installed app can handle it, saying so otherwise (so a tap never looks like a dead button). False when
     *  nothing was opened: no app takes it, or the app that does refused. */
    fun open(spec: ActionIntent): Boolean {
        val intent = Intent(spec.action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        spec.dataUri?.let { intent.data = Uri.parse(it) }
        spec.hour?.let { intent.putExtra(AlarmClock.EXTRA_HOUR, it) }
        spec.minute?.let { intent.putExtra(AlarmClock.EXTRA_MINUTES, it) }
        spec.longExtras.forEach { (key, value) -> intent.putExtra(key, value) }
        spec.stringExtras.forEach { (key, value) -> intent.putExtra(key, value) }
        if (intent.resolveActivity(context.packageManager) == null) {
            android.widget.Toast.makeText(context, "No app on this device can do this.",
                android.widget.Toast.LENGTH_SHORT).show()
            return false
        }
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }

    /** Dials (shows the dialer, never places the call) or texts a matched contact. */
    fun openContact(kind: ContactActionKind, number: String): Boolean =
        open(if (kind == ContactActionKind.DIAL) ActionLogic.dialIntent(number) else ActionLogic.smsIntent(number))
}

@Composable
internal fun rememberActionResolver(noteSlot: Int?): ActionResolver {
    val context = LocalContext.current
    return remember(context, noteSlot) { ActionResolver(context, noteSlot) }
}
