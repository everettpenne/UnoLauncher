package com.jake.duolauncher.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * Clocks for the widgets that wake exactly when what they show changes, and only while someone can see them.
 *
 * `rememberNow(period)` sleeps a whole period from whenever it started, so a minute clock could be most of a minute late and a widget that
 * ticked hourly kept "today" as yesterday for up to an hour after midnight (a tap on Habit then ticked the wrong day). These wake on the
 * boundary itself (the next minute, hour, ten minutes or local midnight), read the time afresh each time Home comes back to the front
 * (a sleeping phone does not count down a delay, so that read is what makes a morning glance right), and stop altogether below RESUMED
 * or while the widget is on another Home page.
 */

/** How often a widget's clock needs to move: on each whole [Minutes] (1, 10, 15 …), each hour, at local midnight, or every [EpochEvery]
 *  milliseconds counted from 1970 (for a rotation that indexes on epoch time, as Photos does). */
internal sealed interface TickUnit {
    data class Minutes(val n: Int) : TickUnit { init { require(n in 1..60) } }
    data object Hour : TickUnit
    data object Midnight : TickUnit
    data class EpochEvery(val ms: Long) : TickUnit { init { require(ms > 0) } }

    companion object {
        val Minute = Minutes(1)
        val TenMinutes = Minutes(10)
    }
}

/** The pure maths, so the boundaries (midnight, a daylight-saving change) are unit-tested. */
internal object WidgetTicks {
    /** A little after the boundary, so the read on waking is past it even if the clock and the delay disagree by a few milliseconds. */
    const val PAD_MS = 20L

    /** The next time at or after which [unit] changes, strictly after [now]. java.time does the calendar: midnight is the start of the next
     *  local day (which a daylight-saving change can move off 00:00), and hours and minutes are counted on the real timeline, so the hour
     *  that repeats in autumn is woken for twice and the one that is skipped in spring is not waited for. */
    fun nextBoundary(now: ZonedDateTime, unit: TickUnit): ZonedDateTime = when (unit) {
        is TickUnit.Midnight -> now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
        is TickUnit.Hour -> now.truncatedTo(ChronoUnit.HOURS).plusHours(1)
        is TickUnit.Minutes -> {
            val minute = now.truncatedTo(ChronoUnit.MINUTES)
            minute.plusMinutes((unit.n - minute.minute % unit.n).toLong())
        }
        is TickUnit.EpochEvery -> {
            val ms = now.toInstant().toEpochMilli()
            ZonedDateTime.ofInstant(Instant.ofEpochMilli(ms - Math.floorMod(ms, unit.ms) + unit.ms), now.zone)
        }
    }

    /** Milliseconds from [now] to the next boundary: always more than zero, so a loop never spins. */
    fun msToNext(now: ZonedDateTime, unit: TickUnit): Long =
        ChronoUnit.MILLIS.between(now, nextBoundary(now, unit)).coerceAtLeast(1L)
}

/** Whether a widget is laid out where it can be seen: [Modifier.onScreen] sets it from the layout's bounds in the window, which are empty
 *  while the widget sits on another Home page or is clipped away. Starts visible, so nothing waits for a first layout. */
@Stable
internal class OnScreen { var visible by mutableStateOf(true) }

@Composable
internal fun rememberOnScreen(): OnScreen = remember { OnScreen() }

/** Keeps [state] up to date with whether this layout has any visible area in the window. */
internal fun Modifier.onScreen(state: OnScreen): Modifier = onGloballyPositioned {
    val b = it.boundsInWindow()
    val now = b.width > 1f && b.height > 1f
    if (now != state.visible) state.visible = now
}

/** True while Home is RESUMED (in front, not under another app or the lock screen). */
@Composable
internal fun rememberResumed(): Boolean {
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    return state.isAtLeast(Lifecycle.State.RESUMED)
}

/**
 * The local time, moved on at each [unit] boundary while Home is RESUMED and [active] (pass `onScreen.visible`). It is read afresh every
 * time Home resumes or the widget comes back on screen, so a widget that slept through midnight is right the moment it is seen.
 */
@Composable
internal fun rememberAlignedNow(unit: TickUnit, active: Boolean = true): LocalDateTime {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(LocalDateTime.now(), unit, active, lifecycle) {
        if (!active) return@produceState
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val zoned = ZonedDateTime.now(ZoneId.systemDefault())
                value = zoned.toLocalDateTime()
                delay(WidgetTicks.msToNext(zoned, unit) + WidgetTicks.PAD_MS)
            }
        }
    }
    return now
}

/**
 * A value [read] every [periodMs], only while Home is RESUMED and [active]: each return to the front reads at once, so a battery or storage
 * figure is fresh when looked at, and nothing is read while nobody can see it. [read] runs in the caller's coroutine; move binder or disk
 * work off the main thread inside it (withContext).
 */
@Composable
internal fun <T> rememberWhileResumed(initial: T, periodMs: Long, key: Any? = Unit, active: Boolean = true, read: suspend () -> T): State<T> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latest by androidx.compose.runtime.rememberUpdatedState(read)
    return produceState(initial, key, active, lifecycle, periodMs) {
        if (!active) return@produceState
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) { value = latest(); delay(periodMs) }
        }
    }
}
