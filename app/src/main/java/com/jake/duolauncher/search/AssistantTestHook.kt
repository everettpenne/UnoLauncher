package com.jake.duolauncher.search

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/**
 * A device test's way to hold a conversation with the assistant without tapping: only in test builds ("Uno Dev", or a debuggable
 * one), where MainActivity hands every intent here. A release install never reads these extras.
 *
 *     adb shell am start -n <pkg>/com.jake.duolauncher.MainActivity --ez uno_log true          keep the assistant log
 *     … --ez uno_new_chat true                                                                    the next words start a conversation
 *     … --es uno_say "set an alarm for 8"                                                         sent as the conversation's field sends
 *     … --ez uno_confirm true                                                                     yes (or false: no) to "Send?"
 *     … --ez uno_dump true                                                                        the log and the chats, written to the
 *                                                                                                 app's own external files folder
 */
internal object AssistantTestHook {
    /** A message waiting to be sent: search takes it ([taken]) once it is on screen, so one sent as search opens is not lost. */
    var pending by mutableStateOf<String?>(null)
        private set
    fun taken() { pending = null }
    /** An answer to the question a plan is waiting on ("Send?"): true for yes. Counted, so the same answer twice is two answers. */
    var confirmTick by mutableIntStateOf(0)
        private set
    var confirmYes = false
        private set
    /** Counts requests for a new conversation, so search closes the turn that is on screen. */
    var newChatTick by mutableIntStateOf(0)
        private set

    private val handled = HashMap<String, Int>()
    /** Whether [tick] of [what] has not been acted on yet; it has been once this returns true. */
    fun fresh(what: String, tick: Int): Boolean = (tick > (handled[what] ?: 0)).also { if (it) handled[what] = tick }

    /** A test is watching: the files are written again as each turn is logged, so it reads them without asking for them. */
    @Volatile private var watching = false
    fun logged(context: Context) { if (watching) dump(context) }

    /** Only a test that can use adb may drive the assistant: it leaves a file named `assistant-test` in the app's own external files
     *  folder, where no other app can write. An intent alone, which any app on the phone can send, does nothing. */
    private fun allowed(context: Context) = runCatching { java.io.File(context.getExternalFilesDir(null), "assistant-test").exists() }.getOrDefault(false)

    fun take(context: Context, intent: Intent) {
        if (!allowed(context)) { for (name in listOf("uno_log", "uno_new_chat", "uno_say", "uno_dump", "uno_confirm")) intent.removeExtra(name); return }
        if (intent.getBooleanExtra("uno_log", false)) { AssistantLog.load(context); AssistantLog.setOn(context, true); watching = true; dump(context) }
        if (intent.getBooleanExtra("uno_new_chat", false)) { ChatStore.load(context); ChatStore.startNew(); newChatTick++ }
        intent.getStringExtra("uno_say")?.takeIf { it.isNotBlank() }?.let { pending = it.trim() }
        if (intent.hasExtra("uno_confirm")) { confirmYes = intent.getBooleanExtra("uno_confirm", false); confirmTick++ }
        if (intent.getBooleanExtra("uno_dump", false)) dump(context)
        for (name in listOf("uno_log", "uno_new_chat", "uno_say", "uno_dump", "uno_confirm")) intent.removeExtra(name)
    }

    /** Written whole to a second file and moved, so a reader never sees half of one. */
    private fun dump(context: Context) {
        val dir = context.getExternalFilesDir(null) ?: return
        val log = AssistantLog.exported(context)
        ChatStore.load(context)
        val chats = ChatLog.toJson(ChatStore.chats)
        Thread {
            runCatching {
                for ((name, text) in listOf("assistant-log.jsonl" to log, "assistant-chats.json" to chats)) {
                    val tmp = File(dir, "$name.tmp"); tmp.writeText(text); tmp.renameTo(File(dir, name))
                }
            }
        }.start()
    }
}
