package com.jake.duolauncher.search

import com.jake.duolauncher.appearance.MarkKind
import com.jake.duolauncher.appearance.Marks
import com.jake.duolauncher.appearance.ShapedMark
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.offset
import android.util.Log
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.res.stringResource
import com.jake.duolauncher.island.*
import com.jake.duolauncher.feed.*
import com.jake.duolauncher.appearance.*

import com.jake.duolauncher.*
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.layout
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawWithCache
import kotlinx.coroutines.withContext

/** The panel's maximum height: 560 dp minus the requested ~25 px (24 dp — the closest 8 dp-grid step), so a
 * search reads as the island grown larger rather than a sheet. The results list scrolls inside it. */
private const val SPOTLIGHT_MAX_HEIGHT_DP = 536f

/** The bottom strip of the panel where a swipe up closes it (a 48 dp touch target, mirroring the island's swipe-up-close). */
private val SPOTLIGHT_SWIPE_CLOSE_ZONE = 48.dp

/** What the swipe-up-close is heading for: the panel's emerge progress (1 = fully open, 0 = collapsed into the pill), and
 * whether the finger is driving it (dragging snaps 1:1; releasing springs back to 1 = open, or is held where the finger left it
 * when the swipe closes). One value so the gesture can change both without an intermediate state. */
private data class SpotlightSwipe(val progress: Float, val dragging: Boolean,
    /** For a release that closes: the panel's speed at the release, in progress per second (negative, toward the pill). */
    val velocity: Float = 0f)

/** Ranking for Spotlight's app results. Pure, so it is unit-tested. */
internal object SpotlightRank {
    const val MAX_APPS = 6
    const val MAX_FEED = 4
    const val MAX_SUGGESTED = 4

    /** How a label matches a query, best first. [NONE] drops the app from the results. */
    enum class Tier { PREFIX, WORD_PREFIX, INITIALS, CONTAINS, FUZZY, TYPO, NONE }

    private fun words(label: String): List<String> {
        // "YouTube Music" -> you, tube, music: split on separators and on lower-to-upper humps.
        val spaced = label.replace(Regex("""([a-z0-9])([A-Z])"""), "$1 $2")
        return spaced.lowercase().split(' ', '-', '.', '_', '/').filter { it.isNotEmpty() }
    }

    /** Whether an app's description ([alias]) matches [query]: three letters at least, or one or two would find nearly every app. The App
     *  Library uses the same rule, so both searches find the same apps. */
    fun matchesAlias(alias: String?, query: String): Boolean {
        val q = query.trim()
        return alias != null && q.length >= 3 && alias.contains(q, ignoreCase = true)
    }

    fun tier(label: String, query: String, alias: String? = null): Tier {
        val q = query.trim().lowercase().replace(" ", "")
        if (q.isEmpty()) return Tier.NONE
        val l = label.lowercase()
        val squashed = l.replace(" ", "")
        val parts = words(label)
        return when {
            l.startsWith(query.trim().lowercase()) || squashed.startsWith(q) -> Tier.PREFIX
            parts.any { it.startsWith(q) } -> Tier.WORD_PREFIX
            // "ytm" finds YouTube Music, "gm" Google Maps: the query is a run of leading letters of the words.
            q.length >= 2 && parts.size >= 2 && initialsMatch(parts, q) -> Tier.INITIALS
            l.contains(q) || squashed.contains(q) -> Tier.CONTAINS
            // The app's own description, so "notes" finds Mentat: a plain-language alias beneath the Dune name. Three letters
            // at least, or "a" would pull in every app whose description contains it.
            matchesAlias(alias, query) -> Tier.CONTAINS
            // Only for longer queries, or two letters would match half the drawer.
            q.length >= 3 && isSubsequence(q, squashed) -> Tier.FUZZY
            // A single slip still finds the app: "gogle" for Google, "calndar" for Calendar. Short queries stay strict.
            typo(q, parts, squashed) -> Tier.TYPO
            else -> Tier.NONE
        }
    }

    /** The span of [query] that appears literally in [label], to bold in the row; null when the match is initials/fuzzy/typo. */
    fun highlightRange(label: String, query: String): IntRange? {
        val q = query.trim()
        if (q.isEmpty()) return null
        val at = label.lowercase().indexOf(q.lowercase())
        return if (at >= 0) at until (at + q.length) else null
    }

    private fun initialsMatch(parts: List<String>, q: String): Boolean {
        var at = 0
        for (part in parts) {
            if (at >= q.length) break
            var taken = 0
            while (at + taken < q.length && taken < part.length && part[taken] == q[at + taken]) taken++
            if (taken == 0) return false
            at += taken
        }
        return at == q.length
    }

    private fun isSubsequence(q: String, text: String): Boolean {
        var at = 0
        for (c in text) if (at < q.length && c == q[at]) at++
        return at == q.length
    }

    /** Whether [q] is a near-miss of the label: one cheap slip (a swap, a doubled letter, one edit) for short queries,
     * a little more for longer ones. Kept here rather than in the keyboard package so Search does not depend on the
     * dictionary-backed [com.jake.duolauncher.keyboard.WordEngine]. */
    private fun typo(q: String, parts: List<String>, squashed: String): Boolean {
        if (q.length < 4) return false
        val budget = if (q.length <= 5) 1.0 else 1.5
        return parts.any { editCost(q, it, budget) <= budget } || editCost(q, squashed, budget) <= budget
    }

    /** Damerau-Levenshtein distance favouring the same cheap slips the keyboard does (a swap of two letters, a doubled or
     * undoubled letter) with plain substitution costs. Returns above [limit] as soon as it cannot finish within it. */
    private fun editCost(a: String, b: String, limit: Double): Double {
        val n = a.length; val m = b.length
        if (kotlin.math.abs(n - m) > limit) return limit + 1
        var prevPrev = DoubleArray(m + 1); var prev = DoubleArray(m + 1) { it.toDouble() }; var cur = DoubleArray(m + 1)
        for (i in 1..n) {
            cur[0] = i.toDouble()
            var rowMin = cur[0]
            for (j in 1..m) {
                val sub = if (a[i - 1] == b[j - 1]) 0.0 else 1.0
                val missing = if ((j >= 2 && b[j - 1] == b[j - 2]) || (j < m && b[j - 1] == b[j])) 0.5 else 1.0
                val extra = if (a[i - 1] == a.getOrNull(i - 2) || a[i - 1] == a.getOrNull(i)) 0.5 else 1.0
                var v = minOf(minOf(prev[j] + extra, cur[j - 1] + missing), prev[j - 1] + sub)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, prevPrev[j - 2] + 0.8)
                cur[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > limit) return limit + 1
            val t = prevPrev; prevPrev = prev; prev = cur; cur = t
        }
        return prev[m]
    }

    /** Frecency: launches count for more when recent. A launch loses half its weight every [HALF_LIFE_DAYS] days. */
    const val HALF_LIFE_DAYS = 14.0
    /** At or below this, an app is treated as "not really used": it can still match, but it never crowds out a daily driver. */
    const val SUGGESTION_FRECENCY = .05
    fun frecency(count: Int, lastLaunchMs: Long, nowMs: Long): Double {
        if (count <= 0) return 0.0
        val ageDays = ((nowMs - lastLaunchMs).coerceAtLeast(0L)) / 86_400_000.0
        return count * Math.pow(0.5, ageDays / HALF_LIFE_DAYS)
    }

    /**
     * An app you have not launched enough to matter is demoted one tier, so a daily-used app whose name merely *contains* the
     * word ("maps" → "Organic Maps") can outrank a never-used app that merely *starts* with it. The boundary is one tier only:
     * a demoted prefix never falls below a used word-prefix by more than its own merit, and a typo match is never demoted away.
     */
    fun effectiveTier(tier: Tier, used: Boolean): Tier = if (used) tier else when (tier) {
        Tier.PREFIX -> Tier.WORD_PREFIX
        Tier.WORD_PREFIX -> Tier.INITIALS
        Tier.INITIALS -> Tier.CONTAINS
        Tier.CONTAINS -> Tier.FUZZY
        else -> tier
    }

    /**
     * Best match first: how the name matches (with a frecency-aware adjustment for never-used apps), then how often and
     * recently you open the app, then alphabetical. A blank query matches nothing (see [suggested] for what Spotlight offers
     * before you type).
     */
    fun <T> apps(apps: List<T>, query: String, label: (T) -> String, frecency: (T) -> Double = { 0.0 }, alias: (T) -> String? = { null }): List<T> {
        if (query.isBlank()) return emptyList()
        return apps.map { it to tier(label(it), query, alias(it)) }.filter { it.second != Tier.NONE }
            .sortedWith(compareBy<Pair<T, Tier>>(
                { effectiveTier(it.second, frecency(it.first) > SUGGESTION_FRECENCY) },
                { -frecency(it.first) },
                { label(it.first).lowercase() }))
            .map { it.first }.take(MAX_APPS)
    }

    /** What to offer before anything is typed: the apps you open most, if you have opened any. */
    fun <T> suggested(apps: List<T>, frecency: (T) -> Double): List<T> =
        apps.filter { frecency(it) > SUGGESTION_FRECENCY }.sortedByDescending(frecency).take(MAX_SUGGESTED)

    /** Saved feed entries whose title or summary mentions every word of the query. */
    fun feed(entries: List<FeedEntry>, query: String): List<FeedEntry> {
        val words = query.trim().lowercase().split(' ').filter { it.length >= 2 }
        if (words.isEmpty()) return emptyList()
        return entries.filter { e -> val text = (e.title + " " + e.summary).lowercase(); words.all { it in text } }.take(MAX_FEED)
    }
}

/**
 * How the search panel grows out of the island. At [progress] 0 the panel is exactly the island's body where it was (the open island, if search
 * was opened from it; the pill otherwise); at 1 it is the full panel. On the way out it shrinks into the settled pill, exactly where the island
 * draws it, so the island takes over without a jump.
 *
 * It is a real change of shape: the panel's outline moves from one rectangle to the other, with the island's own corner rule at every size, and
 * the content stays where it will be and is uncovered. It used to be the finished panel scaled down to the pill's size, a different amount each
 * way, which squashed its corners flat (a pill-sized panel had nearly square corners) and squeezed the text, and it grew from a pill drawn without
 * the status bar grid's edges, a few dp off the real island.
 */
/** The look of the search bar the island becomes. */
internal object SpotlightBar {
    /** The card's height following its results as the query changes: quick enough to keep up with typing, and settling without a bounce. */
    val cardResize = androidx.compose.animation.core.spring<IntSize>(dampingRatio = .92f, stiffness = 420f, visibilityThreshold = IntSize(1, 1))

    /** A row arriving, going or moving as the results change, so they do not pop while the card is resizing. */
    val rowFadeIn = androidx.compose.animation.core.tween<Float>(170, delayMillis = 40)
    val rowFadeOut = androidx.compose.animation.core.tween<Float>(90)
    val rowMove = androidx.compose.animation.core.spring<androidx.compose.ui.unit.IntOffset>(dampingRatio = .92f, stiffness = 420f,
        visibilityThreshold = androidx.compose.ui.unit.IntOffset(1, 1))
    /** The search bar's text: larger than a result row's, since it is the one thing in the bar. */
    val fieldStyle get() = UnoType.callout.copy(fontSize = 21.sp, lineHeight = 26.sp)

    /** The bar's fill, down its height: solid black to the bottom of the camera's band ([solidTo], 0 to 1), so the camera stays hidden, then thinning into the glass under it.
     *  Enough stays at the bottom for white text to read on a bright wallpaper. With no glass behind it, it stays black. */
    fun barFill(solidTo: Float, hasGlass: Boolean): androidx.compose.ui.graphics.Brush =
        if (!hasGlass) androidx.compose.ui.graphics.SolidColor(Color.Black)
        else androidx.compose.ui.graphics.Brush.verticalGradient(*barStops(solidTo))

    /** [barFill] with no glass under it (search over another app): it thins less, since nothing frosts the page behind the white text. */
    fun seeThroughFill(solidTo: Float): androidx.compose.ui.graphics.Brush {
        val s = solidTo.coerceIn(0f, .98f)
        return androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Black, s to Color.Black,
            (s + (1f - s) * .55f).coerceAtMost(.99f) to Color.Black.copy(alpha = .86f), 1f to Color.Black.copy(alpha = .72f))
    }

    /** The ramp of [barFill], which the open island's body shares so the two are the same glass: [fill] solid to [solidTo], then thinning. */
    fun barStops(solidTo: Float, fill: Color = Color.Black): Array<Pair<Float, Color>> {
        val s = solidTo.coerceIn(0f, .98f)
        return arrayOf(0f to fill, s to fill, (s + (1f - s) * .55f).coerceAtMost(.99f) to fill.copy(alpha = .68f), 1f to fill.copy(alpha = .42f))
    }
}

internal object SpotlightEmerge {
    /** The panel's outline at [progress], from [start] (the island's body, in the panel's own px) to the whole [panel]. */
    fun rect(progress: Float, start: PxRect, panel: PxRect): PxRect = IslandMorph.lerp(start, panel, progress.coerceIn(0f, 1f))

    /**
     * How far an element [depth] of the way down the panel (0 the search field at the top, 1 the bottom) has come out, at [progress]: none until
     * the outline has room for it, then eased in over [REVEAL_SPAN]. Each starts a little later the lower it sits, so the field comes out of
     * the island first and the rows follow it down the panel, all of them there by the time it is open; closing, they go back bottom first.
     * They all used to fade in together over the second half, which read as a finished page appearing, not one being drawn out of the island.
     */
    fun reveal(progress: Float, depth: Float): Float { val u = phase(progress, depth); return 1f - (1f - u) * (1f - u) * (1f - u) }

    /** Where an element is on its way into place (for its drop and its size): as [reveal], but it runs a touch past and settles back, so it lands
     *  rather than stops. */
    fun settle(progress: Float, depth: Float): Float {
        val v = phase(progress, depth) - 1f
        return 1f + (SETTLE + 1f) * v * v * v + SETTLE * v * v
    }

    private fun phase(progress: Float, depth: Float): Float =
        ((progress - (REVEAL_FIRST + REVEAL_STAGGER * depth.coerceIn(0f, 1f))) / REVEAL_SPAN).coerceIn(0f, 1f)
    private const val REVEAL_FIRST = .18f
    private const val REVEAL_STAGGER = .4f
    private const val REVEAL_SPAN = .42f
    private const val SETTLE = 1.4f

    /**
     * How much longer search takes to open than the island does, on top of the island's own tempo ([com.jake.duolauncher.island.IslandMotion.TEMPO]):
     * it grows into a panel several times the open island's height in about the same time, so it moved several times as far each frame and
     * read as quicker and jumpier than the island. Its outline's stiffness is divided by the square of this ([outlineOpenStiffness]) and the
     * contents' clock ([CONTENT_MS]) runs this much longer.
     */
    const val OPEN_TEMPO = 1.3f

