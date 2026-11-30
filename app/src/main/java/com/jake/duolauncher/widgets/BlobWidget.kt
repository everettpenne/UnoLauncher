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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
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
 * It is drawn on the GPU by one small program (Android 13 and later): a lit, ridged ball found by stepping along each pixel's line of sight,
 * coloured from six colours through an ordered dither, on a coarse grid so the pixels show. It moves only while Home is in front, at
 * thirty frames a second. Before Android 13 it is a plain disc in the mood's colour, with the same eyes.
 */
@Composable
internal fun BlobFace(slot: Int, onOptions: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val motion = remember { BlobMotion() }
    var frame by remember { mutableIntStateOf(0) }
    var said by remember { mutableStateOf(BlobRules.describe(BlobPose(BlobMood.IDLE, false))) }
    var greetedAt by remember { mutableLongStateOf(-1L) }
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
                withFrameMillis { }
                val now = android.os.SystemClock.uptimeMillis()
                // Thirty frames a second are plenty for a picture this coarse, and half the work of sixty.
                if (now - last < 30L) continue
                val p = pose(now)
                // With animations off it takes each pose at once and holds still.
                val dt = if (animated) ((now - last) / 1000f).coerceAtMost(.05f) else 10f
                motion.step(dt, if (animated) now % 3_600_000L / 1000f else 0f, p, (Math.random() * 2 - 1).toFloat(), paletteOf?.get(p.mood) ?: p.mood.palette)
                last = now
                said = BlobRules.describe(p)
                frame++
                if (!animated) kotlinx.coroutines.delay(400L)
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
        modifier = Modifier.testTag("uno-blob-$slot").semantics { contentDescription = said }) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) ShaderBlob(motion) { frame }
            else PlainBlob(motion) { frame }
        }
    }
}

@androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.TIRAMISU)
@Composable
private fun ShaderBlob(motion: BlobMotion, frame: () -> Int) {
    val shader = remember { android.graphics.RuntimeShader(BLOB_AGSL) }
    val brush = remember(shader) { ShaderBrush(shader) }
    Canvas(Modifier.fillMaxSize()) {
        frame()   // read, so each step of the motion is drawn
        shader.setFloatUniform("res", size.width, size.height)
        shader.setFloatUniform("cells", BLOB_CELLS)
        shader.setFloatUniform("phase", motion.phase)
        shader.setFloatUniform("amp", motion.amp)
        shader.setFloatUniform("sharp", motion.sharp)
        shader.setFloatUniform("glow", motion.glow)
        shader.setFloatUniform("eye", motion.eye)
        shader.setFloatUniform("face", motion.face.ordinal.toFloat())
        shader.setFloatUniform("look", motion.lookX, motion.lookY)
        shader.setFloatUniform("blink", motion.blink)
        shader.setFloatUniform("off", motion.offsetX, motion.offsetY)
        shader.setFloatUniform("t", android.os.SystemClock.uptimeMillis() % 600_000L / 1000f)
        val c = motion.colours
        for (i in 0 until 6) shader.setFloatUniform("c$i", c[i * 3], c[i * 3 + 1], c[i * 3 + 2])
        drawRect(brush)
    }
}

/** Before Android 13: a disc in the mood's colour, with the same eyes. */
@Composable
private fun PlainBlob(motion: BlobMotion, frame: () -> Int) {
    Canvas(Modifier.fillMaxSize()) {
        frame()
        val c = motion.colours
        fun colour(i: Int) = Color(c[i * 3], c[i * 3 + 1], c[i * 3 + 2])
        val r = size.minDimension * .31f
        val centre = Offset(size.width / 2f, size.height / 2f + motion.offsetY * size.minDimension / 2f)
        drawCircle(colour(2), r * 1.06f, centre)
        drawCircle(colour(3), r, centre)
        drawCircle(colour(4), r * .55f, centre + Offset(-r * .25f, -r * .28f))
        if (motion.eye > .2f) for (side in listOf(-1f, 1f))
            drawOval(colour(0), topLeft = centre + Offset(side * r * .34f - r * .12f, -r * .1f - r * .16f * motion.eye),
                size = androidx.compose.ui.geometry.Size(r * .24f, r * .32f * motion.eye * motion.blink))
    }
}

/** How many pixels across the blob's picture is. Coarse enough that the dither shows; fine enough for eyes. */
private const val BLOB_CELLS = 56f

