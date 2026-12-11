package com.jake.duolauncher.island

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import androidx.compose.runtime.snapshotFlow
import com.jake.duolauncher.NotificationFeed
import com.jake.duolauncher.SystemShadeAccessibilityService
import com.jake.duolauncher.UnoNotificationListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** A media player as the status readout reports it: which app and what it gives, never the track's name. */
internal data class PlayerSeen(val packageName: String, val playing: Boolean, val hasTitle: Boolean, val hasArt: Boolean)

/**
 * Everything the status readout (Island settings > Status) shows, read at one moment. It exists because a fault on a phone that cannot be
 * plugged in has to be read off the phone by its owner: each value is one link between what Android reports and what the island draws, so
 * the broken link can be named. Plain values only; nothing here is stored.
 */
internal data class IslandStatusSnapshot(
    val version: String,
    val accessGranted: Boolean,
    val listenerConnected: Boolean,
    val mediaDetails: Boolean,
    /** The players Android reports to Uno's listener, asked for afresh; null when it would not say ([sessionsError] has why). */
    val sessions: List<PlayerSeen>?,
    val sessionsError: String?,
    /** What the island is following, as the listener published it. */
    val following: PlayerSeen?,
    val islandOn: Boolean,
    val overOtherApps: Boolean,
    val homeOverlay: Boolean,
    val serviceEnabled: Boolean,
    val serviceConnected: Boolean,
    val overlayDrawn: Boolean,
    /** Another Uno (the test build beside the released one) whose accessibility service is on too, or null. */
    val otherUno: String?,
    val activities: Int,
    val activitiesShown: Int,
    val call: Boolean,
    val stepAside: Boolean,
    val sideways: Boolean,
    /** The app playing is unchecked under Island > Notifications > Apps. */
    val playerUnchecked: Boolean,
)

internal object IslandStatus {
    /** Which of [enabled] (Android's colon-separated list of accessibility services that are on) belong to [own], and to another Uno. */
    fun services(enabled: String?, own: String): Pair<Boolean, String?> {
        val packages = enabled.orEmpty().split(':').mapNotNull { it.substringBefore('/', "").trim().ifEmpty { null } }
        return (own in packages) to packages.firstOrNull { it != own && it.startsWith(BASE_PACKAGE) }
    }

    /** What is wrong, in the order to deal with it; one line saying so when nothing is. */
    fun findings(s: IslandStatusSnapshot): List<String> = buildList {
        if (!s.islandOn) add("The island is turned off.")
        if (!s.accessGranted) add("Notification access is off, so the island sees no players, notifications or live activities.")
        else if (!s.listenerConnected) add("Notification access is on but Android has not connected Uno's listener, so the island sees nothing. Turning notification access off and on again reconnects it.")
        if (!s.mediaDetails) add("Media Details is off. The island then shows only \"Playing\": no artwork or title, its buttons can only send media keys, and tapping it cannot open the player.")
        else if (s.accessGranted && s.listenerConnected) {
            if (s.sessions == null) add("Android would not list the players (${s.sessionsError ?: "no reason given"}).")
            else if (s.sessions.isEmpty()) add("Android reports no media player right now. Start the music, then look here again.")
            else if (s.following == null) add("Android reports a player but the island is not following one.")
            else if (s.sessions.none { it.packageName == s.following.packageName }) add("The island is following a player Android no longer lists.")
            else if (s.sessions.any { it.playing } && !s.following.playing) add("Something is playing but the island is following a player that is not.")
            else if (!s.following.hasArt) add("The player gives no artwork, so the island has none to show.")
        }
        if (s.playerUnchecked) add("The app that is playing is unchecked under Island > Notifications > Apps.")
        if (s.otherUno != null) add("Another Uno (${s.otherUno}) also has its accessibility service on. Its island is drawn over this one's and takes its taps.")
        if (!s.overOtherApps) add("Over Other Apps is off, so the island shows on Home only: not over the player, the map or any other app.")
        if (!s.serviceEnabled) add("Uno's accessibility service is off in Android's settings. The island is then drawn under Android's status bar, and in the iPhone layout the bar takes its taps.")
        else if (!s.serviceConnected || !s.overlayDrawn) add("Uno's accessibility service is on in Android's settings but is not drawing the island. Turning the service off and on again restarts it.")
        if (s.sideways) add("The phone is sideways: only the leading activity shows, with no capsules beside it.")
        if (s.activitiesShown < s.activities) add("An activity has stepped aside because its own app is in front (Step Aside in Its App).")
        if (isEmpty()) add("Nothing looks wrong from here.")
    }

