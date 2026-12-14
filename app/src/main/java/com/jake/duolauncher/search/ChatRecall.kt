package com.jake.duolauncher.search

/**
 * Questions about the conversation itself, answered from the conversation as it is kept: "recite our conversation", "what did I just
 * ask?", "what did you just do?", "what have you set for me so far?".
 *
 * The small model on the phone was sent the conversation and still answered these from whatever else it had been given ("what did you
 * just do?" got the saved memories). What was said and done is already written down, so the launcher reads it out: the same every
 * time, with no model asked. Only a sentence that is wholly one of these shapes is answered here; anything else is the model's, as
 * before. Pure, so it is unit-tested.
 */
internal object ChatRecall {
    /** How many exchanges are read back at most, newest kept. */
    const val MAX_TURNS = 12
    private const val LINE = 220

    private fun r(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)
    private const val HERE = """(?: so far| in this (?:conversation|chat)| today| just now)?"""
    private val whole = r("""^(?:recite|repeat|show(?: me)?|read(?: me)?(?: back)?|summari[sz]e|recap|go over|tell me) (?:our|this|the)(?: whole| entire| previous| last)? (?:conversation|chat)$HERE(?: (?:back )?to me)?$|^what (?:have|did) we (?:talked?|said|discuss(?:ed)?)(?: about)?$HERE$|^recap$""")
    private val lastSaid = r("""^what did i (?:just |last )?(?:say|ask|ask you|tell you|type)(?: you)?(?: last| just now| a moment ago)?$|^what was (?:my|the) last (?:question|message|request|thing i (?:asked|said))(?: (?:to )?you)?$""")
    private val firstSaid = r("""^what (?:was|is) the first thing i (?:asked|said|told)(?: (?:to )?you)?$HERE$|^what did i (?:ask|say|tell)(?: you)? first$HERE$""")
    private val lastDid = r("""^what did you (?:just |last )?do(?: just now| last| a moment ago)?$|^what was the last thing you did$|^what did you just (?:set|change|open|start)$""")
    private val allDid = r("""^what (?:have you done|did you do|all have you done)(?: for me)?$HERE$|^what (?:have you|did you) (?:set|done|changed)(?: up)?(?: for me)?$HERE$|^what (?:alarms?|timers?|reminders?|things)(?:(?:,| and|, and) (?:alarms?|timers?|reminders?))* (?:have you|did you) (?:set|made|done)(?: up)?(?: for me)?$HERE$""")
    private val askedFor = r("""^what did i (?:just )?ask you to (?:remind me (?:about|of)|do|set|remember|open|start)(?: last| just now)?$""")

    private fun plain(query: String): String =
        query.trim().trimEnd('?', '.', '!').replace(Regex("""^(?:(?:please|pls|hey|ok|okay|so|and|now|uno|qwen)[\s,]+)+""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""^(?:can|could|would|will) you (?:please )?(?:tell me |remind me )?""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""[\s,]+(?:please|pls)$""", RegexOption.IGNORE_CASE), "").replace(Regex("""\s+"""), " ").trim()

    private fun line(text: String) = text.replace('\n', ' ').replace(Regex("""\s+"""), " ").trim().let { if (it.length > LINE) it.take(LINE - 1).trimEnd() + "…" else it }
    /** What the person typed for a turn: a changed task keeps everything said for it, and its last line is the newest words. */
    private fun said(turn: ChatTurn) = line(turn.said.lineSequence().last().removePrefix("Answer: "))

    /** Whether [query] is one of these questions at all, so the caller can tell before it reads the conversation. */
    fun asks(query: String): Boolean = plain(query).let { q -> listOf(whole, lastSaid, firstSaid, lastDid, allDid, askedFor).any { it.matches(q) } }

    /**
     * The answer to [query] from [turns] (the conversation so far, oldest first, without this question), or null when it is not a
     * question about the conversation or there is nothing in it to read.
     */
    fun answer(query: String, turns: List<ChatTurn>): String? {
        val q = plain(query)
        if (turns.isEmpty()) return if (asks(query)) "This is the start of our conversation: nothing has been said or done in it yet." else null
        val done = turns.filter { it.kind == ChatTurn.Kind.DONE }
        return when {
            whole.matches(q) -> {
                val shown = turns.takeLast(MAX_TURNS)
                (if (shown.size < turns.size) "The last ${shown.size} exchanges of this conversation:\n" else "This conversation so far:\n") +
                    shown.joinToString("\n") { "You: ${said(it)}\nMe: ${line(it.reply)}" }
            }
            lastSaid.matches(q) -> turns.last().let { "You said “${said(it)}”, and I replied: ${line(it.reply)}" }
            firstSaid.matches(q) -> "The first thing you said in this conversation was “${said(turns.first())}”."
            lastDid.matches(q) -> done.lastOrNull()?.let { "For “${said(it)}”: ${line(it.reply)}" }
                ?: "I haven't done anything on the phone in this conversation yet."
            askedFor.matches(q) -> done.lastOrNull()?.let { "You asked “${said(it)}”. ${line(it.reply)}" }
                ?: "You haven't asked me to do anything in this conversation yet."
            allDid.matches(q) -> if (done.isEmpty()) "I haven't done anything on the phone in this conversation yet."
                else "In this conversation:\n" + done.takeLast(MAX_TURNS).joinToString("\n") { "• ${line(it.reply)}" }
            else -> null
        }
    }
}
