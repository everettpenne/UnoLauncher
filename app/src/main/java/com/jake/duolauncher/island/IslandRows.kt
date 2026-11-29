package com.jake.duolauncher.island

import androidx.compose.ui.res.stringResource
import com.jake.duolauncher.panel.*
import com.jake.duolauncher.appearance.*

import com.jake.duolauncher.*
import android.content.Context
import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import kotlin.math.abs
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur as backdropBlur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import kotlin.math.roundToInt
import kotlin.math.exp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

// The open island's rows: playback, the seek bar, a call, the action buttons, and the music bars. (Split out of DynamicIsland.kt; see that file for the island itself.)

/** Four bars that rise and fall out of step: the iOS "audio is playing" mark. The animation drives
 * a layer scale, so it never recomposes while it runs.
 */
@Composable
internal fun EqualizerBars(color: Color, modifier: Modifier = Modifier, barCount: Int = 4, animate: Boolean = true) {
    if (!animate) {
        // Paused: the bars sit at rest, with no animation running at all.
        val rest = listOf(.45f, .85f, .6f, .75f)
        Row(modifier.height(14.dp), horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            repeat(barCount) { index ->
                Box(Modifier.width(2.5.dp).fillMaxHeight().graphicsLayer { scaleY = rest[index % rest.size] }
                    .background(color, Corner.pill))
            }
        }
        return
    }
    val transition = rememberInfiniteTransition(label = "equalizer")
    val periods = listOf(520, 380, 610, 450)
    val scales = (0 until barCount).map { index ->
        transition.animateFloat(.28f, 1f,
            infiniteRepeatable(tween(periods[index % periods.size], easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "bar $index")
    }
    Row(modifier.height(14.dp), horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        scales.forEach { scale ->
            Box(Modifier.width(2.5.dp).fillMaxHeight()
                .graphicsLayer { scaleY = scale.value }
                .background(color, Corner.pill))
        }
    }
}

/** The music card in the open island: artwork and track above, the three controls below. */
@Composable
internal fun PlaybackRow(playing: Boolean, tint: Color, title: String?, artist: String? = null,
    art: androidx.compose.ui.graphics.ImageBitmap? = null, onPrevious: () -> Unit, onPlayPause: () -> Unit,
    onNext: () -> Unit, progress: Float? = null, durationMs: Long? = null, onSeek: ((Float) -> Unit)? = null, onOpenPlayer: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().testTag("island-media")) {
        Row(Modifier.fillMaxWidth()
            .then(if (onOpenPlayer != null) Modifier.islandRowPress(onOpenPlayer).testTag("island-open-player") else Modifier),
            verticalAlignment = Alignment.CenterVertically) {
            // The cover when the player gives one; otherwise the bars, which are still while paused and move while playing.
            Box(Modifier.size(MEDIA_ART_DP.dp).clip(com.jake.duolauncher.appearance.ContinuousShape(12.dp)).background(themeInk.copy(alpha = .1f)),
                contentAlignment = Alignment.Center) {
                if (art != null) Image(art, null, Modifier.fillMaxSize().testTag("island-art"),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                else EqualizerBars(if (playing) tint else tint.copy(alpha = .55f), animate = playing)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title ?: if (playing) "Playing" else "Paused", color = themeInk, fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("island-track"))
                artist?.let { Text(it, color = themeInk.copy(alpha = .72f), style = UnoType.footnote.tight,
                    maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            // The "playing" mark at the card's corner, as iOS shows it beside the track (only with artwork: without it the bars are the cover).
            if (art != null) { Spacer(Modifier.width(8.dp)); EqualizerBars(if (playing) tint else tint.copy(alpha = .55f), animate = playing) }
        }
        // The track's position, which can be tapped or dragged to seek (the interactive progress of HyperOS's island). Only when the
        // player reports a duration.
        if (progress != null && onSeek != null) SeekBar(progress, tint, onSeek, durationMs, playing = playing) else Spacer(Modifier.height(14.dp))
        Spacer(Modifier.height(2.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            MediaButton(Icons.Rounded.SkipPrevious, "Previous", onPrevious)
            // Play and pause is the card's one filled control, in the cover's colour, with the glyph in the island's black.
            MediaButton(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                if (playing) "Pause" else "Play", onPlayPause, tint = Color.Black, size = 48.dp, iconSize = 28.dp, fill = tint)
            MediaButton(Icons.Rounded.SkipNext, "Next", onNext)
        }
    }
}

/**
 * A tappable row with no background of its own on the open island: it dips a little under the finger. It is not clipped to a card's shape for its ripple, as
 * these rows were: their content runs to their edge, so the card's large corners cut the left of a music cover and the first letter of a notification's lines.
 */
@Composable
internal fun Modifier.islandRowPress(onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .98f else 1f, IslandThemes.active.spring(.55f, 700f), label = "island row press")
    return graphicsLayer { scaleX = scale; scaleY = scale }.clickable(interactionSource = source, indication = null, onClick = onClick)
}

/** A thin track position bar: tap to jump, drag to scrub, with the time played on its left and the time left on its right. The seek is sent once
 * the finger lifts.
 */
@Composable
internal fun SeekBar(progress: Float, tint: Color, onSeek: (Float) -> Unit, durationMs: Long? = null, playing: Boolean = false) {
    var width by remember { mutableFloatStateOf(1f) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    val shown = (dragging ?: progress).coerceIn(0f, 1f)
    val timeStyle = androidx.compose.ui.text.TextStyle(color = themeInk.copy(alpha = .6f), fontSize = 11.sp, fontFeatureSettings = "tnum")
    Row(Modifier.fillMaxWidth().height(14.dp), verticalAlignment = Alignment.CenterVertically) {
        // Digits of equal width (tnum), so the labels do not shimmer as the seconds change.
        if (durationMs != null && durationMs > 0) Text(MediaTimes.elapsed(shown, durationMs), style = timeStyle, maxLines = 1,
            modifier = Modifier.widthIn(min = 30.dp).testTag("island-elapsed"))
        Box(Modifier.weight(1f).fillMaxHeight().onSizeChanged { width = it.width.toFloat() }
            .pointerInput(Unit) { detectTapGestures { onSeek((it.x / width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(onDragStart = { dragging = (it.x / width).coerceIn(0f, 1f) },
                    onDragEnd = { dragging?.let(onSeek); dragging = null }, onDragCancel = { dragging = null }) { change, _ ->
                    dragging = (change.position.x / width).coerceIn(0f, 1f)
                }
            }.testTag("island-seek"), contentAlignment = Alignment.Center) {
            WavyTrack(shown, tint, themeInk.copy(alpha = .18f), wavy = playing && dragging == null)
        }
        if (durationMs != null && durationMs > 0) Text(MediaTimes.remaining(shown, durationMs), style = timeStyle, maxLines = 1,
            textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.widthIn(min = 34.dp).testTag("island-remaining"))
    }
}

/** Fraction along the current track for the seek bar, or null when the player reports no duration. */
internal fun mediaFraction(playing: Boolean, @Suppress("UNUSED_PARAMETER") tick: Long): Float? {
    val controller = NotificationFeed.nowPlaying?.controller ?: return null
    val state = controller.playbackState ?: return null
    val duration = controller.metadata?.getLong(android.media.MediaMetadata.METADATA_KEY_DURATION) ?: return null
    return MediaProgress.fraction(state.position, state.lastPositionUpdateTime, state.playbackSpeed, playing,
        android.os.SystemClock.elapsedRealtime(), duration)
}

/** The current track's length, or null when the player does not say. */
internal fun mediaDurationMs(): Long? =
    NotificationFeed.nowPlaying?.controller?.metadata?.getLong(android.media.MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0L }

internal fun mediaSeek(fraction: Float) {
    val controller = NotificationFeed.nowPlaying?.controller ?: return
    val duration = controller.metadata?.getLong(android.media.MediaMetadata.METADATA_KEY_DURATION) ?: return
    runCatching { controller.transportControls.seekTo(MediaProgress.seekTarget(fraction, 1f, duration)) }
}

/** The live call card: caller and elapsed time; tapping opens the phone app's call screen. */
@Composable
internal fun CallRow(call: OngoingCall, nowMs: Long, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(42.dp).clip(com.jake.duolauncher.appearance.ContinuousShape(12.dp))
        .clickable(onClick = onClick).testTag("island-call-row"), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Call, null, tint = IosGreen, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(call.caller, color = themeInk, style = UnoType.footnote.tight, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (call.incoming) stringResource(com.jake.duolauncher.R.string.call_incoming) else "On call · ${IslandClock.countdown((nowMs - call.startedAt).coerceAtLeast(0L))}",
                color = IosGreen, fontSize = 11.sp, maxLines = 1)
        }
        if (call.incoming) {
            call.decline?.let { no -> CallRowButton(stringResource(com.jake.duolauncher.R.string.call_decline), Color(0xFFFF453A), "island-call-decline") { runCatching { no.send() } } }
            call.answer?.let { yes ->
                val context = androidx.compose.ui.platform.LocalContext.current
                CallRowButton(stringResource(com.jake.duolauncher.R.string.call_answer), IosGreen, "island-call-answer") { sendTapAction(context, yes) }
            }
        }
        call.hangUp?.let { end ->
            // The call app's own hang-up action, sent as it would be from its notification.
            Box(Modifier.padding(end = 6.dp).height(26.dp).clip(Corner.pill).background(Color(0xFFFF453A))
                .clickable { runCatching { end.send() } }.padding(horizontal = 12.dp).testTag("island-call-end"),
                contentAlignment = Alignment.Center) { Text(stringResource(com.jake.duolauncher.R.string.end), color = themeInk, style = UnoType.caption1.tight, fontWeight = FontWeight.SemiBold) }
        }
        Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Open call", tint = themeInk.copy(alpha = .7f),
            modifier = Modifier.size(14.dp).padding(end = 4.dp))
    }
}

/** A small filled button on the call row (Answer, Decline). */
@Composable
private fun CallRowButton(label: String, fill: Color, tag: String, onClick: () -> Unit) {
    Box(Modifier.padding(end = 6.dp).height(26.dp).clip(Corner.pill).background(fill).clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 12.dp).testTag(tag), contentAlignment = Alignment.Center) {
        Text(label, color = Color.White, style = UnoType.caption1.tight, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun MediaButton(icon: ImageVector, label: String, onClick: () -> Unit, tint: Color = themeInk,
    size: androidx.compose.ui.unit.Dp = 44.dp, iconSize: androidx.compose.ui.unit.Dp = 24.dp, fill: Color? = null) {
    val haptic = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .84f else 1f, IslandThemes.active.spring(.55f, 700f), label = "media press")
    Box(Modifier.size(size).graphicsLayer { scaleX = scale; scaleY = scale }.clip(IslandThemes.active.controlShape())
        .clickable(interactionSource = source, indication = null) {
            UnoFeedback.play(Cue.TICK, haptic)
            onClick()
        }.then(if (fill != null) Modifier.background(fill) else Modifier), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/**
 * One of the open island's buttons (Search, Feed, Settings): a chip in the theme's control shape, filled faintly with the ink so it reads as a
 * button and not as loose text, that dips under the finger with the same spring as the media buttons. They used to be bare text with no
 * edge and no press, which made the bottom of the open island look unfinished. [modifier] lets a row share its width out evenly.
 */
@Composable
internal fun IslandAction(icon: ImageVector, label: String, showLabel: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .92f else 1f, IslandThemes.active.spring(.55f, 700f), label = "island action press")
    val chip = modifier.graphicsLayer { scaleX = scale; scaleY = scale }.clip(IslandThemes.active.controlShape())
        .background(themeInk.copy(alpha = if (pressed) .2f else if (showLabel) .12f else .1f))
        .clickable(interactionSource = source, indication = null, role = Role.Button) { UnoFeedback.play(Cue.TICK, haptic); onClick() }
    if (!showLabel) {
        Box(chip.size(40.dp).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = themeInk, modifier = Modifier.size(19.dp))
        }
        return
    }
    // Sized so the three still fit at PanelHeight.actionsFit's narrowest panel (about 85 dp a chip), which is where they drop to icons.
    Row(chip.height(36.dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)) {
        Icon(icon, null, tint = themeInk, modifier = Modifier.size(15.dp))
        Text(label, color = themeInk, style = UnoType.caption1.tight, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
    }
}

/** The open island's main action: a wide pill that reads as a search field, beside the round secondary buttons. Too narrow for its word, just the icon. */
@Composable
internal fun IslandSearchPill(label: String, showLabel: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .96f else 1f, IslandThemes.active.spring(.55f, 700f), label = "island search press")
    Row(modifier.height(40.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(IslandThemes.active.controlShape())
        .background(themeInk.copy(alpha = if (pressed) .22f else .14f))
        .clickable(interactionSource = source, indication = null, role = Role.Button) { UnoFeedback.play(Cue.TICK, haptic); onClick() }
        .then(if (showLabel) Modifier.padding(horizontal = 14.dp) else Modifier.semantics { contentDescription = label }),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (showLabel) Arrangement.spacedBy(8.dp) else Arrangement.Center) {
        Icon(Icons.Rounded.Search, null, tint = themeInk.copy(alpha = .85f), modifier = Modifier.size(18.dp))
        if (showLabel) Text(label, color = themeInk.copy(alpha = .85f), fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
    }
}

/**
 * The battery as a small drawn cell, the way the status bar draws one: an outline with a nub, filled to the level, green while charging and
 * red at 20% or less. On the card shown on plugging in, so the level reads at a glance and not only as a number.
 */
@Composable
internal fun BatteryGlyph(level: Int?, charging: Boolean, modifier: Modifier = Modifier) {
    val ink = themeInk
    val fill = when {
        charging -> IslandThemes.active.charging
        level != null && level <= 20 -> Color(0xFFFF453A)
        else -> ink
    }
    // Playful: the level eases to its value, and while charging the fill's leading edge ripples like liquid with a soft sheen sliding through it.
    val liquid = IslandThemes.active.playful && charging
    val shown by animateFloatAsState(((level ?: 0) / 100f).coerceIn(0f, 1f), tween(700), label = "battery level")
    val phase = if (liquid) {
        val t = rememberInfiniteTransition(label = "liquid")
        t.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(1800, easing = androidx.compose.animation.core.LinearEasing)), label = "liquid phase").value
    } else 0f
    androidx.compose.foundation.Canvas(modifier.size(width = 25.dp, height = 12.dp).testTag("island-battery-glyph")) {
        val nub = 2.dp.toPx()
        val stroke = 1.dp.toPx()
        val body = Size(size.width - nub - 1.dp.toPx(), size.height)
        val r = CornerRadius(3.5.dp.toPx())  // corner-ok: the battery glyph is drawn art, not a surface
        drawRoundRect(ink.copy(alpha = .45f), topLeft = Offset(stroke / 2f, stroke / 2f), size = Size(body.width - stroke, body.height - stroke),  // corner-ok: the battery glyph is drawn art, not a surface
            cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
        drawRoundRect(ink.copy(alpha = .45f), topLeft = Offset(body.width + 1.dp.toPx() - stroke / 2f, size.height * .32f),  // corner-ok: the battery glyph is drawn art, not a surface
            size = Size(nub, size.height * .36f), cornerRadius = CornerRadius(nub))  // corner-ok: the battery glyph is drawn art, not a surface
        val inset = 2.dp.toPx()
        val w = (body.width - 2 * inset) * shown
        if (w <= 0f) return@Canvas
        if (!liquid) {
            drawRoundRect(fill, topLeft = Offset(inset, inset), size = Size(w, body.height - 2 * inset), cornerRadius = CornerRadius(2.dp.toPx()))  // corner-ok: the battery glyph is drawn art, not a surface
            return@Canvas
        }
        val top = inset; val bottom = body.height - inset; val h = bottom - top
        // A full cell has no liquid surface to ripple: it is solid to the edge.
        val amp = if (shown >= .98f) 0f else (1.1.dp.toPx()).coerceAtMost(w / 3f)
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(inset, top)
            var y = top
            // The right edge, rippling down the cell.
            lineTo(inset + w - amp + amp * kotlin.math.sin(phase), top)
            while (y < bottom) { y = minOf(bottom, y + 1f); lineTo(inset + w - amp + amp * kotlin.math.sin(phase + (y - top) / h * 2f * Math.PI.toFloat()), y) }
            lineTo(inset, bottom); close()
        }
        clipPath(androidx.compose.ui.graphics.Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(inset, inset, body.width - inset, body.height - inset, CornerRadius(2.dp.toPx()))) }) {  // corner-ok: the battery glyph is drawn art, not a surface
            drawPath(path, fill)
            // The sheen: a lighter band that travels along the cell.
            val x = inset + (w * ((phase / (2f * Math.PI.toFloat())))) 
            drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = .35f), Color.Transparent), x - 4.dp.toPx(), x + 4.dp.toPx()),
                Offset(inset, top), Size(w, h))
        }
    }
}

