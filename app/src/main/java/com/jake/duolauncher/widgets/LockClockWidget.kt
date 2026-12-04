package com.jake.duolauncher.widgets

import com.jake.duolauncher.*
import com.jake.duolauncher.R
import com.jake.duolauncher.appearance.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The Big Type clock's look: a layout, a typeface and a colour, as iOS's lock screen editor offers. Pure, so the choices and the wording
 *  are tested. */
internal object LockClock {
    /** The typefaces it had before personas, still read so a widget set up then looks as it did. The persona's typeface, when it has one,
     *  takes their place (see [LockClockFace]). */
    enum class Style { CLASSIC, HEAVY, THIN, SERIF, MONO,
        /** The playful ones, in the manner of a Pixel's lock screen clocks: a puffy face, Uno's pixel face, and the hour stacked over the
         *  minutes in two tones. Their figures are drawn one by one, and hop when touched and when the minute changes. */
        BUBBLE, PIXEL, STACKED }
    enum class Tint { WHITE, ACCENT }

    /** How the time is set: the date over one line of time, two figures over two, in words, or on two flip cards. Saved as [key]. */
    enum class Layout(val key: String) { LINE("line"), STACKED("stacked"), WORDS("words"), FLIP("flip") }

    fun style(raw: String): Style = Style.entries.firstOrNull { it.name == raw } ?: Style.CLASSIC
    fun tint(raw: String): Tint = Tint.entries.firstOrNull { it.name == raw } ?: Tint.WHITE

    /**
     * The tint the clock is drawn in: Accent when that was chosen, and also whenever the widget has a Colour of its own (Customize's Colour
     * row), since choosing a colour for a clock means its figures. Before this a Colour did nothing while the clock was set to White, so the
     * figures' colour looked stuck once White had been chosen.
     */
    fun tint(raw: String, ownColour: Boolean): Tint = if (ownColour) Tint.ACCENT else tint(raw)

    /**
     * The layout to draw from the saved [rawLayout], or, before there was one, from the old [rawStyle] (Stacked was a style then). Words
     * are English only ([WordClock]); in another [language] they fall back to a line.
     */
    fun layout(rawLayout: String, rawStyle: String, language: String): Layout {
        val chosen = Layout.entries.firstOrNull { it.key == rawLayout } ?: if (style(rawStyle) == Style.STACKED) Layout.STACKED else Layout.LINE
        return if (chosen == Layout.WORDS && !WordClock.offered(language)) Layout.LINE else chosen
    }

    /** The layouts offered in [language]: words only where they can be said. */
    fun layouts(language: String): List<Layout> = Layout.entries.filter { it != Layout.WORDS || WordClock.offered(language) }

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

/** How the Big Type clock's figures are set: the persona's typeface when it has one, else the old style's, exactly as before. */
private class ClockType(val persona: WidgetTypeface?, val axes: Map<String, Float>, val style: LockClock.Style) {
    /** Whether the figures move at all: a persona's face always may (hop, or fidget with a weight axis); of the old styles only the
     *  playful ones did, and the others stay as still as they always were. */
    val moves get() = persona != null || LockClock.playful(style)

