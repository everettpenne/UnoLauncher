package com.jake.duolauncher

import com.jake.duolauncher.island.*

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.HandlerThread
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.graphics.drawable.toBitmap

/** What is playing, as far as media sessions say (only while the user has allowed notification access
 * and turned on media details).
 */
/** A live call as the phone app's call notification presents it. Displayed in the island while it
 * lasts; the caller text and start time are held in memory only and never stored.
 */
internal data class OngoingCall(val caller: String, val packageName: String, val startedAt: Long,
    val openIntent: android.app.PendingIntent?,
    /** The call notification's own hang-up action, when it has one (an ongoing call); the island's End button sends it. */
    val hangUp: android.app.PendingIntent? = null,
    /** Null for a call in the personal profile, else its profile's serial. */
    val userSerial: Long? = null,
    /** Ringing and not yet answered: the island offers [answer] and [decline] (the call notification's own buttons) instead of a timer. */
    val incoming: Boolean = false,
    val answer: android.app.PendingIntent? = null,
    val decline: android.app.PendingIntent? = null,
    /** The phone app's full call screen, which Android opens for a ringing call on the lock screen. */
    val fullScreen: android.app.PendingIntent? = null)

/** Pure rules for recognising a live call from a notification's public fields. */
internal object CallLogic {
    /** The caller when [category]/[title] describe a live call notification, else null.
     * Ongoing only, from another app, in the call category, with a short caller string.
     */
    fun callerFrom(category: String?, title: CharSequence?, ongoing: Boolean, packageName: String,
        ownPackage: String): String? {
        if (!ongoing || packageName == ownPackage || category != Notification.CATEGORY_CALL) return null
        val text = title?.toString()?.trim().orEmpty()
        if (text.isBlank() || text.length > 80) return null
        return text
    }

    /** [Notification.CallStyle.CALL_TYPE_INCOMING] and [Notification.CallStyle.CALL_TYPE_SCREENING]. */
    const val CALL_TYPE_INCOMING = 1
    const val CALL_TYPE_SCREENING = 3

    /**
     * Whether a call notification is for a call still ringing: its call style says incoming or screening, or (a phone app without the call
     * style) it offers an answer button or a full call screen and does not say it is an ongoing call.
     */
    /** For a phone app without the call style: which button answers, by its title (English only; others fall back to the call screen). */
    fun answerIndex(titles: List<String?>): Int? = titles.indexOfFirst { it?.trim()?.lowercase() in ANSWER }.takeIf { it >= 0 }
    fun declineIndex(titles: List<String?>): Int? = titles.indexOfFirst { it?.trim()?.lowercase() in DECLINE }.takeIf { it >= 0 }
    private val ANSWER = setOf("answer", "accept", "answer call")
    private val DECLINE = setOf("decline", "reject", "dismiss", "hang up", "decline call")

    fun ringing(callType: Int, hasAnswer: Boolean, hasFullScreen: Boolean): Boolean = when (callType) {
        CALL_TYPE_INCOMING, CALL_TYPE_SCREENING -> true
        CallActions.CALL_TYPE_ONGOING -> false
        else -> hasAnswer || hasFullScreen
    }
}

internal data class NowPlaying(
    val title: String?,
    val artist: String?,
    val art: Bitmap?,
    val playing: Boolean,
    val controller: MediaController,
    /** For deciding whether paused media is worth coming back to (see IslandPlayback.resumable). */
    val stateCode: Int? = null,
    val positionMs: Long = -1L,
    val durationMs: Long = -1L,
    /** When [positionMs] was reported (SystemClock.elapsedRealtime), and how fast the player moves: together they let a screen draw the
     *  moving position without asking the player again (a binder call that must not be made while drawing). */
    val positionUpdatedAtMs: Long = 0L,
    val speed: Float = 1f,
)