/**
 * The seek bar's track: the part played is a gentle wave that drifts while music plays (Material 3 Expressive's wavy progress, which the
 * other Android islands use), and a straight line while paused or being dragged; the part to come is a faint straight line. The wave is
 * drawn, not composed, so it costs no recomposition while it moves.
 */
@Composable
private fun WavyTrack(fraction: Float, played: Color, rest: Color, wavy: Boolean) {
    val phase = if (wavy) {
        val t = rememberInfiniteTransition(label = "wave")
        t.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(1400, easing = androidx.compose.animation.core.LinearEasing)), label = "phase")
    } else null
    val amplitude by animateFloatAsState(if (wavy) 1f else 0f, tween(260), label = "wave amplitude")
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(10.dp)) {
        val y = size.height / 2f
        val stroke = IslandCards.progressStroke(3f).dp.toPx()
        val split = size.width * fraction.coerceIn(0f, 1f)
        val gap = if (split > 0f && split < size.width) 4.dp.toPx() else 0f
        // To come: a straight line from just past the played part to the end.
        if (split + gap < size.width) drawLine(rest, androidx.compose.ui.geometry.Offset(split + gap, y), androidx.compose.ui.geometry.Offset(size.width, y),
            strokeWidth = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        if (split <= 0f) return@Canvas
        val amp = 2.dp.toPx() * amplitude
        val wavelength = 18.dp.toPx()
        val p = phase?.value ?: 0f
        val path = androidx.compose.ui.graphics.Path()
        var x = 0f
        path.moveTo(0f, y + amp * kotlin.math.sin(p))
        while (x < split) {
            x = minOf(split, x + 2f)
            path.lineTo(x, y + amp * kotlin.math.sin(p + x / wavelength * 2f * Math.PI.toFloat()))
        }
        drawPath(path, played, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    }
}
