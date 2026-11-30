package com.jake.duolauncher.widgets

import com.jake.duolauncher.*
import com.jake.duolauncher.appearance.*
import com.jake.duolauncher.island.IslandRuntime
import com.jake.duolauncher.island.SurfaceGesture
import com.jake.duolauncher.island.SurfaceMode
import com.jake.duolauncher.search.AssistantSession
import com.jake.duolauncher.search.agent.AgentSessionHolder
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle

/**
 * The assistant's blob: a small dithered creature that shows what the assistant is doing ([BlobRules]). Working, it is a ridged body whose
 * ridges travel round it, its colour the mood, the speed of the turn how hard it is working, the height of the ridges how urgent. When it
 * turns to you (a question, a finished task, a failure, a tap) it stops, smooths over and opens its eyes. A tap greets it and opens search.
 * Things done on Home get a moment's reaction ([BlobNudge]): a second tap, coming back to its page, editing Home, a new wallpaper.
 * Whenever the assistant is not in use it is asleep: a smooth, still ball with its eyes shut, which now and then breathes, lets off a
 * few Z's, or stirs and blinks, and is otherwise not redrawn at all.
 *
 * It has two looks (Customize › Form): this creature, and a smooth orb of flowing fluid ([drawOrb]) with the same moods, eyes, sleep and
 * reactions, whose fluid is a small picture ([BlobOrbField]) drawn stretched and smoothed.
 *
 * Its picture is [BlobRaster]'s 56 by 56 pixels, worked out off the main thread and drawn scaled up with the pixels left square. It is
 * redrawn only as often as its pose needs ([BlobRules.framesPerSecond]: one to fifteen times a second), only while Home is in front and
 * only while the widget is on the screen;
 * with Android's animations off it takes each pose at once and holds still.
 */
