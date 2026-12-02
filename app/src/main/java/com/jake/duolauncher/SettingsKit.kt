package com.jake.duolauncher

import com.jake.duolauncher.appearance.*
import com.jake.duolauncher.panel.IosOrange

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Launcher settings as iOS Settings lays them out: grouped lists. Each group is an optional small capital heading, an inset card of rows
 * divided by hairlines, and an optional footer that carries the explanation, so row names stay short ("Wallpaper Depth", not a sentence)
 * and the detail is still one glance away. The card's corners are concentric with the sheet's: the sheet is [SHEET_RADIUS] and the cards
 * sit [SHEET_INSET] inside it.
 */

internal val SHEET_RADIUS: Dp = Corner.SHEET_DP.dp
internal val SHEET_INSET: Dp = 16.dp
/** The settings card: concentric with the sheet it sits in (42 − 16 = 26 dp, the Glass kit's grouped card and iOS 26's). */
internal val SettingsCardShape = Corner.inside(SHEET_RADIUS, SHEET_INSET)

/** The rows of one group, collected in order (an `if` around `row { }` leaves a row out). */
internal class SettingsRows {
    internal val rows = mutableListOf<@Composable () -> Unit>()
    /** One row of the card. Its content gets the card's 16 dp side margins; the hairline above it is drawn for it. */
    fun row(content: @Composable () -> Unit) { rows += content }
}

/**
 * One group of settings: [header] above the card (shown in small capitals), the rows [build] adds, and [footer] below it. A group with no
 * rows shows just its header and footer, which suits a short explanation that belongs to no single switch.
 */
