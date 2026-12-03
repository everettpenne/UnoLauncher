package com.jake.duolauncher.widgets

import com.jake.duolauncher.*
import com.jake.duolauncher.appearance.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The lock screen's look: a typeface and a colour, as iOS's lock screen editor offers. Pure, so the choices and the wording are tested. */
internal object LockClock {
    enum class Style(val label: String) { CLASSIC("Classic"), HEAVY("Heavy"), THIN("Thin"), SERIF("Serif"), MONO("Mono"),
        /** The playful ones, in the manner of a Pixel's lock screen clocks: a puffy face, Uno's pixel face, and the hour stacked over the
         *  minutes in two tones. Their figures are drawn one by one, and hop when touched and when the minute changes. */
        BUBBLE("Bubble"), PIXEL("Pixel"), STACKED("Stacked") }
    enum class Tint(val label: String) { WHITE("White"), ACCENT("Accent") }

    fun style(raw: String): Style = Style.entries.firstOrNull { it.name == raw } ?: Style.CLASSIC
    fun tint(raw: String): Tint = Tint.entries.firstOrNull { it.name == raw } ?: Tint.WHITE

    /** "9:41" (no leading zero, no AM/PM, as on iOS's lock screen) or "21:41". */
    fun time(at: LocalDateTime, is24Hour: Boolean): String =
        at.format(DateTimeFormatter.ofPattern(if (is24Hour) "H:mm" else "h:mm", Locale.getDefault()))

    /** "Saturday 24 October", in the phone's language and order. */
    fun date(at: LocalDateTime): String = at.format(DateTimeFormatter.ofPattern(
        android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM"), Locale.getDefault()))

    fun weight(style: Style): FontWeight = when (style) {
        Style.HEAVY -> FontWeight.Black
        Style.THIN -> FontWeight.Thin
        Style.SERIF, Style.MONO -> FontWeight.Medium
        Style.CLASSIC -> FontWeight.SemiBold
        Style.BUBBLE, Style.PIXEL, Style.STACKED -> FontWeight.Normal
    }

    fun family(style: Style): FontFamily? = when (style) {
        Style.SERIF -> FontFamily.Serif
        Style.MONO -> FontFamily.Monospace
        Style.BUBBLE, Style.STACKED -> BubbleFamily
        Style.PIXEL -> PixelFamily
        else -> null
    }
    private val BubbleFamily by lazy { FontFamily(androidx.compose.ui.text.font.Font(com.jake.duolauncher.R.font.bagel_fat_one, FontWeight.Normal)) }
    private val PixelFamily by lazy { FontFamily(androidx.compose.ui.text.font.Font(com.jake.duolauncher.R.font.uno_pixel, FontWeight.Normal)) }

    /** Whether a style's figures are drawn one by one, so each can hop. */
    fun playful(style: Style): Boolean = style == Style.BUBBLE || style == Style.PIXEL || style == Style.STACKED

    /** The time as Stacked sets it: the hour over the minutes, each two figures ("9:41" is 09 over 41), so the block is always square. */
    fun stacked(time: String): Pair<String, String> {
        val hour = time.substringBefore(':').filter(Char::isDigit).takeLast(2).padStart(2, '0')
        val minute = time.substringAfter(':', "").filter(Char::isDigit).take(2).padStart(2, '0')
        return hour to minute
    }

    /** Stacked's two tones fall as a checkerboard: the figure at ([row], [column]) takes the second tone when the two add to an odd number. */
    fun secondTone(row: Int, column: Int): Boolean = (row + column) % 2 == 1

    /** How far a figure is turned at rest, in degrees: a small lean that alternates, so the figures look set by hand. */
    fun lean(index: Int): Float = if (index % 2 == 0) -3f else 3.5f
}

/**
 * The Lock Screen clock widget: today's date over a large time, straight on the wallpaper with no card, as iOS's lock screen draws it.
 * A tap opens its editor (typeface and colour). It is a widget, not a fixed header, so it is placed, moved, sized and removed like any
 * other, and the Home grid's layout (and every icon's drop position) is unchanged. Registered in [UnoWidgets].
 */
@Composable
internal fun LockClockFace(slot: Int, onOptions: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // Redrawn on the minute, as the analog clock is; there are no seconds to show.
    val now by produceState(LocalDateTime.now()) {
        while (true) { value = LocalDateTime.now(); kotlinx.coroutines.delay(AnalogClock.msToNextMinute(value.toLocalTime()) + 20L) }
    }
    val is24 = remember { android.text.format.DateFormat.is24HourFormat(context) }
    val style = LockClock.style(WidgetData.get(slot, "style"))
    val tint = LockClock.tint(WidgetData.get(slot, "tint"))
    var editing by remember { mutableStateOf(false) }
    val time = LockClock.time(now, is24)
    val date = LockClock.date(now)
    // A touch (and each new minute, through the time itself) makes a playful style's figures hop; the tap still opens the editor.
    var touches by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize()
        .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false); touches++ } }
        .clickable { editing = true }.testTag("uno-lock-clock-$slot")
        .semantics(mergeDescendants = true) { contentDescription = "$date, $time" }, contentAlignment = Alignment.Center) {
        LockClockText(time, date, style, tint, Modifier.fillMaxSize(), touches)
    }
    if (editing) {
        var draftStyle by remember { mutableStateOf(style) }
        var draftTint by remember { mutableStateOf(tint) }
        GlassDialog(onDismissRequest = { editing = false }, title = "Lock Screen Clock", actions = {
            GlassButton("Cancel", { editing = false })
            GlassButton("Done", {
                WidgetData.set(slot, "style", draftStyle.name)
                WidgetData.set(slot, "tint", draftTint.name)
                editing = false
            }, prominent = true, tag = "lock-clock-save")
        }) {
            // The preview sits on a dark stand-in for the wallpaper, so white is seen as it will be.
            Box(Modifier.fillMaxWidth().height(120.dp).background(Color(0xFF1C1C1E), Corner.medium), contentAlignment = Alignment.Center) {
                LockClockText(time, date, draftStyle, draftTint, Modifier.fillMaxSize().padding(8.dp), draftStyle.ordinal)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LockClock.Style.entries.forEach { s ->
                    GlassChip(draftStyle == s, { draftStyle = s }, { Text(s.label, fontWeight = LockClock.weight(s), fontFamily = LockClock.family(s)) },
                        Modifier.testTag("lock-clock-style-${s.name.lowercase()}"))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LockClock.Tint.entries.forEach { t ->
                    GlassChip(draftTint == t, { draftTint = t }, { Text(t.label) }, Modifier.testTag("lock-clock-tint-${t.name.lowercase()}"))
                }
            }
        }
    }
}