    /** The outline's opening spring stiffness: Uno's open spring at the island's tempo, and [OPEN_TEMPO] slower again. */
    fun outlineOpenStiffness(): Float =
        com.jake.duolauncher.island.IslandMotion.tempoStiffness(com.jake.duolauncher.appearance.UnoMotion.OPEN_STIFFNESS) / (OPEN_TEMPO * OPEN_TEMPO)

    /**
     * The contents come out on their own clock, over this long, while the outline springs open (about 290 ms, see [OPEN_TEMPO]): timed off the outline itself,
     * even staggered, the whole cascade was over in a few frames and read as the page appearing at once. Closing follows the outline (see
     * [Spotlight]'s contentProgress), so a swipe up takes the contents with it.
     */
    const val CONTENT_MS = 806

    /**
     * Closing is the opening in reverse: the contents run their clock back down over [CLOSE_CONTENT_MS], so the bottom rows go first and the
     * field last, each shrinking, fading and rising back toward the island; the outline holds for [OUTLINE_CLOSE_DELAY_MS] and then shrinks into
     * the pill over [OUTLINE_CLOSE_MS], so it is still drawing them in as the field goes. They used to stay put while the outline closed over
     * them in a few frames, which read as the page being cut away rather than taken back.
     */
    const val CLOSE_CONTENT_MS = 310
    const val OUTLINE_CLOSE_DELAY_MS = 155
    const val OUTLINE_CLOSE_MS = 390

    /**
     * Closing is a spring rather than a timed curve: it starts from wherever the panel is, at whatever speed it is moving (a flick up keeps its
     * pace into the collapse), and settles into the pill. Critically damped, so it never shrinks past the pill and back. The stiffness gives
     * about the old close's length (~400 ms) from fully open at rest. Used by Home's search and by search over an app.
     */
    const val CLOSE_STIFFNESS = 300f
    fun <T> closeSpring(visibilityThreshold: T? = null) =
        androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = CLOSE_STIFFNESS, visibilityThreshold = visibilityThreshold)

    /** How far above its place an element is while it comes out ([settle]), in dp: it drops out of the island, the lower ones from further. */
    fun dropDp(settle: Float, depth: Float): Float = -(1f - settle) * (10f + 16f * depth.coerceIn(0f, 1f))

    /** The search field widens from the pill's width to its own as it comes out ([settle]; its share of its own width). */
    fun fieldWidth(settle: Float): Float = .78f + .22f * settle
}

/**
 * [SpotlightEmerge.reveal] on an element of the panel: it fades in, drops into its place and settles to full size as the panel grows, timed by how
 * far down the panel ([panelTop], [panelHeight], window px) it sits; [field] also widens it from the pill's width. Read in the draw phase only,
 * so the growth redraws and never recomposes.
 */
private fun Modifier.emerging(on: Boolean, progress: () -> Float, panelTop: () -> Float, panelHeight: () -> Float, field: Boolean = false): Modifier {
    if (!on) return this
    return this.then(Modifier.composed {
        var top by remember { mutableFloatStateOf(0f) }
        Modifier.onGloballyPositioned { top = it.positionInWindow().y }.graphicsLayer {
            val h = panelHeight()
            val depth = if (h > 0f) (top - panelTop()) / h else 0f
            val p = progress()
            alpha = SpotlightEmerge.reveal(p, depth)
            val m = SpotlightEmerge.settle(p, depth)
            translationY = SpotlightEmerge.dropDp(m, depth).dp.toPx()
            val s = .94f + .06f * m
            scaleX = if (field) SpotlightEmerge.fieldWidth(m) else s; scaleY = s
            transformOrigin = TransformOrigin(.5f, 0f)
        }
    })
}

/** What [emerging] reads, handed down to the panel's rows and headers so each comes out on its own. Null outside search (the App Library shares
 *  HandoffRow), where nothing emerges. */
private class EmergeSource(val on: Boolean, val progress: () -> Float, val panelTop: () -> Float, val panelHeight: () -> Float)
private val LocalEmerge = staticCompositionLocalOf<EmergeSource?> { null }

/** [emerging] with what search handed down, or nothing outside it. */
@Composable
private fun Modifier.emergingHere(field: Boolean = false): Modifier =
    LocalEmerge.current?.let { emerging(it.on, it.progress, it.panelTop, it.panelHeight, field) } ?: this

/** What the search key should do, decided pure so it is unit-tested: the top app (as on iOS), else the typed action,
 * else the first contact for "call"/"text", else the Ask Qwen row if it is offered, else a web search of the words. */
internal object SpotlightEnter {
    enum class Route { APP, QUICK, CONTACT, ASK, WEB, NONE }
    fun route(hasApps: Boolean, hasQuick: Boolean, hasContacts: Boolean, queryBlank: Boolean, hasAsk: Boolean = false): Route = when {
        hasApps -> Route.APP
        hasQuick -> Route.QUICK
        hasContacts -> Route.CONTACT
        hasAsk && !queryBlank -> Route.ASK
        !queryBlank -> Route.WEB
        else -> Route.NONE
    }
}

/** What to say when "call"/"text" can't find anyone. */
internal object ContactHint {
    const val OFF = "Turn on Contacts in search to call or text by name"
    fun none(name: String) = "No contact matches “$name”."
}

/** Where an Ask Qwen request is: thinking, an action to offer as a row (with what it resolved to), or an answer streaming in. */
private sealed interface AskView {
    data object Thinking : AskView
    class Act(val action: QuickAction, val app: AppEntry? = null, val contacts: List<ContactPhone> = emptyList()) : AskView
    /** [search]: what a "Search the web" row under the card would look for, or null for no row. [awaiting]: the text is a question
     *  from the agent that the next words typed can answer. */
    data class Answer(val text: String, val done: Boolean, val error: String? = null, val search: String? = null, val awaiting: Boolean = false,
        /** The words came from the person's remote model, not from the phone. Only ever true for an answer to a question. */
        val remote: Boolean = false) : AskView
    /** What was asked is understood but can't be done here ([why]); [settings]: turning something on in search settings would fix it. */
    data class Info(val why: String, val settings: Boolean = false) : AskView
    /** A plan that leaves the phone: the exact steps, waiting for a yes. */
    class Steps(val steps: List<String>, val unsure: Boolean = false) : AskView
    /** What the agent did, in one sentence, and whether it can be taken back. */
    data class Done(val summary: String, val canUndo: Boolean, /** The plan was written by the person's remote model. */ val remote: Boolean = false) : AskView
}

/** Search from anywhere on Home: a panel that grows out of the island over whatever page you are on. One box finds apps, contacts (if you
 * turned that on), answers to sums and conversions, and headlines you already saved from your feeds. Nothing leaves
 * the device, and it never touches the web.
 */