/** Process-wide, read-only view of the listener's findings, for Compose to read. */
internal object NotificationFeed {
    var badges by mutableStateOf<Map<String, Int>>(emptyMap())
    /** Whether badges draw as a dot rather than a count. Set by the listener from the settings. */
    var badgeDots by mutableStateOf(false)
    var nowPlaying by mutableStateOf<NowPlaying?>(null)
    var ongoingCall by mutableStateOf<OngoingCall?>(null)
    /** Android 16 Live Updates currently posted, newest first. */
    var liveUpdates by mutableStateOf<List<LiveUpdate>>(emptyList())
    /** The assistant's turn, kept in front of the phone's own live updates (see AssistantLive). */
    var assistantUpdate by mutableStateOf<LiveUpdate?>(null)
    /** Refreshes the assistant's island activity from the session's state: "Thinking…", then "Ready". */
    fun publishAssistant(context: Context, nowMs: Long) {
        val next = com.jake.duolauncher.search.AssistantLive.of(context, nowMs)
        assistantUpdate = next
        val kept = liveUpdates.filterNot { it.key == com.jake.duolauncher.search.AssistantLive.KEY }
        liveUpdates = listOfNotNull(next) + kept
    }
    var connected by mutableStateOf(false)
    /** The notifications a reply can be sent from, for the assistant's reply tool (search.agent.tools.ReplyTool): who each is from, the
     *  app, and its own reply action. Kept by the listener only while the assistant may do tasks, in memory only, and never a
     *  message's words. */
    @Volatile var replyable: List<Replyable> = emptyList()
    class Replyable(val target: com.jake.duolauncher.search.agent.ReplyTarget, val action: PeekAction)
    /** Set by the activity; called with an app's name when a new notification should peek in the island. */
    @Volatile var onPeek: ((PeekNotification) -> Unit)? = null
}

/** Opt-in notification access, used for three things and nothing else: unread counts for icon badges,
 * the current track's title and artwork, and a brief "app name" peek in the island. Nothing is stored,
 * logged or sent anywhere, and chat and message notifications are never read for their text (the only text taken is a promoted Live Update's, a navigation instruction's and, if the user turns it on, a peek card's). Until the user turns access on in Android's
 * settings this service is never bound; each feature also has its own switch in Customize.
 *
 * Every call into the system (active notifications, media sessions) runs on a private worker thread.
 */
class UnoNotificationListener : NotificationListenerService() {
    private var worker: HandlerThread? = null
    private var handler: Handler? = null
    private var sessions: MediaSessionManager? = null
    private var component: ComponentName? = null
    private val watched = HashMap<android.media.session.MediaSession.Token, Pair<MediaController, MediaController.Callback>>()
    private var latest: List<MediaController> = emptyList()
    private var chosenToken: android.media.session.MediaSession.Token? = null
    private val lastPeek = mutableMapOf<String, Long>()
    private val peekTimes = mutableMapOf<String, ArrayDeque<Long>>()
    private val quietUntil = mutableMapOf<String, Long>()
    private val lastConversation = mutableMapOf<String, Long>()
    private val launcherApps by lazy { getSystemService(android.content.pm.LauncherApps::class.java) }
    private val users by lazy { getSystemService(android.os.UserManager::class.java) }

    /** Null for a notification from the personal profile; else that profile's serial and short name ("Work", "Private"). */
    private fun profileOf(sbn: StatusBarNotification): Pair<Long, String>? {
        val user = sbn.user ?: return null
        if (user == android.os.Process.myUserHandle()) return null
        val type = if (android.os.Build.VERSION.SDK_INT >= 35) runCatching { launcherApps.getLauncherUserInfo(user)?.userType }.getOrNull() else null
        return users.getSerialNumberForUser(user) to NotificationProfiles.profileName(type)
    }

    /** The posting app's info from its own profile: the personal package manager does not know an app installed only in the work profile. */
    private fun appInfoOf(sbn: StatusBarNotification): android.content.pm.ApplicationInfo? = runCatching {
        if (profileOf(sbn) == null) packageManager.getApplicationInfo(sbn.packageName, 0)
        else launcherApps.getApplicationInfo(sbn.packageName, 0, sbn.user)
    }.getOrNull()

    /** The app's name, marked with its profile when it is not the personal one. */
    private fun appLabelOf(sbn: StatusBarNotification): String? =
        appInfoOf(sbn)?.let { NotificationProfiles.label(packageManager.getApplicationLabel(it).toString(), profileOf(sbn)?.second) }

