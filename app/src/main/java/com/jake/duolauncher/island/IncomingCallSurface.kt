package com.jake.duolauncher.island

import android.content.Context
import androidx.compose.ui.graphics.toArgb
import com.jake.duolauncher.OngoingCall
import com.jake.duolauncher.panel.IosGreen

/**
 * A ringing call while the island has Android's pop-ups (PopupHandoff): with pop-ups off, Android shows a ringing call neither as a pop-up
 * nor as its full call screen while the phone is unlocked (it opens the call screen only over the lock screen). So the island drops down
 * with the call and its Answer and Decline, and stays down while it rings. Where the island has stepped aside (search, a settings sheet on
 * Home), the phone app's own call screen is opened instead, so a call is never left with nothing on screen.
 *
 * Main thread only.
 */
internal object IncomingCallSurface {
    /** Long enough to outlast any phone's ringing; the card goes as soon as the call is answered, declined or missed. */
    const val CARD_SECONDS = 90

    fun ring(context: Context, call: OngoingCall) {
        // Over an app the island is hidden over (Hide Over Chosen Apps), only Home's own island could show it, and Home is not in front.
        val showing = IslandRuntime.launcherInFront || (IslandRuntime.overlayActive && !IslandRuntime.hiddenOverApp)
        when (where(IslandRuntime.homeCovered, showing)) {
            Where.ISLAND -> IslandRuntime.state.showCallCard(card(context, call))
            Where.CALL_SCREEN -> if (!sendTapAction(context, call.fullScreen)) sendTapAction(context, call.openIntent)
        }
    }

    fun stopped() = IslandRuntime.state.endCallCard()

    enum class Where { ISLAND, CALL_SCREEN }

    /** The island when it is showing and has not stepped aside for something the person opened; the phone app's call screen otherwise. */
    fun where(islandCovered: Boolean, islandShowing: Boolean): Where = if (islandShowing && !islandCovered) Where.ISLAND else Where.CALL_SCREEN

    private fun card(context: Context, call: OngoingCall) = PeekNotification(call.packageName, call.caller, call.caller,
        context.getString(com.jake.duolauncher.R.string.call_incoming), null, call.fullScreen ?: call.openIntent, CARD_SECONDS,
        IosGreen.toArgb(), quickActions = true, kind = LiveKind.CALL)
}