@Composable
internal fun Spotlight(
    glass: PageGlass?,
    apps: List<AppEntry>,
    hiddenApps: Set<String>,
    feedEntries: List<FeedEntry>,
    contactsEnabled: Boolean,
    handoff: HandoffResolver,
    onLaunch: (AppEntry) -> Unit,
    modifier: Modifier = Modifier,
    /** Launches with the app icon's place in the window, so the app opens out of the icon as it does from Home; null uses [onLaunch]. */
    onLaunchFrom: ((AppEntry, android.graphics.Rect?) -> Unit)? = null,
    onOpenFeedLink: (String) -> Unit,
    onOpenContact: (ContactResult) -> Unit,
    onDismiss: () -> Unit,
    /** 0 = the island's body, 1 = fully open; driven by the caller's enter/exit transition, and read only where the panel draws. */
    progress: () -> Float = { 1f },
    /** True from the moment Spotlight is opened until the moment its close begins (the open/close
     *  decision, not the animation progress). Drives focus and the keyboard, so the keyboard is
     *  requested on the same frame the emerge starts and hidden as the dismiss starts. */
    visible: Boolean = true,
    /** The settled island pill, as drawn, that the panel shrinks back into (null without an island: the panel then grows from the top edge). */
    pill: IslandFrame? = null,
    /** Where the island's body was when search opened (the open island, if it was opened from there); it grows out of this. Null: the pill. */
    from: IslandFrame? = null,
    /** The slot of a Note widget on Home, if one is placed; the "note" action writes to it. */
    noteSlot: Int? = null,
    checklistSlot: Int? = null,
    /** Whether Focus is on right now, for "focus on"/"focus off" to know if there is anything to do. */
    focusOn: () -> Boolean = { false },
    /** Flips Focus (and its ringer change), as the control panel does. */
    onToggleFocus: () -> Unit = {},
    /** Uno Lab's assistant, when the person switched it on and Lab is installed; null hides Ask Qwen and binds nothing. */
    assistant: AssistantClient? = null,
    /** Opens Launcher settings at Search (to turn contacts on for "call"/"text"). */
    onOpenSearchSettings: () -> Unit = {},
    /** What the phone's facts are read from, for the assistant (null: questions go without them). */
    contextEnv: com.jake.duolauncher.search.context.ContextEnv? = null,
    /** Whether opening the panel takes the keyboard. A floating host that focuses its field before Compose has placed the panel makes the
     *  field's scroll-to-caret throw, so it leaves the field for a tap instead. */
    autoFocus: Boolean = true,
    /** A query to start with, and whether to press Ask Qwen on it: how the device tests drive the panel without taps. */
    initialQuery: String? = null,
    autoAsk: Boolean = false,
    /** No glass to draw (search over another app, whose pixels can't be sampled): the bar still thins from black into what is behind it,
     *  and the card is a translucent dark sheet, so the page shows through as Home does through its glass. */
    seeThrough: Boolean = false,
    /** Given Back's first step while search is on screen (clear what is typed; true if there was anything), and null when it goes. */
    onBackStep: ((() -> Boolean)?) -> Unit = {},
    /** Told whether anything is typed, for a back gesture to know whether it would close search or only clear the field. */
    onTyped: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf(initialQuery.orEmpty()) }
    // The conversation: search's card grown to the whole panel, with what was said before above the turn in flight. [chatPull] is how far
    // a finger has pulled the handle (dp) while it is held, so the card grows under it before it is let go.
    var chatOpen by remember { mutableStateOf(false) }
    var chatPull by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var chatListing by remember { mutableStateOf(false) }
    // What is being typed in the conversation's own field. It is not the search query: the turn on screen is tied to the query (a
    // different one typed in search puts the answer away), so typing the next message there took the last answer off the screen and
    // drew it again, at every letter.
    var chatDraft by remember { mutableStateOf("") }
    // Search opens as search: the conversation is a pull away each time, not where it was left.
    LaunchedEffect(visible) { if (!visible) { chatOpen = false; chatPull = 0f; chatListing = false; chatDraft = "" } }
    androidx.compose.runtime.SideEffect { onTyped(query.isNotEmpty()) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        // Back steps out one thing at a time: what is typed, then the conversation, then search.
        onBackStep { if (chatOpen && chatDraft.isNotEmpty()) { chatDraft = ""; true } else if (query.isNotEmpty()) { query = ""; true } else if (chatListing) { chatListing = false; true } else if (chatOpen) { chatOpen = false; true } else false }
        onDispose { onBackStep(null); onTyped(false) }
    }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Request/hide the keyboard in lock-step with the open/close decision (not after the emerge
    // completes). On open the field is focused and the IME shown on the same frame the island
    // begins to grow; on close the IME is hidden the moment the dismiss begins, rather than when
    // the field is disposed at the end of the exit transition.
    LaunchedEffect(visible, autoFocus) {
        if (visible && autoFocus) { focus.requestFocus(); keyboard?.show() } else keyboard?.hide()
    }
    val history = remember { SpotlightHistory(context) }
    val scores = remember { history.scores() }
    // Hidden apps are never suggested or ranked; typing one's exact name finds it.
    val searchable = remember(apps, hiddenApps, query) { HiddenApps.shown(apps, hiddenApps, query, { it.id }, { it.label }) }
    val appResults = remember(searchable, query) { SpotlightRank.apps(searchable, query, { it.label }, { scores[it.id] ?: 0.0 }, { it.description }) }
    val suggested = remember(apps, hiddenApps) { SpotlightRank.suggested(apps.filter { it.id !in hiddenApps }) { scores[it.id] ?: 0.0 } }
    val iconBounds = remember { HashMap<String, android.graphics.Rect>() }
    val launch = { app: AppEntry -> history.record(app.id); onLaunchFrom?.invoke(app, iconBounds[app.id]) ?: onLaunch(app) }
    var copied by remember(query) { mutableStateOf(false) }
    val feedResults = remember(feedEntries, query) { SpotlightRank.feed(feedEntries, query) }
    val smart = remember(query) { SearchSmarts.answer(query) }
    val quick = remember(query) { SpotlightSources.quickAction(query) }
    // The quick actions that need no argument, offered before anything is typed so they are one tap instead of a command.
    val idle = remember { SpotlightSources.idleActions() }
    val actions = rememberActionResolver(noteSlot)
    // "call"/"text" resolve to contact rows (one per number found) rather than a single row; a "note" action needs a
    // Note widget on Home to write to. Everything else is one row, the top hit.
    val contactKind = remember(quick) {
        when (quick) { is QuickAction.Call -> ContactActionKind.DIAL; is QuickAction.Text -> ContactActionKind.TEXT; else -> null }
    }
    val singleQuick = remember(quick, noteSlot) {
        quick?.takeUnless { it is QuickAction.Call || it is QuickAction.Text }?.takeUnless { it is QuickAction.Note && noteSlot == null }
    }
    val actionName = remember(quick) {
        when (quick) { is QuickAction.Call -> quick.name; is QuickAction.Text -> quick.name; else -> null }
    }
    var actionContacts by remember { mutableStateOf(emptyList<ContactPhone>()) }
    LaunchedEffect(actionName, contactsEnabled) {
        if (!contactsEnabled || actionName == null || actionName.trim().length < ContactMatch.MIN_QUERY) {
            actionContacts = emptyList(); return@LaunchedEffect
        }
        delay(120)
        actionContacts = withContext(Dispatchers.IO) { ContactActions.search(context, actionName) }
    }
    val settingsHits = remember(query) { SpotlightSources.settings(query) }
    // The stores and browser search can hand off to, with their icons: worked out off the main thread as search opens, not per keystroke.
    LaunchedEffect(handoff, visible) { if (visible) handoff.prepare() }
    // Uno Lab's assistant: bound (and the model warmed) only while search is open with the setting on, unbound as it closes.
    DisposableEffect(assistant, visible) {
        if (assistant != null && visible) ChatStore.load(context)
        // The log too, so a response rated before the launcher was last closed still shows its thumb.
        if (assistant != null && visible) AssistantLog.load(context)
        if (assistant != null && visible) assistant.open()
        onDispose { assistant?.close() }
    }
    val assistantState by (assistant?.state ?: remember { kotlinx.coroutines.flow.MutableStateFlow(AssistantState.OFF) }).collectAsState()
    val askOffered = assistant != null && AskPolicy.offer(query, smart, quick, assistantState)
    // The agent: plans a task and runs it. Debug-only until the eval set is green against an Uno Lab with the planner API, so the shipped
    // answer path cannot change underneath anyone.
    val agentEnv = remember(assistant, noteSlot, checklistSlot, apps) {
        if (assistant == null) null
        else com.jake.duolauncher.search.agent.AndroidToolEnv(context, noteSlot, apps, { focusOn() }, onToggleFocus, checklistSlot)
    }
    val agentSession = remember(agentEnv) {
        agentEnv?.let { env ->
            com.jake.duolauncher.search.agent.AgentSessionHolder.bind(
                planner = {
                    val lab = com.jake.duolauncher.search.agent.LabPlanner { assistant }
                    // The person's remote model plans when it is switched on and set up, with Uno Lab behind it; otherwise Uno Lab alone,
                    // exactly as before. A new one each turn: it asks before sending and falls back once per turn.
                    RemoteModelStore.config(context)?.let { remote ->
                        com.jake.duolauncher.search.agent.RemotePlanner(lab, { com.jake.duolauncher.search.agent.AgentRouting.protocol(context) }, remote,
                            labTools = { protocol -> com.jake.duolauncher.search.agent.ToolRegistry.available(env.capabilities(), com.jake.duolauncher.search.agent.ToolRegistry.forProtocol(protocol)) },
                            consent = { RemoteConsent.allowed(context) }, onOutcome = { RemoteModelStore.lastProblem = it })
                    } ?: lab
                },
                env = { env },
                publish = { NotificationFeed.publishAssistant(context, System.currentTimeMillis()) },
                settings = { com.jake.duolauncher.search.agent.AgentRouting.settings(context) },
                searchOpen = { com.jake.duolauncher.island.IslandRuntime.state.surface.state.mode == com.jake.duolauncher.island.SurfaceMode.SEARCH },
                record = { said, reply, kind, at -> ChatStore.record(context, said, reply, kind, at,
                    remote = com.jake.duolauncher.search.agent.AgentSessionHolder.current()?.remote == true,
                    did = com.jake.duolauncher.search.agent.AgentSessionHolder.current()?.didNow.orEmpty()) },
                log = { AssistantLog.record(context, it) }, logUndone = { AssistantLog.markUndone(context, it) }, newId = { AssistantLog.newId() },
            )
        }
    }
    // The planner's contract and what it may look at follow the phone, read for each turn.
    androidx.compose.runtime.SideEffect {
        com.jake.duolauncher.search.agent.AgentSessionHolder.protocol = { com.jake.duolauncher.search.agent.AgentRouting.protocol(context) }
        com.jake.duolauncher.search.agent.AgentSessionHolder.look = { sources, question ->
            sources.map { source ->
                if (source == com.jake.duolauncher.search.agent.LookSource.CONTACTS) {
                    // The request's words looked up in the contacts, and who was found with their numbers; nothing without the permission.
                    val people = if (!contactsEnabled) emptyList() else withContext(Dispatchers.IO) {
                        com.jake.duolauncher.search.agent.GroundingLogic.wordsToLookUp(question).flatMap { word -> ContactActions.search(context, word, limit = 3) }.map { it.name to it.number }
                    }
                    com.jake.duolauncher.search.context.ContextText.found(source.id, com.jake.duolauncher.search.context.ContextText.people(people))
                } else contextEnv?.let { env -> com.jake.duolauncher.search.context.PhoneContext.look(listOf(source.id to source.context), question, env) }
                    ?: com.jake.duolauncher.search.context.ContextText.found(source.id, null)
            }.joinToString("\n")
        }
    }
    val agentScope = androidx.compose.runtime.rememberCoroutineScope()
    // Whether what is typed follows on from the task the assistant just did: then it is offered to it, however short ("again").
    val followsNow = remember(query, agentSession) {
        agentSession != null && com.jake.duolauncher.search.agent.AgentRouting.enabled(context) && agentSession.follows(query)
    }
    // What was asked, and where the answer is: reset whenever the query changes, which also cancels a running answer.
    var askedFor by remember(query) { mutableStateOf<String?>(null) }
    var askView by remember(query) { mutableStateOf<AskView?>(null) }
    var askCopied by remember(query) { mutableStateOf(false) }
    // A scripted test's query is asked once, after the panel has offered it: no taps, no timing.
    var scripted by remember { mutableStateOf(if (autoAsk && !initialQuery.isNullOrBlank()) initialQuery.trim() else null) }
    val scriptedAsk = autoAsk && !initialQuery.isNullOrBlank()
    LaunchedEffect(scripted, askOffered, followsNow) {
        val q = scripted ?: return@LaunchedEffect
        // A plan-only run (test builds only) scores the planner on every phrasing, so it asks even where search's own instant action
        // would have answered and no Ask row is offered.
        if (askOffered || followsNow || (com.jake.duolauncher.search.agent.AgentRouting.planOnly && assistant != null)) { askedFor = q; scripted = null }
    }
    // What the agent may know about a request before it plans: the apps, the messages waiting, and (only with contact search on and
    // Android's permission) the numbers of the people the request names. Nothing here is read until a request is asked.
    val groundingFor: suspend (String) -> com.jake.duolauncher.search.agent.Grounding = { q ->
        val people = if (!contactsEnabled) emptyList() else withContext(Dispatchers.IO) {
            com.jake.duolauncher.search.agent.GroundingLogic.namesIn(q).flatMap { name -> ContactActions.search(context, name, limit = 3) }
                .distinct().map { com.jake.duolauncher.search.agent.KnownPerson(it.name, it.number) }
        }
        com.jake.duolauncher.search.agent.Grounding(people, apps.map { it.label }, agentEnv?.replyTargets().orEmpty())
    }
    // The turn itself lives in AssistantSession, so search can be closed while the model works. This hands it the question and the
    // facts an answer would need (read up front: they cost ~25 ms, and a possible action never sees them).
    // A plain command the launcher reads by itself. "Open X" only when X is an app that is here: "open the garage" is the model's.
    val simple: (String) -> com.jake.duolauncher.search.agent.Plan.Steps? = { q ->
        com.jake.duolauncher.search.agent.SimpleCommands.read(q)?.takeIf { plan ->
            plan.steps.all { step ->
                step.tool !== com.jake.duolauncher.search.agent.tools.OpenAppTool || step.params.text("app")?.let { name ->
                    apps.any { it.label.equals(name, ignoreCase = true) || it.label.replace(" ", "").equals(name.replace(" ", ""), ignoreCase = true) }
                } == true
            }
        }
    }
    val askOnPhone: suspend (String) -> Unit = ask@{ q ->
        // The agent asked something and these words are the answer: they go back to its turn, not to a new one.
        // Its question is on screen whenever it is waiting (search shows it, open or reopened). A scripted test's request is always a new one.
        // Unless they are a whole command of their own: "email sam@example.com…" is not the number "call mom" was waiting for.
        val ownCommand = com.jake.duolauncher.search.agent.AgentRouting.enabled(context) &&
            (com.jake.duolauncher.search.agent.DirectSkills.read(q) ?: simple(q)) != null
        // Nor are a question about the conversation or words that something went wrong an answer to "what time?".
        val aside = ChatRecall.asks(q) || com.jake.duolauncher.search.agent.FollowUp.complains(q)
        agentSession?.takeIf { it.awaiting != null && it.state is com.jake.duolauncher.search.agent.AgentState.Asking && !scriptedAsk && !ownCommand && !aside }?.let { agent ->
            askView = AskView.Thinking
            val facts = contextEnv?.let { env ->
                withContext(Dispatchers.IO) { runCatching { com.jake.duolauncher.search.context.PhoneContext.build(q, action = true, env) }.getOrDefault("") }
            }.orEmpty()
            agent.answer(q, facts, groundingFor((agent.awaiting?.request.orEmpty() + " " + q).trim()),
                planOnly = com.jake.duolauncher.search.agent.AgentRouting.planOnly)
            return@ask
        }
        // Words about what the assistant just did ("undo that", "make it 15", "and also…") go on from it.
        agentSession?.takeIf { com.jake.duolauncher.search.agent.AgentRouting.enabled(context) && it.follows(q) }?.let { agent ->
            // Its result for these very words is already on the card: asking again would do it again ("again" twice is two timers).
            if (agent.asked == q.trim() && agent.settled) return@ask
            askView = AskView.Thinking
            val facts = contextEnv?.let { env ->
                withContext(Dispatchers.IO) { runCatching { com.jake.duolauncher.search.context.PhoneContext.build(q, action = true, env) }.getOrDefault("") }
            }.orEmpty()
            if (agent.followUp(q, facts, groundingFor(q), planOnly = com.jake.duolauncher.search.agent.AgentRouting.planOnly)) return@ask
        }
        // A greeting or a thank-you is answered from a table: no action round trip, no facts read, no model, no session.
        SmallTalk.replyTo(q)?.let { reply ->
            askView = AskView.Answer(reply, done = true)
            // In the conversation it is a turn like any other, so it stays where it was said.
            if (chatOpen) ChatStore.record(context, q, reply, ChatTurn.Kind.ANSWER)
            agentSession?.passed()
            return@ask
        }
        // A question about the conversation itself is read out of the conversation: no model, the same every time (ChatRecall).
        if (ChatRecall.asks(q)) {
            val now = System.currentTimeMillis()
            ChatRecall.answer(q, ChatStore.active?.turns.orEmpty().filter { now - it.atMs < ChatLog.NEW_AFTER_MS })?.let { reply ->
                askView = AskView.Answer(reply, done = true)
                if (chatOpen) ChatStore.record(context, q, reply, ChatTurn.Kind.ANSWER)
                agentSession?.passed()
                return@ask
            }
        }
        // "I don't see the alarm you set": the phone knows its next alarm, so that is said, not guessed at by a model.
        if (com.jake.duolauncher.search.agent.FollowUp.complains(q) && Regex("""\balarms?\b""", RegexOption.IGNORE_CASE).containsMatchIn(q)) agentEnv?.let { env ->
            val reply = env.nextAlarm()?.let { at ->
                val day = when (at.toLocalDate()) { env.now().toLocalDate() -> "today"; env.now().toLocalDate().plusDays(1) -> "tomorrow"
                    else -> "on " + at.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault()) }
                "The phone's next alarm is set for ${com.jake.duolauncher.search.agent.Speak.time(at.hour, at.minute, env.clock24)} $day. Say “show my alarms” and I'll open them in Clock."
            } ?: "The phone has no alarm set right now. Tell me a time and I'll set one."
            askView = AskView.Answer(reply, done = true)
            if (chatOpen) ChatStore.record(context, q, reply, ChatTurn.Kind.ANSWER)
            agentSession?.passed()
            return@ask
        }
        if (assistant == null) return@ask
        askView = AskView.Thinking
        val agent = agentSession
        val planned = agent != null && ((com.jake.duolauncher.search.agent.AgentRouting.plans(context, q) && !com.jake.duolauncher.search.agent.FollowUp.complains(q)) ||
            (com.jake.duolauncher.search.agent.AgentRouting.planOnly && scriptedAsk))
        // A request that will be planned and acted on gets the phone's own facts only. What others wrote (a message, a headline, the
        // clipboard, the screen) goes with a question to be answered, never with one that may act: it was being sent to the planner too.
        // What the launcher recognises by itself (a reminder, its own Style, its own settings) is done at once, with no model asked.
        if (agent != null && com.jake.duolauncher.search.agent.AgentRouting.enabled(context)) {
            // So is a plain command ("set an alarm for 7", "torch on", "open Maps"): the same every time, whichever model is there.
            // A scored plan-only run still goes to the planner, which is what it is scoring.
            (com.jake.duolauncher.search.agent.DirectSkills.read(q) ?: simple(q).takeIf { !com.jake.duolauncher.search.agent.AgentRouting.planOnly })?.let { plan ->
                agent.direct(q, plan, planOnly = com.jake.duolauncher.search.agent.AgentRouting.planOnly)
                return@ask
            }
        }
        val facts = contextEnv?.let { env ->
            withContext(Dispatchers.IO) {
                runCatching { com.jake.duolauncher.search.context.PhoneContext.build(q, action = planned, env) }.getOrDefault("")
            }
        }.orEmpty()
        if (agent != null && planned) {
            agent.run(q, facts, groundingFor(q),
                planOnly = com.jake.duolauncher.search.agent.AgentRouting.planOnly)
            return@ask
        }
        // A question is asked with the conversation so far, so "why?" and "tell me more" mean something. Only an answer gets it: a
        // request that will be planned and acted on follows up through the last task, never through what was said.
        AssistantSession.keepUnfinished(context)
        // An answer has gone by: "explain that" after it is about the answer, not about a timer set before it.
        agent?.passed()
        val earlier = ChatLog.earlier(ChatStore.active, System.currentTimeMillis())
        AssistantSession.start(context, q, listOf(earlier, facts).filter { it.isNotBlank() }.joinToString("\n\n"))
    }
    // With the person's remote model set up, every message is the next one of a single conversation with it: it is sent what was said
    // and done so far, and it answers or acts (AgentLoop.converse). Before, a message was sorted by its wording into a question or a
    // task and sent alone, so "yes, do that" answered nothing and the half that could talk did not know what the half that acts had
    // done. What needs no model stays instant, and a model that cannot be reached leaves the message to the phone, as before.
    val ask: suspend (String) -> Unit = ask@{ q ->
        val agent = agentSession
        // Something is waiting for a yes: "yes" and "no" typed are its answer, as the two buttons are.
        if (agent != null && agent.state is com.jake.duolauncher.search.agent.AgentState.Confirming) {
            val word = SmallTalk.normalise(q)
            if (word in setOf("yes", "yeah", "yep", "ok", "okay", "sure", "do it", "go ahead", "send it", "confirm", "yes please")) { agent.confirm(true); return@ask }
            if (word in setOf("no", "nope", "cancel", "don't", "stop", "never mind", "nevermind", "no thanks")) { agent.confirm(false); return@ask }
        }
        val planOnly = com.jake.duolauncher.search.agent.AgentRouting.planOnly
        val remote = if (agent == null || assistant == null || planOnly) null else RemoteModelStore.config(context)
        if (agent == null || remote == null) { askOnPhone(q); return@ask }
        val tasks = com.jake.duolauncher.search.agent.AgentRouting.enabled(context)
        // "Undo that" and "again" are the launcher's own: exact, instant, and never a model's guess.
        if (tasks && (agent.quickFollow(q) || agent.amends(q))) {
            if (agent.asked == q.trim() && agent.settled) return@ask
            askView = AskView.Thinking
            if (agent.followUp(q, "", groundingFor(q))) return@ask
        }
        SmallTalk.courtesy(q)?.let { reply ->
            askView = AskView.Answer(reply, done = true)
            if (chatOpen) ChatStore.record(context, q, reply, ChatTurn.Kind.ANSWER)
            return@ask
        }
        askView = AskView.Thinking
        if (tasks) (com.jake.duolauncher.search.agent.DirectSkills.read(q) ?: simple(q))?.let { plan -> agent.direct(q, plan); return@ask }
        val now = System.currentTimeMillis()
        val history = com.jake.duolauncher.search.agent.ConverseRules.history(ChatStore.active, now)
        val before = com.jake.duolauncher.search.agent.ConverseRules.saidSoFar(ChatStore.active, now)
        // The model can act on any message of the conversation, so with tasks on it is sent the phone's own facts only, never what
        // others wrote (a notification, the clipboard, the screen): that goes with a question only when it cannot act.
        val acting = tasks
        val facts = contextEnv?.let { env ->
            withContext(Dispatchers.IO) { runCatching { com.jake.duolauncher.search.context.PhoneContext.build(q, action = acting, env) }.getOrDefault("") }
        }.orEmpty()
        AssistantSession.keepUnfinished(context)
        agent.converse(q, com.jake.duolauncher.search.agent.RemoteTalker(remote, consent = { RemoteConsent.allowed(context) }, onOutcome = { RemoteModelStore.lastProblem = it }),
            history, before, facts, groundingFor((before + " " + q).takeLast(600)), tasks = tasks,
            onUnreachable = { agentScope.launch { askOnPhone(q) } })
    }
    LaunchedEffect(askedFor) { askedFor?.let { ask(it) } }
    // The conversation's own field sends and empties, as a chat does: what was sent is asked here, once per send.
    var sendTick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val sendText = remember { arrayOf("") }
    LaunchedEffect(sendTick) { if (sendTick > 0) ask(sendText[0]) }
    // Test builds only: a message a device test sends as the conversation's own field would (AssistantTestHook). The conversation is
    // opened for it, so what is on screen is what the person would be looking at.
    LaunchedEffect(AssistantTestHook.pending, visible) {
        val text = AssistantTestHook.pending ?: return@LaunchedEffect
        if (!visible) return@LaunchedEffect
        // Asked from a scope of its own: taking the message changes this effect's key, which would cancel the asking with it.
        AssistantTestHook.taken(); chatOpen = true; query = ""; chatDraft = ""; agentScope.launch { ask(text) }
    }
    // Each is acted on once: search coming back on screen starts these effects again with the count they already saw.
    LaunchedEffect(AssistantTestHook.confirmTick) { if (AssistantTestHook.fresh("confirm", AssistantTestHook.confirmTick)) agentSession?.confirm(AssistantTestHook.confirmYes) }
    // A new conversation has no "it": what the last one did can still be undone, but is not what the next words lean on.
    val noChat = ChatStore.active == null
    LaunchedEffect(noChat) { if (noChat) agentSession?.passed() }
    LaunchedEffect(AssistantTestHook.newChatTick) { if (AssistantTestHook.fresh("chat", AssistantTestHook.newChatTick)) { agentSession?.clear(); AssistantSession.clear(); ChatStore.startNew(); askView = null } }
    // Whatever the session has for this question: running, an answer that arrived while search was closed, or an action to offer.
    // Shown for the question on screen, or for any of them while the field is empty (the panel has just been reopened).
    val agentNow = agentSession?.state
    // A task's turn is for the question that started it. Typing another question leaves it: a finished one goes (from here and from the
    // island), a running one is abandoned. Not on the first pass, which is the panel opening on whatever the turn already is.
    var queryTouched by remember { mutableStateOf(false) }
    LaunchedEffect(query) {
        // In the conversation the field empties when something is sent: that is not moving on from the turn it started.
        if (queryTouched && !(chatOpen && query.isBlank())) agentSession?.leftFor(query)
        queryTouched = true
    }
    LaunchedEffect(agentNow, query) {
        val s = agentNow ?: return@LaunchedEffect
        // Shown beside its own question, or while the field is empty (the panel has just been reopened), as an answer is.
        val awaiting = s is com.jake.duolauncher.search.agent.AgentState.Asking && agentSession?.awaiting != null
        val mine = query.isBlank() || agentSession?.asked == query.trim() || awaiting
        // A turn that has ended (dismissed, or expired) belongs to no question any more: its card goes whatever is typed.
        if (s is com.jake.duolauncher.search.agent.AgentState.Idle) {
            if (askView is AskView.Done || askView is AskView.Steps) askView = null
            return@LaunchedEffect
        }
        if (!mine) return@LaunchedEffect
        when (s) {
            is com.jake.duolauncher.search.agent.AgentState.Planning -> askView = AskView.Thinking
            is com.jake.duolauncher.search.agent.AgentState.Confirming -> askView = AskView.Steps(s.steps, s.unsure)
            is com.jake.duolauncher.search.agent.AgentState.Acting -> askView = AskView.Thinking
            is com.jake.duolauncher.search.agent.AgentState.Done -> askView = if (s.said) AskView.Answer(s.summary, done = true, remote = agentSession?.remote == true)
                else AskView.Done(s.summary, s.canUndo, remote = agentSession?.remote == true)
            is com.jake.duolauncher.search.agent.AgentState.Asking -> askView = AskView.Answer(s.question, done = true, awaiting = awaiting, remote = agentSession?.remote == true)
            is com.jake.duolauncher.search.agent.AgentState.Failed -> askView = AskView.Answer("", done = true, error = s.why, search = s.search)
            com.jake.duolauncher.search.agent.AgentState.Idle -> Unit
        }
    }
    val sessionNow = AssistantSession.state
    LaunchedEffect(sessionNow, query) {
        val s = sessionNow
        val mine = when (s) {
            is AssistantSession.State.Running -> query.isBlank() || s.query == query
            is AssistantSession.State.Ready -> query.isBlank() || s.query == query
            is AssistantSession.State.Failed -> query.isBlank() || s.query == query
            AssistantSession.State.Idle -> false
        }
        if (!mine) return@LaunchedEffect
        when (s) {
            is AssistantSession.State.Running -> askView = AskView.Thinking
            is AssistantSession.State.Failed -> askView = AskView.Answer("", done = true, error = s.why)
            is AssistantSession.State.Ready -> askView = if (s.actionJson == null) {
                AnswerText.clean(s.answer.orEmpty())?.let { AskView.Answer(it, done = true, search = AnswerText.searchFor(s.query, it), remote = AnswerSource.remote) } ?: AskView.Info(AnswerText.UNCLEAR)
            } else when (val outcome = AssistantIntent.read(s.actionJson, s.query)) {
                is AssistantIntent.Outcome.Cannot -> AskView.Info(outcome.why)
                is AssistantIntent.Outcome.None -> null
                is AssistantIntent.Outcome.Act -> when (val action = outcome.action) {
                    is QuickAction.OpenApp -> SpotlightRank.apps(searchable, action.name, { it.label }, { scores[it.id] ?: 0.0 }, { it.description })
                        .firstOrNull()?.let { AskView.Act(QuickAction.OpenApp(it.label, "Open ${it.label}"), app = it) }
                        ?: AskView.Info("No app called “${action.name}” is installed.")
                    is QuickAction.Call, is QuickAction.Text -> {
                        val name = if (action is QuickAction.Call) action.name else (action as QuickAction.Text).name
                        if (!contactsEnabled) AskView.Info(ContactHint.OFF, settings = true)
                        else withContext(Dispatchers.IO) { ContactActions.search(context, name) }.takeIf { it.isNotEmpty() }
                            ?.let { AskView.Act(action, contacts = it) } ?: AskView.Info(ContactHint.none(name))
                    }
                    is QuickAction.Note -> if (noteSlot != null) AskView.Act(action) else AskView.Info("Add a Note widget to Home to save notes from search.")
                    else -> AskView.Act(action)
                }
            }
            AssistantSession.State.Idle -> Unit
        }
    }
    val askAnswered = askView is AskView.Act || askView is AskView.Info || (askView as? AskView.Answer)?.let { it.text.isNotBlank() } == true
    // A recognised quick action is itself an answer, so it also keeps the "search elsewhere" rows away; so does an assistant answer.
    val suggestions = remember(query, appResults.size, smart, quick, handoff, askAnswered) {
        handoff.targets(query, appResults.size, smart != null || quick != null || askAnswered)
    }
    var contacts by remember { mutableStateOf(emptyList<ContactResult>()) }
    LaunchedEffect(query, contactsEnabled) {
        if (!contactsEnabled || query.trim().length < ContactMatch.MIN_QUERY) { contacts = emptyList(); return@LaunchedEffect }
        delay(150)
        contacts = withContext(Dispatchers.IO) { ContactsSearch.search(context, query) }
    }
    // The island's own look: a true-black body (the pill's colour, so the panel reads as the pill grown larger), white ink and
    // a hairline rim. The corners equal the expanded island's (IslandGeometry.cornerCapDp, the shared source of truth) at full
    // size, and morph with the emerge so the panel never reads as a rounded rectangle while it is still pill-sized: a capsule at
    // progress 0, the cap at progress 1. Without an island there is no pill to grow from, so it stays at the cap.
    val ink = Color.White
    val quiet = remember { MutableInteractionSource() }
    val density = LocalDensity.current
    val capCorner = IslandGeometry.cornerCapDp.dp
    val capShape = ContinuousShape(capCorner)
    val panelScale = IslandThemes.active.panel.scale
    // Swipe-up-to-close, mirroring the island's swipe-up-close: the finger's upward travel is low-passed and mapped to a reduced
    // emerge progress (IslandDrag.closeFraction), so the panel shrinks back into the pill as the finger moves instead of sliding off
    // the top. On release it closes past the distance or a flick (IslandDrag.closeDecide) and the exit transition finishes the
    // collapse from where the finger left it; a short slow swipe springs back open. With Android's animations off, tracking is raw
    // and the spring-back snaps, as the island does.
    val viewConfiguration = LocalViewConfiguration.current
    val animationsOn = remember {
        android.provider.Settings.Global.getFloat(context.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }
    // The gesture writes this plain state (no suspension, so it works in the pointerInput's restricted scope); the collector
    // below drives the Animatable outside composition (the island's peek-jitter contract), so a drag never recomposes the panel.
    var swipeTarget by remember { mutableStateOf(SpotlightSwipe(1f, dragging = false)) }
    val swipeProgress = remember { Animatable(1f) }
    LaunchedEffect(animationsOn) {
        snapshotFlow { swipeTarget }.collectLatest { target ->
            if (target.dragging || !animationsOn) swipeProgress.snapTo(target.progress)
            // A release that closes carries on at the finger's speed into the pill, on the close spring.
            else if (target.progress == 0f) swipeProgress.animateTo(0f, SpotlightEmerge.closeSpring(.001f), initialVelocity = target.velocity)
            else swipeProgress.animateTo(target.progress, UnoMotion.settle())
        }
    }
    // The collapse under the finger takes the smaller of the parent's enter/exit progress and the gesture's own 1 → 0 progress,
    // so the panel shrinks into the pill even while the parent transition still reads fully open. Read only in draw lambdas
    // (graphicsLayer / drawBehind), never in composition, so a swipe changes drawing and not the panel's composition.
    val effectiveProgress: () -> Float = { minOf(progress(), swipeProgress.value) }
    var panelSize by remember { mutableStateOf(IntSize.Zero) }
    var panelPos by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val pillTop = pill?.top ?: 0f
    val pillBottom = pill?.let { it.top + it.height } ?: 0f
    // Which island body the outline starts from: where the island was when search opened, until the panel has fully opened or begins to close;
    // from then on the settled pill, so a close (a tap outside, a swipe up, a launch) always shrinks into where the island will be drawn. A close
    // that begins before the panel finished opening glides between the two instead of jumping.
    val towardPill = remember { Animatable(if (from == null) 1f else 0f) }
    LaunchedEffect(visible) {
        if (!visible) towardPill.animateTo(1f, spring(dampingRatio = 1f, stiffness = 900f))
        else if (towardPill.value < 1f) { snapshotFlow { progress() }.first { it >= .999f }; towardPill.snapTo(1f) }
    }
    // The panel's outline now, in its own px, or null before it has been measured (or without an island).
    fun outline(): PxRect? {
        val rest = pill ?: return null
        if (panelSize.width <= 0) return null
        val startFrame = IslandMorph.lerp(IslandMorph.rectOf(from ?: rest), IslandMorph.rectOf(rest), towardPill.value)
        val start = PxRect(startFrame.left - panelPos.x, startFrame.top - panelPos.y, startFrame.right - panelPos.x, startFrame.bottom - panelPos.y)
        return SpotlightEmerge.rect(effectiveProgress(), start, PxRect(0f, 0f, panelSize.width.toFloat(), panelSize.height.toFloat()))
    }

    // The panel's parent may sit below the top of the window (under the status bar or the camera cutout, depending on how the window is
    // laid out), so the island's position in window coordinates would land too low, and the dimming would stop short of the top edge,
    // leaving a lighter strip there. The scrim and panel are laid out in window coordinates instead: a full-window box shifted back by
    // wherever this parent really is.
    val view = androidx.compose.ui.platform.LocalView.current
    val windowSize = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    // Search as iOS 27 does it: the island itself becomes the search bar, with the results on a card of their own floating under it and Home left in view.
    // With no island to grow out of, it is still one panel over a dimmed screen. What is searched, and the morph out of the island, are shared.
    val floating = pill != null
    val panelChrome = Modifier
            .onGloballyPositioned { panelSize = it.size; panelPos = it.positionInWindow() }
            .graphicsLayer {
                transformOrigin = TransformOrigin(.5f, 0f)
                val p = effectiveProgress()
                val r = outline()
                if (r != null) {
                    // Clipped to the outline, which moves from the island's body to the panel with the island's corners at every size.
                    shape = MorphRectShape(r, IslandMorph.cornerPx(r.width, r.height, density.density, panelScale))
                } else if (pill != null) {
                    // Not measured yet: nothing to show until it is (one frame), rather than a full panel flashing up.
                    alpha = 0f
                } else {
                    alpha = p.coerceIn(0f, 1f)
                    scaleX = .9f + .1f * p; scaleY = .9f + .1f * p
                    shape = capShape
                }
                clip = true
            }
            .drawWithContent {
                // The floating bar paints its own fill, which is only black at the top (see barFill).
                if (!floating) drawRect(Color.Black)
                drawContent()
                // The hairline rim, on the outline as it grows (the island has none on its pill, so it comes in with the panel).
                val r = outline()
                val rim = Color.White.copy(alpha = .10f * (if (pill != null) effectiveProgress().coerceIn(0f, 1f) else 1f))
                if (r != null) drawPath(IslandMorph.outlinePath(r.left, r.top, r.width, r.height, IslandMorph.cornerPx(r.width, r.height, density.density, panelScale), density.density),
                    rim, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                else if (pill == null) drawPath(continuousPath(0f, 0f, size.width, size.height, capCorner.toPx()),
                    rim, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            }
            .clickable(interactionSource = quiet, indication = null) {}
    // In the conversation the strip that closes is the field's whole row, so a swipe up from where the thumb rests closes everything.
    var chatCloseZone by remember { mutableStateOf(SPOTLIGHT_SWIPE_CLOSE_ZONE) }
    val closeZone = androidx.compose.runtime.rememberUpdatedState(if (chatOpen) chatCloseZone else SPOTLIGHT_SWIPE_CLOSE_ZONE)
    val swipeToClose = Modifier
            .pointerInput(Unit) {
                // A swipe up from the bottom of the panel collapses it back into the island, like the island's swipe-up-close: the
                // finger is tracked in the Initial pass (so the panel owns the drag before the result list can scroll it), its upward
                // travel is mapped to a reduced emerge progress (IslandDrag.closeFraction), and the release decision reuses the
                // island's pure IslandDrag. A tap within the slop is left alone, so rows and the field still receive it.
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val zonePx = closeZone.value.toPx()
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val tracker = VelocityTracker().apply { addPointerInputChange(down) }
                    val fromBottom = down.position.y >= size.height - zonePx
                    // Full-close travel is the panel's height, so the emerge tracks the finger one-to-one, as the island's does.
                    val travelPx = size.height.toFloat().coerceAtLeast(1f)
                    var closing = false
                    var closeFrom = 1f
                    var moved = false
                    var last = down.position
                    var lastEventTime = down.uptimeMillis
                    var fingerFilter: IslandDrag.Filter? = null
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            tracker.addPointerInputChange(change)
                            last = change.position
                            val dt = ((change.uptimeMillis - lastEventTime).coerceAtLeast(0L)) / 1000f
                            lastEventTime = change.uptimeMillis
                            val delta = last - down.position
                            if (!moved && (abs(delta.x) > slop || abs(delta.y) > slop)) moved = true
                            if (fromBottom && moved && !closing && -delta.y > slop && abs(delta.y) > abs(delta.x)) {
                                closing = true
                                closeFrom = swipeProgress.value
                                if (animationsOn) fingerFilter = IslandDrag.Filter()
                            }
                            if (closing) {
                                val dy = fingerFilter?.step(dt, delta.y) ?: delta.y
                                swipeTarget = SpotlightSwipe(IslandDrag.closeFraction(-dy, travelPx, from = closeFrom), dragging = true)
                                change.consume()
                            }
                            if (!change.pressed) break
                        }
                    } finally {
                        if (closing) {
                            val upPx = down.position.y - last.y
                            val velocityY = tracker.calculateVelocity().y
                            if (IslandDrag.closeDecide(upPx / density.density, -velocityY, slop / density.density) == IslandDrag.CloseOutcome.CLOSE) {
                                // Carry on from where the finger left it, at its speed: the panel's own progress springs into the pill
                                // (the parent's close runs too, and the smaller of the two is drawn), so a flick never pauses before closing.
                                swipeTarget = SpotlightSwipe(0f, dragging = false, velocity = (velocityY / travelPx).coerceIn(-12f, 0f))
                                onDismiss()
                            } else {
                                // Spring back to fully open.
                                swipeTarget = SpotlightSwipe(1f, dragging = false)
                            }
                        }
                    }
                }
            }
          val contentClock = remember { Animatable(if (pill != null && animationsOn) 0f else 1f) }
          LaunchedEffect(visible) {
              if (pill == null || !animationsOn) return@LaunchedEffect
              if (visible) contentClock.animateTo(1f, tween(SpotlightEmerge.CONTENT_MS, easing = LinearEasing))
              else contentClock.animateTo(0f, tween(SpotlightEmerge.CLOSE_CONTENT_MS, easing = LinearEasing))
          }
          val emerge = remember(pill != null, animationsOn) {
              EmergeSource(pill != null && animationsOn, { minOf(contentClock.value, effectiveProgress()) }, { panelPos.y }, { panelSize.height.toFloat() })
          }
    var cardSize by remember { mutableStateOf(IntSize.Zero) }
    var cardPos by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val cardEmerge = remember(pill != null, animationsOn) {
        EmergeSource(pill != null && animationsOn, { minOf(contentClock.value, effectiveProgress()) }, { cardPos.y }, { cardSize.height.toFloat() })
    }
    val onEnter: () -> Unit = {
                    // Words typed under a question from the agent are its answer.
                    if ((askView as? AskView.Answer)?.awaiting == true && query.isNotBlank() && query.trim() != agentSession?.asked) askedFor = query
                    // So are words about what it just did ("again", "make it 15"), ahead of an app or an action of the same name.
                    else if (followsNow && askView == null) askedFor = query
                    else
                    when (SpotlightEnter.route(appResults.isNotEmpty(), singleQuick != null, actionContacts.isNotEmpty(), query.isBlank(), askOffered && askView == null)) {
                        SpotlightEnter.Route.APP -> launch(appResults.first())
                        SpotlightEnter.Route.QUICK -> singleQuick?.let { actions.run(it, focusOn(), onToggleFocus); onDismiss() }
                        SpotlightEnter.Route.CONTACT -> actionContacts.firstOrNull()?.let {
                            actions.openContact(contactKind ?: ContactActionKind.DIAL, it.number); onDismiss()
                        }
                        SpotlightEnter.Route.ASK -> askedFor = query
                        SpotlightEnter.Route.WEB -> if (handoff.searchWeb(query)) onDismiss()
                        SpotlightEnter.Route.NONE -> Unit
                    }
    }
    val searchOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search)
    val searchActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { onEnter() })
    val panelField: @Composable () -> Unit = {
            // A long entry wraps to a second line where it used to be clipped at the field's end. The field is a pill while it is one line
            // high and keeps those corners when it grows. Enter still searches: a line break typed by a keyboard is taken as Enter, never kept.
            OutlinedTextField(query, { typed -> val (text, enter) = SearchFieldText.typed(query, typed); query = text; if (enter) onEnter() },
                Modifier.fillMaxWidth().emergingHere(field = true).assistantLight(rememberAssistantMood(), SearchFieldText.shape).focusRequester(focus).testTag("spotlight-field"),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = ink, unfocusedTextColor = ink, cursorColor = ink,
                    focusedBorderColor = ink.copy(alpha = .55f), unfocusedBorderColor = ink.copy(alpha = .25f),
                    focusedPlaceholderColor = ink.copy(alpha = .55f), unfocusedPlaceholderColor = ink.copy(alpha = .55f),
                    focusedLeadingIconColor = ink.copy(alpha = .8f), unfocusedLeadingIconColor = ink.copy(alpha = .8f),
                    focusedTrailingIconColor = ink.copy(alpha = .8f), unfocusedTrailingIconColor = ink.copy(alpha = .8f)),
                placeholder = { Text(stringResource(com.jake.duolauncher.R.string.search_apps_answers_feeds), maxLines = 1) }, maxLines = SearchFieldText.MAX_LINES, shape = SearchFieldText.shape,
                // Enter opens the top app, as on iOS; with no app to open it searches the web in your browser with the words typed.
                keyboardOptions = searchOptions,
                keyboardActions = searchActions,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear search") } })
    }
    val barField: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).emergingHere(field = true), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text(stringResource(com.jake.duolauncher.R.string.search_apps_answers_feeds), color = ink.copy(alpha = .72f), style = SpotlightBar.fieldStyle, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                androidx.compose.foundation.text.BasicTextField(query, { query = it }, Modifier.fillMaxWidth().focusRequester(focus).testTag("spotlight-field"), singleLine = true,
                    textStyle = SpotlightBar.fieldStyle.copy(color = ink), cursorBrush = androidx.compose.ui.graphics.SolidColor(ink),
                    keyboardOptions = searchOptions, keyboardActions = searchActions)
            }
            if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear search", tint = ink.copy(alpha = .8f)) }
        }
    }
    // The Ask Qwen part of the results, the same cards wherever they are shown: in search's results, and as the turn in flight at
    // the bottom of the conversation.
    val askSection: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
        // The response on show can be rated when the assistant log has it: the task's turn if there is one, else the answer's, and
        // only when that entry is for the question the card is for (a greeting answered from the table has no entry).
        val shownFor = (agentSession?.asked ?: (AssistantSession.state as? AssistantSession.State.Ready)?.query
            ?: (AssistantSession.state as? AssistantSession.State.Failed)?.query)?.trim()
        val rateId = (agentSession?.logId ?: AssistantSession.logId)?.takeIf { AssistantLog.entry(it)?.said == shownFor }
        askItems(askView, query, assistantState, ink, capCorner, askCopied, rateId = rateId,
                    agent = agentSession, onUndo = { agentScope.launch { agentSession?.undo() } },
                    onDismissTask = { agentSession?.clear() },
                    onAsk = { askedFor = query },
                    onRun = { action -> AssistantLog.markTapped(context, rateId); actions.run(action, focusOn(), onToggleFocus); onDismiss() },
                    onLaunch = { app -> if (askView is AskView.Act) AssistantLog.markTapped(context, rateId); launch(app) },
                    onContact = { kind, number -> AssistantLog.markTapped(context, rateId); actions.openContact(kind, number); onDismiss() },
                    onWeb = { q -> if (handoff.searchWeb(q)) onDismiss() },
                    onCopy = { text ->
                        context.getSystemService(android.content.ClipboardManager::class.java)
                            ?.setPrimaryClip(android.content.ClipData.newPlainText("Uno Lab answer", text))
                        askCopied = true
                    },
                    onContinue = { assistant?.continueInLab(context, query); onDismiss() },
                    onSettings = { onOpenSearchSettings(); onDismiss() })
    }
    // The same turn as the conversation draws it: in the conversation's own type and on its own lines, not as search's cards. A turn
    // that offers something search knows how to draw (an app to open, a person to call) still uses those rows.
    val chatLive: androidx.compose.foundation.lazy.LazyListScope.(ChatMetrics) -> Unit = { m ->
        when (val view = askView) {
            is AskView.Thinking -> item("live") {
                val raw = AssistantSession.streamed.ifBlank { agentSession?.streamed.orEmpty() }
                val soFar = raw.takeIf { it.isNotBlank() }?.let { AnswerText.clean(it) }
                if (soFar != null) ChatLiveReply(Modifier.animateItem(), soFar, ink, m)
                else ChatThinking(Modifier.animateItem(), stringResource(if (agentSession?.state is com.jake.duolauncher.search.agent.AgentState.Acting) com.jake.duolauncher.R.string.chat_working
                    else com.jake.duolauncher.R.string.chat_thinking), ink, m,
                    onStop = { if (agentSession?.working == true) agentSession.stop() else { AssistantSession.clear(); askView = null } })
            }
            is AskView.Answer -> item("live") {
                ChatLiveReply(Modifier.animateItem(), view.error ?: view.text, ink, m, dim = view.error != null) {
                    view.search?.let { words ->
                        ChatTextButton(stringResource(com.jake.duolauncher.R.string.spotlight_ask_search), ink, m, "spotlight-chat-search") { if (handoff.searchWeb(words)) onDismiss() }
                    }
                }
            }
            is AskView.Steps -> item("live") { ChatConfirm(Modifier.animateItem(), view.steps, ink, m, onYes = { agentSession?.confirm(true) }, onNo = { agentSession?.confirm(false) }, unsure = view.unsure) }
            is AskView.Done -> item("live") { ChatLiveReply(Modifier.animateItem(), view.summary, ink, m, done = true) }
            else -> askSection()
        }
    }
    val resultsList: @Composable (Modifier) -> Unit = { listModifier ->
            val contactHint = contactKind != null && actionContacts.isEmpty() && !contactsEnabled
            val nothing = smart == null && !contactHint && !askOffered && askView == null && singleQuick == null && actionContacts.isEmpty() && settingsHits.isEmpty() && appResults.isEmpty() && contacts.isEmpty() && feedResults.isEmpty() && suggestions.isEmpty()
            val typed = query.isNotBlank()
            val webOffered = suggestions.any { it.kind == HandoffKind.WEB }
            LazyColumn(listModifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (smart != null) item("smart") {
                    Column(rowMotion().fillMaxWidth().emergingHere().clip(Corner.inside(capCorner, 16.dp)).background(ink.copy(alpha = .10f))
                        .clickable {
                            val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                            clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Spotlight answer", smart.text))
                            copied = true
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp).testTag("spotlight-answer")) {
                        Text(smart.detail, color = ink.copy(alpha = .7f), style = UnoType.caption1)
                        Text(smart.text, color = ink, style = UnoType.title2)
                        Text(stringResource(if (copied) com.jake.duolauncher.R.string.spotlight_copied else com.jake.duolauncher.R.string.spotlight_tap_to_copy),
                            color = ink.copy(alpha = .5f), style = UnoType.caption2)
                    }
                }
                if (askOffered || followsNow || askView != null) askSection()
                if (singleQuick != null) item("quick-header") {
                    SpotlightHeader(rowMotion(), stringResource(com.jake.duolauncher.R.string.spotlight_actions), ink)
                }
                if (singleQuick != null) item("quick") {
                    SpotlightRow(rowMotion(), singleQuick.label, singleQuick.detail, "spotlight-quick", true, ink, {
                        actions.run(singleQuick, focusOn(), onToggleFocus)
                        onDismiss()
                    }) {
                        ResultMark(actionIcon(singleQuick), MarkKind.DO, ink, .14f, 22.dp)
                    }
                }
                // "call mom" / "text alex" with contact search off has nothing to find: say what would make it work.
                if (contactKind != null && actionContacts.isEmpty() && !contactsEnabled && typed) item("contact-hint") {
                    SpotlightRow(rowMotion(), ContactHint.OFF, stringResource(com.jake.duolauncher.R.string.spotlight_open_search_settings),
                        "spotlight-contact-hint", false, ink, { onOpenSearchSettings(); onDismiss() }) {
                        ResultMark(if (contactKind == ContactActionKind.DIAL) Icons.Rounded.Call else Icons.Rounded.Sms, MarkKind.PERSON, ink, .14f, 22.dp)
                    }
                }
                if (actionContacts.isNotEmpty()) {
                    item("actions-header") {
                        SpotlightHeader(rowMotion(), if (contactKind == ContactActionKind.DIAL) "Call" else "Message", ink)
                    }
                    items(actionContacts, key = { "action-${it.name}-${it.number}" }) { contact ->
                        SpotlightRow(rowMotion(), contact.name, contact.number, "spotlight-action-${contact.number}", false, ink, {
                            actions.openContact(contactKind ?: ContactActionKind.DIAL, contact.number)
                            onDismiss()
                        }) {
                            ResultMark(if (contactKind == ContactActionKind.DIAL) Icons.Rounded.Call else Icons.Rounded.Sms, MarkKind.PERSON, ink, .14f, 22.dp)
                        }
                    }
                }
                if (floating && !typed && suggested.isNotEmpty()) item("suggested-grid") {
                    Row(rowMotion().fillMaxWidth().emergingHere().padding(vertical = 8.dp)) {
                        suggested.take(4).forEach { app ->
                            Column(Modifier.weight(1f).clip(Corner.small).clickable(role = androidx.compose.ui.semantics.Role.Button) { launch(app) }.padding(vertical = 4.dp)
                                .testTag("spotlight-app-${app.id}"), horizontalAlignment = Alignment.CenterHorizontally) {
                                Image(app.image, app.label, Modifier.size(58.dp)
                                    .onGloballyPositioned { iconBounds[app.id] = it.boundsInWindow().toAndroidBounds() }.glassIcon(lift = false).clip(Corner.icon))
                                Text(app.label, Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp), color = ink, style = UnoType.caption2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        repeat(4 - suggested.size.coerceAtMost(4)) { Spacer(Modifier.weight(1f)) }
                    }
                }
                if (!floating && !typed && suggested.isNotEmpty()) {
                    item("suggested-header") { SpotlightHeader(rowMotion(), stringResource(com.jake.duolauncher.R.string.spotlight_suggested), ink) }
                    items(suggested, key = { "suggested-${it.id}" }) { app ->
                        SpotlightRow(rowMotion(), app.label, null, "spotlight-app-${app.id}", false, ink, { launch(app) }) {
                            Image(app.image, null, Modifier.size(40.dp)
                            .onGloballyPositioned { iconBounds[app.id] = it.boundsInWindow().toAndroidBounds() }.glassIcon(lift = false).clip(Corner.icon))
                        }
                    }
                }
                // Before anything is typed the panel also offers the quick actions that need no argument, one tap instead of a command.
                if (!typed && idle.isNotEmpty()) {
                    if (!floating) item("idle-header") { SpotlightHeader(rowMotion(), stringResource(com.jake.duolauncher.R.string.spotlight_actions), ink) }
                    items(if (floating) idle.take(2) else idle, key = { "idle-${it.javaClass.simpleName}" }) { action ->
                        SpotlightRow(rowMotion(), action.label, action.detail, "spotlight-idle-${action.javaClass.simpleName.lowercase()}", false, ink, {
                            actions.run(action, focusOn(), onToggleFocus)
                            onDismiss()
                        }) {
                            ResultMark(actionIcon(action), MarkKind.DO, ink, .14f, 22.dp)
                        }
                    }
                }
                if (appResults.isNotEmpty()) item("apps-header") { SpotlightHeader(rowMotion(), stringResource(com.jake.duolauncher.R.string.spotlight_apps), ink) }
                itemsIndexed(appResults, key = { _, app -> "app-${app.id}" }) { index, app ->
                    // The first result is what Enter opens, so it is marked as the top hit. A work app says so, so the personal and work
                    // copies of one app are told apart by more than the small briefcase.
                    val topHit = if (index == 0) stringResource(com.jake.duolauncher.R.string.spotlight_top_hit) else null
                    SpotlightRow(rowMotion(), app.label, listOfNotNull(topHit, app.profileLabel.takeIf { app.isWork }, app.description).joinToString(" · ").ifEmpty { null },
                        "spotlight-app-${app.id}", index == 0, ink, { launch(app) },
                        match = SpotlightRank.highlightRange(app.label, query)) {
                        Image(app.image, null, Modifier.size(40.dp)
                            .onGloballyPositioned { iconBounds[app.id] = it.boundsInWindow().toAndroidBounds() }.glassIcon(lift = false).clip(Corner.icon))
                    }
                }
                if (contacts.isNotEmpty()) item("contacts-header") { SpotlightHeader(rowMotion(), stringResource(com.jake.duolauncher.R.string.spotlight_contacts), ink) }
                items(contacts, key = { "contact-${it.id}" }) { contact ->
                    SpotlightRow(rowMotion(), contact.name, null, "spotlight-contact-${contact.id}", false, ink, { onOpenContact(contact) }) {
                        val initial = contact.name.firstOrNull()?.uppercase() ?: "?"
                        if (com.jake.duolauncher.appearance.Expression.now.shapedMarks) {
                            // A person: the flower, in the palette's colour for people, with their initial in the display face.
                            val tone = com.jake.duolauncher.appearance.UnoTones.kind(com.jake.duolauncher.appearance.launcherAccent().first, Marks.colour(MarkKind.PERSON))
                            Box(Modifier.size(40.dp).background(tone.container, Marks.shape(MarkKind.PERSON)), contentAlignment = Alignment.Center) {
                                Text(initial, color = tone.onContainer, style = com.jake.duolauncher.appearance.Expressive.badge.copy(fontSize = 17.sp))
                            }
                        } else Box(Modifier.size(40.dp).background(ink.copy(alpha = .14f), CircleShape), contentAlignment = Alignment.Center) {
                            Text(initial, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                if (settingsHits.isNotEmpty()) item("settings-header") { SpotlightHeader(rowMotion(), stringResource(com.jake.duolauncher.R.string.spotlight_settings), ink) }
                items(settingsHits, key = { "settings-${it.action}" }) { page ->
                    SpotlightRow(rowMotion(), page.label, stringResource(com.jake.duolauncher.R.string.spotlight_settings_detail), "spotlight-settings-${page.label.lowercase().replace(' ', '-')}", false, ink, {
                        runCatching { context.startActivity(android.content.Intent(page.action).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        onDismiss()
                    }) {
                        ResultMark(Icons.Rounded.Settings, MarkKind.SET, ink, .12f, 22.dp)
                    }
                }
                if (feedResults.isNotEmpty()) item("feed-header") { SpotlightHeader(rowMotion(), stringResource(com.jake.duolauncher.R.string.spotlight_headlines), ink) }
                items(feedResults, key = { "feed-${it.link}" }) { entry ->
                    SpotlightRow(rowMotion(), entry.title, entry.sourceLabel, "spotlight-feed", false, ink, { onOpenFeedLink(entry.link) }, titleLines = 2) {
                        ResultMark(Icons.Rounded.RssFeed, MarkKind.KEEP, ink, .10f, 20.dp)
                    }
                }
                if (typed && nothing) item("none") {
                    Text(stringResource(com.jake.duolauncher.R.string.nothing_found), Modifier.emergingHere().padding(12.dp), color = ink.copy(alpha = .7f))
                }
                // With no launch history yet the panel would otherwise just be quick actions; teach the typed commands too.
                if (!floating && !typed && suggested.isEmpty()) item("hint") {
                    Text(stringResource(com.jake.duolauncher.R.string.spotlight_try), Modifier.emergingHere().padding(12.dp),
                        color = ink.copy(alpha = .6f), style = UnoType.footnote)
                }
                if (suggestions.isNotEmpty()) item("elsewhere-header") { SpotlightHeader(rowMotion(), stringResource(com.jake.duolauncher.R.string.spotlight_elsewhere), ink) }
                items(suggestions, key = { "handoff-${it.kind}-${it.packageName}" }) { target ->
                    HandoffRow(target, ink, rowMotion().clickable { handoff.open(target, query); onDismiss() })
                }
                // Enter already searches the web; this row makes the same action visible, whatever the handoff setting.
                if (typed && !webOffered) item("web") {
                    SpotlightRow(rowMotion(), stringResource(com.jake.duolauncher.R.string.spotlight_search_web, query.trim()), null, "spotlight-web", false, ink,
                        { if (handoff.searchWeb(query)) onDismiss() }) {
                        ResultMark(Icons.Rounded.Search, MarkKind.GO, ink, .12f, 20.dp)
                    }
                }
            }
    }
    Box(modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() }) {
        RemoteConsentPopup()
    Box(Modifier.layout { measurable, constraints ->
            // Exactly the window's size, placed so its top-left corner is the window's (a size modifier would centre it instead).
            // The window's size, from Compose's own (observed) window info: a window added straight to the WindowManager, as the assistant's
            // overlay is, has a root view that is still 0 x 0 on the first measure, and reading it is not observed, so the panel was measured
            // at nothing and never again (it painted nothing). Home's root is its decor view, already sized, so it never showed there.
            val w = windowSize.width.takeIf { it > 0 } ?: view.rootView.width
            val h = windowSize.height.takeIf { it > 0 } ?: view.rootView.height
            val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(w.coerceAtLeast(0), h.coerceAtLeast(0)))
            layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(-origin.x.roundToInt(), -origin.y.roundToInt()) }
        }
        .drawBehind { drawRect(Color.Black.copy(alpha = (if (floating) .12f else .38f) * effectiveProgress().coerceIn(0f, 1f))) }
        .clickable(interactionSource = quiet, indication = null, onClick = onDismiss).testTag("spotlight-scrim"),
        contentAlignment = Alignment.TopCenter) {
        // Without an island the panel opens from the top, inside the safe area. It pads for the
        // system bars and cutout only; the IME is handled by the imePadding below, so the keyboard
        // is never double-counted. The bars are measured whether they show or not: Home hides the status bar while search is open, and
        // following it moved the panel and re-laid it out on every frame of the bar's animation, as search opened and again as it closed.
        // The conversation is the island's body grown down the page. [chatGrow] is how far it has grown, 0 the bar to 1 the page.
        val chatGrow by androidx.compose.animation.core.animateFloatAsState(if (chatOpen) 1f else 0f,
            if (animationsOn) UnoMotion.glide() else androidx.compose.animation.core.snap(), label = "chat grow")
        val chatShown = chatOpen || chatGrow > .001f
        // The page it grows into ends clear of whatever is at the bottom of the screen: as far above the keyboard as the body is from
        // the screen's sides (measured, so it is the same margin all round and the body's bottom corners show), and with the keyboard
        // down, at least clear of the gesture bar.
        val sideGap = with(density) { panelPos.x.coerceAtLeast(0f).toDp() }
        val keysUp = WindowInsets.ime.asPaddingValues().calculateBottomPadding() > 0.dp
        val pageBottom = if (!chatShown) 0.dp else if (keysUp) sideGap
            else maxOf(sideGap, WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        if (floating) Column(Modifier.padding(top = with(density) { pillTop.toDp() }).imePadding().padding(bottom = pageBottom).padding(horizontal = 12.dp)
            .widthIn(max = IslandGeometry.expandedWidthDp(LocalConfiguration.current.screenWidthDp.toFloat()).dp).fillMaxWidth()) {
            // The bar: the island's own body, grown wide (the morph follows this and not the card). The camera sits in its top, the field under it.
            // Its fill is black round the camera and fades into liquid glass toward the bottom edge; while it is still the pill it is all black.
            // The conversation is this same body grown down the screen: the island's bar, the chat and its field are one piece, which
            // goes back into the island as one piece when it is closed. [chatGrow] is how far it has grown, 0 the bar to 1 the screen.
            // What the turn on screen is for, so the conversation shows it once: live at the bottom, not also as history.
            val answering = when (val now = AssistantSession.state) {
                is AssistantSession.State.Running -> now.query; is AssistantSession.State.Ready -> now.query
                is AssistantSession.State.Failed -> now.query; else -> null
            }
            val liveAsked = (agentSession?.asked ?: answering ?: askedFor)?.takeIf { askView != null }
            // Once a turn has ended and been written down it is drawn from the conversation like every turn before it; only a turn
            // still in flight, or one that ended in a failure with something to offer, is drawn live.
            val shownNow = askView
            fun words(said: String) = said.lineSequence().last().removePrefix("Answer: ").trim()
            val liveRecorded = liveAsked != null && (shownNow is AskView.Done || (shownNow is AskView.Answer && shownNow.done)) &&
                ChatStore.active?.turns?.lastOrNull()?.said?.let { words(it) } == words(liveAsked)
            val liveFor = liveAsked?.takeIf { !(liveRecorded && (shownNow is AskView.Done || (shownNow as? AskView.Answer)?.let { it.error == null && it.search == null } == true)) }
            val chatUndo: (() -> Unit)? = agentSession?.takeIf { (it.state as? com.jake.duolauncher.search.agent.AgentState.Done)?.canUndo == true &&
                it.asked?.let { asked -> words(asked) } == ChatStore.active?.turns?.lastOrNull()?.said?.let { words(it) } }
                ?.let { session -> { agentScope.launch {
                    // What taking it back did is said in the conversation, as "undo that" typed would be.
                    session.undo()?.let { result -> ChatStore.record(context, context.getString(com.jake.duolauncher.R.string.chat_undo_said), result.say, if (result.ok) ChatTurn.Kind.DONE else ChatTurn.Kind.REFUSED); session.clear() }
                } } }
            // The conversation's sizes, from this phone: the body's width, a line of text at the person's text size, the radius the
            // body's corners settle at (the display's, through the island's own rule), and the system's smallest touch target.
            val touchTarget = androidx.compose.ui.platform.LocalViewConfiguration.current.minimumTouchTargetSize
            val chatMetrics = remember(panelSize.width, density, touchTarget, panelScale) {
                val d = density.density
                val widthPx = panelSize.width.coerceAtLeast(1).toFloat()
                ChatLayout.metrics(
                    widthDp = widthPx / d,
                    lineDp = with(density) { UnoType.body.lineHeight.toDp().value },
                    // The corner of the body once it is taller than it is wide, which is the shape the conversation is.
                    cornerDp = IslandMorph.cornerPx(widthPx, widthPx * 2f, d, panelScale) / d,
                    touchDp = touchTarget.height.value)
            }
            val barRest = remember { IntArray(1) }
            // It grows from where the bar and the results card under it already reach, so the two fuse and carry on down, and going
            // back it ends there, where they reappear.
            val chatBase = barRest[0] + if (cardSize.height > 0) cardSize.height + with(density) { 8.dp.roundToPx() } else 0
            Box(Modifier.fillMaxWidth().then(if (chatShown) Modifier.weight(1f, fill = false) else Modifier)
                .layout { measurable, constraints ->
                    if (!chatShown || !constraints.hasBoundedHeight) {
                        val placeable = measurable.measure(constraints)
                        barRest[0] = placeable.height
                        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    } else {
                        val base = chatBase.coerceAtMost(constraints.maxHeight)
                        val h = (base + (constraints.maxHeight - base) * chatGrow.coerceIn(0f, 1f)).roundToInt().coerceIn(0, constraints.maxHeight)
                        val placeable = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
                        layout(placeable.width, h) { placeable.place(0, 0) }
                    }
                }
                .then(panelChrome).then(if (chatShown) swipeToClose else Modifier).testTag("spotlight")) {
                if (glass != null && panelSize.width > 0) {
                    val barCorner = with(density) { IslandMorph.cornerPx(panelSize.width.toFloat(), panelSize.height.toFloat(), density.density, panelScale).toDp() }
                    Box(Modifier.matchParentSize().liquidGlass(glass.backdrop, ContinuousShape(barCorner), Color.Black, GlassKind.CLEAR, glass.settings, depth = false))
                }
                val solidPx = pillBottom - pillTop
                Box(Modifier.matchParentSize().drawWithCache {
                    val fill = (if (glass == null && seeThrough) SpotlightBar.seeThroughFill((solidPx / size.height).coerceIn(0f, 1f))
                        else SpotlightBar.barFill((solidPx / size.height).coerceIn(0f, 1f), hasGlass = glass != null))
                    onDrawBehind {
                        drawRect(fill)
                        val p = effectiveProgress().coerceIn(0f, 1f)
                        if (p < 1f) drawRect(Color.Black.copy(alpha = 1f - p))
                    }
                })
                // Grown into the conversation, the body is darkened down its length: the bar's fill thins to clear glass at the bottom, which
                // is right for one line of large text and too thin for a page of it.
                if (chatShown) Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .46f * chatGrow.coerceIn(0f, 1f))))
                // The assistant's light round the bar while the model works: over the fill, under the field.
                if (panelSize.width > 0) {
                    val lightCorner = with(density) { IslandMorph.cornerPx(panelSize.width.toFloat(), panelSize.height.toFloat(), density.density, panelScale).toDp() }
                    Box(Modifier.matchParentSize().assistantLight(rememberAssistantMood(), ContinuousShape(lightCorner)))
                }
                // As tall as the camera's band and a row of text, with the field centred in the whole bar.
                val headHeight = with(density) { (pillBottom - pillTop).toDp() }.coerceAtLeast(0.dp) + 50.dp
                if (chatShown) Column(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalEmerge provides emerge, LocalContentColor provides ink) {
                        val m = chatMetrics
                        // The header sits under the camera, not across it: where the field was is the list of chats, a new one and delete.
                        Spacer(Modifier.height(with(density) { (pillBottom - pillTop).toDp() }.coerceAtLeast(0.dp)))
                        Box(Modifier.fillMaxWidth().heightIn(min = m.touch.dp), contentAlignment = Alignment.CenterStart) {
                            if (chatOpen) ChatHeader(ink, m, chatListing) { chatListing = it }
                        }
                        ChatBody(Modifier.weight(1f), ink, m, chatListing, { chatListing = it }, liveFor, liveRecorded = liveRecorded,
                            undo = chatUndo, undoBusy = agentSession?.undoing == true,
                            liveGrowth = { AssistantSession.streamed.length + (agentSession?.streamed?.length ?: 0) }) { chatLive(m) }
                        // The field sits in from the sides and the bottom by the same amount, concentric with the body's corners. The page
                        // already ends clear of the keyboard and the gesture bar.
                        androidx.compose.runtime.SideEffect { chatCloseZone = m.closeZone.dp }
                        Box(Modifier.padding(start = m.inset.dp, end = m.inset.dp, bottom = m.inset.dp)) {
                            ChatComposer(chatDraft, { chatDraft = it }, ink, m) {
                                val text = chatDraft.trim()
                                if (text.isNotEmpty()) { sendText[0] = text; sendTick++; chatDraft = ""; chatListing = false }
                            }
                        }
                    }
                } else Box(Modifier.fillMaxWidth().height(headHeight).padding(horizontal = 22.dp), contentAlignment = Alignment.CenterStart) {
                    CompositionLocalProvider(LocalEmerge provides emerge, LocalContentColor provides ink) { barField() }
                }
            }
            if (!chatShown) {
            Spacer(Modifier.height(8.dp))
            // The results, a card floating under the bar that drops out of it as it opens, as tall as what is on it (never under the keyboard).
            val cardShape = Corner.floatingSheet(0.dp)
            Column(Modifier.weight(1f, fill = false).fillMaxWidth().onGloballyPositioned { cardSize = it.size; cardPos = it.positionInWindow() }
                .graphicsLayer {
                    val p = effectiveProgress().coerceIn(0f, 1f)
                    alpha = p; scaleX = .94f + .06f * p; scaleY = .94f + .06f * p
                    translationY = -(1f - p) * 28.dp.toPx(); transformOrigin = TransformOrigin(.5f, 0f)
                }
                .then(if (glass != null) Modifier.liquidGlass(glass.backdrop, cardShape, Color.Black, GlassKind.REGULAR, glass.settings, hyper = true) else Modifier.clip(cardShape).background(Color(0xFF1C1C1E).copy(alpha = if (seeThrough) .94f else 1f)))
                // Hyper glass keeps the card nearly bare: a lighter dim, so its grain and the picture behind it still show.
                .background(Color.Black.copy(alpha = if (glass != null && com.jake.duolauncher.appearance.HyperGlassCards.on) .24f else .52f), cardShape)
                .clickable(interactionSource = quiet, indication = null) {}.then(swipeToClose).testTag("spotlight-results")
                // Inside the glass, so the glass itself is the size that is moving. A letter typed mid-way carries on from the card's current speed.
                .then(if (animationsOn) Modifier.animateContentSize(SpotlightBar.cardResize) else Modifier)
                .padding(horizontal = 10.dp, vertical = 8.dp)) {
                CompositionLocalProvider(LocalEmerge provides cardEmerge, LocalContentColor provides ink) {
                        resultsList(Modifier.weight(1f, fill = false))
                        // The handle is there once the assistant is: with something to ask, a turn on the card, or a conversation kept.
                        if (assistant != null && (askOffered || askView != null || ChatStore.chats.isNotEmpty())) {
                            // The card grows under a finger pulling the handle down (the handle goes with the finger), then springs the
                            // rest of the way when it is let go.
                            if (chatPull > 0f) Spacer(Modifier.height(chatPull.dp))
                            ChatHandle(ink, chatMetrics, onPull = { chatPull = it }, onOpen = {
                                chatOpen = true
                                // What was typed for the turn on the card has been sent: the conversation's field starts empty.
                                // Words typed and not yet asked go with the person into the conversation's field.
                                if (askView == null && query.isNotBlank()) chatDraft = query
                                query = ""
                            })
                        }
                }
            }
            }
        } else
        Column(Modifier.then(if (pill == null) Modifier.windowInsetsPadding(WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)).padding(top = 8.dp) else Modifier)
            .padding(top = with(density) { pillTop.toDp() })
            .imePadding().padding(horizontal = 12.dp)
            .widthIn(max = IslandGeometry.expandedWidthDp(LocalConfiguration.current.screenWidthDp.toFloat()).dp)
            .fillMaxWidth().heightIn(max = SPOTLIGHT_MAX_HEIGHT_DP.dp)
            .then(panelChrome).then(swipeToClose)
            .padding(16.dp).testTag("spotlight")) {
          CompositionLocalProvider(LocalEmerge provides emerge) {
          Column {
            if (pill != null) Spacer(Modifier.height(with(density) { (pillBottom - pillTop).toDp() }.coerceAtLeast(0.dp)))
            CompositionLocalProvider(LocalContentColor provides ink) {
            panelField()
            resultsList(Modifier.padding(top = 12.dp))
            }
          }
          }
        }
    }
    }
}

