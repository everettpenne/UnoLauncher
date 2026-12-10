package com.jake.duolauncher.island

/**
 * Which notifications drop the island down, beyond the person's own switches: only conversations when they ask (People Only), and a chat
 * that floods is quieted for a while. An app is never switched off for the person: it used to stop dropping down once ten of its
 * drop-downs went unopened, and came back only from a list in settings, which read as notifications going missing. Each app has its own
 * switch instead (Island settings, Notifications, Apps; IslandLinks). Pure, so it is unit-tested.
 */
internal object PeekSmarts {
    /** The most an app's unopened drop-downs were counted to, when they were counted (see [quieted]). */
    const val UNOPENED_LIMIT = 10
    /** This many drop-downs from one app inside [BURST_WINDOW_MS] is a flood: the app is quiet for [BURST_QUIET_MS]. */
    const val BURST_COUNT = 4
    const val BURST_WINDOW_MS = 60_000L
    const val BURST_QUIET_MS = 120_000L
    /** One conversation drops the island down at most once in this long (a chat sending ten messages is one drop-down). */
    const val CONVERSATION_GAP_MS = 15_000L

    /** A message from a person: Android's message category, a messaging-style notification, or one tied to a conversation shortcut. */
    fun isConversation(category: String?, messagingStyle: Boolean, shortcutId: String?): Boolean =
        category == android.app.Notification.CATEGORY_MESSAGE || messagingStyle || !shortcutId.isNullOrBlank()

    /** Whether an app's drop-downs flood: [recent] are the times of its latest drop-downs (newest last). */
    fun flooding(recent: List<Long>, now: Long): Boolean = recent.count { now - it in 0..BURST_WINDOW_MS } >= BURST_COUNT

    /** The unopened counts as stored ("pkg=3,pkg2=10"), and back. */
    fun parseCounts(raw: String?): Map<String, Int> = raw.orEmpty().split(',').mapNotNull { part ->
        val i = part.lastIndexOf('='); if (i <= 0) null else part.substring(0, i).trim().takeIf { it.isNotEmpty() }?.let { k ->
            part.substring(i + 1).trim().toIntOrNull()?.let { k to it } }
    }.toMap()
    fun serializeCounts(counts: Map<String, Int>): String = counts.entries.filter { it.value > 0 }.sortedBy { it.key }.joinToString(",") { "${it.key}=${it.value}" }

    /** After a drop-down from [pkg] was shown. */
    fun shown(counts: Map<String, Int>, pkg: String): Map<String, Int> = counts + (pkg to ((counts[pkg] ?: 0) + 1).coerceAtMost(UNOPENED_LIMIT))
    /** After a notification from [pkg] was opened (from the island or the shade): it is wanted after all. */
    fun opened(counts: Map<String, Int>, pkg: String): Map<String, Int> = counts - pkg
    /** Whether [pkg] has been quieted by never being opened: never, any more. Whatever was counted before is ignored, so an app that had
     *  been quieted drops down again. The notification listener still asks, so the answer stays here. */
    @Suppress("UNUSED_PARAMETER")
    fun quieted(counts: Map<String, Int>, pkg: String): Boolean = false
}

/** Where the unopened counts lived (the extras preferences, "peekUnopened"). Nothing is counted now: the listener and the island still
 *  report a drop-down shown or opened, and the first report clears what an earlier version stored. */
internal object PeekLearning {
    private const val KEY = "peekUnopened"
    private fun clear(context: android.content.Context) {
        val p = context.getSharedPreferences("extras", android.content.Context.MODE_PRIVATE)
        if (p.contains(KEY)) p.edit().remove(KEY).apply()
    }
    @Suppress("UNUSED_PARAMETER")
    fun shown(context: android.content.Context, pkg: String) = clear(context)
    @Suppress("UNUSED_PARAMETER")
    fun opened(context: android.content.Context, pkg: String) = clear(context)
}
