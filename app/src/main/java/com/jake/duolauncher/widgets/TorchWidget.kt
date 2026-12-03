package com.jake.duolauncher.widgets

import com.jake.duolauncher.R
import androidx.compose.ui.res.stringResource

import com.jake.duolauncher.appearance.*
import com.jake.duolauncher.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlinx.coroutines.launch

/**
 * The Torch widget: tap to turn the phone's light on or off, and it shows when something else turned it on. Android needs no permission for the
 * torch. Which camera has the light is asked once, off the main thread.
 */
@Composable
internal fun TorchFace(slot: Int, onOptions: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val previewing = LocalWidgetPreview.current
    val manager = remember { context.getSystemService(android.hardware.camera2.CameraManager::class.java) }
    val cameraId by produceState<String?>(null) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { manager?.cameraIdList?.firstOrNull { id ->
                manager.getCameraCharacteristics(id).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } }.getOrNull()
        }
    }
    var on by remember { mutableStateOf(false) }
    DisposableEffect(manager, cameraId) {
        val id = cameraId
        val callback = object : android.hardware.camera2.CameraManager.TorchCallback() {
            override fun onTorchModeChanged(changed: String, enabled: Boolean) { if (changed == id) on = enabled }
        }
        if (manager != null && id != null && !previewing) manager.registerTorchCallback(callback, android.os.Handler(android.os.Looper.getMainLooper()))
        onDispose { runCatching { manager?.unregisterTorchCallback(callback) } }
    }
    val scope = rememberCoroutineScope()
    val onWord = stringResource(R.string.w_torch_on_described); val offWord = stringResource(R.string.w_torch_off_described)
    GlassCard(onClick = {
        val id = cameraId
        if (id == null || manager == null) onOptions()
        else scope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { manager.setTorchMode(id, !on) } }
    }, modifier = Modifier.testTag("uno-torch-$slot")) {
        val ink = LocalGlassInk.current
        val accent = widgetAccent(WidgetColors.Warm)
        CardTitle(Icons.Rounded.FlashlightOn, stringResource(R.string.w_torch_title), accent)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxHeight(.78f).aspectRatio(1f).clip(CircleShape).background(if (on) accent else ink.soft(.16f))
                .semantics { contentDescription = if (on) onWord else offWord }, contentAlignment = Alignment.Center) {
                Icon(if (on) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff, null,
                    // On, the icon takes the colour that reads on the accent (black on a pale one, white on a deep one).
                    tint = if (on) onInk(GlassInk(accent)) else ink.primary, modifier = Modifier.fillMaxSize(.5f))
            }
        }
        // The state, not an instruction: the big button says what a tap does.
        Text(stringResource(when { cameraId == null && !previewing -> R.string.w_torch_none; on -> R.string.w_torch_on; else -> R.string.w_torch_off }),
            color = ink.soft(), style = WidgetType.caption, maxLines = 1, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}