/** A "search elsewhere" suggestion: the target app's own icon, and a plain label saying where the search will go. */
@Composable
internal fun HandoffRow(target: HandoffTarget, ink: Color, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().emergingHere().heightIn(min = 52.dp).clip(Corner.small).padding(horizontal = 6.dp, vertical = 6.dp)
        .testTag("handoff-${target.kind.name.lowercase()}-${target.packageName}"), verticalAlignment = Alignment.CenterVertically) {
        val icon = target.icon
        if (icon != null) Image(icon.asImageBitmap(), null, Modifier.size(40.dp).clip(Corner.icon))
        else Box(Modifier.size(40.dp).background(ink.copy(alpha = .12f), Corner.icon))
        Column(Modifier.padding(start = 12.dp)) {
            Text(target.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = UnoType.subheadline)
            Text(if (target.kind == HandoffKind.WEB) "Opens your browser's own search" else "Not installed? Look for it here",
                style = UnoType.caption2, color = ink.copy(alpha = .6f), maxLines = 1)
        }
    }
}

/** Whether a question would be tried on the person's remote model first, read again when its settings change. */
@Composable
private fun remoteReady(): Boolean {
    val context = LocalContext.current
    return remember(RemoteModelStore.revision) { RemoteModelStore.ready(context) }
}

