package com.jake.duolauncher

import androidx.compose.ui.res.stringResource
import com.jake.duolauncher.island.*
import com.jake.duolauncher.feed.*
import com.jake.duolauncher.search.*
import com.jake.duolauncher.panel.*
import com.jake.duolauncher.appearance.*
import com.jake.duolauncher.folders.*
import com.jake.duolauncher.widgets.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Composable
/** The card nearly every Uno widget is drawn in (not the Lock Screen clock, which sits bare, nor the large folder, which draws its own).
 *  Its content sits 16 dp in from each edge, the margin iOS gives a widget's content. */
internal fun GlassCard(modifier: Modifier = Modifier, padding: androidx.compose.ui.unit.Dp = 16.dp,
    /** The content is a picture that paints to the widget's edge: in a Material shape it fills the shape (the slot clips it) and is
     *  not drawn smaller to sit inside the dips, as text must be. */
    bleed: Boolean = false, onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val glass = LocalPageGlass.current
    val previewing = LocalWidgetPreview.current
    // Without glass (Reduce Transparency) every tile but No tile is drawn as the card (WidgetSlot), so it reads as one.
    val cardStyle = LocalWidgetStyle.current == WidgetStyle.CARD || (glass == null && LocalWidgetStyle.current != WidgetStyle.NONE)
    val hyper = LocalWidgetStyle.current == WidgetStyle.HYPER
    val frosted = LocalWidgetStyle.current == WidgetStyle.FROSTED
    val bare = LocalWidgetStyle.current == WidgetStyle.NONE
    // Tiles that hold the ink up themselves (or have nothing to hold it up with): no veil behind the content.
    val unveiled = hyper || frosted || bare
    val slotPaints = LocalSlotPaints.current
    val ink = widgetTileInk()
    val lobed = LocalWidgetShape.current
    // On a card there is no glass: a button inside it is the flat kind. As glass it took the wallpaper's colour through an opaque card, and on
    // a dark wallpaper came out dark under the card's dark ink ("Allow" on the Screen time widget). On any tile its buttons and chips are flat
    // and in the widget's ink (LocalWidgetControlsFlat), so they read as part of the widget, not as glass laid on it.
    CompositionLocalProvider(LocalGlassInk provides ink.glassInk, LocalPageGlass provides (if (cardStyle) null else glass),
        LocalWidgetControlsFlat provides true, LocalKitInk provides ink.color) {
        if (lobed != null && slotPaints && bleed) {
            // A picture to the edge: no padding, but the ink is still measured, for whatever the face lays over it.
            Column(modifier.fillMaxSize().then(if (cardStyle) Modifier else ink.track)
                .then(if (previewing) Modifier else Modifier.clickable(onClick = onClick)), content = content)
        } else if (lobed != null && slotPaints) {
            // In a Material shape: the slot has painted and clipped it (card or glass). The content is kept inside the shape's dips and centred,
            // since a corner of the usual layout would fall outside a scalloped outline.
            // Hyper glass keeps no veil, as in its rounded square: its own shade holds the ink up.
            // No veil over the slot's glass, as in the rounded rectangle (below): the glass is the slot's alone.
            BoxWithConstraints(modifier.fillMaxSize().then(if (cardStyle) Modifier else ink.track)
                .then(if (previewing) Modifier else Modifier.clickable(onClick = onClick)), contentAlignment = androidx.compose.ui.Alignment.Center) {
                val side = minOf(maxWidth, maxHeight)
                // The widget is laid out exactly as in its rounded square (same size, same margins) and drawn smaller, so every widget keeps its
                // own layout and nothing is cut: only its scale changes.
                val natural = side - padding * 2
                val fit = WidgetShapeRules.contentScale(side.value, lobed.outer, lobed.inner, padding.value)
                Column(Modifier.requiredSize(natural).graphicsLayer { scaleX = fit; scaleY = fit }, verticalArrangement = Arrangement.SpaceBetween, content = content)
            }
        } else if (cardStyle) {
            // A card: the widget's slot paints it (a preview, outside a slot, paints its own), with no glass to redo while the page moves.
            Column(modifier.fillMaxSize().then(if (slotPaints) Modifier else Modifier.widgetCard(Corner.widget)).clip(Corner.widget)
                .then(if (previewing) Modifier else Modifier.clickable(onClick = onClick)).padding(padding),
                verticalArrangement = Arrangement.SpaceBetween, content = content)
        } else if (unveiled && slotPaints) {
            // Hyper glass: the slot has painted it (see Modifier.hyperWidget). A second layer of live glass here drew its own rim, which the
            // split of colour turned into a red and green outline.
            Column(modifier.fillMaxSize().then(ink.track).clip(Corner.widget).then(if (previewing) Modifier else Modifier.clickable(onClick = onClick))
                .padding(padding), verticalArrangement = Arrangement.SpaceBetween, content = content)
        } else if (unveiled && !bare && glass != null) {
            // A preview outside a slot (the widgets sheet, Customize) in Frosted or Hyper Glass: the tile Home would draw for it, painted here,
            // so a widget looks in the sheet as it will on Home. It was plain glass, which no look draws widgets with.
            val tile = if (hyper) Modifier.hyperWidget(Corner.widget, glass.tint) {
                    liquidGlass(glass.backdrop, Corner.widget, glass.tint, kind = GlassKind.CLEAR, settings = glass.settings, fixed = true) }
                else Modifier.frostedGlass(Corner.widget, if (com.jake.duolauncher.appearance.DuoAppearanceRuntime.dark) Color.Black.copy(alpha = .22f) else Color.White.copy(alpha = .26f),
                    elevated = false, card = false) {
                    liquidGlass(glass.backdrop, Corner.widget, glass.tint, kind = GlassKind.REGULAR, settings = glass.settings, fixed = true) }
            Column(modifier.fillMaxSize().then(ink.track).then(tile).clip(Corner.widget).then(if (previewing) Modifier else Modifier.clickable(onClick = onClick))
                .padding(padding), verticalArrangement = Arrangement.SpaceBetween, content = content)
        } else if (glass != null && slotPaints) {
            // Glass: the slot has painted it (liquidGlass, CLEAR), and that one layer is the whole tile. This card used to lay a second
            // layer of live glass and a pale veil over it: the lens bent the slot's lens again (rings round the edge) and the veil frosted
            // it, so an Assistant widget beside an inflated clock, which has no card, looked like another material, and a stack changed
            // glass as it turned from the one to the other.
            Column(modifier.fillMaxSize().then(ink.track).clip(Corner.widget).then(if (previewing) Modifier else Modifier.clickable(onClick = onClick))
                .padding(padding), verticalArrangement = Arrangement.SpaceBetween, content = content)
        } else if (glass != null) {
            // A preview outside a slot: the one layer the slot would draw.
            Column(modifier.fillMaxSize().then(ink.track).liquidGlass(glass.backdrop, Corner.widget, glass.tint, kind = GlassKind.CLEAR, settings = glass.settings, fixed = true).clip(Corner.widget)
                .then(if (previewing) Modifier else Modifier.clickable(onClick = onClick))
                .padding(padding), verticalArrangement = Arrangement.SpaceBetween, content = content)
        } else {
            // No glass: the widget card, as every tile is without glass.
            Surface(modifier.fillMaxSize().then(ink.track).widgetCard(Corner.widget).clip(Corner.widget).then(if (previewing) Modifier else Modifier.clickable(onClick = onClick)),
                color = Color.Transparent, shape = Corner.widget) {
                Column(Modifier.padding(padding), verticalArrangement = Arrangement.SpaceBetween, content = content)
            }
        }
    }
}