@Composable
internal fun SettingsGroup(modifier: Modifier = Modifier, header: String? = null, footer: String? = null, tag: String? = null,
    build: SettingsRows.() -> Unit) {
    val rows = SettingsRows().apply(build).rows
    val ink = MaterialTheme.colorScheme.onSurface
    Column(modifier.fillMaxWidth().padding(top = Space.S.dp).then(if (tag != null) Modifier.testTag(tag) else Modifier)) {
        // At Expressive a group is headed in the display face, in its own case (a heading, as search's sections are).
        if (header != null && Expression.now.displayHeads) Text(header, Modifier.padding(start = Space.L.dp, end = Space.L.dp, bottom = 6.dp),
            style = Expressive.display(DisplayFace.CHUNKY, 15), color = ink.copy(alpha = .85f))
        else if (header != null) Text(header.uppercase(), Modifier.padding(start = Space.L.dp, end = Space.L.dp, bottom = 6.dp),
            style = UnoType.caption1.copy(fontWeight = FontWeight.Normal), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (rows.isNotEmpty()) Column(Modifier.fillMaxWidth().clip(SettingsCardShape).background(SettingsPlate)) {
            rows.forEachIndexed { i, content ->
                if (i > 0) Box(Modifier.padding(start = Space.L.dp).fillMaxWidth().height(.5.dp).background(ink.copy(alpha = .14f)))
                Box(Modifier.fillMaxWidth().padding(horizontal = Space.L.dp), contentAlignment = Alignment.CenterStart) { content() }
            }
        }
        if (footer != null) Text(footer, Modifier.padding(start = Space.L.dp, end = Space.L.dp, top = 6.dp),
            style = UnoType.footnote, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The launcher's one accent: Uno orange, or the wallpaper's colour when Appearance › Accent says so. For fills (a switch, a slider, a selected chip). */
internal val SettingsAccent: Color @Composable get() = LocalWallpaperAccent.current?.accent ?: IosOrange

/**
 * The accent as words or a small mark on a settings sheet. A fill can be any bright colour, but words in it must be read: Uno orange on a
 * pale plate is about 2:1, and over a yellow or orange wallpaper showing through the sheet it vanished ("Add Widget", "Choose Apps", the check
 * marks). So for text the accent is deepened in the light theme and lifted in the dark one until it holds 4.5:1 against the settings plate.
 */
internal object AccentText {
    /** What a settings row sits on, as far as contrast goes: the near-white plate of the light theme, the graphite one of the dark. */
    val LIGHT_PLATE = Color(0xFFF2F2F4)
    val DARK_PLATE = Color(0xFF242426)
    const val MIN_CONTRAST = 4.5f

    private fun channel(v: Float) = if (v <= .03928f) v / 12.92f else Math.pow(((v + .055f) / 1.055f).toDouble(), 2.4).toFloat()
    fun luminance(c: Color): Float = .2126f * channel(c.red) + .7152f * channel(c.green) + .0722f * channel(c.blue)
    fun contrast(a: Color, b: Color): Float { val x = luminance(a); val y = luminance(b); return (maxOf(x, y) + .05f) / (minOf(x, y) + .05f) }

    /** [colour], moved toward black (light theme) or white (dark theme) only as far as it takes to read on [plate]. */
    fun readable(colour: Color, dark: Boolean, plate: Color = if (dark) DARK_PLATE else LIGHT_PLATE): Color {
        val toward = if (dark) Color.White else Color.Black
        var c = colour.copy(alpha = 1f)
        var step = 0
        while (contrast(c, plate) < MIN_CONTRAST && step < 20) { step++; c = androidx.compose.ui.graphics.lerp(colour.copy(alpha = 1f), toward, step * .05f) }
        return c
    }
}

/** [SettingsAccent] for words and small marks: readable on the settings plate in either theme (see [AccentText]). */
internal val SettingsAccentText: Color @Composable get() = AccentText.readable(SettingsAccent, DuoAppearanceRuntime.dark, SettingsContrastPlate)

/** The plate settings words are checked against: the real one where it is opaque (the card look's dark plate is 2E2F34, lighter than
 *  [AccentText.DARK_PLATE]); a translucent glass plate's colour depends on what shows through it, so there the fixed plates stand in. */
internal val SettingsContrastPlate: Color @Composable get() = SettingsPlate.takeIf { it.alpha >= 1f }
    ?: if (DuoAppearanceRuntime.dark) AccentText.DARK_PLATE else AccentText.LIGHT_PLATE

/** The plate behind a group of settings rows: a calm, mostly opaque card, so rows read the same whatever wallpaper shows through the sheet. */
internal val SettingsPlate: Color @Composable get() =
    // A settings group's plate on its panel, by the panel's material (see Aesthetic): white on a card, a pale wash on glass, faint on hyper.
    com.jake.duolauncher.appearance.AestheticRules.plateColor(com.jake.duolauncher.appearance.UnoAesthetic.material(com.jake.duolauncher.appearance.GlassKind.REGULAR), DuoAppearanceRuntime.dark)

/** One of several choices, iOS's way: the name, and a check mark at the end of the chosen one. */
@Composable
internal fun CheckRow(title: String, selected: Boolean, tag: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick).testTag(tag),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else .45f))
        if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = SettingsAccentText)
    }
}

/** An on/off item in a list of several (an app store, a layout): the name, and a check mark when it is on. */
@Composable
internal fun ToggleCheckRow(title: String, checked: Boolean, tag: String, enabled: Boolean = true, detail: String? = null,
    leading: (@Composable () -> Unit)? = null, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .toggleable(value = checked, enabled = enabled, role = Role.Checkbox) { onToggle() }.testTag(tag),
        verticalAlignment = Alignment.CenterVertically) {
        if (leading != null) { leading(); Spacer(Modifier.width(Space.M.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else .45f))
            if (detail != null) Text(detail, style = UnoType.footnote, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        if (checked) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = SettingsAccentText)
    }
}

/** A row that opens another page: an optional icon tile, the name, an optional current value, and a chevron. */
@Composable
internal fun NavRow(title: String, tag: String, value: String? = null, icon: ImageVector? = null, iconTint: Color? = null,
    /** Where this row comes in its list, for the shape and colour of its tile at Expressive, so no two neighbours are alike. */
    order: Int = -1, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).testTag(tag),
        verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { IconTile(icon, iconTint ?: SettingsAccent, order); Spacer(Modifier.width(Space.M.dp)) }
        Text(title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (value != null) Text(value, Modifier.padding(start = Space.S.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .6f))
    }
}

