package com.jake.duolauncher.island

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jake.duolauncher.appearance.Aesthetic
import com.jake.duolauncher.appearance.AestheticRules
import com.jake.duolauncher.appearance.Corner
import com.jake.duolauncher.appearance.DuoAppearanceRuntime
import com.jake.duolauncher.appearance.GlassKind
import com.jake.duolauncher.appearance.LocalPageGlass
import com.jake.duolauncher.appearance.SurfaceMaterial
import com.jake.duolauncher.appearance.UnoAesthetic
import com.jake.duolauncher.appearance.UnoType
import com.jake.duolauncher.appearance.cardSurface
import com.jake.duolauncher.appearance.liquidGlass
import kotlinx.coroutines.delay

/**
 * Notifications with the phone turned sideways. The island is the camera's cover and stays on it, turned with the phone (a camera on a side
 * edge), so a new notification does not open the island: a glass card in the launcher's look drops from the top of the screen instead,
 * whichever way up the phone is held, and goes again after its time, on a swipe up, or when it is tapped (which opens it).
 */
internal object LandscapeNoticeRules {
    /** Whether [peek] goes to the top card rather than the island: with the camera on a side edge, a notification (not a long press's
     *  quick-actions card, an activity's card, a call, or a turn-by-turn direction, which belong to the island and pull out from it: a
     *  phone in a car mount is the commonest sideways phone, and the next turn needs the island's large card, not a small one). */
    fun toTopCard(cameraOnSide: Boolean, peek: PeekNotification): Boolean =
        cameraOnSide && !peek.quickActions && peek.kind == null && !peek.chargingCard && !peek.navigation

    /** The card's width: most of a phone's short side, never a wide slab across a landscape screen. */
    fun widthDp(screenWidthDp: Float): Float = minOf(460f, screenWidthDp - 32f).coerceAtLeast(240f)
}

/**
 * The top card, when there is one ([IslandRuntime.landscapeCard]). Home draws it in its own window, and the island's overlay in a small window
 * of its own over other apps (see IslandOverlayHost); [onOpen] opens the notification.
 */
@Composable
internal fun LandscapeNoticeLayer(modifier: Modifier = Modifier, onOpen: (PeekNotification) -> Unit) {
    val card = IslandRuntime.landscapeCard
    val key = IslandRuntime.landscapeCardKey
    var shown by remember { mutableStateOf<PeekNotification?>(null) }
    if (card != null) shown = card
    // Goes after its own time, as the island's card does.
    LaunchedEffect(key) {
        val c = IslandRuntime.landscapeCard ?: return@LaunchedEffect
        delay(c.seconds.coerceAtLeast(2) * 1000L)
        if (IslandRuntime.landscapeCardKey == key) IslandRuntime.dismissLandscapeCard()
    }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(card != null, enter = slideInVertically(tween(260)) { -it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(220)) { -it } + fadeOut(tween(180))) {
            shown?.let { LandscapeNoticeCard(it, onOpen = { onOpen(it); IslandRuntime.dismissLandscapeCard() }) }
        }
    }
}

@Composable
private fun LandscapeNoticeCard(peek: PeekNotification, onOpen: () -> Unit) {
    val dark = DuoAppearanceRuntime.dark
    val ink = if (dark) Color.White else Color(0xFF0B0B0D)
    val shape = Corner.large
    val screenWidthDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.toFloat()
    Row(Modifier.statusBarsPadding().padding(top = 8.dp).widthIn(max = LandscapeNoticeRules.widthDp(screenWidthDp).dp).fillMaxWidth()
        .noticeGlass(shape)
        .clip(shape)
        .pointerInput(peek) { detectVerticalDragGestures { _, drag -> if (drag < -8f) IslandRuntime.dismissLandscapeCard() } }
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onOpen)
        .padding(horizontal = 14.dp, vertical = 12.dp)
        .semantics { liveRegion = LiveRegionMode.Polite }.testTag("landscape-notice"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        peek.icon?.let { Image(it.asImageBitmap(), null, Modifier.size(36.dp).clip(Corner.icon)) }
        Column(Modifier.weight(1f)) {
            Text(peek.appLabel, color = ink.copy(alpha = .7f), style = UnoType.caption1, maxLines = 1, overflow = TextOverflow.Ellipsis)
            peek.title?.let { Text(it, color = ink, style = UnoType.subheadline, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            peek.text?.let { Text(it, color = ink.copy(alpha = .85f), style = UnoType.footnote, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/**
 * The card's material, by the launcher's look (see [Aesthetic]). On Home, where the wallpaper can be bent, it is the look's own panel glass.
 * Over another app nothing behind can be read (Android lets no app see another's window), so frosted and hyper glass are drawn as their
 * tint and edge alone, heavy enough to read on anything: a soft opaque frost, or hyper glass's dark pane with its fine border; Standard is the
 * card either way.
 */
@Composable
private fun Modifier.noticeGlass(shape: Shape): Modifier {
    val glass = LocalPageGlass.current
    val dark = DuoAppearanceRuntime.dark
    if (glass != null) return liquidGlass(glass.backdrop, shape, glass.tint, kind = GlassKind.REGULAR, settings = glass.settings)
    return when (UnoAesthetic.material(GlassKind.REGULAR)) {
        SurfaceMaterial.CARD, SurfaceMaterial.CLEAR_GLASS -> cardSurface(shape, if (dark) Color.Black else Color.White)
        SurfaceMaterial.FROSTED_GLASS -> this
            .background(if (dark) Color(0xFF2A2B30).copy(alpha = .94f) else Color(0xFFF4F4F7).copy(alpha = .94f), shape)
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) .10f else .30f), Color.Transparent)), shape)
            .border(1.dp, Color.White.copy(alpha = if (dark) .22f else .7f), shape)
        SurfaceMaterial.HYPER -> this
            .background(if (dark) Color(0xFF16171B).copy(alpha = .92f) else Color(0xFFE9EAF0).copy(alpha = .92f), shape)
            .border(1.dp, Color.White.copy(alpha = .28f), shape)
    }
}
