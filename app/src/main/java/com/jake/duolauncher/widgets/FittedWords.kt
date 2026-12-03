package com.jake.duolauncher.widgets

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** How a few words were fitted to a box: the lines and the size that fills it. */
internal data class FittedLines(val lines: List<String>, val size: TextUnit)

/**
 * [text] set as big as it fits in this box, broken into at most [maxLines] lines of even length ([BalancedLines]), as a word clock or a
 * sticker sets its words. Every line count is tried and the one that lets the words be largest wins, so "half past two" may be one line
 * on a wide widget and three on a square one. The words are measured once per text, box and style (each word on its own, so even a long
 * note measures quickly) and never while the face is still.
 *
 * [content] draws the lines at the size found (the default is one centred Text); words that would be smaller than [minSize] even on
 * [maxLines] lines are drawn at [minSize] and end in an ellipsis.
 */
@Composable
internal fun FittedWords(text: String, style: TextStyle, modifier: Modifier = Modifier, maxLines: Int = 3, maxSize: TextUnit = 160.sp,
    minSize: TextUnit = 14.sp, lineSpacing: Float = 1.04f, align: TextAlign = TextAlign.Center,
    content: (@Composable (FittedLines, TextStyle) -> Unit)? = null) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        val fitted = remember(text, style, w, h, maxLines, density, maxSize, minSize, lineSpacing) {
            val words = BalancedLines.words(text)
            if (words.isEmpty() || w <= 0f || h <= 0f) return@remember FittedLines(emptyList(), minSize)
            // Measured at a reference size, then scaled: type scales linearly, so one measurement serves every candidate size.
            val ref = 100.sp
            val refStyle = style.copy(fontSize = ref, lineHeight = ref * lineSpacing)
            val wordWidth = words.associateWith { measurer.measure(it, refStyle, maxLines = 1, softWrap = false).size.width.toFloat() }
            val space = measurer.measure("a a", refStyle, maxLines = 1, softWrap = false).size.width -
                measurer.measure("aa", refStyle, maxLines = 1, softWrap = false).size.width
            val refPx = with(density) { ref.toPx() }
            fun width(line: String) = line.split(' ').sumOf { (wordWidth[it] ?: 0f).toDouble() }.toFloat() + space * line.count { it == ' ' }
            var best = FittedLines(listOf(words.joinToString(" ")), minSize)
            var bestPx = 0f
            for (n in 1..maxLines.coerceAtMost(words.size)) {
                val lines = BalancedLines.balance(words, n, ::width)
                val widest = lines.maxOf(::width).coerceAtLeast(1f)
                // A little room either side, so a heavy face's overhang and a swollen figure are not cut at the edge.
                val byWidth = refPx * (w * .94f) / widest
                val byHeight = h / (lines.size * lineSpacing)
                val px = minOf(byWidth, byHeight)
                if (px > bestPx * 1.02f) { bestPx = px; best = FittedLines(lines, with(density) { px.toSp() }) }
            }
            val sp = best.size.value.coerceIn(minSize.value, maxSize.value).sp
            best.copy(size = sp)
        }
        val drawn = style.copy(fontSize = fitted.size, lineHeight = fitted.size * lineSpacing)
        if (content != null) content(fitted, drawn)
        else Text(fitted.lines.joinToString("\n"), style = drawn, textAlign = align, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
            softWrap = true)
    }
}