/** The Ask Qwen part of the results: the row to ask, then what came back (an action row, or the answer card). */
private fun androidx.compose.foundation.lazy.LazyListScope.askItems(view: AskView?, query: String, state: AssistantState, ink: Color,
    capCorner: androidx.compose.ui.unit.Dp, copied: Boolean, rateId: Long? = null, onAsk: () -> Unit, onRun: (QuickAction) -> Unit, onLaunch: (AppEntry) -> Unit,
    onContact: (ContactActionKind, String) -> Unit, onWeb: (String) -> Unit, onCopy: (String) -> Unit, onContinue: () -> Unit,
    onSettings: () -> Unit,
    agent: com.jake.duolauncher.search.agent.AgentSession? = null,
    onUndo: () -> Unit = {}, onDismissTask: () -> Unit = {}) {
    // The assistant's own rows are asking; a yes, a no or an action is something to do; a search goes elsewhere.
    val mark: @Composable (ImageVector) -> Unit = { icon ->
        ResultMark(icon, when (icon) {
            Icons.Rounded.AutoAwesome -> MarkKind.ASK
            Icons.AutoMirrored.Rounded.OpenInNew, Icons.Rounded.Search -> MarkKind.GO
            else -> MarkKind.DO
        }, ink)
    }
    when (view) {
        null -> item("ask") {
            SpotlightRow(rowMotion(), stringResource(com.jake.duolauncher.R.string.spotlight_ask), stringResource(if (state == AssistantState.LOADING) com.jake.duolauncher.R.string.spotlight_ask_loading
                else if (remoteReady()) com.jake.duolauncher.R.string.spotlight_ask_detail_remote else com.jake.duolauncher.R.string.spotlight_ask_detail),
                "spotlight-ask", false, ink, onAsk) { mark(Icons.Rounded.AutoAwesome) }
        }
        // The asking row, the answer being written and the finished answer are one item, with the card at one place in it, so the text's
        // reveal carries on across the answer finishing (its last word settles rather than snapping). Only this item reads the stream, so
        // the text arriving a frame at a time redraws this card and nothing else in search.
        is AskView.Thinking, is AskView.Answer -> item("ask") {
            val finished = view as? AskView.Answer
            // Cleaning trims the end; keep a trailing space, which tells the reveal the last word is complete.
            val live = if (finished != null) null else AssistantSession.streamed.ifBlank { agent?.streamed.orEmpty() }.takeIf { it.isNotBlank() }?.let { raw ->
                AnswerText.clean(raw)?.let { if (raw.last().isWhitespace()) "$it " else it } }
            if (finished == null && live == null) SpotlightRow(rowMotion(), stringResource(com.jake.duolauncher.R.string.spotlight_asking), stringResource(if (state == AssistantState.LOADING) com.jake.duolauncher.R.string.spotlight_ask_loading
                // A question being answered may already be on its way to the remote model: the row does not say "on this phone" then.
                else if (remoteReady() && (AssistantSession.state is AssistantSession.State.Running || agent?.working == true)) com.jake.duolauncher.R.string.spotlight_ask_remote_first
                else com.jake.duolauncher.R.string.spotlight_ask_on_phone),
                "spotlight-ask-thinking", false, ink, {}) {
                // While Qwen thinks, Material's shape-morphing loader where the mark was: the loader My feed already shows at these
                // levels (the one thing this round gives Balanced). Calm keeps the still mark.
                if (com.jake.duolauncher.appearance.Expression.now.shapedBadges) Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    com.jake.duolauncher.appearance.ShapeLoader(ink.copy(alpha = .85f), Modifier.size(28.dp).testTag("spotlight-ask-loader"))
                } else mark(Icons.Rounded.AutoAwesome)
            }
            else AnswerCard(rowMotion(), finished?.text ?: live.orEmpty(), done = finished?.done ?: false, error = finished?.error, ink = ink,
                capCorner = capCorner, copied = copied, onCopy = onCopy, onContinue = onContinue,
                // Whose words these are belongs to this card's own turn: a finished answer carries it, and one still being written is
                // the remote model's only while a question (never a task) is being answered. A task's question or result is the phone's.
                remote = finished?.remote ?: ((AnswerSource.remote && AssistantSession.state is AssistantSession.State.Running) || agent?.streamed?.isNotBlank() == true),
                // Once it is finished, whatever it is: an answer, a question back, a refusal or a failure.
                rateId = rateId.takeIf { finished?.done == true })
        }.also {
            // A task under way can be stopped: nothing more is planned or run, and what was already done stands (and can be undone).
            if (view is AskView.Thinking && agent?.working == true) item("ask-stop") {
                val done = (agent.state as? com.jake.duolauncher.search.agent.AgentState.Planning)?.done ?: 0
                SpotlightRow(rowMotion(), stringResource(com.jake.duolauncher.R.string.spotlight_ask_stop),
                    if (done > 0) stringResource(com.jake.duolauncher.R.string.spotlight_ask_stop_progress, done, com.jake.duolauncher.search.agent.Catalogue.MAX_STEPS_V2) else "",
                    "spotlight-ask-stop", true, ink, { agent.stop() }) { mark(Icons.Rounded.Close) }
            }
            val answer = view as? AskView.Answer
            if (answer?.awaiting == true && query.isNotBlank() && query.trim() != agent?.asked) item("ask-reply") {
                SpotlightRow(rowMotion(), stringResource(com.jake.duolauncher.R.string.spotlight_ask_reply, query.trim()), "", "spotlight-ask-reply", true, ink, onAsk) { mark(Icons.Rounded.Check) }
            }
            // A refusal, or an answer about something the phone cannot know, is not a dead end: one tap searches for it.
            answer?.search?.let { words ->
                item("ask-search") {
                    SpotlightRow(rowMotion(), stringResource(com.jake.duolauncher.R.string.spotlight_ask_search), words, "spotlight-ask-search", true, ink, { onWeb(words) }) { mark(Icons.AutoMirrored.Rounded.OpenInNew) }
                }
            }
        }
        is AskView.Steps -> {
            item("ask-header") { SpotlightHeader(rowMotion(), stringResource(if (view.unsure) com.jake.duolauncher.R.string.chat_confirm_unsure else com.jake.duolauncher.R.string.spotlight_ask_steps), ink) }
            items(view.steps, key = { "ask-step-$it" }) { step ->
                SpotlightRow(rowMotion(), step, "", "spotlight-ask-step", false, ink, {}) { mark(Icons.Rounded.AutoAwesome) }
            }
            item("ask-do") {
                SpotlightRow(rowMotion(), stringResource(com.jake.duolauncher.R.string.spotlight_ask_do), "", "spotlight-ask-do", true, ink,
                    { agent?.confirm(true) }) { mark(Icons.Rounded.Check) }
            }
            item("ask-cancel") {
                SpotlightRow(rowMotion(), stringResource(com.jake.duolauncher.R.string.spotlight_ask_cancel), "", "spotlight-ask-cancel", true, ink,
                    { agent?.confirm(false) }) { mark(Icons.Rounded.Close) }
            }
        }
        // What a task did, as one card: a result to read, not a row to tap. Undo is beside it when the action can be taken back, and
        // the cross (or typing another question) puts it away. It was two full-width rows, which read as two buttons.
        is AskView.Done -> item("ask") {
            Row(rowMotion().fillMaxWidth().emergingHere().clip(Corner.inside(capCorner, 16.dp)).background(ink.copy(alpha = .10f))
                .padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp).testTag("spotlight-ask-done"),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                    if (!view.remote) Text(stringResource(com.jake.duolauncher.R.string.spotlight_ask_answer_by), color = ink.copy(alpha = .7f), style = UnoType.caption1)
                    Text(view.summary, color = ink, style = UnoType.body, modifier = Modifier.testTag("spotlight-ask-done-text"))
                    if (view.remote) RemoteNote(ink)
                    // What can be said next, so following up is found without being told.
                    Text(stringResource(com.jake.duolauncher.R.string.spotlight_ask_follow), color = ink.copy(alpha = .5f), style = UnoType.caption2)
                    RateButtons(rateId, ink, Modifier.offset(x = (-11).dp))
                }
                if (view.canUndo) {
                    val busy = agent?.undoing == true
                    Text(stringResource(com.jake.duolauncher.R.string.spotlight_ask_undo), color = ink.copy(alpha = if (busy) .4f else 1f),
                        style = UnoType.subheadline.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.clip(Corner.medium).clickable(enabled = !busy, role = androidx.compose.ui.semantics.Role.Button, onClick = onUndo)
                            .padding(horizontal = 12.dp, vertical = 10.dp).testTag("spotlight-ask-undo"))
                }
                Icon(Icons.Rounded.Close, stringResource(com.jake.duolauncher.R.string.spotlight_ask_dismiss), tint = ink.copy(alpha = .7f),
                    modifier = Modifier.clip(Corner.medium).clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onDismissTask).padding(10.dp).size(20.dp)
                        .testTag("spotlight-ask-dismiss"))
            }
        }
        is AskView.Act -> {
            item("ask-header") { SpotlightHeader(rowMotion(), stringResource(com.jake.duolauncher.R.string.spotlight_ask_suggested), ink) }
            val action = view.action
            when {
                view.app != null -> item("ask-action") {
                    SpotlightRow(rowMotion(), action.label, action.detail, "spotlight-ask-action", true, ink, { onLaunch(view.app) }) {
                        Image(view.app.image, null, Modifier.size(40.dp).glassIcon(lift = false).clip(Corner.icon))
                    }
                }
                view.contacts.isNotEmpty() -> {
                    val kind = if (action is QuickAction.Text) ContactActionKind.TEXT else ContactActionKind.DIAL
                    items(view.contacts.take(3), key = { "ask-contact-${it.name}-${it.number}" }) { contact ->
                        SpotlightRow(rowMotion(), stringResource(if (kind == ContactActionKind.DIAL) com.jake.duolauncher.R.string.spotlight_ask_call else com.jake.duolauncher.R.string.spotlight_ask_text, contact.name), contact.number,
                            "spotlight-ask-action", true, ink, { onContact(kind, contact.number) }) { mark(actionIcon(action)) }
                    }
                }
                action is QuickAction.WebSearch -> item("ask-action") {
                    SpotlightRow(rowMotion(), action.label, action.detail, "spotlight-ask-action", true, ink, { onWeb(action.query) }) { mark(actionIcon(action)) }
                }
                else -> item("ask-action") {
                    SpotlightRow(rowMotion(), action.label, action.detail, "spotlight-ask-action", true, ink, { onRun(action) }) { mark(actionIcon(action)) }
                }
            }
            // Whether this was the right thing to offer can be said without tapping it.
            if (rateId != null) item("ask-rate") { RateButtons(rateId, ink, rowMotion().padding(start = 4.dp)) }
        }
        is AskView.Info -> item("ask-info") {
            Column(rowMotion().fillMaxWidth().emergingHere().clip(Corner.inside(capCorner, 16.dp)).background(ink.copy(alpha = .10f))
                .then(if (view.settings) Modifier.clickable(onClick = onSettings) else Modifier)
                .padding(horizontal = 16.dp, vertical = 12.dp).semantics(mergeDescendants = true) {}.testTag("spotlight-ask-info")) {
                Text(stringResource(com.jake.duolauncher.R.string.spotlight_ask_answer_by), color = ink.copy(alpha = .7f), style = UnoType.caption1)
                Text(view.why, color = ink, style = UnoType.body)
                if (view.settings) Text(stringResource(com.jake.duolauncher.R.string.spotlight_open_search_settings), color = ink.copy(alpha = .5f), style = UnoType.caption2)
                RateButtons(rateId, ink, Modifier.offset(x = (-11).dp))
            }
        }
    }
}