/**
 * The ink of the tile the widget being drawn sits on, as [GlassCard] works it out, for a face drawn without one (the Lock Screen clock). Built-in
 * widget text follows the wallpaper behind it: white on dark, dark ink on pale. On a card it follows light or dark only. An inflated widget's
 * plate is black, light or dark: its ink is white. A frosted tile is tinted white .26 in light and black .22 in dark, not with the glass's tint
 * (see frostedWidget in WidgetSlots.kt), so its ink is worked out from that tint. Attach [AdaptiveInk.track] to the face so it is measured.
 */
@Composable
internal fun widgetTileInk(): AdaptiveInk {
    val glass = LocalPageGlass.current
    val style = LocalWidgetStyle.current
    // Without glass (Reduce Transparency) every tile but No tile is drawn as the card (WidgetSlot), so it reads as one.
    val cardStyle = style == WidgetStyle.CARD || (glass == null && style != WidgetStyle.NONE)
    val frosted = style == WidgetStyle.FROSTED
    val frostDark = com.jake.duolauncher.appearance.DuoAppearanceRuntime.dark
    return if (com.jake.duolauncher.widgets.LocalOnPlate.current) com.jake.duolauncher.appearance.AdaptiveInk(Color.White, Modifier)
        else if (cardStyle) cardInk()
        else rememberAdaptiveInk(if (frosted) (if (frostDark) Color.Black else Color.White) else glass?.tint ?: Glass,
            when { style == WidgetStyle.NONE -> 0f; frosted -> if (frostDark) .22f else .26f; glass != null -> .14f; else -> .24f })
}