/** A button as a row, iOS's way: the action's name in the accent (or in red, for one that removes something). */
@Composable
internal fun ActionRow(title: String, tag: String, enabled: Boolean = true, destructive: Boolean = false, onClick: () -> Unit) {
    val colour = if (destructive) AccentText.readable(Color(0xFFFF3B30), DuoAppearanceRuntime.dark, SettingsContrastPlate) else SettingsAccentText
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick).testTag(tag),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = colour.copy(alpha = if (enabled) 1f else .4f), maxLines = 1)
    }
}

/** A name and a value that is only shown, not changed here. */
@Composable
internal fun ValueRow(title: String, value: String, tag: String? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics(mergeDescendants = true) {}
        .then(if (tag != null) Modifier.testTag(tag) else Modifier), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A row of mutually exclusive choices as glass chips, for two to four short options (Glass: Clear, Frosted, Off). */
@Composable
internal fun <T> SegmentRow(options: List<T>, selected: T, label: (T) -> String, tag: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = Space.S.dp), horizontalArrangement = Arrangement.spacedBy(Space.S.dp)) {
        options.forEach { option ->
            // Each chip gets an equal share of the row, so it keeps only an 8 dp inset, and a label that still does not fit ends in an
            // ellipsis on one line rather than being cut mid-word.
            GlassChip(option == selected, { onSelect(option) },
                { Text(label(option), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                Modifier.weight(1f).testTag(tag(option)), horizontalPadding = Space.S.dp)
        }
    }
}

/** iOS Settings' coloured square behind a white glyph. iOS draws it as a small app icon, so it has the icon's superellipse. */
@Composable
internal fun IconTile(icon: ImageVector, colour: Color, order: Int = -1) {
    // At Expressive a section's tile is a Material shape in the palette's colours, not iOS's coloured square: which shape and
    // colour follow from where it comes in its list ([order]), so a section is the same every time and no two neighbours are
    // alike. A tile on its own, with no place in a list, takes them from its glyph.
    if (Expression.now.shapedMarks) {
        ShapedMark(icon, Marks.cycled(if (order >= 0) order else icon.name.hashCode() and 0xFFFF), size = 30.dp, iconSize = 17.dp)
        return
    }
    Box(Modifier.size(30.dp).clip(Corner.icon).background(colour), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(19.dp), tint = Color.White)
    }
}

/**
 * One choice of several, as a menu: the setting's name, the current choice and an up-and-down mark; a tap opens the choices in a menu beside
 * it, the chosen one checked. For three or more choices (two are a [SegmentRow], on and off a switch). [value] is what the row says when the
 * current setting is none of [options] (a theme changed by hand reads "Custom"). [item] draws a choice in the menu, when its name alone
 * cannot show it (a font, drawn in itself). Each choice keeps [optionTag], so tests and settings search still find it once the menu is open.
 */
@Composable
internal fun <T> DropdownRow(title: String, options: List<T>, selected: T?, label: (T) -> String, tag: String,
    optionTag: (T) -> String = { "$tag-${label(it)}" }, value: String? = null, enabled: Boolean = true,
    item: (@Composable (T) -> Unit)? = null, onSelect: (T) -> Unit) {
    var open by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val current = value ?: selected?.let(label).orEmpty()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .clickable(enabled = enabled, role = Role.DropdownList) { open = true }
        .semantics { stateDescription = current }
        .testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else .45f))
        // The menu hangs from the current value, at the row's end, as iOS's and Android's settings menus do.
        Box {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(current, Modifier.padding(start = Space.S.dp).widthIn(max = 180.dp), color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(androidx.compose.material.icons.Icons.Rounded.UnfoldMore, null, Modifier.padding(start = 2.dp).size(18.dp), tint = muted.copy(alpha = .7f))
            }
            GlassDropdownMenu(open, { open = false }) {
                // A long list (icon packs, browsers) scrolls inside the menu rather than running off the screen.
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    options.forEach { option ->
                        val chosen = option == selected
                        GlassMenuItem(text = { if (item != null) item(option) else Text(label(option), maxLines = 1) },
                            onClick = { open = false; onSelect(option) },
                            modifier = Modifier.testTag(optionTag(option)).semantics { this.selected = chosen },
                            leadingIcon = { Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                                if (option == selected) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = SettingsAccent) } })
                    }
                }
            }
        }
    }
}
