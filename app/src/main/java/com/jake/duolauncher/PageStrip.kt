package com.jake.duolauncher

import com.jake.duolauncher.island.*
import com.jake.duolauncher.appearance.*

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The page-dots capsule: My feed, one dot per Home page, All apps. With glass on it carries an
 * iOS 26-style selection lens. The lens rides the pager, so it glides between items as pages
 * scroll; resting a finger on the strip lifts it, and dragging along the strip scrubs through
 * the pages with the lens under the finger, magnifying the dot or icon it sits on.
 */
@Composable
internal fun PageStrip(
    pager: LauncherPager,
    homePages: Int,
    visibleHomePages: Int,
    showCompass: Boolean,
    glass: PageGlass?,
    onFeed: () -> Unit,
    onLibrary: () -> Unit,
    modifier: Modifier = Modifier,
    onBounds: (androidx.compose.ui.geometry.Rect) -> Unit = {},
) {
    val ink = rememberAdaptiveInk(glass?.tint ?: Glass, if (glass != null) .12f else .0f)
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dotsMode = visibleHomePages <= PageStripLayout.MAX_DOTS
    val widths = remember(showCompass, visibleHomePages) { PageStripLayout.widths(showCompass, visibleHomePages) }
    // The strip's own content is recorded so the lens can magnify the icons under it, not only the wallpaper.
    val content = rememberLayerBackdrop()
    val lensBackdrop = if (glass != null) rememberCombinedBackdrop(glass.backdrop, content) else null
    val pagesMoving = pager.state.isScrollInProgress
    val movingForRecord = androidx.compose.runtime.rememberUpdatedState(pagesMoving)
    var scrubbing by remember { mutableStateOf(false) }
    var scrubJob by remember { mutableStateOf<Job?>(null) }
    val lift by animateFloatAsState(if (scrubbing) 1f else 0f,
        UnoMotion.press(), label = "lens lift")

    Box(modifier.onGloballyPositioned { onBounds(it.boundsInRoot()) }
            .then(ink.track).then(if (glass != null) Modifier.liquidGlass(glass.backdrop,
            Corner.pill, glass.tint, kind = GlassKind.CLEAR, settings = glass.settings) else Modifier)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.CenterStart) {
        Row(Modifier
                // The lens magnifies a recording of this row. While the pages move the lens is swapped for a plain capsule and nothing draws
                // that recording, so Android lets it go; a vertical swipe on My feed or the App Library counts as the pages moving without
                // changing the page, so the row was never drawn (and recorded) again and the lens came back empty: no compass, no list glyph.
                // Reading the state here redraws the row, and so re-records it, whenever the lens comes or goes.
                .drawWithContent { movingForRecord.value; drawContent() }
                .then(if (lensBackdrop != null) Modifier.layerBackdrop(content) else Modifier)
                .then(if (dotsMode) Modifier.pointerInput(widths, showCompass) {
                    var last = -1
                    fun scrubTo(xPx: Float) {
                        val item = PageStripLayout.itemAt(xPx / density.density, widths)
                        if (item == last) return
                        last = item
                        val page = PageStripLayout.pageFor(item, showCompass)
                        scrubJob?.cancel()
                        scrubJob = scope.launch { pager.animateScrollToPage(page) }
                    }
                    // Initial pass, ahead of the buttons: once the finger has travelled past touch slop
                    // horizontally the drag is consumed, which cancels the button under it so a scrub
                    // never ends in an accidental tap. A press that never travels is left to the buttons.
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var scrubbingNow = false
                        last = -1
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (scrubbingNow) change.consume()
                                break
                            }
                            val dx = change.position.x - down.position.x
                            val dy = change.position.y - down.position.y
                            if (!scrubbingNow && kotlin.math.abs(dx) > viewConfiguration.touchSlop &&
                                kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                                scrubbingNow = true
                                scrubbing = true
                                scrubTo(down.position.x)
                            }
                            if (scrubbingNow) {
                                change.consume()
                                scrubTo(change.position.x)
                            }
                        }
                        scrubbing = false
                    }
                } else Modifier),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (showCompass) IconButton(onClick = onFeed, Modifier.size(PageStripLayout.ICON_DP.dp).testTag("feed-page-link")) {
                Icon(Icons.Rounded.Explore, androidx.compose.ui.res.stringResource(com.jake.duolauncher.R.string.my_feed), tint = ink.soft(.65f), modifier = Modifier.size(17.dp))
            }
            if (dotsMode) repeat(visibleHomePages) { index ->
                Box(Modifier.size(PageStripLayout.DOT_DP.dp).clip(CircleShape)
                    .clickable { scope.launch { pager.animateScrollToPage(index) } }
                    .semantics { contentDescription = if (index == homePages) "New home page" else "Home page ${index + 1}" },
                    contentAlignment = Alignment.Center) {
                    if (index == homePages) Icon(Icons.Rounded.Add, null, tint = ink.color, modifier = Modifier.size(14.dp))
                    else Box(Modifier.size(if (index == pager.currentPage) 6.dp else 4.dp)
                        .background(ink.color.copy(alpha = if (index == pager.currentPage) 1f else .4f), CircleShape))
                }
            } else Text("${minOf(pager.currentPage + 1, homePages)} / $homePages", color = ink.color, style = UnoType.caption1)
            IconButton(onClick = onLibrary, Modifier.size(PageStripLayout.ICON_DP.dp).testTag("library-page-link")) {
                Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, "App Library page",
                    tint = ink.color.copy(alpha = if (pager.currentPage == visibleHomePages) 1f else .6f),
                    modifier = Modifier.size(17.dp))
            }
        }
        if (glass != null && lensBackdrop != null && dotsMode) {
            val lensWidthPx = PageStripLayout.LENS_WIDTH_DP * density.density
            Box(Modifier
                // Read in the placement lambda, so a scrolling pager moves the lens without recomposing the strip.
                .offset {
                    val center = PageStripLayout.centerAt(pager.position, widths, showCompass) * density.density
                    IntOffset((center - lensWidthPx / 2f).roundToInt(), 0)
                }
                .size(PageStripLayout.LENS_WIDTH_DP.dp, PageStripLayout.LENS_HEIGHT_DP.dp)
                // While the pages move the lens is a plain pale capsule: a glass lens that glides with the swipe redid its backdrop and its
                // effects every frame, one of the costs that made a page swipe miss a quarter of its frames. It is the glass lens again once
                // the pages settle, or whenever a finger is on the strip.
                .then(if (pagesMoving && !scrubbing) Modifier.clip(Corner.pill).background(androidx.compose.ui.graphics.Color.White.copy(alpha = .22f))
                    else Modifier.glassLens(lensBackdrop, Corner.pill, lift = lift, settings = glass.settings))
                .testTag("page-lens"))
        }
    }
}

/**
 * The iOS layout's Search pill: a small clear-glass capsule above the dock with a magnifier and "Search", which opens search. As on iOS 16 and
 * later it stands in for the page dots while Home is still, and the dots take its place while the pages are moving (see the caller).
 */
@Composable
internal fun HomeSearchPill(glass: PageGlass?, height: androidx.compose.ui.unit.Dp, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val ink = rememberAdaptiveInk(glass?.tint ?: Glass, if (glass != null) .12f else .0f)
    Row(modifier.height(height).then(ink.track)
        .then(if (glass != null) Modifier.liquidGlass(glass.backdrop, Corner.pill, glass.tint, kind = GlassKind.CLEAR, settings = glass.settings)
            else Modifier.background(Glass.copy(alpha = .3f), Corner.pill))
        .clip(Corner.pill).clickable(onClick = onClick).padding(horizontal = 16.dp)
        .testTag("home-search-pill"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(androidx.compose.material.icons.Icons.Rounded.Search, null, tint = ink.color, modifier = Modifier.size(15.dp))
        Text(androidx.compose.ui.res.stringResource(com.jake.duolauncher.R.string.home_search), color = ink.color, style = UnoType.footnote, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
    }
}
