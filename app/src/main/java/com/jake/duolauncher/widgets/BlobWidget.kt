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
    val animated = remember { android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f }
    fun pose(now: Long): BlobPose = BlobRules.pose(AgentSessionHolder.current()?.state, AssistantSession.state, AssistantSession.streamed.isNotEmpty(),
        IslandRuntime.state.surface.state.mode == SurfaceMode.SEARCH, java.time.LocalTime.now().hour, now,
        if (greetedAt < 0) null else now - greetedAt)
    LaunchedEffect(lifecycle, animated) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = android.os.SystemClock.uptimeMillis()
            while (true) {
                // Off the screen (another Home page is showing) it does nothing at all: it used to go on redrawing the screen for a picture no one could see.
                if (!seen) { kotlinx.coroutines.delay(400L); last = android.os.SystemClock.uptimeMillis(); continue }
                val now = android.os.SystemClock.uptimeMillis()
                val p = pose(now)
                // With animations off it takes each pose at once and holds still.
                val dt = if (animated) ((now - last) / 1000f).coerceAtMost(BlobRules.LONGEST_STEP) else 10f
                val t = if (animated) now % 3_600_000L / 1000f else 0f
                last = now
                // The sums are done off the main thread; only handing the finished picture over is done on it.
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    motion.step(dt, t, p, (Math.random() * 2 - 1).toFloat(), paletteOf?.get(p.mood) ?: p.mood.palette)
                    raster.render(motion, t)
                }
                bitmap.setPixels(raster.pixels, 0, BlobRaster.SIZE, 0, 0, BlobRaster.SIZE, BlobRaster.SIZE)
                said = BlobRules.describe(p)
                frame++
                kotlinx.coroutines.delay(if (animated) 1000L / BlobRules.framesPerSecond(p, motion.settling) else 500L)
            }
        }
    }
    // A tap: a greeting first, then search, where the assistant is asked.
    LaunchedEffect(greetedAt) {
        if (greetedAt < 0) return@LaunchedEffect
        kotlinx.coroutines.delay(650L)
        runCatching { IslandRuntime.state.surface.on(SurfaceGesture.OpenSearch) }
    }
    GlassCard(padding = 4.dp, bleed = true, onClick = { greetedAt = android.os.SystemClock.uptimeMillis() },
        modifier = Modifier.testTag("uno-blob-$slot").semantics { contentDescription = said }
            .onGloballyPositioned { val b = it.boundsInWindow(); val now = b.width > 1f && b.height > 1f; if (now != onScreen) onScreen = now }) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            // A layer of its own: a new picture redraws this layer alone, not the widget, the page and the glass that samples them.
            Canvas(Modifier.fillMaxSize().graphicsLayer { }) {
                frame   // read, so each new picture is drawn
                // As many whole screen pixels to a picture pixel as fit, so every one is the same size and none is blurred.
                val cell = kotlin.math.floor(size.minDimension / BlobRaster.SIZE).coerceAtLeast(1f)
                val side = (cell * BlobRaster.SIZE).toInt()
                drawImage(image, dstOffset = androidx.compose.ui.unit.IntOffset(((size.width - side) / 2f).toInt(), ((size.height - side) / 2f).toInt()),
                    dstSize = androidx.compose.ui.unit.IntSize(side, side), filterQuality = androidx.compose.ui.graphics.FilterQuality.None)
            }
        }
    }
}
