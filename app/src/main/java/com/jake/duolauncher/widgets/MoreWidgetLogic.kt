package com.jake.duolauncher.widgets

import java.time.LocalDate

/** The rules of the Stopwatch, Habit, Water, Breathe, Year in dots, Dice and Storage widgets: pure, so each is unit-tested. */

internal object StopwatchLogic {
    /** Time on the stopwatch: what was banked before, plus the run since [startedAt] (wall-clock ms) if it is running. */
    fun elapsed(startedAt: Long?, banked: Long, now: Long): Long = banked + (startedAt?.let { (now - it).coerceAtLeast(0L) } ?: 0L)

    /** "4:07", or "1:02:09" past an hour. */
    fun format(ms: Long): String {
        val s = ms.coerceAtLeast(0L) / 1000
        val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }
}

internal object HabitLogic {
    /** How many days back are kept: enough for a long streak, short enough to stay small in a backup. */
    const val KEEP_DAYS = 400L

    fun parse(saved: String): Set<LocalDate> = saved.split(',').mapNotNull { runCatching { LocalDate.parse(it.trim()) }.getOrNull() }.toSet()
    fun save(days: Set<LocalDate>): String = days.sorted().joinToString(",")

    /** Ticks or unticks [today]; days older than [KEEP_DAYS] are let go. */
    fun toggle(days: Set<LocalDate>, today: LocalDate): Set<LocalDate> =
        (if (today in days) days - today else days + today).filter { !it.isBefore(today.minusDays(KEEP_DAYS)) && !it.isAfter(today) }.toSet()

    /** Days in a row up to today; a streak whose last day was yesterday still counts until today is over. */
    fun streak(days: Set<LocalDate>, today: LocalDate): Int {
        var day = if (today in days) today else today.minusDays(1)
        var n = 0
        while (day in days) { n++; day = day.minusDays(1) }
        return n
    }

    /** The last seven days, oldest first, ending today: whether each was done. */
    fun week(days: Set<LocalDate>, today: LocalDate): List<Boolean> = (6 downTo 0).map { today.minusDays(it.toLong()) in days }
}

internal object WaterLogic {
    val GOALS = listOf(6, 8, 10, 12)
    const val DEFAULT_GOAL = 8

    /** Glasses drunk today: what was saved, if it was saved today; a new day starts at none. */
    fun today(savedDate: String, savedCount: Int, today: LocalDate): Int = if (savedDate == today.toString()) savedCount.coerceAtLeast(0) else 0

    fun add(count: Int, by: Int): Int = (count + by).coerceIn(0, 99)
}

internal object BreatheLogic {
    /** Box breathing: four seconds in, hold, out, hold. */
    const val STEP_MS = 4_000L
    const val SESSION_MS = 64_000L

    enum class Step(val label: String) { IN("Breathe in"), HOLD_IN("Hold"), OUT("Breathe out"), HOLD_OUT("Hold") }

    /** Where a session [t] ms in is: its step, and how open the circle is (0 small to 1 full), easing in and out. */
    fun at(t: Long): Pair<Step, Float> {
        val step = Step.entries[((t / STEP_MS) % 4).toInt()]
        val f = (t % STEP_MS).toFloat() / STEP_MS
        val ease = (1 - kotlin.math.cos(Math.PI * f).toFloat()) / 2
        return step to when (step) { Step.IN -> ease; Step.HOLD_IN -> 1f; Step.OUT -> 1f - ease; Step.HOLD_OUT -> 0f }
    }
}

internal object YearDotsLogic {
    /** Columns for [count] dots in a [width] by [height] box, so the dots are as big as they can be and all fit. */
    fun columns(count: Int, width: Float, height: Float): Int {
        if (width <= 0f || height <= 0f) return 1
        return (1..count).maxByOrNull { cols ->
            val rows = (count + cols - 1) / cols
            minOf(width / cols, height / rows)
        } ?: 1
    }
}

internal object DiceLogic {
    /** Where a die's pips sit for [n], on a 3 by 3 grid (column, row). */
    fun pips(n: Int): List<Pair<Int, Int>> = when (n) {
        1 -> listOf(1 to 1)
        2 -> listOf(0 to 0, 2 to 2)
        3 -> listOf(0 to 0, 1 to 1, 2 to 2)
        4 -> listOf(0 to 0, 2 to 0, 0 to 2, 2 to 2)
        5 -> listOf(0 to 0, 2 to 0, 1 to 1, 0 to 2, 2 to 2)
        else -> listOf(0 to 0, 2 to 0, 0 to 1, 2 to 1, 0 to 2, 2 to 2)
    }
}

internal object StorageLogic {
    /** "64 GB": whole gigabytes (decimal, as Android's Settings counts them), one decimal under ten. */
    fun gb(bytes: Long): String {
        val gb = bytes / 1_000_000_000.0
        return if (gb < 10) "%.1f GB".format(gb) else "${gb.toLong()} GB"
    }

    fun usedFraction(free: Long, total: Long): Float = if (total <= 0) 0f else (1f - free.toFloat() / total).coerceIn(0f, 1f)
}
