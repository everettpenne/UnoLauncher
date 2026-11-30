package com.jake.duolauncher

import com.jake.duolauncher.appearance.*
import com.jake.duolauncher.panel.IosOrange

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Icon Colour: the colour behind app icons for the styles that have one ([IconAccentRules.applies]). Four ways in, most to least
 * automatic: Automatic (the launcher's accent), the wallpaper's own colours, a row of presets, and a hue and a tone to mix any other.
 * The samples at the top show the colour as it is being chosen; the icons themselves are redrawn when a choice is made (a finger
 * leaving a strip, not every step of the drag), since every icon on the phone is repainted.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IconAccentGroup(selected: Int, style: IconStyle, onPick: (Int) -> Unit) {
    val context = LocalContext.current
    val dark = DuoAppearanceRuntime.dark
    val revision = LauncherBackgroundCache.revision.intValue
    val automatic = (LocalWallpaperAccent.current?.accent ?: IosOrange).toArgb()
    // Android's own accents (Material You, Android 12 and later), read fresh so a system palette change shows the next time the page opens.
    val system = remember(dark, revision) {
        if (android.os.Build.VERSION.SDK_INT < 31) emptyList() else runCatching {
            listOf(android.R.color.system_accent1_500, android.R.color.system_accent3_500, android.R.color.system_accent2_500).map { context.getColor(it) }
        }.getOrDefault(emptyList())
    }
    val suggested by produceState(emptyList<Int>(), dark, revision, system) {
        value = withContext(Dispatchers.Default) { runCatching { IconAccentRules.suggested(WallpaperAccents.swatches(context, dark), system) }.getOrDefault(emptyList()) }
    }
    // The presets and the mixer are for a colour the suggestions do not have: closed until asked for, open if such a colour is in use.
    var more by remember { mutableStateOf(false) }
    val custom = selected != IconAccentRules.AUTOMATIC && selected !in suggested && suggested.isNotEmpty()
    val shown = if (selected == IconAccentRules.AUTOMATIC) automatic else selected
    var hue by remember(selected) { mutableFloatStateOf(IconAccentRules.hueOf(shown)) }
    var tone by remember(selected) { mutableFloatStateOf(IconAccentRules.toneOf(shown)) }
    // While a strip is being dragged the samples follow it; nothing is saved until the finger lifts.
    var mixing by remember(selected) { mutableStateOf(false) }
    val preview = if (mixing) IconAccentRules.custom(hue, tone) else shown
    val ink = MaterialTheme.colorScheme.onSurface
    SettingsGroup(header = "Icon Colour", footer = when {
        style == IconStyle.HYPER_ACCENT -> "The card behind White on Accent icons. Automatic follows the launcher's accent; the others are taken from your wallpaper and from Android's own colours. A very light colour is deepened a little so the white picture stays readable."
        else -> "The tint of themed icons. Automatic follows the launcher's accent, or the wallpaper where Tinted says so; the others are taken from your wallpaper and from Android's own colours."
    }, tag = "icon-accent") {
        row { Row(Modifier.fillMaxWidth().padding(vertical = Space.M.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(Icons.Rounded.Phone, Icons.Rounded.Email, Icons.Rounded.PhotoCamera, Icons.Rounded.MusicNote).forEach { glyph ->
                Box(Modifier.size(46.dp).clip(Corner.icon).background(Color(IconAccentRules.card(preview))), contentAlignment = Alignment.Center) {
                    Icon(glyph, null, Modifier.size(26.dp), tint = Color.White)
                }
            }
            Spacer(Modifier.weight(1f))
            Text(IconAccentRules.hex(IconAccentRules.card(preview)), style = UnoType.footnote, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("icon-accent-hex"))
        } }
        row { Column(Modifier.fillMaxWidth().padding(vertical = Space.M.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(androidx.compose.ui.res.stringResource(R.string.icon_accent_suggested), style = UnoType.footnote, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AccentSwatch(Color(automatic), selected == IconAccentRules.AUTOMATIC, "Automatic", "icon-accent-auto", auto = true) { onPick(IconAccentRules.AUTOMATIC) }
                suggested.forEachIndexed { i, c ->
                    AccentSwatch(Color(c), selected == c, "Suggested colour ${i + 1}", "icon-accent-suggested-$i") { onPick(c) }
                }
            }
        } }
        row { ActionRow(if (more || custom) "Fewer Colours" else "More Colours", "icon-accent-more") { more = !(more || custom) } }
        if (more || custom) row { Column(Modifier.fillMaxWidth().padding(vertical = Space.M.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(androidx.compose.ui.res.stringResource(R.string.icon_accent_colours), style = UnoType.footnote, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                IconAccentRules.presets.forEach { c ->
                    AccentSwatch(Color(c), selected == c, IconAccentRules.hex(c), "icon-accent-preset-" + IconAccentRules.hex(c).drop(1)) { onPick(c) }
                }
            }
        } }
        if (more || custom) row { Column(Modifier.fillMaxWidth().padding(vertical = Space.M.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(androidx.compose.ui.res.stringResource(R.string.icon_accent_mix), style = UnoType.footnote, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ColourStrip(hue / 360f, (0..12).map { Color(IconAccentRules.custom(it * 30f, tone)) }, "Hue", "icon-accent-hue",
                onChange = { hue = it * 360f; mixing = true }, onDone = { onPick(IconAccentRules.custom(hue, tone)) })
            ColourStrip(tone, (0..8).map { Color(IconAccentRules.custom(hue, it / 8f)) }, "Tone, from pale to deep", "icon-accent-tone",
                onChange = { tone = it; mixing = true }, onDone = { onPick(IconAccentRules.custom(hue, tone)) })
        } }
    }
}

/** One choice: a disc of the colour, ringed when it is the one chosen. */
@Composable
private fun AccentSwatch(colour: Color, selected: Boolean, label: String, tag: String, auto: Boolean = false, onClick: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    Box(Modifier.size(44.dp).clip(CircleShape)
        .then(if (selected) Modifier.border(2.5.dp, ink, CircleShape) else Modifier)
        .clickable(onClick = onClick)
        .semantics { contentDescription = label; this.selected = selected }
        .testTag(tag), contentAlignment = Alignment.Center) {
        Box(Modifier.size(if (selected) 32.dp else 38.dp).clip(CircleShape).background(colour).border(.5.dp, ink.copy(alpha = .18f), CircleShape),
            contentAlignment = Alignment.Center) {
            if (auto) Text(androidx.compose.ui.res.stringResource(R.string.icon_accent_auto_letter), color = Color.White, style = UnoType.footnote)
            else if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = Color.White)
        }
    }
}

/** A strip of colour with a thumb: touch or drag anywhere along it. [onChange] follows the finger, [onDone] is the finger lifting. */
@Composable
private fun ColourStrip(fraction: Float, colours: List<Color>, label: String, tag: String, onChange: (Float) -> Unit, onDone: () -> Unit) {
    var width by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val thumb = 28.dp
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    Box(Modifier.fillMaxWidth().height(36.dp).onSizeChanged { width = it.width }
        .semantics { contentDescription = label; stateDescription = "${(fraction * 100).roundToInt()} percent" }
        .testTag(tag)
        .pointerInput(Unit) {
            awaitEachGesture {
                val pad = thumb.toPx() / 2
                fun at(x: Float) = ((x - pad) / (size.width - 2 * pad).coerceAtLeast(1f)).coerceIn(0f, 1f)
                val down = awaitFirstDown()
                down.consume(); change(at(down.position.x))
                while (true) {
                    val event = awaitPointerEvent()
                    val p = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!p.pressed) break
                    p.consume(); change(at(p.position.x))
                }
                done()
            }
        }, contentAlignment = Alignment.CenterStart) {
        Box(Modifier.fillMaxWidth().height(22.dp).clip(CircleShape).background(Brush.horizontalGradient(colours)))
        val x = with(density) { ((width - thumb.toPx()) * fraction.coerceIn(0f, 1f)).roundToInt() }
        Box(Modifier.offset { IntOffset(x, 0) }.size(thumb).clip(CircleShape).background(Color.White).padding(3.dp).clip(CircleShape)
            .background(colours[((colours.size - 1) * fraction.coerceIn(0f, 1f)).roundToInt()]))
    }
}