@Composable
internal fun BlobFace(slot: Int, onOptions: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val motion = remember { BlobMotion() }
    val raster = remember { BlobRaster() }
    val bitmap = remember { android.graphics.Bitmap.createBitmap(BlobRaster.SIZE, BlobRaster.SIZE, android.graphics.Bitmap.Config.ARGB_8888) }
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    var frame by remember { mutableIntStateOf(0) }
    var said by remember { mutableStateOf(BlobRules.describe(BlobPose(BlobMood.IDLE, false))) }
    var greetedAt by remember { mutableLongStateOf(-1L) }
    var onScreen by remember { mutableStateOf(true) }
    val seen by rememberUpdatedState(onScreen)
    // Its moods' colours: its own, or made from the phone's Material You accents or the wallpaper's colours (Customize › Colours).
    val source = BlobColourSource.of(WidgetData.get(slot, "colours"))
    // The creature, or the orb (Customize › Form): the orb's fluid is a smaller, simpler picture than the creature's.
    val orb = BlobLook.of(WidgetData.get(slot, "look")) == BlobLook.ORB
    val drawnAsOrb by rememberUpdatedState(orb)
    val outline = remember { androidx.compose.ui.graphics.Path() }
    val field = remember { BlobOrbField() }
    val fluidBitmap = remember { android.graphics.Bitmap.createBitmap(BlobOrbField.SIZE, BlobOrbField.SIZE, android.graphics.Bitmap.Config.ARGB_8888) }
    val fluid = remember(fluidBitmap) { fluidBitmap.asImageBitmap() }
    // Android 13 and later draw the orb's fluid on the graphics chip, as fine as the screen; before that it is the small picture, smoothed.
    val sharp: ((BlobMotion, androidx.compose.ui.geometry.Offset, Float) -> androidx.compose.ui.graphics.Brush)? = remember {
        if (android.os.Build.VERSION.SDK_INT >= 33) runCatching { BlobOrbShader() }.getOrNull()?.let { made -> { m, c, reach -> made.brush(m, c, reach) } } else null
    }
    val wallpaperRevision = LauncherBackgroundCache.revision.intValue
    val dark = DuoAppearanceRuntime.dark
    val palettes by produceState<Map<BlobMood, IntArray>?>(null, source, wallpaperRevision, dark) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching { when (source) {
            BlobColourSource.OWN -> null
            BlobColourSource.MATERIAL -> if (android.os.Build.VERSION.SDK_INT < 31) null else BlobColours.moods(
                context.getColor(android.R.color.system_accent1_500), context.getColor(android.R.color.system_accent2_500), context.getColor(android.R.color.system_accent3_500))
            BlobColourSource.WALLPAPER -> BlobColours.three(IconAccentRules.fromWallpaper(WallpaperAccents.swatches(context, dark), 3))
                ?.let { (a, b, c) -> BlobColours.moods(a, b, c) }
        } }.getOrNull() }
    }
    val paletteOf by rememberUpdatedState(palettes)
    // Editing Home startles it awake, and finishing has it sigh; a new wallpaper has it stare. Not as it first appears.
    val editing = LocalHomeEditing.current
    // What was last done to it on Home and when ([BlobNudge]); read by the loop below, so setting it redraws nothing by itself.
    val nudges = remember { BlobNudges().also { it.editing = editing; it.wallpaper = wallpaperRevision } }
    LaunchedEffect(Unit) {
        var was = editing; var paper = wallpaperRevision
        val since = android.os.SystemClock.uptimeMillis()
        snapshotFlow { nudges.editing to nudges.wallpaper }.collect { (now, revision) ->
            if (now != was) { was = now; nudges.give(if (now) BlobNudge.STARTLE else BlobNudge.RELIEF) }
            // Not the wallpaper arriving as Home starts.
            else if (revision != paper && android.os.SystemClock.uptimeMillis() - since > 4_000L) nudges.give(BlobNudge.AWE)
            paper = revision
        }
    }
    SideEffect { nudges.editing = editing; nudges.wallpaper = wallpaperRevision }
    val animated = remember { android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f }
    LaunchedEffect(lifecycle, animated) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = android.os.SystemClock.uptimeMillis()
            // When the assistant's state last changed, and when the blob was last anything but resting: what it has finished is shown for
            // a while and then it sleeps, and it stays up a little after it was last in use.
            var stateKey: Any? = null; var stateSince = last; var lastActive = -1L
            var asleepDrawn: BlobPose? = null
            var away = true
            var asleepAsOrb = drawnAsOrb
            while (true) {
                // Off the screen (another Home page is showing) it does nothing at all.
                if (!seen) { kotlinx.coroutines.delay(400L); last = android.os.SystemClock.uptimeMillis(); asleepDrawn = null; away = true; continue }
                val now = android.os.SystemClock.uptimeMillis()
                // Back in view (its page swiped to, or Home come back to): it peeks, though not every time.
                if (away) { away = false; nudges.peek(now) }
                val agent = AgentSessionHolder.current()?.state; val session = AssistantSession.state
                val key = agent to session
                if (key != stateKey) { stateKey = key; stateSince = now }
                val p = BlobRules.pose(agent, session, AssistantSession.streamed.isNotEmpty(),
                    IslandRuntime.state.surface.state.mode == SurfaceMode.SEARCH, now, if (greetedAt < 0) null else now - greetedAt,
                    stateAgeMs = now - stateSince, sinceActiveMs = if (lastActive < 0) Long.MAX_VALUE / 4 else now - lastActive,
                    // With animations off it does not react: each reaction is a movement, and it holds still.
                    nudge = if (animated) nudges.kind else null, nudgedAgoMs = now - nudges.at)
                // A reaction ends in sleep, not in staying up: the tap before a tickle was a greeting for a moment.
                if (p.nudge != null) lastActive = -1L else if (!BlobRules.resting(p)) lastActive = now
                val fps = BlobRules.framesPerSecond(p, motion.settling, motion.twirl > 0f)
                // Asleep and already drawn so: nothing to do but look again in a moment for the assistant waking or a clip starting.
                if (animated && fps == 0 && asleepDrawn == p && asleepAsOrb == drawnAsOrb) { last = now; kotlinx.coroutines.delay(250L); continue }
                // With animations off it takes each pose at once and holds still.
                val dt = if (animated) ((now - last) / 1000f).coerceAtMost(BlobRules.LONGEST_STEP) else 10f
                val t = if (animated) now % 3_600_000L / 1000f else 0f
                last = now
                // The sums are done off the main thread; only handing the finished picture over is done on it.
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    motion.step(dt, t, if (animated) p else p.copy(clip = null, clipT = 0f), (Math.random() * 2 - 1).toFloat(), paletteOf?.get(p.mood) ?: p.mood.palette)
                    if (!drawnAsOrb) raster.render(motion, t) else if (sharp == null) field.render(motion)
                }
                asleepAsOrb = drawnAsOrb
                if (asleepAsOrb) { if (sharp == null) fluidBitmap.setPixels(field.pixels, 0, BlobOrbField.SIZE, 0, 0, BlobOrbField.SIZE, BlobOrbField.SIZE) }
                else bitmap.setPixels(raster.pixels, 0, BlobRaster.SIZE, 0, 0, BlobRaster.SIZE, BlobRaster.SIZE)
                said = BlobRules.describe(p)
                frame++
                asleepDrawn = if (fps == 0) p else null
                kotlinx.coroutines.delay(if (!animated) 500L else if (fps == 0) 250L else 1000L / fps)
            }
        }
    }
    // A tap: a greeting first, then search, where the assistant is asked.
    LaunchedEffect(greetedAt) {
        if (greetedAt < 0) return@LaunchedEffect
        kotlinx.coroutines.delay(650L)
        runCatching { IslandRuntime.state.surface.on(SurfaceGesture.OpenSearch) }
    }
    GlassCard(padding = 4.dp, bleed = true, onClick = {
            val now = android.os.SystemClock.uptimeMillis()
            // A second tap straight after the first is a tickle, and search stays shut; one tap greets it and opens search.
            if (animated && greetedAt >= 0 && now - greetedAt < BlobRules.SECOND_TAP_MS) { greetedAt = -1L; nudges.give(BlobNudge.TICKLE, now) }
            else greetedAt = now
        },
        modifier = Modifier.testTag("uno-blob-$slot").semantics { contentDescription = said }
            .onGloballyPositioned { val b = it.boundsInWindow(); val now = b.width > 1f && b.height > 1f; if (now != onScreen) onScreen = now }) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            // A layer of its own: a new picture redraws this layer alone, not the widget, the page and the glass that samples them.
            Canvas(Modifier.fillMaxSize().graphicsLayer { }) {
                frame   // read, so each new picture is drawn
                // Nothing before its first pose is worked out: it has no colours yet.
                if (orb) { if (frame > 0) drawOrb(motion, outline, fluid, sharp); return@Canvas }
                // As many whole screen pixels to a picture pixel as fit, so every one is the same size and none is blurred.
                val cell = kotlin.math.floor(size.minDimension / BlobRaster.SIZE).coerceAtLeast(1f)
                val side = (cell * BlobRaster.SIZE).toInt()
                drawImage(image, dstOffset = androidx.compose.ui.unit.IntOffset(((size.width - side) / 2f).toInt(), ((size.height - side) / 2f).toInt()),
                    dstSize = androidx.compose.ui.unit.IntSize(side, side), filterQuality = androidx.compose.ui.graphics.FilterQuality.None)
            }
        }
    }
}

/** What was last done to a blob on Home, and when (uptime). Plain fields but for the two the composition hands over: the loop reads them as it goes. */
private class BlobNudges {
    @Volatile var kind: BlobNudge? = null; private set
    @Volatile var at = 0L; private set
    private var peekedAt = -BlobRules.PEEK_EVERY_MS
    var editing by mutableStateOf(false)
    var wallpaper by mutableIntStateOf(0)
    fun give(what: BlobNudge, now: Long = android.os.SystemClock.uptimeMillis()) { kind = what; at = now }
    /** A peek, unless it peeked lately or is in the middle of something else. */
    fun peek(now: Long) {
        if (now - peekedAt < BlobRules.PEEK_EVERY_MS) return
        val doing = kind
        if (doing != null && now - at < (doing.seconds * 1000f).toLong()) return
        peekedAt = now; give(BlobNudge.PEEK, now)
    }
}