    fun rows(s: IslandStatusSnapshot): List<Pair<String, String>> = listOf(
        "Version" to s.version,
        "Notification access" to yesNo(s.accessGranted),
        "Listener connected" to yesNo(s.listenerConnected),
        "Media Details" to onOff(s.mediaDetails),
        "Players Android reports" to (s.sessions?.let { list -> if (list.isEmpty()) "None" else list.joinToString("\n") { player(it) } } ?: "Refused"),
        "Island is following" to (s.following?.let { player(it) } ?: "Nothing"),
        "Island" to onOff(s.islandOn),
        "Over Other Apps" to onOff(s.overOtherApps),
        "Drawn above status bar on Home" to onOff(s.homeOverlay),
        "Accessibility service" to (if (!s.serviceEnabled) "Off" else if (s.serviceConnected) "On, running" else "On, not running"),
        "Island drawn by the service" to yesNo(s.overlayDrawn),
        "Another Uno's service" to (s.otherUno ?: "None"),
        "Live activities" to "${s.activities}, ${s.activitiesShown} shown",
        "Call" to yesNo(s.call),
        "Step Aside in Its App" to onOff(s.stepAside),
        "Phone sideways" to yesNo(s.sideways),
    )

    /** The whole readout as text for the clipboard: findings, values, then what changed lately. */
    fun text(s: IslandStatusSnapshot, history: List<String>): String = buildString {
        appendLine("Uno island status")
        findings(s).forEach { appendLine("! $it") }
        rows(s).forEach { (name, value) -> appendLine("$name: ${value.replace("\n", "; ")}") }
        appendLine("Recent changes (newest first):")
        if (history.isEmpty()) appendLine("none") else history.forEach { appendLine(it) }
    }.trimEnd()

    private fun player(p: PlayerSeen) = "${p.packageName} (${if (p.playing) "playing" else "not playing"}, ${if (p.hasTitle) "title" else "no title"}, ${if (p.hasArt) "art" else "no art"})"
    private fun yesNo(value: Boolean) = if (value) "Yes" else "No"
    private fun onOff(value: Boolean) = if (value) "On" else "Off"

