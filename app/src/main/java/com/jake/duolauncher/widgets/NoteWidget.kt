package com.jake.duolauncher.widgets

import com.jake.duolauncher.R
import androidx.compose.ui.res.stringResource

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import com.jake.duolauncher.island.*
import com.jake.duolauncher.appearance.*

import com.jake.duolauncher.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import androidx.compose.ui.graphics.graphicsLayer

/** The Note widget: its face (the drawing) and its own helpers. Registered in [UnoWidgets]. */

@Composable
internal fun NoteFace(slot: Int, onOptions: () -> Unit) {
    val note = WidgetData.get(slot, "note")
    var editing by remember { mutableStateOf(false) }
    val mode = NoteSticker.Mode.of(WidgetData.get(slot, "mode"))
    if (mode == NoteSticker.Mode.STICKER) NoteStickerCard(slot, note) { editing = true }
    else GlassCard(onClick = { editing = true }, modifier = Modifier.testTag("uno-note-$slot")) {
        val ink = LocalGlassInk.current
        // The header only while the note is empty: once written, its first line is the title, and the header was a second one.
        if (note.isBlank()) CardTitle(Icons.Rounded.EditNote, stringResource(R.string.w_note_title), widgetAccent(WidgetColors.Gold))
        if (note.isBlank()) Text(androidx.compose.ui.res.stringResource(com.jake.duolauncher.R.string.tap_to_write_a_note), color = ink.soft(), style = UnoType.footnote, modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 4.dp))
        else Row(Modifier.weight(1f).fillMaxWidth()) {
            Box(Modifier.width(3.dp).fillMaxHeight().clip(Corner.pill).background(widgetAccent(WidgetColors.Gold)))
            Column(Modifier.padding(start = 9.dp)) {
                // The first line reads as the title; the rest is the body.
                Text(note.lineSequence().first(), color = ink.primary, style = UnoType.subheadline.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                val body = note.lineSequence().drop(1).joinToString("\n").trim()
                if (body.isNotEmpty()) Text(body, color = ink.primary.copy(alpha = .82f), style = UnoType.caption1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp))
            }
        }
    }
    if (editing) {
        var draft by remember { mutableStateOf(note) }
        GlassDialog(onDismissRequest = { editing = false }, title = stringResource(R.string.w_note_title), actions = {
            GlassButton(stringResource(R.string.w_cancel), { editing = false })
            GlassButton(stringResource(R.string.w_done), { WidgetData.set(slot, "note", draft); editing = false }, prominent = true, tag = "note-save")
        }) {
            GlassTextField(draft, { draft = WidgetText.note(it) }, minHeight = 140.dp, maxLines = 10, tag = "note-field")
            GlassNote(stringResource(R.string.w_note_count, draft.length, WidgetText.MAX_NOTE))
        }
    }
}

/**
 * The note as a sticker: its words set big in the persona's typeface and colour, fitted to the widget on a few even lines, with no header,
 * turned by its `tilt` (a few degrees either way) and drawn a little smaller to match, so a turned corner stays inside the tile.
 */
@Composable
private fun NoteStickerCard(slot: Int, note: String, onEdit: () -> Unit) {
    val tilt = NoteSticker.tilt(WidgetData.get(slot, "tilt"))
    val persona = LocalWidgetPersona.current
    GlassCard(onClick = onEdit, modifier = Modifier.testTag("uno-note-$slot")) {
        val ink = LocalGlassInk.current
        val onCard = LocalWidgetStyle.current == WidgetStyle.CARD
        val colour = WidgetType.legibleAccent(widgetAccent(WidgetColors.Gold), ink.primary, onCard)
        if (note.isBlank()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                Text(stringResource(R.string.w_note_sticker_empty), color = ink.soft(), style = UnoType.subheadline,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        } else {
            val face = WidgetTypefaces.find(persona.typeface)
            val style = (face?.let { WidgetType.figureStyle(it, persona.axes, 40.sp).copy(fontFeatureSettings = null) }
                ?: androidx.compose.ui.text.TextStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = (-.02).em)).copy(color = colour)
            val shrink = 1f - kotlin.math.abs(tilt) * .02f
            FittedWords(note, style, Modifier.weight(1f).fillMaxWidth().graphicsLayer { rotationZ = tilt.toFloat(); scaleX = shrink; scaleY = shrink },
                maxLines = NoteSticker.MAX_LINES, maxSize = 72.sp, minSize = 14.sp)
        }
    }
}

/** The Note widget's own choices, for the widget's Customize sheet: a note, or a sticker of big words, and how far the sticker leans. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NoteChoices(slot: Int) {
    val mode = NoteSticker.Mode.of(WidgetData.get(slot, "mode"))
    val tilt = NoteSticker.tilt(WidgetData.get(slot, "tilt"))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("note-choices")) {
        GlassHeading(stringResource(R.string.w_choices_note_style))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NoteSticker.Mode.entries.forEach { option ->
                GlassChip(option == mode, {
                    if (option == NoteSticker.Mode.NOTE) WidgetData.remove(slot, "mode") else WidgetData.set(slot, "mode", option.key)
                }, { Text(stringResource(if (option == NoteSticker.Mode.NOTE) R.string.w_note_mode_note else R.string.w_note_mode_sticker), maxLines = 1) },
                    Modifier.testTag("note-mode-${option.key}"))
            }
        }
        if (mode == NoteSticker.Mode.STICKER) {
            GlassHeading(stringResource(R.string.w_choices_tilt))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NoteSticker.TILTS.forEach { option ->
                    GlassChip(option == tilt, {
                        if (option == 0) WidgetData.remove(slot, "tilt") else WidgetData.set(slot, "tilt", option.toString())
                    }, { Text(if (option == 0) stringResource(R.string.w_note_tilt_straight) else stringResource(R.string.w_note_tilt_degrees, option), maxLines = 1) },
                        Modifier.testTag("note-tilt-$option"))
                }
            }
        }
    }
}
