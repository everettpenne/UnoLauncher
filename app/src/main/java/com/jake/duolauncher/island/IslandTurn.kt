package com.jake.duolauncher.island

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Display
import android.view.OrientationEventListener
import android.view.Surface

/**
 * Which way up the phone is being held, from the tilt Android's orientation sensor reports. Pure, so it is unit-tested.
 *
 * When the phone is turned, Android spins a picture of the whole screen from the old way up to the new one, and the island is in that picture:
 * it swung round with the screen and then jumped back to the camera. Android will not turn the screen without that picture while an app's
 * overlay window is showing (the island's own), so the island cannot be carried across in place. What it can do is not be in the picture:
 * the sensor shows the phone being turned a moment before Android acts on it, the island fades out then, and it comes back on the camera
 * once the screen has turned. It is never seen away from the camera.
 */
internal object TurnRules {
    /** How close to a quarter turn the tilt must be to count as held that way, in degrees. Between two, the last answer stands. */
    const val ZONE = 32

    /**
     * The display rotation (Surface.ROTATION_*) the phone is held in for a tilt of [degrees] (0 upright, 90 with its left side up, 270 with its
     * right side up, as OrientationEventListener counts; -1 flat or unknown), or [previous] where the tilt is between two or cannot be told.
     * Upside down is never answered: phones do not turn their screen that way, and the island would wait for a turn that never comes.
     */
    fun held(degrees: Int, previous: Int): Int {
        if (degrees < 0) return previous
        val d = ((degrees % 360) + 360) % 360
        return when {
            d <= ZONE || d >= 360 - ZONE -> Surface.ROTATION_0
            kotlin.math.abs(d - 90) <= ZONE -> Surface.ROTATION_270
            kotlin.math.abs(d - 270) <= ZONE -> Surface.ROTATION_90
            else -> previous
        }
    }

    /** Whether the island should be out of sight: the phone is held another way up than the screen shows, Android turns the screen by
     *  itself ([autoRotate]), and the wait has not run out ([waitedMs] since it was first seen so; an app may hold the screen as it is). */
    fun hide(held: Int, shown: Int, autoRotate: Boolean, waitedMs: Long): Boolean = autoRotate && held != shown && waitedMs < GIVE_UP_MS

    /** How long the island stays hidden waiting for the screen to turn before it concludes the screen is not going to. */
    const val GIVE_UP_MS = 1400L
    /** How long after the screen has turned the island comes back: Android's own turn takes about this long to finish. */
    const val RETURN_MS = 420L
}

/**
 * Watches the phone's tilt and the screen's rotation and says when the island should be hidden for a turn ([TurnRules]). Needs the Sensors
 * permission on GrapheneOS; without it no tilt arrives and the island behaves as it did (it turns with the screen's picture).
 */
internal class IslandTurnWatcher(private val context: Context, private val onHidden: (Boolean) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val displays = context.getSystemService(DisplayManager::class.java)
    private var held = Surface.ROTATION_0
    private var hidden = false
    private var since = 0L
    /** The way up that was waited for in vain: not hidden for again until the phone is held another way. */
    private var gaveUpOn = -1
    private val giveUp = Runnable { gaveUpOn = held; set(false, 0L) }
    private val comeBack = Runnable { set(false, 0L) }

    private fun shown(): Int = runCatching { displays.getDisplay(Display.DEFAULT_DISPLAY).rotation }.getOrDefault(Surface.ROTATION_0)
    private fun autoRotate(): Boolean = runCatching { Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1 }.getOrDefault(false)

    private val sensor = object : OrientationEventListener(context, android.hardware.SensorManager.SENSOR_DELAY_UI) {
        override fun onOrientationChanged(orientation: Int) {
            val next = TurnRules.held(orientation, held)
            if (next == held) return
            held = next
            if (held != gaveUpOn) gaveUpOn = -1
            val now = android.os.SystemClock.uptimeMillis()
            if (!hidden && gaveUpOn == -1 && TurnRules.hide(held, shown(), autoRotate(), 0L)) {
                since = now
                main.removeCallbacks(comeBack)
                set(true, TurnRules.GIVE_UP_MS)
            } else if (hidden && held == shown()) {
                // Turned back before the screen followed.
                main.removeCallbacks(giveUp); set(false, 0L)
            }
        }
    }

    private val display = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) {
            if (displayId != Display.DEFAULT_DISPLAY || !hidden) return
            if (shown() == held) { main.removeCallbacks(giveUp); main.removeCallbacks(comeBack); main.postDelayed(comeBack, TurnRules.RETURN_MS) }
        }
    }

    private fun set(hide: Boolean, giveUpAfter: Long) {
        if (hide == hidden) return
        hidden = hide
        main.removeCallbacks(giveUp)
        if (hide) main.postDelayed(giveUp, giveUpAfter)
        onHidden(hide)
    }

    fun start() {
        held = shown()
        runCatching { if (sensor.canDetectOrientation()) sensor.enable() }
        runCatching { displays.registerDisplayListener(display, main) }
    }

    fun stop() {
        runCatching { sensor.disable() }
        runCatching { displays.unregisterDisplayListener(display) }
        main.removeCallbacks(giveUp); main.removeCallbacks(comeBack)
        if (hidden) { hidden = false; onHidden(false) }
    }
}