/** The answer card, styled like the smart answer: a faint plate, tap to copy once the answer is done. Shared by the finished answer and the
 *  one still being written, under the same list key, so the card carries on growing rather than being replaced when the answer completes. */
@Composable
private fun AnswerCard(modifier: Modifier, text: String, done: Boolean, error: String?, ink: Color, capCorner: androidx.compose.ui.unit.Dp,
    copied: Boolean, onCopy: (String) -> Unit, onContinue: () -> Unit, rateId: Long? = null, remote: Boolean = false) {
            // Styled like the smart answer above it: a faint plate, tap to copy. While the answer is written, each word falls softly into place
            // and a faint glow turns round the card's edge (AnswerReveal); with Android's animations off, it simply appears.
            val context = LocalContext.current
            val animate = remember { android.provider.Settings.Global.getFloat(context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f }
            val cardShape = Corner.inside(capCorner, 16.dp)
            Column(modifier.fillMaxWidth().emergingHere().clip(cardShape).background(ink.copy(alpha = .10f))
                .answerGlow(glowing = !done && error == null, shape = cardShape, animate = animate)
                .clickable(enabled = done && text.isNotBlank()) { onCopy(text) }
                .padding(horizontal = 16.dp, vertical = 12.dp).testTag("spotlight-ask-answer")) {
                // Who is answering: Uno Lab on the phone, or the person's own remote model once its first word has arrived.
                // "Qwen · on this phone" is not said over words that were written off it; those say so underneath.
                if (!remote) Text(stringResource(com.jake.duolauncher.R.string.spotlight_ask_answer_by),
                    color = ink.copy(alpha = .7f), style = UnoType.caption1, modifier = Modifier.testTag("spotlight-ask-source"))
                when {
                    text.isNotBlank() -> RevealText(text, streaming = !done, ink = ink, style = UnoType.body, animate = animate, modifier = Modifier.testTag("spotlight-ask-text"))
                    error == null -> Text(stringResource(com.jake.duolauncher.R.string.spotlight_ask_thinking), color = ink.copy(alpha = .6f), style = UnoType.body)
                }
                if (error != null) Text(error, color = ink.copy(alpha = .7f), style = UnoType.footnote)
                // Under the words, small and in italics: these came from the person's remote model, not from the phone.
                if (remote && text.isNotBlank()) RemoteNote(ink)
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (done && text.isNotBlank()) Text(stringResource(if (copied) com.jake.duolauncher.R.string.spotlight_copied else com.jake.duolauncher.R.string.spotlight_tap_to_copy), Modifier.weight(1f),
                        color = ink.copy(alpha = .5f), style = UnoType.caption2)
                    else Spacer(Modifier.weight(1f))
                    RateButtons(rateId, ink)
                    // Uno Lab can carry on its own answer, not one your remote model wrote.
                    if (!remote) Text(stringResource(com.jake.duolauncher.R.string.spotlight_ask_continue), Modifier.clip(Corner.small).clickable(onClick = onContinue)
                        .padding(horizontal = 8.dp, vertical = 6.dp).testTag("spotlight-ask-continue"),
                        color = ink.copy(alpha = .8f), style = UnoType.caption1.copy(fontWeight = FontWeight.SemiBold))
                }
            }
}

