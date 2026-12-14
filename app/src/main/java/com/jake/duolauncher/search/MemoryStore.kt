package com.jake.duolauncher.search

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One thing the assistant was asked to remember: a lasting fact about the person or the phone, in a sentence. */
internal data class Memory(val atMs: Long, val text: String)

/** The rules for what is remembered, with nothing of Android in them, so each is unit-tested. */
internal object MemoryLogic {
    const val MAX = 100
    const val MAX_LENGTH = 200
    /** How much of what is remembered goes with one question: the phone's model reads slowly, so only what bears on it. */
    const val WITH_A_QUESTION = 300

    private val word = Regex("""[\p{L}\p{N}']+""")
    /** Words that say nothing about what a memory is about. */
    private val small = setOf("the", "and", "that", "this", "with", "for", "are", "was", "has", "have", "you", "your", "about", "what", "who",
        "how", "when", "where", "which", "does", "did", "can", "will", "his", "her", "their", "its", "from", "not", "but", "any", "all", "say", "tell")
    private fun words(text: String): Set<String> = word.findAll(text.lowercase()).map { it.value }.filter { it.length > 2 && it !in small }.toSet()

    /** A memory as it is kept: one line, without the lead-in it was asked with, capped. Null when nothing is left to remember. */
    fun clean(text: String): String? = text.replace(Regex("""\s+"""), " ").trim()
        .replace(Regex("""^(?:that|this)[:,]?\s+""", RegexOption.IGNORE_CASE), "").trim().trimEnd('.')
        .take(MAX_LENGTH).trim().takeIf { it.length >= 3 }

    /** [all] with [text] remembered, newest last. The same thing said again is moved to the end, not kept twice; the oldest go past [MAX]. */
    fun add(all: List<Memory>, text: String, nowMs: Long): List<Memory> {
        val kept = clean(text) ?: return all
        return (all.filterNot { it.text.equals(kept, ignoreCase = true) } + Memory(nowMs, kept)).takeLast(MAX)
    }

    /** The memories [about] names: every telling word of it is in the memory. Nothing for words that say nothing. */
    fun matching(all: List<Memory>, about: String): List<Memory> {
        val wanted = words(about)
        if (wanted.isEmpty()) return emptyList()
        return all.filter { memory -> words(memory.text).let { has -> wanted.all { w -> has.any { it == w || it.startsWith(w) || w.startsWith(it) } } } }
    }

    /**
     * What goes with [question]: the memories that share a word with it first, then the newest, a line each, within [budget]
     * characters (about three). Keyword matching cannot know that "what shall I cook" is about being vegetarian, so a question gets
     * the newest few as well, and the model is told not to bring up what was not asked about. [onlyAbout]: only those that share
     * a word. Null when there is nothing to send.
     */
    fun forQuestion(all: List<Memory>, question: String, budget: Int = WITH_A_QUESTION, onlyAbout: Boolean = false): String? {
        if (all.isEmpty()) return null
        val asked = words(question)
        val ranked = all.withIndex().sortedWith(compareBy({ (_, m) -> -words(m.text).count { it in asked } }, { (i, _) -> -i })).map { it.value }
            // A request that will be planned and acted on gets a memory only when it shares a word with it: the planner's facts stay few.
            .filter { m -> !onlyAbout || words(m.text).any { it in asked } }
        if (ranked.isEmpty()) return null
        val lines = ArrayList<String>()
        var used = 0
        for (memory in ranked) {
            val line = "You were asked to remember: " + memory.text
            if (used + line.length > budget && lines.isNotEmpty()) break
            lines += line; used += line.length + 1
        }
        return lines.joinToString("\n")
    }

    fun encode(all: List<Memory>): String = JSONArray().apply { all.forEach { put(JSONObject().put("at", it.atMs).put("text", it.text)) } }.toString()

    fun decode(json: String): List<Memory> = runCatching {
        val array = JSONArray(json)
        (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let { o -> clean(o.optString("text"))?.let { Memory(o.optLong("at"), it) } } }.takeLast(MAX)
    }.getOrDefault(emptyList())
}

/**
 * What the assistant has been asked to remember, kept in the launcher's private storage on this phone (not in settings backups). It
 * is written only when the person asks ("remember that…") or a plan they can see and undo saves one, and they can read and delete
 * every one in settings. What bears on a question goes with it like any other fact from the phone, so with the remote model switched
 * on and allowed, those lines go to it too.
 */
internal object MemoryStore {
    private const val FILE = "assistant-memories.json"
    var items by mutableStateOf<List<Memory>>(emptyList())
        private set
    private var loaded = false

    @Synchronized fun all(context: Context): List<Memory> {
        if (!loaded) {
            items = runCatching { File(context.applicationContext.filesDir, FILE).takeIf { it.exists() }?.readText()?.let(MemoryLogic::decode) }.getOrNull().orEmpty()
            loaded = true
        }
        return items
    }

    @Synchronized private fun set(context: Context, next: List<Memory>) {
        items = next
        runCatching { File(context.applicationContext.filesDir, FILE).writeText(MemoryLogic.encode(next)) }
    }

    /** False when there was nothing in [text] to remember. */
    fun remember(context: Context, text: String): Boolean {
        val before = all(context)
        val next = MemoryLogic.add(before, text, System.currentTimeMillis())
        if (next === before) return false
        set(context, next)
        return true
    }

    /** Forgets what [about] names and says what went. */
    fun forget(context: Context, about: String): List<String> {
        val gone = MemoryLogic.matching(all(context), about)
        if (gone.isNotEmpty()) set(context, items - gone.toSet())
        return gone.map { it.text }
    }

    fun remove(context: Context, memory: Memory) = set(context, all(context) - memory)
    fun removeText(context: Context, text: String) = set(context, all(context).filterNot { it.text.equals(MemoryLogic.clean(text), ignoreCase = true) })
    fun clear(context: Context) = set(context, emptyList())
}