private const val BLOB_AGSL = """
uniform float2 res; uniform float cells; uniform float phase; uniform float amp; uniform float sharp; uniform float glow;
uniform float eye; uniform float face; uniform float2 look; uniform float blink; uniform float2 off; uniform float t;
uniform float3 c0; uniform float3 c1; uniform float3 c2; uniform float3 c3; uniform float3 c4; uniform float3 c5;
const float R = 0.62;

// The distance to the body from p, and how near a ridge's crest that part of it is (0..1).
float2 body(float3 p) {
    float l = max(length(p), 0.000001);
    float3 q = p / l;
    float a = q.x * 0.9394 + q.y * 0.3429; float b = -q.x * 0.3429 + q.y * 0.9394; q.x = a; q.y = b;
    a = q.y * 0.8776 + q.z * 0.4794; b = -q.y * 0.4794 + q.z * 0.8776; q.y = a; q.z = b;
    float cp = cos(phase); float sp = sin(phase);
    a = q.x * cp + q.z * sp; b = -q.x * sp + q.z * cp; q.x = a; q.z = b;
    float lat = asin(clamp(q.y, -1.0, 1.0)); float lon = atan(q.z, q.x);
    float crest = pow(1.0 - abs(sin(7.0 * lat + 2.0 * lon)), sharp);
    float lump = 0.05 * sin(3.0 * lon + 2.0 * lat + t * 0.6) + 0.035 * sin(2.0 * lon - 3.0 * lat + 1.7);
    return float2(l - (R + lump + amp * crest * (0.25 + 0.75 * cos(lat))), crest);
}

float b2(float2 a) { a = floor(a); return fract(a.x / 2.0 + a.y * a.y * 0.75); }
float bayer(float2 a) { return b2(0.5 * a) * 0.25 + b2(a); }

// 0 nothing, 1 the dark of an eye, 2 its glint.
float eyes(float x, float y) {
    if (eye < 0.05) return 0.0;
    float k = 0.0;
    for (int i = 0; i < 2; i++) {
        float s = i == 0 ? -1.0 : 1.0;
        float dx = x - (s * 0.21 + look.x); float dy = y - (-0.06 + look.y);
        if (face > 0.5 && face < 1.5) {
            float d = length(float2(dx, dy - 0.05));
            if (d > 0.07 && d < 0.07 + 0.055 * eye && dy < 0.04) k = 1.0;
        } else {
            float r = 0.085;
            if (face > 1.5 && face < 2.5) r = s < 0.0 ? 0.065 : 0.11;
            if (face > 2.5 && face < 3.5) r = 0.115;
            bool sleepy = face > 3.5;
            float ry = max(0.004, r * 1.25 * eye * blink * (sleepy ? 0.8 : 1.0));
            float e = (dx / r) * (dx / r) + (dy / ry) * (dy / ry);
            if (e < 1.0 && !(sleepy && dy < -0.005)) {
                k = 1.0;
                if (eye > 0.7 && blink > 0.5 && !sleepy && length(float2(dx + r * 0.3, dy + r * 0.45)) < r * 0.33) k = 2.0;
            }
        }
    }
    return k;
}

half4 main(float2 fc) {
    float side = min(res.x, res.y);
    float cell = side / cells;
    float2 g = floor((fc - 0.5 * (res - float2(side, side))) / cell);
    float2 uv = (g + 0.5) / cells * 2.0 - 1.0;
    if (abs(uv.x) > 1.0 || abs(uv.y) > 1.0) return half4(0.0);
    float th = bayer(g) + 0.03;
    float X = uv.x - off.x; float Y = uv.y - off.y - 0.03;
    float rr = X * X + Y * Y; float reach = R + amp + 0.1;
    float idx = 0.0;
    if (rr < reach * reach) {
        float z = -sqrt(reach * reach - rr); float nearest = 1.0; float hit = 0.0; float crest = 0.0; float d = 1.0;
        for (int i = 0; i < 22; i++) {
            if (hit < 0.5 && z <= 0.3) {
                float2 s = body(float3(X, Y, z));
                d = s.x; nearest = min(nearest, d);
                if (d < 0.006) { hit = 1.0; crest = s.y; } else { z += d * 0.6; }
            }
        }
        if (hit > 0.5) {
            float e = 0.012;
            float3 n = normalize(float3(body(float3(X + e, Y, z)).x - d, body(float3(X, Y + e, z)).x - d, body(float3(X, Y, z + e)).x - d));
            float lam = max(0.0, -0.5 * n.x - 0.58 * n.y - 0.64 * n.z);
            float rim = pow(1.0 + n.z, 3.0) * 0.25;
            float v = (0.06 + 0.5 * lam + 0.34 * crest * (0.35 + 0.65 * lam) * (1.0 - 0.7 * eye) + rim) * (0.5 + 0.7 * glow);
            idx = clamp(1.0 + floor(v * 5.0 + th - 0.25), 1.0, 5.0);
            float k = eyes(X, Y);
            if (k > 1.5) idx = 5.0; else if (k > 0.5) idx = 6.0;
        } else if (th < (1.0 - nearest / (0.05 + 0.16 * glow)) * 0.6 * glow) { idx = 2.0; }
    } else {
        float dd = sqrt(rr) - reach;
        if (th < (1.0 - dd / (0.04 + 0.12 * glow)) * 0.3 * glow) idx = 2.0;
    }
    if (idx < 0.5) return half4(0.0);
    float3 c = c1;
    if (idx > 1.5) c = c2;
    if (idx > 2.5) c = c3;
    if (idx > 3.5) c = c4;
    if (idx > 4.5) c = c5;
    if (idx > 5.5) c = c0;
    return half4(half3(c), 1.0);
}
"""