/** The small italic line under anything the person's remote model wrote or planned. */
@Composable
internal fun RemoteNote(ink: Color, modifier: Modifier = Modifier) {
    Text(stringResource(com.jake.duolauncher.R.string.spotlight_ask_answer_remote), modifier.padding(top = 2.dp).testTag("spotlight-ask-remote-note"),
        color = ink.copy(alpha = .55f), style = UnoType.caption2.copy(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic))
}

/**
 * The one question before anything goes to the person's remote model ([RemoteConsent]). Drawn inside search, not as a window of its
 * own, so it is the same over Home and over another app. A tap outside it is "Keep on phone".
 */
@Composable
internal fun RemoteConsentPopup() {
    if (!RemoteConsent.asking) return
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { RemoteConsent.answer(false) } }
    val surface = androidx.compose.material3.MaterialTheme.colorScheme.surface
    val ink = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
    Box(Modifier.fillMaxSize().zIndex(30f).background(Color.Black.copy(alpha = .45f))
        .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { RemoteConsent.answer(false) }
        .imePadding().padding(24.dp).testTag("remote-consent"), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 420.dp).fillMaxWidth().clip(Corner.xlarge).background(surface)
            .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {}
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp)) {
            Text(stringResource(com.jake.duolauncher.R.string.remote_consent_title), color = ink, style = UnoType.headline)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(com.jake.duolauncher.R.string.remote_consent_body), color = ink.copy(alpha = .8f), style = UnoType.subheadline)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                Text(stringResource(com.jake.duolauncher.R.string.remote_consent_no), color = ink.copy(alpha = .8f), style = UnoType.subheadline.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.clip(Corner.medium).clickable(role = androidx.compose.ui.semantics.Role.Button) { RemoteConsent.answer(false) }
                        .padding(horizontal = 14.dp, vertical = 12.dp).testTag("remote-consent-no"))
                Text(stringResource(com.jake.duolauncher.R.string.remote_consent_yes), color = ink, style = UnoType.subheadline.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.clip(Corner.medium).clickable(role = androidx.compose.ui.semantics.Role.Button) { RemoteConsent.answer(true) }
                        .padding(horizontal = 14.dp, vertical = 12.dp).testTag("remote-consent-yes"))
            }
        }
    }
}