/** The date and the time, the time as large as the space allows. */
@Composable
private fun LockClockText(time: String, date: String, style: LockClock.Style, tint: LockClock.Tint, modifier: Modifier, pulse: Int = 0) {
    val colour = if (tint == LockClock.Tint.ACCENT) SettingsAccent else Color.White
    val shadow = Shadow(Color.Black.copy(alpha = .28f), Offset(0f, 2f), 10f)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        // As big as fits: about three-fifths of the height, and narrow enough for "12:59" across the width.
        val timeSize = with(density) { minOf(maxHeight * .58f, maxWidth * (if (style == LockClock.Style.MONO) .27f else .33f)).toSp() }
        val dateSize = with(density) { (maxHeight * .13f).coerceIn(12.dp, 20.dp).toSp() }
        if (LockClock.playful(style)) {
            // The second tone: a pale blue beside white, or the accent washed toward white beside the accent.
            val second = if (tint == LockClock.Tint.ACCENT) androidx.compose.ui.graphics.lerp(colour, Color.White, .55f) else Color(0xFFBBD6FF)
            val family = LockClock.family(style)
            if (style == LockClock.Style.STACKED) {
                val (hour, minute) = LockClock.stacked(time)
                // Two rows of two figures, each row a little shorter than its figures are tall so the rows nest; the date goes beneath only
                // where there is height for it (a widget two cells tall is all clock).
                val withDate = maxHeight >= 200.dp
                // A row is two figures, about one and a quarter of the size across: half the width each way leaves a margin beside them. The
                // width's share was a third, the rule for "12:59" on one line, which left the stacked clock small on a square widget.
                val size = with(density) { minOf(maxHeight * (if (withDate) .44f else .6f), maxWidth * .5f).toSp() }
                val rowHeight = with(density) { size.toDp() * .80f }
                // The face's figures sit low in their line, so the block is lifted by that much to sit in the middle of the widget.
                Column(Modifier.offset(y = with(density) { -size.toDp() * .11f }), horizontalAlignment = Alignment.CenterHorizontally) {
                    listOf(hour, minute).forEachIndexed { row, pair ->
                        Row(Modifier.requiredHeight(rowHeight), horizontalArrangement = Arrangement.spacedBy((-2).dp), verticalAlignment = Alignment.CenterVertically) {
                            pair.forEachIndexed { column, figure ->
                                HoppingFigure(figure, row * 2 + column, pulse, time, TextStyle(fontSize = size, lineHeight = size, fontFamily = family, shadow = shadow,
                                    color = if (LockClock.secondTone(row, column)) second else colour), lean = true,
                                    modifier = Modifier.wrapContentHeight(Alignment.CenterVertically, unbounded = true))
                            }
                        }
                    }
                    if (withDate) Text(date, color = Color.White.copy(alpha = .92f), maxLines = 1, textAlign = TextAlign.Center,
                        style = TextStyle(fontSize = (dateSize.value * .9f).coerceAtLeast(11f).sp, fontWeight = FontWeight.SemiBold, shadow = shadow))
                }
            } else {
                val wide = if (style == LockClock.Style.PIXEL) .26f else .33f
                val size = with(density) { minOf(maxHeight * .56f, maxWidth * wide).toSp() }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(date, color = Color.White.copy(alpha = .92f), maxLines = 1, textAlign = TextAlign.Center,
                        style = TextStyle(fontSize = dateSize, fontWeight = FontWeight.SemiBold, shadow = shadow))
                    Row {
                        time.forEachIndexed { index, figure ->
                            HoppingFigure(figure, index, pulse, time, TextStyle(fontSize = size, lineHeight = size, fontFamily = family, shadow = shadow, color = colour), lean = false)
                        }
                    }
                }
            }
            return@BoxWithConstraints
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(date, color = Color.White.copy(alpha = .92f), maxLines = 1, textAlign = TextAlign.Center,
                style = TextStyle(fontSize = dateSize, fontWeight = FontWeight.SemiBold, shadow = shadow))
            Text(time, color = colour, maxLines = 1, textAlign = TextAlign.Center,
                style = TextStyle(fontSize = timeSize, lineHeight = timeSize, fontWeight = LockClock.weight(style),
                    fontFamily = LockClock.family(style), shadow = shadow, letterSpacing = if (style == LockClock.Style.THIN) 0.sp else (-1).sp))
        }
    }
}

/**
 * One figure of a playful clock. When [pulse] changes (a touch) or [time] does (a new minute) it hops: up, a little bigger and turned a
 * few degrees, then settles on a loose spring, each figure a moment after the one before so the hop runs along the time. With [lean] it
 * also rests at a small tilt ([LockClock.lean]).
 */
@Composable
private fun HoppingFigure(figure: Char, index: Int, pulse: Int, time: String, style: TextStyle, lean: Boolean, modifier: Modifier = Modifier) {
    val hop = remember { androidx.compose.animation.core.Animatable(0f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(pulse, time) {
        if (first) { first = false; return@LaunchedEffect }       // not when it first appears
        kotlinx.coroutines.delay(index * 55L)
        hop.snapTo(1f)
        hop.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = .32f, stiffness = 240f))
    }
    val rest = if (lean) LockClock.lean(index) else 0f
    Text(figure.toString(), maxLines = 1, style = style, modifier = modifier.graphicsLayer {
        val v = hop.value
        translationY = -size.height * .14f * v
        scaleX = 1f + .10f * v; scaleY = 1f + .10f * v
        rotationZ = rest + (if (index % 2 == 0) 7f else -7f) * v
    })
}