    /** Reads the snapshot. Asks Android for its players, a binder call, so not while drawing: call it from an effect. */
    fun read(context: Context): IslandStatusSnapshot {
        val extras = context.getSharedPreferences("extras", Context.MODE_PRIVATE)
        val component = ComponentName(context, UnoNotificationListener::class.java)
        val granted = runCatching {
            android.provider.Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
                .split(':').any { ComponentName.unflattenFromString(it) == component }
        }.getOrDefault(false)
        val asked = runCatching {
            context.getSystemService(MediaSessionManager::class.java).getActiveSessions(component).map { c ->
                val meta = c.metadata
                PlayerSeen(c.packageName, IslandPlayback.sessionPlaying(c.playbackState?.state),
                    !meta?.getString(MediaMetadata.METADATA_KEY_TITLE).isNullOrEmpty(),
                    (meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)) != null)
            }
        }
        val now = NotificationFeed.nowPlaying
        val following = now?.let { PlayerSeen(runCatching { it.controller.packageName }.getOrDefault("?"), it.playing, !it.title.isNullOrEmpty(), it.art != null) }
        val (serviceEnabled, otherUno) = services(runCatching {
            android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        }.getOrNull(), context.packageName)
        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).let { "${it.versionName} (${it.longVersionCode})" } }.getOrDefault("?")
        val muted = IslandLinks.parse(extras.getString("islandMuted", null))
        val playingPackage = following?.packageName ?: asked.getOrNull()?.firstOrNull { it.playing }?.packageName
        return IslandStatusSnapshot(
            version = version,
            accessGranted = granted,
            listenerConnected = NotificationFeed.connected,
            mediaDetails = extras.getBoolean("mediaDetails", false),
            sessions = asked.getOrNull(),
            sessionsError = asked.exceptionOrNull()?.javaClass?.simpleName,
            following = following,
            islandOn = context.getSharedPreferences("appearance", Context.MODE_PRIVATE).getBoolean("island", true),
            overOtherApps = extras.getBoolean("islandEverywhere", false),
            homeOverlay = extras.getBoolean("homeIslandOverlay", false),
            serviceEnabled = serviceEnabled,
            serviceConnected = SystemShadeAccessibilityService.isConnected(),
            overlayDrawn = drawn(),
            otherUno = otherUno,
            activities = NotificationFeed.liveUpdates.size,
            activitiesShown = IslandRuntime.shownUpdates.size,
            call = NotificationFeed.ongoingCall != null,
            stepAside = extras.getBoolean(IslandOwnApp.PREF, true),
            sideways = IslandRuntime.cameraOnSide,
            playerUnchecked = playingPackage != null && playingPackage in muted,
        )
    }

    /** The accessibility service has its island window up, asked of the service itself. (IslandRuntime.overlayActive is not used: turning
     *  Over Other Apps off marks it false while the service goes on drawing the Home island.) The window stays up while the island steps
     *  aside for a settings sheet or search, so a reading taken on the settings page still says whether the service is drawing. */
    fun drawn(): Boolean = SystemShadeAccessibilityService.drawsIsland()

    private const val BASE_PACKAGE = "com.jake.duolauncher"
}

/**
 * The island's last few changes of state, each with the time, so the readout can show what happened while another app was in front (the
 * settings page itself brings Home to the front, which hides exactly that). In memory only, gone when the process ends. It records counts
 * and yes/no, never which app was in front or what was playing.
 */
internal object IslandStatusLog {
    private const val KEEP = 40
    private val lines = ArrayDeque<String>()
    private var started = false

    /** One state of the island as a line; two states that read the same are one entry. */
    fun line(listener: Boolean, media: String, activities: Int, shown: Int, call: Boolean, drawn: Boolean, homeInFront: Boolean, sideways: Boolean): String =
        listOfNotNull(
            if (listener) null else "listener off",
            "media $media",
            if (activities == shown) "activities $activities" else "activities $activities ($shown shown, stepped aside)",
            if (call) "call" else null,
            if (drawn) null else "island not drawn by service",
            if (homeInFront) "Home in front" else "app in front",
            if (sideways) "sideways" else null,
        ).joinToString(", ")

    fun media(following: Boolean, playing: Boolean, art: Boolean): String =
        if (!following) "none" else (if (playing) "playing" else "paused") + (if (art) "" else ", no art")

    @Synchronized fun add(atMs: Long, line: String) {
        lines.addFirst(java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date(atMs)) + "  " + line)
        while (lines.size > KEEP) lines.removeLast()
    }

    @Synchronized fun recent(): List<String> = lines.toList()

    /** Starts the record for the life of the process. Reads only state the island already keeps. */
    fun start() {
        if (started) return
        started = true
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            snapshotFlow {
                val now = NotificationFeed.nowPlaying
                line(NotificationFeed.connected, media(now != null, now?.playing == true, now?.art != null), NotificationFeed.liveUpdates.size,
                    IslandRuntime.shownUpdates.size, NotificationFeed.ongoingCall != null, IslandStatus.drawn(), IslandRuntime.launcherInFront,
                    IslandRuntime.cameraOnSide)
            }.distinctUntilChanged().collect { add(System.currentTimeMillis(), it) }
        }
    }
}