    /** The app's icon, with Android's profile badge (the work briefcase) when it is not the personal one. */
    private fun appIconOf(sbn: StatusBarNotification, size: Int): Bitmap? = runCatching {
        val info = appInfoOf(sbn) ?: return@runCatching null
        val icon = packageManager.getApplicationIcon(info)
        (if (sbn.user != null && sbn.user != android.os.Process.myUserHandle()) packageManager.getUserBadgedIcon(icon, sbn.user) else icon).toBitmap(size, size)
    }.getOrNull()
    private val prefs by lazy { getSharedPreferences("extras", Context.MODE_PRIVATE) }
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        handler?.post { recount(); syncMedia(); syncLiveUpdates(); syncReplies() }
    }
    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { syncMedia(it) }

    override fun onListenerConnected() {
        val thread = HandlerThread("notification-feed").apply { start() }
        worker = thread
        handler = Handler(thread.looper)
        component = ComponentName(this, UnoNotificationListener::class.java)
        sessions = getSystemService(MediaSessionManager::class.java)
        NotificationFeed.connected = true
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
        handler?.post {
            recount(); syncLiveUpdates(); syncReplies()
            runCatching { sessions?.addOnActiveSessionsChangedListener(sessionsListener, component, handler) }
            syncMedia()
            scheduleSweep()
        }
    }

    override fun onListenerDisconnected() { teardown() }
    override fun onDestroy() { teardown(); super.onDestroy() }

    private fun teardown() {
        handler?.removeCallbacks(sweep)
        NotificationFeed.connected = false
        NotificationFeed.badges = emptyMap()
        NotificationFeed.nowPlaying = null
        NotificationFeed.ongoingCall = null
        NotificationFeed.liveUpdates = emptyList()
        NotificationFeed.replyable = emptyList()
        runCatching { prefs.unregisterOnSharedPreferenceChangeListener(prefListener) }
        runCatching { sessions?.removeOnActiveSessionsChangedListener(sessionsListener) }
        unwatchAll()
        worker?.quitSafely(); worker = null; handler = null
    }

    // A download posts a fresh notification every second and a busy phone posts bursts: each one used to recount badges and re-read every
    // active notification. The reads now wait a moment and run once for the whole burst; the peek and the call check stay immediate.
    private val syncAll = Runnable { recount(); syncLiveUpdates(); syncReplies() }

    /**
     * The messages that can be answered from their notification, for the assistant's reply tool: the sender (the conversation's or the
     * notification's title), the app, and the notification's own free-text reply action. Read only while the assistant may do tasks.
     * A message's text is not read. Ongoing notifications, group summaries and Uno's own are skipped.
     */
    private fun syncReplies() {
        if (!prefs.getBoolean("localAssistant", false) || !com.jake.duolauncher.search.agent.AgentRouting.enabled(this)) {
            NotificationFeed.replyable = emptyList(); return
        }
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        NotificationFeed.replyable = active.mapNotNull { sbn -> runCatching {
            if (sbn.packageName == packageName) return@runCatching null
            val n = sbn.notification
            if (n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE or Notification.FLAG_GROUP_SUMMARY) != 0) return@runCatching null
            val action = n.actions.orEmpty().firstOrNull { a -> a.actionIntent != null && a.remoteInputs.orEmpty().any { it.allowFreeFormInput } }
                ?: return@runCatching null
            val who = com.jake.duolauncher.search.agent.ReplyLogic.clean(
                (n.extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: n.extras.getCharSequence(Notification.EXTRA_TITLE))?.toString().orEmpty())
            val app = com.jake.duolauncher.search.agent.ReplyLogic.clean(appLabelOf(sbn).orEmpty())
            if (who.isEmpty() || app.isEmpty()) return@runCatching null
            NotificationFeed.Replyable(com.jake.duolauncher.search.agent.ReplyTarget(sbn.key, who, app, sbn.postTime),
                PeekAction("Reply", action.actionIntent, action.remoteInputs.orEmpty().first { it.allowFreeFormInput }))
        }.getOrNull() }.sortedByDescending { it.target.postedAt }
    }
    private fun scheduleSync() { handler?.let { it.removeCallbacks(syncAll); it.postDelayed(syncAll, SYNC_DELAY_MS) } }

    // A safety net for Live Updates: an app can end its activity (or die) without a removal event reaching this
    // listener, or a notification can be removed while the listener is re-binding. Every so often re-read the
    // active notifications and drop anything whose notification is gone, so a navigation icon never lingers.
    private val sweep = Runnable { syncLiveUpdates(); scheduleSweep() }
    private fun scheduleSweep() { handler?.let { it.removeCallbacks(sweep); it.postDelayed(sweep, LiveUpdateLogic.SAFETY_SWEEP_MS) } }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        handler?.post { peek(sbn); trackCall(sbn); rememberForAssistant(sbn); scheduleSync() }
    }


    /**
     * Keeps the notification's app, title and text in memory for Uno Lab's assistant ("who messaged me"), only while the assistant and its
     * Recent notifications source are on; never written anywhere (search.context.RecentNotifications). Ongoing ones, group summaries and
     * Uno's own are skipped, and one containing a blocked word is kept as its app's name alone.
     */
    private fun rememberForAssistant(sbn: StatusBarNotification) {
        if (!prefs.getBoolean("localAssistant", false)) { com.jake.duolauncher.search.context.RecentNotifications.clear(); return }
        if ("notifications" in prefs.getString("contextOff", null).orEmpty().split(',')) return
        if (sbn.packageName == packageName) return
        val flags = sbn.notification.flags
        if (flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE or Notification.FLAG_GROUP_SUMMARY) != 0) return
        val label = appLabelOf(sbn) ?: return
        val e = sbn.notification.extras
        val title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = (e.getCharSequence(Notification.EXTRA_TEXT) ?: e.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString()
        val blocked = com.jake.duolauncher.island.PeekContent.blocked(com.jake.duolauncher.island.PeekContent.parseWords(prefs.getString("peekBlocked", null)), title, text)
        com.jake.duolauncher.search.context.RecentNotifications.record(com.jake.duolauncher.search.context.RecentNotifications.Entry(
            sbn.packageName, label, if (blocked) null else title?.take(80), if (blocked) null else text?.take(200), sbn.postTime))
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        handler?.post { untrackCall(sbn); scheduleSync() }
    }

    // Opened from the shade (Android says the removal was a click): the app's notifications are wanted, so its drop-downs stay (PeekSmarts).
    override fun onNotificationRemoved(sbn: StatusBarNotification, rankingMap: RankingMap?, reason: Int) {
        if (reason == REASON_CLICK) PeekLearning.opened(this, sbn.packageName)
        super.onNotificationRemoved(sbn, rankingMap, reason)
    }

    /** Reads what the island shows as activities out of the active notifications: Live Updates (the ones Android 16 has promoted),
     * navigation instructions, and progress tasks such as downloads. Only the title, body text, short status, progress, clock and small
     * icon are taken, each kind only while its own switch is on, and ordinary chat and message notifications are never read for their text.
     * One more for a live score: when the notification has no title or text because the app drew its card itself, the words and
     * pictures on that card are read (ScoreViews).
     */
    /** When each live game's notification was first seen, by its key (see [LiveUpdate.since]). */
    private val gamesSeen = HashMap<String, Long>()

    private fun syncLiveUpdates() {
        val liveOn = prefs.getBoolean("liveUpdates", true)
        val navOn = prefs.getBoolean("navigationTasks", true)
        val tasksOn = prefs.getBoolean("progressTasks", true)
        val scoresOn = prefs.getBoolean("liveScores", true)
        if (!liveOn && !navOn && !tasksOn && !scoresOn) { NotificationFeed.liveUpdates = emptyList(); return }
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        val favourites = SportsLogic.favourites(prefs.getString("scoreFavourites", null))
        val presentKeys = active.map { it.key }.toSet()
        // Debug builds also show their own (the test poster); a release build never lists its own notifications.
        val debuggable = applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
        val muted = IslandLinks.parse(prefs.getString("islandMuted", null))
        val found = active.filter { IslandLinks.allowed(it.packageName, muted) && (debuggable || it.packageName != packageName) }
            .mapNotNull { sbn -> runCatching {
                val n = sbn.notification; val e = n.extras
                val promoted = LiveUpdateLogic.isLiveUpdate(n.flags)
                val classified = LiveUpdateLogic.classify(promoted, n.category, LiveUpdateLogic.isOngoing(n.flags),
                    e.getInt(Notification.EXTRA_PROGRESS, 0), e.getInt(Notification.EXTRA_PROGRESS_MAX, 0),
                    e.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false), liveOn, navOn, tasksOn)
                // A live score (Island settings › Live Scores): an ongoing notification that is not a conversation, a call or a
                // transfer has its title and text looked at for one, and is shown as a scoreboard only if they say one. Nothing is read
                // from any other notification for this, and nothing is kept.
                val mayScore = scoresOn && (classified == ActivitySource.PROMOTED ||
                    (classified == null && SportsLogic.mayBeScore(n.category, LiveUpdateLogic.isOngoing(n.flags), e.getInt(Notification.EXTRA_PROGRESS_MAX, 0))))
                val said = e.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
                val saidText = e.getCharSequence(Notification.EXTRA_TEXT)?.toString()
                // A card the app drew itself, with no title and no text (theScore's live game): the words on the card are read
                // instead, and its two pictures are the teams' badges (ScoreViews). Never a group's summary, which is not a card.
                @Suppress("DEPRECATION") val card = if (mayScore && said.isEmpty() && saidText.isNullOrBlank() && n.flags and Notification.FLAG_GROUP_SUMMARY == 0) n.contentView else null
                val drawn = card?.let { com.jake.duolauncher.island.ScoreViews.of(this, sbn.key, sbn.postTime, it) }
                val score = drawn?.score ?: if (mayScore) SportsLogic.parse(said, saidText) else null
                val source = classified ?: (if (score != null) ActivitySource.SPORTS else null) ?: return@runCatching null
                // A drawn card has no title of its own; the score said in a line stands for one (a screen reader, the notification card).
                val title = said.ifEmpty { drawn?.score?.let { "${it.left.name} ${it.left.score}${SportsLogic.BETWEEN}${it.right.score} ${it.right.name}" }.orEmpty() }
                if (title.isEmpty()) return@runCatching null
                val since = if (score != null) gamesSeen.getOrPut(sbn.key) { sbn.postTime } else null
                val label = appLabelOf(sbn) ?: sbn.packageName
                val chrono = if (e.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)) n.`when` else null
                // The short status exists only on Android 16; older versions have no such field to read.
                val shortCritical = if (android.os.Build.VERSION.SDK_INT >= 36) n.shortCriticalText else null
                LiveUpdateLogic.build(
                    key = sbn.key,
                    packageName = sbn.packageName,
                    appLabel = label,
                    postTime = sbn.postTime,
                    source = source,
                    promoted = promoted,
                    category = n.category,
                    title = title,
                    shortCriticalText = shortCritical,
                    text = e.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
                    progress = e.getInt(Notification.EXTRA_PROGRESS, 0),
                    progressMax = e.getInt(Notification.EXTRA_PROGRESS_MAX, 0),
                    indeterminate = e.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false),
                    chronometerBase = chrono,
                    countDown = e.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false),
                    // The app's own colour if it gave one, else the colour of its icon.
                    color = n.color.takeIf { it != 0 } ?: AppTints.of(sbn.packageName) { appIconOf(sbn, 48) } ?: 0,
                ).copy(
                    score = score,
                    leftMark = drawn?.left,
                    rightMark = drawn?.right,
                    since = since,
                    followed = score != null && SportsLogic.follows(score, favourites),
                    icon = smallIconOf(n),
                    openIntent = n.contentIntent,
                    // The turn arrow of a navigation instruction is its large icon; no other kind of activity has its large icon read.
                    largeIcon = if (source == ActivitySource.NAVIGATION) runCatching { n.getLargeIcon()?.loadDrawable(this)?.toBitmap(NavigationText.ARROW_PX, NavigationText.ARROW_PX) }.getOrNull() else null,
                )
            }.getOrNull() }
        gamesSeen.keys.retainAll(presentKeys); com.jake.duolauncher.island.ScoreViews.keep(presentKeys)
        NotificationFeed.liveUpdates = listOfNotNull(NotificationFeed.assistantUpdate) + LiveUpdateLogic.present(found, presentKeys)
        checkNavigationCue(found)
    }

    private var lastNavigation: NavigationCue.Snapshot? = null
    private var lastNavigationCueAt = 0L

    /** Drops the island down for a moment when the navigation instruction changed in a way worth a glance (see [NavigationCue]). The
     * card is the one the island already uses for a notification, handed straight to the island's own state, so it works whether or not the
     * Home screen is the thing on screen. */
    private fun checkNavigationCue(found: List<LiveUpdate>) {
        val nav = found.firstOrNull { it.source == ActivitySource.NAVIGATION }
        if (nav == null || !prefs.getBoolean("navigationCues", true)) { lastNavigation = null; return }
        val now = NavigationCue.Snapshot(nav.key, nav.text, arrowSignature(nav.largeIcon), NavigationCue.parseMeters(nav.title))
        val elapsed = android.os.SystemClock.elapsedRealtime()
        val reason = NavigationCue.reason(lastNavigation, now, elapsed - lastNavigationCueAt)
        lastNavigation = now
        if (reason == null) return
        lastNavigationCueAt = elapsed
        val card = PeekNotification(nav.packageName, nav.appLabel, nav.title, nav.text, nav.largeIcon ?: nav.icon, nav.openIntent,
            NavigationCue.SECONDS, nav.color.takeIf { it != 0 }, navigation = true)
        // While something the person opened has Home (search, a settings sheet, the control panel) the island has stepped aside, so a turn
        // cue is held off rather than dropped into an island that isn't there (the arbiter covers notification cards; this path bypasses it,
        // so it is guarded the same way).
        Handler(android.os.Looper.getMainLooper()).post { if (!IslandRuntime.homeCovered) IslandRuntime.state.showPeekCard(card) }
    }

    /** A fingerprint of an arrow image (a 16 by 16 shrink of it), so a different arrow is noticed without comparing every pixel. */
    private fun arrowSignature(bitmap: Bitmap?): Int? = bitmap?.let {
        runCatching {
            val small = Bitmap.createScaledBitmap(it, 16, 16, true)
            val pixels = IntArray(16 * 16).also { px -> small.getPixels(px, 0, 16, 0, 0, 16, 16) }
            pixels.contentHashCode()
        }.getOrNull()
    }

    /** The notification's small icon (a white glyph on transparent) as a small bitmap, or null. */
    private fun smallIconOf(n: Notification): Bitmap? = runCatching {
        val drawable = n.smallIcon?.loadDrawable(this) ?: return@runCatching null
        drawable.toBitmap(48, 48)
    }.getOrNull()

    private fun trackCall(sbn: StatusBarNotification) {
        if (!prefs.getBoolean("callDetails", true)) { NotificationFeed.ongoingCall = null; return }
        val caller = CallLogic.callerFrom(sbn.notification.category, sbn.notification.extras.getCharSequence(Notification.EXTRA_TITLE),
            sbn.isOngoing, sbn.packageName, packageName)
        if (caller != null) {
            val n = sbn.notification; val e = n.extras
            val callType = e.getInt(Notification.EXTRA_CALL_TYPE, 0)
            fun intent(key: String) = runCatching { androidx.core.os.BundleCompat.getParcelable(e, key, android.app.PendingIntent::class.java) }.getOrNull()
            // A phone app without Android's call style still puts Answer and Decline on its notification as plain buttons.
            val titles = n.actions.orEmpty().map { it.title?.toString() }
            val answer = intent(Notification.EXTRA_ANSWER_INTENT) ?: CallLogic.answerIndex(titles)?.let { n.actions[it].actionIntent }
            val decline = intent(Notification.EXTRA_DECLINE_INTENT) ?: CallLogic.declineIndex(titles)?.let { n.actions[it].actionIntent }
            val hangUp = intent(Notification.EXTRA_HANG_UP_INTENT)
            val incoming = CallLogic.ringing(callType, answer != null, n.fullScreenIntent != null)
            val hangUpAt = CallActions.hangUpIndex(callType, n.actions?.size ?: 0)
            val before = NotificationFeed.ongoingCall
            val profile = profileOf(sbn)?.first
            val sameCall = before != null && before.packageName == sbn.packageName && before.userSerial == profile
            val wasRinging = sameCall && before?.incoming == true
            // The time counts from the answer: kept across the call notification's updates, and started afresh when a ringing call is picked up.
            val startedAt = when {
                incoming -> sbn.postTime
                wasRinging -> System.currentTimeMillis()
                sameCall -> before?.startedAt ?: sbn.postTime
                else -> sbn.postTime
            }
            val call = OngoingCall(caller, sbn.packageName, startedAt, n.contentIntent,
                if (incoming) null else hangUp ?: hangUpAt?.let { n.actions[it].actionIntent }, userSerial = profile,
                incoming = incoming, answer = answer, decline = decline ?: hangUp.takeIf { incoming }, fullScreen = n.fullScreenIntent)
            NotificationFeed.ongoingCall = call
            val main = Handler(android.os.Looper.getMainLooper())
            // The island's call card only where Android shows no call pop-up of its own (its pop-up for the phone app's call channel was turned
            // off); otherwise the call is the island's pill, under Android's pop-up, so the two never stack.
            if (incoming && !wasRinging && !systemPopup(sbn).first) main.post { IncomingCallSurface.ring(call) }
            if (!incoming && wasRinging) main.post { IncomingCallSurface.stopped() }
        }
    }

    private fun untrackCall(sbn: StatusBarNotification) {
        // Only a removal from the profile the call is in ends it: the same dialer in the other profile is a different call.
        if (NotificationFeed.ongoingCall?.packageName == sbn.packageName && NotificationFeed.ongoingCall?.userSerial == profileOf(sbn)?.first) {
            val wasRinging = NotificationFeed.ongoingCall?.incoming == true
            NotificationFeed.ongoingCall = null
            if (wasRinging) Handler(android.os.Looper.getMainLooper()).post { IncomingCallSurface.stopped() }
        }
    }

    private fun recount() {
        NotificationFeed.badgeDots = prefs.getBoolean("badgeDots", false)
        if (!prefs.getBoolean("badges", false)) { NotificationFeed.badges = emptyMap(); return }
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        val muted = BadgeMute.parse(prefs.getString("badgeMuted", null))
        NotificationFeed.badges = BadgeLogic.counts(active.filter { it.packageName != packageName && it.packageName !in muted }.map {
            ListedNotification(it.packageName,
                ongoing = it.notification.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) != 0,
                groupSummary = it.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
                userSerial = profileOf(it)?.first)
        })
    }

    private fun peek(sbn: StatusBarNotification) {
        if (!prefs.getBoolean("notificationPeek", false) || sbn.packageName == packageName) return
        if (!IslandLinks.allowed(sbn.packageName, IslandLinks.parse(prefs.getString("islandMuted", null)))) return
        val flags = sbn.notification.flags
        if (flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE or Notification.FLAG_GROUP_SUMMARY) != 0) return
        val now = System.currentTimeMillis()
        val peekKey = NotificationProfiles.badgeKey(sbn.packageName, profileOf(sbn)?.first)
        // Smarter drop-downs (PeekSmarts): People Only, an app quieted for never being opened, a flood, and one conversation at most every
        // few seconds. Each check reads only what the notification already says about itself (its category, style and shortcut).
        val n = sbn.notification
        val conversation = PeekSmarts.isConversation(n.category,
            n.extras.getString(Notification.EXTRA_TEMPLATE) == Notification.MessagingStyle::class.java.name, n.shortcutId)
        if (prefs.getBoolean("peekPeopleOnly", false) && !conversation) return
        if (PeekSmarts.quieted(PeekSmarts.parseCounts(prefs.getString("peekUnopened", null)), sbn.packageName)) return
        // Android is dropping this one down itself: the island leaves it to Android rather than stacking a second card on it, and notes the
        // channel so its "Pop on screen" can be turned off from Island settings (PopupGuard). An update that only alerts once doesn't count.
        val (popsUp, channel) = systemPopup(sbn)
        if (PopupGuard.handable(n.category) && channel != null)
            PopupChannels.record(this, PopupChannels.Entry(sbn.packageName, channel.id, channel.name?.toString().orEmpty(), profileOf(sbn)?.first, now), popsUp)
        if (popsUp) return
        // One peek per app every few seconds, so a chat that sends ten messages doesn't flicker the island.
        // Per profile: a work chat and the personal one are two apps as far as the person is concerned.
        if (now - (lastPeek[peekKey] ?: 0L) < PEEK_GAP_MS) return
        if (now < (quietUntil[peekKey] ?: 0L)) return
        val conversationKey = peekKey + "|" + (n.shortcutId ?: n.group ?: "")
        if (conversation && now - (lastConversation[conversationKey] ?: 0L) < PeekSmarts.CONVERSATION_GAP_MS) return
        val times = peekTimes.getOrPut(peekKey) { ArrayDeque() }.apply { addLast(now); while (size > PeekSmarts.BURST_COUNT) removeFirst() }
        if (PeekSmarts.flooding(times, now)) { quietUntil[peekKey] = now + PeekSmarts.BURST_QUIET_MS; return }
        lastConversation[conversationKey] = now
        lastPeek[peekKey] = now
        val label = appLabelOf(sbn) ?: return
        // The notification's own words are read only when the person chose a level that shows them, and then only to show them (or to
        // check them against the blocked words); nothing is kept.
        val level = PeekLevel.of(prefs.getInt("peekLevel", 0))
        val shown = if (level == PeekLevel.NAME) null else {
            val e = sbn.notification.extras
            val text = e.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: e.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            PeekContent.visible(level, e.getCharSequence(Notification.EXTRA_TITLE)?.toString(), text,
                PeekContent.parseWords(prefs.getString("peekBlocked", null)))
        }
        val seconds = PeekTimeouts.seconds(PeekTimeouts.parse(prefs.getString("peekTimeouts", null)), sbn.packageName)
        val own = appIconOf(sbn, 96)
        // The colour that washes the card comes from the app's own icon; the icon shown is Home's (its icon style, so a Hyper Glass Home
        // gets Hyper Glass icons on the island too), the app's own until Home has loaded its apps.
        val tint = AppTints.of(sbn.packageName) { own }
        val serial = profileOf(sbn)?.first
        val icon = com.jake.duolauncher.folders.HomeAppsBridge.apps.values.firstOrNull {
            it.component.packageName == sbn.packageName && (if (serial == null) !it.isWork else it.userSerial == serial)
        }?.icon ?: own
        // The notification's own buttons go on the card only where its words do: a card that is just the app's name stays just that.
        val actions = if (shown != null && prefs.getBoolean("peekActions", true)) peekActions(sbn.notification) else emptyList()
        PeekLearning.shown(this, sbn.packageName)
        NotificationFeed.onPeek?.invoke(PeekNotification(sbn.packageName, label, shown?.first, shown?.second, icon,
            sbn.notification.contentIntent, seconds, tint, actions))
    }

    /**
     * Whether Android shows its own pop-up for [sbn] (PopupGuard), and its channel. Read from the notification's ranking: its importance and
     * whether Do Not Disturb suppressed the peek. When the ranking can't be read it counts as a pop-up, so the island never stacks on one.
     */
    private fun systemPopup(sbn: StatusBarNotification): Pair<Boolean, android.app.NotificationChannel?> {
        val ranking = Ranking()
        val found = runCatching { currentRanking?.getRanking(sbn.key, ranking) == true }.getOrDefault(false)
        val popsUp = PopupGuard.systemPopsUp(if (found) ranking.importance else null, if (found) ranking.suppressedVisualEffects else null,
            PopupGuard.headsUpOn(this))
        return popsUp to (if (found) ranking.channel else null)
    }

    /** The buttons a notification offers, as card actions: a reply with free-form text first, then the others (see [PeekActionRules]). */
    private fun peekActions(n: Notification): List<PeekAction> {
        val all = n.actions.orEmpty()
        val raw = all.map { a ->
            val inputs = a.remoteInputs.orEmpty()
            val typed = inputs.any { it.allowFreeFormInput }
            // A button that asks for a choice rather than text cannot be sent from here, so it is left out.
            RawAction(a.title?.toString(), a.actionIntent != null && (inputs.isEmpty() || typed), typed, a.isContextual)
        }
        return PeekActionRules.pick(raw).map { i ->
            val a = all[i]
            PeekAction(PeekActionRules.label(a.title.toString()), a.actionIntent, a.remoteInputs.orEmpty().firstOrNull { it.allowFreeFormInput })
        }
    }

    private fun syncMedia(list: List<MediaController>? = null) {
        if (!prefs.getBoolean("mediaDetails", false)) { unwatchAll(); NotificationFeed.nowPlaying = null; return }
        val controllers = list ?: runCatching { sessions?.getActiveSessions(component) }.getOrNull().orEmpty()
        latest = controllers
        // Every session is watched, not just the one on show. It used to follow only the first one it chose, so a second player
        // that started while the first sat paused went unnoticed until the list of sessions itself changed, and the island kept
        // showing the paused one (or nothing playing) while music was audible.
        val gone = watched.keys.filter { token -> controllers.none { it.sessionToken == token } }
        gone.forEach { token -> watched.remove(token)?.let { (controller, callback) -> runCatching { controller.unregisterCallback(callback) } } }
        controllers.forEach { controller ->
            val token = controller.sessionToken ?: return@forEach
            if (token in watched) return@forEach
            val callback = object : MediaController.Callback() {
                override fun onMetadataChanged(metadata: MediaMetadata?) { handler?.post { choose() } }
                override fun onPlaybackStateChanged(state: PlaybackState?) { handler?.post { choose() } }
                override fun onSessionDestroyed() { handler?.post { syncMedia() } }
            }
            watched[token] = controller to callback
            runCatching { controller.registerCallback(callback, handler) }
        }
        choose()
    }

    /** Picks what the island shows: whatever is playing now, else the one it was already showing, else the first. */
    private fun choose() {
        val playing = latest.firstOrNull { IslandPlayback.sessionPlaying(it.playbackState?.state) }
        val keep = latest.firstOrNull { it.sessionToken == chosenToken }
        val chosen = playing ?: keep ?: latest.firstOrNull()
        chosenToken = chosen?.sessionToken
        if (chosen == null) NotificationFeed.nowPlaying = null else publish(chosen)
    }

    private fun publish(controller: MediaController) {
        val meta = controller.metadata
        NotificationFeed.nowPlaying = NowPlaying(
            title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE),
            artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
            art = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART),
            playing = IslandPlayback.sessionPlaying(controller.playbackState?.state),
            controller = controller,
            stateCode = controller.playbackState?.state,
            positionMs = controller.playbackState?.position ?: -1L,
            durationMs = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: -1L,
            positionUpdatedAtMs = controller.playbackState?.lastPositionUpdateTime ?: 0L,
            speed = controller.playbackState?.playbackSpeed ?: 1f)
    }

    private fun unwatchAll() {
        watched.values.forEach { (controller, callback) -> runCatching { controller.unregisterCallback(callback) } }
        watched.clear(); latest = emptyList(); chosenToken = null
    }

    private companion object { const val PEEK_GAP_MS = 4_000L; const val SYNC_DELAY_MS = 150L }
}
