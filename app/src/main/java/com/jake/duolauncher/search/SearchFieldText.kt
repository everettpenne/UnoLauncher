package com.jake.duolauncher.search

import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.unit.dp
import com.jake.duolauncher.appearance.ContinuousShape

/** The search panel's field now that a long entry wraps to a second line in place of being clipped. */
internal object SearchFieldText {
    const val MAX_LINES = 2

    /** Half the one-line field's height: a pill at one line, the same corners on a taller field. */
    val shape = ContinuousShape(CornerSize(28.dp))

    /**
     * What a change to the field means: the text to keep, and whether it was Enter. A field that can wrap would otherwise keep a line break a
     * keyboard types (a hardware Enter, or an on-screen keyboard that ignores the Search action), so one line break added to what was there is
     * Enter and is not kept, and line breaks that arrive any other way (pasted text) become spaces.
     */
    fun typed(before: String, after: String): Pair<String, Boolean> {
        if (after.none { it == '\n' || it == '\r' }) return after to false
        val flat = after.replace("\r\n", "\n").replace('\r', '\n')
        if (flat.length == before.length + 1 && flat.replaceFirst("\n", "") == before) return before to true
        return flat.replace('\n', ' ') to false
    }
}