/** How a row of the results list arrives, goes and moves (see SpotlightBar). */
private fun androidx.compose.foundation.lazy.LazyItemScope.rowMotion(): Modifier =
    Modifier.animateItem(fadeInSpec = SpotlightBar.rowFadeIn, placementSpec = SpotlightBar.rowMove, fadeOutSpec = SpotlightBar.rowFadeOut)

@Composable
private fun SpotlightHeader(modifier: Modifier, text: String, ink: Color) {
    // At Expressive a section of results is named in the display face, in its own case: a heading, not a label.
    if (com.jake.duolauncher.appearance.Expression.now.displayHeads) Text(text, modifier.emergingHere().padding(start = 8.dp, top = 12.dp, bottom = 4.dp),
        color = ink.copy(alpha = .85f), style = com.jake.duolauncher.appearance.Expressive.display(com.jake.duolauncher.appearance.DisplayFace.CHUNKY, 16))
    else Text(text.uppercase(), modifier.emergingHere().padding(start = 8.dp, top = 12.dp, bottom = 4.dp), color = ink.copy(alpha = .6f),
        style = UnoType.caption1.copy(fontWeight = FontWeight.SemiBold))
}

/** A result's leading mark: at Expressive a Material shape in its kind's colour ([ShapedMark]); otherwise the faint plate it has always been. */
@Composable
private fun ResultMark(icon: ImageVector, kind: MarkKind, ink: Color, plate: Float = .14f, iconSize: androidx.compose.ui.unit.Dp = 22.dp) {
    if (com.jake.duolauncher.appearance.Expression.now.shapedMarks) ShapedMark(icon, kind, iconSize = iconSize)
    else Box(Modifier.size(40.dp).background(ink.copy(alpha = plate), Corner.icon), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(iconSize))
    }
}

/** The leading mark for a quick action row. */
private fun actionIcon(action: QuickAction): ImageVector = when (action) {
    is QuickAction.Timer -> Icons.Rounded.Timer
    is QuickAction.Stopwatch -> Icons.Rounded.Timer
    is QuickAction.Note -> Icons.Rounded.EditNote
    is QuickAction.Alarm -> Icons.Rounded.Alarm
    is QuickAction.Torch -> Icons.Rounded.FlashlightOn
    is QuickAction.Focus -> Icons.Rounded.Bedtime
    is QuickAction.Call -> Icons.Rounded.Call
    is QuickAction.Text -> Icons.Rounded.Sms
    is QuickAction.Dial -> Icons.Rounded.Call
    is QuickAction.OpenLink -> Icons.AutoMirrored.Rounded.OpenInNew
    is QuickAction.OpenApp -> Icons.AutoMirrored.Rounded.OpenInNew
    is QuickAction.WebSearch -> Icons.Rounded.Search
}

/** One result: a 40 dp leading mark, a title, an optional second line; the top hit sits on a faint plate. */
@Composable
private fun SpotlightRow(modifier: Modifier, title: String, subtitle: String?, tag: String, highlighted: Boolean, ink: Color, onClick: () -> Unit,
    titleLines: Int = 1, match: IntRange? = null, leading: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().emergingHere().heightIn(min = 52.dp).clip(Corner.small)
        .then(if (highlighted) Modifier.background(ink.copy(alpha = .09f)) else Modifier)
        .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
        .padding(horizontal = 6.dp, vertical = 6.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        leading()
        Column(Modifier.padding(start = 12.dp)) {
            val titleStyle = if (titleLines > 1) UnoType.subheadline else UnoType.callout
            if (match == null) Text(title, maxLines = titleLines, overflow = TextOverflow.Ellipsis, style = titleStyle)
            else Text(highlightMatch(title, match), maxLines = titleLines, overflow = TextOverflow.Ellipsis, style = titleStyle)
            if (subtitle != null) Text(subtitle, style = UnoType.caption2, color = ink.copy(alpha = .6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Bolds the matched part of [title] so the eye lands on why it matched. */
private fun highlightMatch(title: String, match: IntRange?): AnnotatedString {
    if (match == null || match.isEmpty() || match.first !in title.indices || match.last !in title.indices) return AnnotatedString(title)
    return buildAnnotatedString {
        append(title.substring(0, match.first))
        pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold))
        append(title.substring(match.first, match.last + 1))
        pop()
        append(title.substring(match.last + 1))
    }
}
