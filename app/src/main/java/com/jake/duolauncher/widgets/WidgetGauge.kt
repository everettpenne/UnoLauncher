package com.jake.duolauncher.widgets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jake.duolauncher.appearance.LocalGlassInk
import com.jake.duolauncher.appearance.UnoType

/**
 * A ring gauge with its figure inside, shared by the Battery and Storage widgets, and the hero figure that fits itself to the room it has.
 * The figure is set at the family's hero size ([WidgetType.HERO]) and only drawn smaller when it would not fit (a three-digit figure in the
 * ring of a small widget), so it never clips.
 */
internal object HeroFit {
    /** The smallest a fitted hero figure is set: below this it stops reading as the widget's one big number. */
    const val MIN_SP = 22f
    /** The unit beside a figure ("%", "GB", "h") is this share of the figure's size, as [WidgetTime] sets AM and PM. */
    const val UNIT_SCALE = .44f

    /** The figure's size in sp: the hero size when [widthAtHero] (its width set at [hero]) fits [available], otherwise scaled down to fit,
     *  never below [MIN_SP]. */
    fun size(widthAtHero: Float, available: Float, hero: Float = WidgetType.HERO.value): Float =
        if (widthAtHero <= 0f || widthAtHero <= available) hero else (hero * available / widthAtHero).coerceIn(MIN_SP, hero)

    /** [text] cut into runs: figures (digits and the marks inside a number) set large, everything else (units, words) set small. */
    fun runs(text: String): List<Pair<String, Boolean>> {
        val out = mutableListOf<Pair<String, Boolean>>()
        text.forEachIndexed { i, c ->
            val figure = c.isDigit() || ((c == '.' || c == ',' || c == ':') && text.getOrNull(i - 1)?.isDigit() == true && text.getOrNull(i + 1)?.isDigit() == true)
            if (out.isNotEmpty() && out.last().second == figure) out[out.lastIndex] = (out.last().first + c) to figure else out += c.toString() to figure
        }
        return out
    }

    /** True when a widget is wide enough (a 4 by 2) to set a gauge and its words side by side rather than one over the other. */
    fun sideBySide(widthDp: Float, heightDp: Float): Boolean = widthDp > heightDp * 1.5f
}

/** [text] as a hero figure: its figures at [sizeSp], its units small and soft beside them. */
internal fun heroText(text: String, sizeSp: Float, unitColor: Color, units: Boolean = true): AnnotatedString = buildAnnotatedString {
    HeroFit.runs(text).forEach { (run, figure) ->
        if (figure || !units) append(run)
        else withStyle(SpanStyle(fontSize = (sizeSp * HeroFit.UNIT_SCALE).sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp, color = unitColor)) { append(run) }
    }
}

/** A hero figure ("78%", "72 GB", "3 h 12 min") that fits [maxWidth]: hero size when there is room, smaller only when there is not. With
 *  [units] off the whole text is set large in [color] (a word such as "Yes" as the hero). */
@Composable
internal fun FittedHero(text: String, color: Color, maxWidth: Dp, modifier: Modifier = Modifier, description: String? = null, units: Boolean = true) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val soft = LocalGlassInk.current.soft()
    val hero = WidgetType.HERO.value
    val heroStyle = WidgetType.number(WidgetType.HERO)
    val sizeSp = remember(text, maxWidth, density, soft, heroStyle, units) {
        val width = measurer.measure(heroText(text, hero, soft, units), heroStyle, maxLines = 1, softWrap = false).size.width
        HeroFit.size(with(density) { width.toDp().value }, maxWidth.value)
    }
    Text(heroText(text, sizeSp, soft, units), color = color, style = WidgetType.number(sizeSp.sp), maxLines = 1, softWrap = false,
        modifier = modifier.then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier))
}

/**
 * The ring: a faint track, the [fraction] (0..1, or none while unknown) in [tint] brightening toward its leading end, with a soft glow under
 * it when [glow]. [content] is centred inside and told how wide the hole in the ring is.
 */
@Composable
internal fun RingGauge(fraction: Float?, tint: Color, modifier: Modifier = Modifier, glow: Boolean = false, stroke: Dp = 7.dp,
    content: @Composable BoxScope.(inner: Dp) -> Unit) {
    val ink = LocalGlassInk.current
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = if (maxWidth < maxHeight) maxWidth else maxHeight
        Canvas(Modifier.fillMaxSize()) {
            val s = stroke.toPx()
            val d = size.minDimension
            val inset = s * .9f
            val arcSize = Size(d - inset * 2f, d - inset * 2f)
            val topLeft = Offset((size.width - d) / 2f + inset, (size.height - d) / 2f + inset)
            drawArc(ink.soft(.20f), -90f, 360f, false, topLeft, arcSize, style = Stroke(s))
            if (fraction != null && fraction > 0f) {
                val sweep = 360f * fraction.coerceIn(0f, 1f)
                drawArc(tint.copy(alpha = if (glow) .22f else .08f), -90f, sweep, false, topLeft, arcSize, style = Stroke(s * 1.9f, cap = StrokeCap.Round))
                rotate(-90f) {
                    drawArc(Brush.sweepGradient(0f to tint.copy(alpha = .55f), (sweep / 360f).coerceAtLeast(.02f) to tint, 1f to tint.copy(alpha = .55f)),
                        0f, sweep, false, topLeft, arcSize, style = Stroke(s, cap = StrokeCap.Round))
                }
            }
        }
        // The hole: the ring's inside edge, less a little air so the figure does not touch it.
        content((side - stroke * 2.8f - 6.dp).coerceAtLeast(24.dp))
    }
}

/**
 * The body of a gauge widget under its [CardTitle]: the ring with the [figure] inside at hero size, and the [caption] under it, or beside it
 * with the [extra] lines when the widget is clearly wider than tall, so a 4 by 2 is not a small ring between two empty sides.
 */
@Composable
internal fun ColumnScope.RingGaugeBody(fraction: Float?, tint: Color, figure: String, caption: String, modifier: Modifier = Modifier,
    glow: Boolean = false, extra: List<String> = emptyList(), figureDescription: String? = null, figureTag: String? = null) {
    val ink = LocalGlassInk.current
    BoxWithConstraints(modifier.weight(1f).fillMaxWidth()) {
        val tag = if (figureTag != null) Modifier.testTag(figureTag) else Modifier
        if (HeroFit.sideBySide(maxWidth.value, maxHeight.value)) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                RingGauge(fraction, tint, Modifier.fillMaxHeight().padding(vertical = 4.dp).aspectRatio(1f, matchHeightConstraintsFirst = true), glow) { inner ->
                    FittedHero(figure, ink.primary, inner, tag, figureDescription)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(caption, color = ink.primary, style = UnoType.footnote.copy(fontWeight = FontWeight.Medium), maxLines = 2)
                    extra.forEach { Text(it, color = ink.soft(), style = WidgetType.caption, maxLines = 1) }
                }
            }
        } else {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                RingGauge(fraction, tint, Modifier.weight(1f).padding(vertical = 4.dp).aspectRatio(1f, matchHeightConstraintsFirst = true), glow) { inner ->
                    FittedHero(figure, ink.primary, inner, tag, figureDescription)
                }
                Text(caption, color = ink.soft(), style = WidgetType.caption, maxLines = 1)
            }
        }
    }
}