@Composable
internal fun currentTime(everyMs: Long = 60_000L): LocalDateTime {
    // The clock card shows minutes and the date card a day, so a tick every second only made them recompose 59 times a minute for
    // nothing: this ticks just after each minute (or [everyMs]) changes.
    val time by produceState(LocalDateTime.now(), everyMs) {
        while (true) { value = LocalDateTime.now(); delay((everyMs + 50L) - (System.currentTimeMillis() % everyMs)) }
    }
    return time
}

@Composable
internal fun ClockCard(onClick: () -> Unit) {
    // Widget options › Look › Inflated: its own face.
    com.jake.duolauncher.widgets.LocalWidgetLook.current?.let { com.jake.duolauncher.widgets.InflatedTimeFace(it, onClick); return }
    // On the minute, and only while Home is in front and the card is on screen.
    val onScreen = rememberOnScreen()
    val time = rememberAlignedNow(TickUnit.Minute, onScreen.visible)
    val is24 = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val text = time.format(DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm"))
    val described = stringResource(com.jake.duolauncher.R.string.w_clock_described, text)
    // A touch makes the figures hop, or swell in a typeface with a weight (Pixel's fidget); the tap still opens the Clock app.
    val touch = rememberFigureTouch()
    val fidget = rememberFidget()
    // As iOS's Clock widget reads: the place in the clock's orange at the top, the time large and semibold, the day under it. The time
    // grows with the widget: about 38 sp in a small one, as large as fits in a wide or tall one.
    BoxWithConstraints(Modifier.fillMaxSize().onScreen(onScreen)) {
        // In a Material shape the card lays its content out in a square of the shorter side (GlassCard), so the time is fitted to that.
        val shaped = LocalWidgetShape.current != null
        val width = if (shaped) minOf(maxWidth, maxHeight) else maxWidth
        val height = if (shaped) minOf(maxWidth, maxHeight) else maxHeight
        val withDate = height >= 100.dp
        // The card's margins, the title row and the date line are what the time does not get.
        val room = height - 32.dp - 20.dp - (if (withDate) 20.dp else 0.dp)
        val numberAt = com.jake.duolauncher.widgets.WidgetType.number(100.sp)
        val fitted = fittedFigureSize("88:88", numberAt, (width - 32.dp) * .82f, room / 1.08f, min = 22.sp, max = 96.sp)
        GlassCard(onClick = onClick, modifier = Modifier.figureTouch(touch)) {
            val ink = LocalGlassInk.current
            com.jake.duolauncher.widgets.CardTitle(Icons.Rounded.Schedule, stringResource(com.jake.duolauncher.R.string.local_time),
                com.jake.duolauncher.widgets.widgetAccent(com.jake.duolauncher.widgets.WidgetColors.Warm))
            Column {
                LivelyFigures(text, com.jake.duolauncher.widgets.WidgetType.number(fitted).copy(color = ink.primary), hopOnTouch = false,
                    contentDescription = described, fidget = fidget, touch = touch)
                if (withDate) Text(time.format(DateTimeFormatter.ofPattern("EEE d MMM")), color = ink.soft(.92f),
                    style = UnoType.caption1.copy(fontWeight = FontWeight.Medium), maxLines = 1)
            }
        }
    }
}

/** The Date widget with no data of its own to read (a preview): the Day layout. */
@Composable
internal fun DateCard(onClick: () -> Unit) = DateCard(null, onClick)

/**
 * The Date widget: the weekday, a big day number and the month (Day), or this week as a strip with today picked out (Week), by its
 * `layout` ([DateLayout]). [slot] is where its data is kept; without one (a preview) it is the Day layout.
 */
@Composable
internal fun DateCard(slot: Int?, onClick: () -> Unit) {
    com.jake.duolauncher.widgets.LocalWidgetLook.current?.let { com.jake.duolauncher.widgets.InflatedDateFace(it, onClick); return }
    // The date changes at midnight: that is the only tick it needs.
    val onScreen = rememberOnScreen()
    val date = rememberAlignedNow(TickUnit.Midnight, onScreen.visible)
    val layout = DateLayout.of(slot?.let { WidgetData.get(it, "layout") }.orEmpty())
    if (layout == DateLayout.WEEK) { WeekCard(date.toLocalDate(), onClick, Modifier.onScreen(onScreen)); return }
    val touch = rememberFigureTouch()
    val fidget = rememberFidget()
    // As iOS's Calendar widget reads: the weekday in red capitals, the day of the month large, the month under it. The day's size follows the widget's
    // height (52 sp in a full-size widget): on a small screen's 114 dp widget it was clipped, with the month cut off the bottom.
    BoxWithConstraints(Modifier.fillMaxSize().onScreen(onScreen)) {
    val dayNumberSp = ((maxHeight.value - 64f) / 1.06f).coerceIn(30f, 52f)
    GlassCard(onClick = onClick, modifier = Modifier.figureTouch(touch)) {
        val ink = LocalGlassInk.current
        Column {
            Text(date.format(DateTimeFormatter.ofPattern("EEEE")).uppercase(), maxLines = 1,
                color = com.jake.duolauncher.widgets.WidgetType.legibleAccent(com.jake.duolauncher.widgets.widgetAccent(com.jake.duolauncher.widgets.WidgetColors.Red), ink.primary,
                    LocalWidgetStyle.current == WidgetStyle.CARD),
                style = UnoType.caption1.copy(fontWeight = FontWeight.SemiBold, letterSpacing = .4.sp))
            LivelyFigures(date.dayOfMonth.toString(), com.jake.duolauncher.widgets.WidgetType.number(dayNumberSp.sp).copy(color = ink.primary),
                hopOnTouch = false, fidget = fidget, touch = touch)
        }
        Text(date.format(DateTimeFormatter.ofPattern("MMMM")), color = ink.soft(.92f), style = UnoType.footnote.copy(fontWeight = FontWeight.Medium))
    }
    }
}

/** The Date widget's week: the month and year, then the seven days of this week (the locale's first day first), today on an accent disc. */
@Composable
private fun WeekCard(today: java.time.LocalDate, onClick: () -> Unit, modifier: Modifier) {
    val locale = java.util.Locale.getDefault()
    val days = remember(today, locale) { WeekStrip.days(today, java.time.temporal.WeekFields.of(locale).firstDayOfWeek) }
    val month = today.format(DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "MMMMyyyy"), locale))
    val full = today.format(DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale))
    val described = stringResource(com.jake.duolauncher.R.string.w_date_week_described, month, full)
    BoxWithConstraints(modifier.fillMaxSize()) {
        // Seven discs across the card's inner width, and no taller than the height left under the month and the weekday letters. In a
        // Material shape the card lays its content out in a square of the shorter side (GlassCard), so the strip is fitted to that.
        val shaped = LocalWidgetShape.current != null
        val inner = (if (shaped) minOf(maxWidth, maxHeight) else maxWidth) - 32.dp
        val room = (if (shaped) minOf(maxWidth, maxHeight) else maxHeight) - 32.dp - 22.dp - 18.dp
        val disc = minOf(inner / 7f - 2.dp, room).coerceIn(16.dp, 54.dp)
        // "28" in the widest digits of the face fits inside the disc, so a wide typeface is made smaller rather than cut.
        val numberSize = fittedFigureSize("88", com.jake.duolauncher.widgets.WidgetType.number(100.sp), disc * .8f, disc * .62f, min = 8.sp)
        GlassCard(onClick = onClick) {
            val ink = LocalGlassInk.current
            val onCard = LocalWidgetStyle.current == WidgetStyle.CARD
            val accent = com.jake.duolauncher.widgets.widgetAccent(com.jake.duolauncher.widgets.WidgetColors.Red)
            val heading = com.jake.duolauncher.widgets.WidgetType.legibleAccent(accent, ink.primary, onCard)
            // The disc behind today is the accent as drawn on this glass, and the figure on it whichever of black or white reads on it.
            val discColour = heading
            val onDisc = onInk(GlassInk(discColour))
            // Said once, with today, by the strip's own description.
            Text(month, color = heading, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.clearAndSetSemantics { },
                style = UnoType.caption1.copy(fontWeight = FontWeight.SemiBold, letterSpacing = .2.sp,
                    fontFamily = com.jake.duolauncher.widgets.WidgetType.personaFamily() ?: UnoType.caption1.fontFamily))
            Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = described },
                horizontalArrangement = Arrangement.SpaceBetween) {
                days.forEach { day ->
                    val isToday = day == today
                    Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                        Text(day.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, locale), maxLines = 1,
                            color = if (isToday) heading else ink.soft(.7f), style = UnoType.caption2.copy(fontWeight = FontWeight.SemiBold))
                        Spacer(Modifier.height(4.dp))
                        Box(Modifier.size(disc).then(if (isToday) Modifier.background(discColour, androidx.compose.foundation.shape.CircleShape) else Modifier),
                            contentAlignment = androidx.compose.ui.Alignment.Center) {
                            Text(day.dayOfMonth.toString(), maxLines = 1, softWrap = false, color = if (isToday) onDisc else ink.primary,
                                style = com.jake.duolauncher.widgets.WidgetType.number(numberSize).copy(lineHeight = numberSize))
                        }
                    }
                }
            }
        }
    }
}