    fun at(size: TextUnit, color: Color, shadow: Shadow?): TextStyle =
        if (persona != null) WidgetType.figureStyle(persona, axes, size).copy(lineHeight = size, color = color, shadow = shadow)
        else TextStyle(fontSize = size, lineHeight = size, fontWeight = LockClock.weight(style), fontFamily = LockClock.family(style),
            color = color, shadow = shadow, letterSpacing = if (style == LockClock.Style.THIN || LockClock.playful(style)) 0.sp else (-1).sp)
}

/**
 * The Big Type clock widget: today's date over a large time, straight on the wallpaper with no card, as iOS's lock screen draws it, or the
 * time stacked, in words, or on flip cards ([LockClock.Layout]). A tap makes the figures hop or swell and opens the Clock app, as the other
 * clock faces do; its choices are in Customize ([LockClockChoices]). It is a widget, not a fixed header, so it is placed, moved, sized and
 * removed like any other, and the Home grid's layout (and every icon's drop position) is unchanged. Registered in [UnoWidgets].
 */
@Composable
internal fun LockClockFace(slot: Int, onOptions: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // Redrawn on the minute, only while Home is in front and the widget is on screen.
    val onScreen = rememberOnScreen()
    val now = rememberAlignedNow(TickUnit.Minute, onScreen.visible)
    val is24 = remember { android.text.format.DateFormat.is24HourFormat(context) }
    val rawStyle = WidgetData.get(slot, "style")
    val persona = LocalWidgetPersona.current
    val tint = LockClock.tint(WidgetData.get(slot, "tint"), persona.accent != AccentChoice.Default)
    val layout = LockClock.layout(WidgetData.get(slot, "layout"), rawStyle, Locale.getDefault().language)
    val type = ClockType(WidgetTypefaces.find(persona.typeface), persona.axes, LockClock.style(rawStyle))
    val time = LockClock.time(now, is24)
    val date = LockClock.date(now)
    val words = if (layout == LockClock.Layout.WORDS) WordClock.phrase(now.toLocalTime()) else null
    // A touch (and each new minute, through the time itself) makes the figures hop or swell; the tap still opens the Clock app.
    val touch = rememberFigureTouch()
    // On a tile (a style chosen for it, or a stack's), its white is the tile's ink, as a widget's text is: dark on a light card, light on dark
    // glass. Bare on the wallpaper (its default) it is white with its shadow. A preview outside a slot paints no tile, so it stays white.
    val onTile = LocalSlotPaints.current && LocalWidgetStyle.current.let { it != null && it != WidgetStyle.NONE }
    val tileInk = if (onTile) widgetTileInk() else null
    val described = stringResource(R.string.w_lock_clock_described, date, words ?: time)
    Box(Modifier.fillMaxSize().then(tileInk?.track ?: Modifier).onScreen(onScreen).figureTouch(touch)
        .clickable(onClick = onOptions).testTag("uno-lock-clock-$slot")
        .semantics(mergeDescendants = true) { contentDescription = described }, contentAlignment = Alignment.Center) {
        // One description for the whole clock: the date and figures inside say nothing of their own.
        Box(Modifier.fillMaxSize().clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
            LockClockText(time, date, words, layout, type, tint, touch, tileInk?.color)
        }
    }
}

/** The date and the time in [layout], the time as large as the space allows. [ink] is the tile's ink when it sits on one (null: bare on
 *  the wallpaper), which White becomes, and the date with it; Accent stays the accent, deepened on a pale tile so it reads. */
@Composable
private fun LockClockText(time: String, date: String, words: String?, layout: LockClock.Layout, type: ClockType, tint: LockClock.Tint,
    touch: FigureTouch, ink: Color?) {
    val base = ink ?: Color.White
    // Accent is the widget's accent: its persona's colour when it has one, else the launcher's (the wallpaper's, or orange), as before.
    val accent = widgetAccent(com.jake.duolauncher.panel.IosOrange)
    val colour = if (tint == LockClock.Tint.ACCENT) (ink?.let { WidgetType.legibleAccent(accent, it) } ?: accent) else base
    val dateColour = base.copy(alpha = .92f)
    // The shadow lifts white off the wallpaper; under dark ink on a light tile it is a smudge, so it goes.
    val shadow = if (ink != null && ink.luminance() < .5f) null else Shadow(Color.Black.copy(alpha = .28f), Offset(0f, 2f), 10f)
    val fidget = rememberFidget()
    val lively = livelyAllowed()
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val dateSize = with(density) { (maxHeight * .13f).coerceIn(12.dp, 20.dp).toSp() }
        val dateStyle = TextStyle(fontSize = dateSize, fontWeight = FontWeight.SemiBold, shadow = shadow)
        // The date goes above the time where there is height to spare for it; a widget one cell tall is all clock.
        val dateBlock = with(density) { (dateSize * 1.35f).toDp() }
        when (layout) {
            LockClock.Layout.STACKED -> {
                val (hour, minute) = LockClock.stacked(time)
                // The second tone: a pale blue beside white, or the accent washed toward white beside the accent. On a tile, White's second
                // tone is its ink, lighter: the pale blue was lost on a light card.
                val second = if (tint == LockClock.Tint.ACCENT) androidx.compose.ui.graphics.lerp(colour, Color.White, .55f)
                    else if (ink != null) ink.copy(alpha = .62f) else Color(0xFFBBD6FF)
                // Two rows of two figures, each row a little shorter than its figures are tall so the rows nest; the date goes beneath only
                // where there is height for it (a widget two cells tall is all clock).
                val withDate = maxHeight >= 200.dp
                // A row is two figures, about one and a quarter of the size across: half the width each way leaves a margin beside them.
                // The old Stacked face (Bagel) was fitted at .6 of the height; a typeface chosen in Customize may draw its figures taller in
                // their line (Kablammo's ran off the bottom of the tile), so those get a little less.
                val tall = type.persona != null && type.persona.key != "bagel"
                val size = with(density) { minOf(maxHeight * (if (withDate) .44f else if (tall) .52f else .6f), maxWidth * .5f).toSp() }
                val rowHeight = with(density) { size.toDp() * .80f }
                // Bubble's figures sit low in their line, so the block is lifted by that much to sit in the middle of the widget; other
                // faces sit true.
                val bubble = type.persona?.key == "bagel" || (type.persona == null && LockClock.family(type.style) == LockClock.family(LockClock.Style.BUBBLE))
                Column(Modifier.offset(y = if (bubble) with(density) { -size.toDp() * .11f } else 0.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    listOf(hour, minute).forEachIndexed { row, pair ->
                        Row(Modifier.requiredHeight(rowHeight), horizontalArrangement = Arrangement.spacedBy((-2).dp), verticalAlignment = Alignment.CenterVertically) {
                            pair.forEachIndexed { column, figure ->
                                val index = row * 2 + column
                                val figureStyle = type.at(size, if (LockClock.secondTone(row, column)) second else colour, shadow)
                                if (type.moves && lively) LivelyFigure(figure, index, touch.count, time, figureStyle, restTilt = LockClock.lean(index),
                                    fidget = fidget, touch = touch, modifier = Modifier.wrapContentHeight(Alignment.CenterVertically, unbounded = true))
                                else Text(figure.toString(), style = figureStyle, maxLines = 1,
                                    modifier = Modifier.wrapContentHeight(Alignment.CenterVertically, unbounded = true).graphicsLayer { rotationZ = LockClock.lean(index) })
                            }
                        }
                    }
                    if (withDate) Text(date, color = dateColour, maxLines = 1, textAlign = TextAlign.Center,
                        style = dateStyle.copy(fontSize = (dateSize.value * .9f).coerceAtLeast(11f).sp))
                }
            }
            LockClock.Layout.WORDS -> {
                val withDate = maxHeight >= 120.dp
                val wordsRoom = maxHeight - (if (withDate) dateBlock else 0.dp)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (withDate) Text(date, color = dateColour, maxLines = 1, textAlign = TextAlign.Center, style = dateStyle)
                    // Set as big as the box allows, on two or three even lines; each line swells or hops on its own.
                    FittedWords(words.orEmpty(), type.at(40.sp, colour, shadow), Modifier.fillMaxWidth().weight(1f, fill = false)
                        .heightIn(max = wordsRoom), maxLines = 3, maxSize = 120.sp) { fitted, style ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            fitted.lines.forEachIndexed { index, line ->
                                val motion = rememberFigureMotion(index, touch.count, words, fidget, touch, enabled = type.moves)
                                Text(line, style = fidgetStyle(style, fidget, motion), maxLines = 1, softWrap = false,
                                    textAlign = TextAlign.Center, modifier = Modifier.figurePlace(motion).wrapContentWidth(unbounded = true)
                                        .then(if (type.moves && fidget == null) Modifier.hopLayer(motion, index, 0f) else Modifier))
                            }
                        }
                    }
                }
            }
            LockClock.Layout.FLIP -> {
                val withDate = maxHeight >= 150.dp
                val (hour, minute) = FlipClock.cards(time)
                val gap = (maxWidth * .04f).coerceIn(6.dp, 14.dp)
                val room = maxHeight - (if (withDate) dateBlock + 6.dp else 0.dp)
                // Two cards side by side, a little taller than wide, as large as the widget lets them be.
                val cardWidth = minOf((maxWidth - gap) / 2f, room / 1.12f)
                val cardHeight = minOf(room, cardWidth * 1.12f)
                val size = fittedFigureSize("88", type.at(100.sp, colour, null), cardWidth * .86f, cardHeight * .78f)
                val figures = type.at(size, colour, null)
                val cardColour = if (base.luminance() > .5f) Color.Black.copy(alpha = if (ink == null) .34f else .22f) else base.copy(alpha = .08f)
                val hairline = if (base.luminance() > .5f) Color.Black.copy(alpha = .45f) else Color.White.copy(alpha = .7f)
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (withDate) Text(date, color = dateColour, maxLines = 1, textAlign = TextAlign.Center, style = dateStyle)
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        listOf(hour, minute).forEachIndexed { index, pair ->
                            val motion = rememberFigureMotion(index, touch.count, Unit, fidget, touch, enabled = fidget != null)
                            FlipCard(pair, fidgetStyle(figures, fidget, motion), cardColour, hairline, lively,
                                Modifier.size(cardWidth, cardHeight).figurePlace(motion))
                        }
                    }
                }
            }
            LockClock.Layout.LINE -> {
                val withDate = maxHeight >= 72.dp
                val room = maxHeight - (if (withDate) dateBlock else 0.dp)
                // As big as fits: the figures as wide as the widest time ("88:88" in the face's widest digits) across the width, and about
                // nine-tenths of the height left under the date, so the size never changes as the time does.
                val fitted = fittedFigureSize("88:88", type.at(100.sp, colour, null), maxWidth * .96f, room * .9f)
                // A widget set up before personas keeps the size it had: the old rule's share of the height and the width is the ceiling.
                val size = if (type.persona != null) fitted else with(density) {
                    val wide = when (type.style) { LockClock.Style.PIXEL -> .26f; LockClock.Style.MONO -> .27f; else -> .33f }
                    minOf(fitted.value, minOf(maxHeight * (if (LockClock.playful(type.style)) .56f else .58f), maxWidth * wide).toSp().value).sp
                }
                val figures = type.at(size, colour, shadow)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (withDate) Text(date, color = dateColour, maxLines = 1, textAlign = TextAlign.Center, style = dateStyle)
                    // A persona's face in even cells, so the time never jitters; the old playful styles proportional, as they always
                    // were. The face's own touch counts into [touch], and the face already says the date and time to a screen reader.
                    if (type.moves) LivelyFigures(time, figures, tabular = type.persona != null, hopOnTouch = false, contentDescription = null,
                        fidget = fidget, touch = touch)
                    else Text(time, style = figures, maxLines = 1, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/**
 * One flip card: [value] on a card split by a hairline. When the value changes the card flips over about 450 ms: the old top half folds
 * down to flat and the new bottom half falls into place from it ([FlipClock.fold]), each layer turned in the GPU so nothing relayouts. Only
 * while it flips are the extra halves drawn; at rest it is one Text. Where figures may not move it changes in place.
 */
@Composable
private fun FlipCard(value: String, style: TextStyle, card: Color, hairline: Color, lively: Boolean, modifier: Modifier) {
    var shown by remember { mutableStateOf(value) }
    var old by remember { mutableStateOf(value) }
    val flip = remember { Animatable(1f) }
    LaunchedEffect(value) {
        if (value == shown) return@LaunchedEffect
        old = shown; shown = value
        if (!lively) { flip.snapTo(1f); return@LaunchedEffect }
        flip.snapTo(0f)
        flip.animateTo(1f, tween(450, easing = FastOutSlowInEasing))
    }
    val flipping by remember { derivedStateOf { flip.value < 1f } }
    val shape = Corner.medium
    Box(modifier.clip(shape).background(card), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        @Composable fun half(text: String, top: Boolean, layer: Modifier = Modifier) {
            Box(Modifier.fillMaxSize().then(layer).drawWithContent {
                clipRect(top = if (top) 0f else size.height / 2f, bottom = if (top) size.height / 2f else size.height) { this@drawWithContent.drawContent() }
            }, contentAlignment = Alignment.Center) {
                Text(text, style = style, maxLines = 1, softWrap = false, modifier = Modifier.wrapContentSize(unbounded = true))
            }
        }
        if (!flipping) {
            Text(shown, style = style, maxLines = 1, softWrap = false, modifier = Modifier.wrapContentSize(unbounded = true))
        } else {
            val camera = with(density) { 24.dp.toPx() } * 16f
            // Beneath: the new top coming into view as the old one falls, and the old bottom until the new one covers it.
            half(shown, true, Modifier.graphicsLayer { alpha = (flip.value * 2f).coerceIn(0f, 1f) })
            half(old, false, Modifier.graphicsLayer { alpha = (2f - flip.value * 2f).coerceIn(0f, 1f) })
            // The falling halves, turned about the card's middle.
            half(old, true, Modifier.graphicsLayer {
                val top = FlipClock.fold(flip.value).first
                rotationX = top; transformOrigin = TransformOrigin(.5f, .5f); cameraDistance = camera
                alpha = if (top <= -89.5f) 0f else 1f
            })
            half(shown, false, Modifier.graphicsLayer {
                val bottom = FlipClock.fold(flip.value).second
                rotationX = bottom; transformOrigin = TransformOrigin(.5f, .5f); cameraDistance = camera
                alpha = if (bottom >= 89.5f) 0f else 1f
            })
        }
        // The split across the middle of the card.
        Canvas(Modifier.fillMaxSize()) {
            val y = size.height / 2f
            drawLine(hairline, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
        }
    }
}

/**
 * The Big Type clock's own choices, for the widget's Customize sheet: its layout (Line, Stacked, Words where the phone is in English, Flip)
 * and its colour (White, which follows the tile's ink, or Accent). The typeface is the persona's, chosen with every widget's.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LockClockChoices(slot: Int) {
    val language = Locale.getDefault().language
    val rawStyle = WidgetData.get(slot, "style")
    val layout = LockClock.layout(WidgetData.get(slot, "layout"), rawStyle, language)
    // The two colour choices agree: a Colour of its own (the Colour row below) is Accent here, and White here takes that Colour away.
    val persona = rememberWidgetPersona(slot)
    val tint = LockClock.tint(WidgetData.get(slot, "tint"), persona.accent != AccentChoice.Default)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("lock-clock-choices")) {
        GlassHeading(stringResource(R.string.w_choices_layout))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LockClock.layouts(language).forEach { option ->
                GlassChip(option == layout, {
                    // What the widget would draw with nothing saved is not saved (a backup section holds at most 200 keys).
                    if (option == LockClock.layout("", rawStyle, language)) WidgetData.remove(slot, "layout") else WidgetData.set(slot, "layout", option.key)
                }, { Text(stringResource(when (option) {
                    LockClock.Layout.LINE -> R.string.w_lock_layout_line; LockClock.Layout.STACKED -> R.string.w_lock_layout_stacked
                    LockClock.Layout.WORDS -> R.string.w_lock_layout_words; LockClock.Layout.FLIP -> R.string.w_lock_layout_flip }), maxLines = 1) },
                    Modifier.testTag("lock-clock-layout-${option.key}"))
            }
        }
        GlassHeading(stringResource(R.string.w_choices_color))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LockClock.Tint.entries.forEach { option ->
                GlassChip(option == tint, {
                    if (option == LockClock.Tint.WHITE) {
                        WidgetData.remove(slot, "tint")
                        if (persona.accent != AccentChoice.Default) WidgetPersonas.set(slot, persona.copy(accent = AccentChoice.Default))
                    } else WidgetData.set(slot, "tint", option.name)
                }, { Text(stringResource(if (option == LockClock.Tint.WHITE) R.string.w_lock_tint_white else R.string.w_lock_tint_accent), maxLines = 1) },
                    Modifier.testTag("lock-clock-tint-${option.name.lowercase()}"))
            }
        }
    }
}
