package com.jake.duolauncher.island

import androidx.compose.ui.graphics.toArgb
import com.jake.duolauncher.OngoingCall
import com.jake.duolauncher.panel.IosGreen

/**
 * A ringing call dropped down on the island with the call notification's own Decline and Answer. Shown only where Android shows no call
 * pop-up of its own (PopupGuard), so the two never stack; Android's pop-up and its full call screen stay in charge otherwise. While it rings,
 * the island's pill and its open panel show the call with the same buttons either way.
 *
 * Main thread only.
 */
internal object IncomingCallSurface {
    /** Long enough to outlast any phone's ringing; the card goes as soon as the call is answered, declined or missed. */
    const val CARD_SECONDS = 90

    fun ring(call: OngoingCall) {
        // Over an app the island is hidden over (Hide Over Chosen Apps), or while it has stepped aside (search, a sheet), there is no island
        // to drop down: the call stays in the shade and on the pill, as any other notification would.
        val showing = IslandRuntime.launcherInFront || (IslandRuntime.overlayActive && !IslandRuntime.hiddenOverApp)
        if (shows(IslandRuntime.homeCovered, showing)) IslandRuntime.state.showCallCard(card(call))
    }

    fun stopped() = IslandRuntime.state.endCallCard()

    /** The island when it is showing and has not stepped aside for something the person opened. */
    fun shows(islandCovered: Boolean, islandShowing: Boolean): Boolean = islandShowing && !islandCovered

    private fun card(call: OngoingCall) = PeekNotification(call.packageName, call.caller, call.caller, null, null,
        call.fullScreen ?: call.openIntent, CARD_SECONDS, IosGreen.toArgb(), quickActions = true, kind = LiveKind.CALL)
}
