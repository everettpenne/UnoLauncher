package com.jake.duolauncher.keyboard

/** How the dictation strip stands: nothing, listening, writing down what was heard, or tidying it. */
internal enum class DictationPhase { OFF, LISTENING, WRITING, TIDYING }

/** Fits dictated words to where they land. Pure, so it is tested. */
internal object DictationText {
    private const val OPENERS = "([{\"“‘/@#"
    private const val ENDERS = ".!?…"

    /** [said] as it should be put after [before] (the text before the cursor): a space in front when one is owed, and a small first
     * letter when it carries on a sentence already begun (the speech model starts everything with a capital). "I" and words written
     * in capitals keep theirs. Nothing when nothing was said.
     */
    fun fit(before: String, said: String): String {
        val text = said.trim().replace(Regex("\\s+"), " ")
        if (text.isEmpty()) return ""
        val last = before.lastOrNull()
        val space = last != null && !last.isWhitespace() && last !in OPENERS
        val tail = before.trimEnd()
        val continues = tail.isNotEmpty() && tail.last() !in ENDERS && tail.last() != '\n' && !before.endsWith("\n")
        return (if (space) " " else "") + if (continues) lowerFirst(text) else text
    }

    private fun lowerFirst(text: String): String {
        val word = text.takeWhile { !it.isWhitespace() }
        val bare = word.trim { !it.isLetterOrDigit() && it != '\'' && it != '’' }
        val keep = bare == "I" || bare.startsWith("I'") || bare.startsWith("I’") || (bare.length > 1 && bare.all { !it.isLetter() || it.isUpperCase() })
        return if (keep || !text.first().isUpperCase()) text else text.first().lowercaseChar() + text.drop(1)
    }

    /** The text before the cursor that may be sent with a dictation (to tidy it in context): none from a field that asks not to be
     * learned from, and never more than the last [MAX_BEFORE] characters. */
    fun contextFor(before: String, learnable: Boolean): String = if (learnable) before.takeLast(MAX_BEFORE) else ""

    const val MAX_BEFORE = 200
}
