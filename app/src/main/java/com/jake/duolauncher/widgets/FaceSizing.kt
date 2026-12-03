package com.jake.duolauncher.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * The size at which [template] set in [style] fits [width] by [height], for figures that must keep one size as the time changes: each
 * digit is measured as the face's widest, so "11:11" and "20:08" are fitted alike and a clock never grows or shrinks on the minute.
 * [style]'s own size is only the reference it is measured at; the result is at least [min]. Measured once per style and box.
 */
@Composable
internal fun fittedFigureSize(template: String, style: TextStyle, width: Dp, height: Dp, min: TextUnit = 12.sp, max: TextUnit = 400.sp): TextUnit {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(template, style, width, height, density, min, max) {
        val ref = style.fontSize
        val widest = (0..9).maxBy { measurer.measure(it.toString(), style, maxLines = 1, softWrap = false).size.width }.toString()[0]
        val text = template.map { if (it.isDigit()) widest else it }.joinToString("")
        val measured = measurer.measure(text, style, maxLines = 1, softWrap = false).size.width.toFloat().coerceAtLeast(1f)
        with(density) {
            val byWidth = ref.value * width.toPx() / measured
            val byHeight = height.toSp().value
            minOf(byWidth, byHeight).coerceIn(min.value, max.value).sp
        }
    }
}
