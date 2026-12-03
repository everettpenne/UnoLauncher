package com.jake.duolauncher.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jake.duolauncher.appearance.Corner
import com.jake.duolauncher.CustomizeHeading
import com.jake.duolauncher.R
import com.jake.duolauncher.SwatchTile
import com.jake.duolauncher.appearance.GlassSwitchRow
import com.jake.duolauncher.appearance.launcherAccent

/**
 * Customize's persona section for the widget whose data is kept under [slotKey] (its slot; [id] is the widget). Typeface (a row of samples,
 * then a slider for each of the chosen face's axes), Colour, Title and Lively Figures. Each choice is written to [WidgetData] at once, which
 * is snapshot state, so the live preview at the top of the sheet follows every tap and every slider step.
 */
@Composable
internal fun WidgetPersonaSection(slotKey: Int, id: Int) {
    val persona = rememberWidgetPersona(slotKey)
    val update: (WidgetPersona) -> Unit = { next -> if (next != persona) WidgetPersonas.set(slotKey, next) }
    val sample = stringResource(R.string.persona_sample_figures)
    val ink = MaterialTheme.colorScheme.onSurface

    CustomizeHeading(stringResource(R.string.persona_typeface), stringResource(R.string.persona_typeface_detail))
    val chosen = WidgetTypefaces.find(persona.typeface)
    Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup().testTag("persona-typefaces-$slotKey"),
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SwatchTile(stringResource(R.string.persona_typeface_default), chosen == null, "persona-typeface-default-$slotKey",
            { update(persona.copy(typeface = null, axes = emptyMap())) }, Modifier.width(76.dp), height = 56.dp) {
            Text(sample, color = ink, maxLines = 1, style = WidgetType.numberStyle(26.sp))
        }
        WidgetTypefaces.available().forEach { face ->
            SwatchTile(stringResource(face.label), chosen?.key == face.key, "persona-typeface-${face.key}-$slotKey",
                // Another face starts at its own defaults: one face's weight means something else in the next.
                { if (chosen?.key != face.key) update(persona.copy(typeface = face.key, axes = emptyMap())) }, Modifier.width(76.dp), height = 56.dp) {
                Text(sample, color = ink, maxLines = 1,
                    style = WidgetType.figureStyle(face, if (chosen?.key == face.key) persona.axes else emptyMap(), 26.sp))
            }
        }
    }
    chosen?.let { face ->
        val values = WidgetTypefaces.axisValues(face, persona.axes)
        face.axes.forEach { axis ->
            val label = stringResource(axis.label)
            val value = values[axis.tag] ?: axis.default
            Column(Modifier.testTag("persona-axis-${axis.tag}-$slotKey")) {
                Text(stringResource(R.string.persona_axis_value, label, axisLabel(axis, value)), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(value, { update(persona.withAxis(face, axis.tag, it)) }, valueRange = axis.min..axis.max,
                    modifier = Modifier.semantics { contentDescription = label })
            }
        }
    }

    CustomizeHeading(stringResource(R.string.persona_colour), stringResource(R.string.persona_colour_detail))
    val choices = buildList {
        add(AccentChoice.Default to stringResource(R.string.persona_colour_default))
        add(AccentChoice.Wallpaper to stringResource(R.string.persona_colour_wallpaper))
        (1..3).forEach { add(AccentChoice.MaterialYou(it) to stringResource(R.string.persona_colour_material, it)) }
        PersonaPalette.entries.forEach { add(AccentChoice.Swatch(it.key) to stringResource(it.label)) }
    }
    val ring = launcherAccent().first
    Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup().testTag("persona-colours-$slotKey"),
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        choices.forEach { (choice, name) ->
            val on = persona.accent == choice
            val colour = personaAccent(choice)
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clip(Corner.medium)
                .selectable(on, role = Role.RadioButton) { update(persona.copy(accent = choice)) }
                .semantics(mergeDescendants = true) { }
                .testTag("persona-colour-${WidgetPersonaCodec.accentCode(choice) ?: "default"}-$slotKey").padding(4.dp)) {
                Box(Modifier.size(44.dp).border(if (on) 3.dp else 1.dp, if (on) ring else ink.copy(alpha = .18f), CircleShape).padding(if (on) 5.dp else 3.dp)
                    .clip(CircleShape).background(colour ?: Color.Transparent), contentAlignment = Alignment.Center) {
                    // Default has no one colour (each widget has its own), so it is drawn as an empty ring with a small "12" in it.
                    if (colour == null) Text(sample, color = ink, style = MaterialTheme.typography.labelMedium)
                }
                Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }

    // The Lock Screen clock has no title row to hide.
    if (id != UnoWidgets.LOCK_CLOCK) GlassSwitchRow(stringResource(R.string.persona_title), persona.showTitle, { update(persona.copy(showTitle = it)) },
        help = stringResource(R.string.persona_title_detail), tag = "persona-title-$slotKey")
    GlassSwitchRow(stringResource(R.string.persona_lively), persona.lively, { update(persona.copy(lively = it)) },
        help = stringResource(R.string.persona_lively_detail), tag = "persona-lively-$slotKey")
}

/** An axis's value as the slider's label shows it: whole numbers for wide ranges, two places for a 0 to 1 axis. */
private fun axisLabel(axis: FontAxis, value: Float): String =
    if (axis.max - axis.min > 20f) value.toInt().toString() else "%.2f".format(java.util.Locale.ROOT, value)