/** The Date widget's own choice, for the widget's Customize sheet: the day, or the week as a strip. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DateChoices(slot: Int) {
    val layout = DateLayout.of(WidgetData.get(slot, "layout"))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("date-choices")) {
        GlassHeading(stringResource(com.jake.duolauncher.R.string.w_choices_layout))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DateLayout.entries.forEach { option ->
                GlassChip(option == layout, {
                    if (option == DateLayout.DAY) WidgetData.remove(slot, "layout") else WidgetData.set(slot, "layout", option.key)
                }, { Text(stringResource(if (option == DateLayout.DAY) com.jake.duolauncher.R.string.w_date_layout_day else com.jake.duolauncher.R.string.w_date_layout_week), maxLines = 1) },
                    Modifier.testTag("date-layout-${option.key}"))
            }
        }
    }
}

@Composable
internal fun ExpandedCard(onClick: () -> Unit) {
    val date = currentTime()
    GlassCard(onClick = onClick) {
        val ink = LocalGlassInk.current
        Column {
            Text(date.format(DateTimeFormatter.ofPattern("EEEE")), color = ink.primary, style = UnoType.title2)
            Text(date.format(DateTimeFormatter.ofPattern("MMMM d")), color = ink.soft(), style = UnoType.callout)
        }
        Column {
            Icon(Icons.Rounded.Widgets, null, tint = ink.primary, modifier = Modifier.size(32.dp))
            Spacer(Modifier.height(16.dp))
            Text(stringResource(com.jake.duolauncher.R.string.a_little_more_room), color = ink.primary, style = UnoType.title1, lineHeight = 32.sp, fontWeight = FontWeight.Light)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(com.jake.duolauncher.R.string.add_a_calendar_photos_or_another), color = ink.soft(.85f), style = UnoType.subheadline)
            Spacer(Modifier.height(20.dp))
            GlassButton(onClick = onClick) { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(com.jake.duolauncher.R.string.add_widget)) }
        }
    }
}

/**
 * The faint wash a glass widget lays behind its text, in the tone opposite its ink: light under dark ink, dark under white. Clear glass
 * shows the wallpaper almost as it is, and over a saturated, mid-bright one (green leaves, red apples) neither white nor dark ink
 * reaches the 4.5:1 the design asks of text, because both sit near the crossover. iOS settles this the same way, by dimming or
 * lightening clear glass a little under its content; the wallpaper still shows, it just stops competing with the words.
 */
internal object GlassVeil {
    const val UNDER_DARK_INK = .30f
    const val UNDER_LIGHT_INK = .24f

    /** Follows the ink as it fades between dark and white (it animates), so the veil crosses over with it rather than in one frame. */
    fun behind(ink: Color): Color {
        val light = com.jake.duolauncher.appearance.AdaptiveInkMath.luminance(ink).coerceIn(0f, 1f)
        return androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = UNDER_DARK_INK), Color.Black.copy(alpha = UNDER_LIGHT_INK), light)
    }
}
