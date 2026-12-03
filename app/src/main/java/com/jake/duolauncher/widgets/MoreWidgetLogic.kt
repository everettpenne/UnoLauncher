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
    const val DEFAULT_ROUNDS = 4
    val ROUNDS = listOf(3, 4, 6, 8)

    enum class Step { IN, HOLD_IN, OUT, HOLD_OUT }

    /** One part of a breath: what to do and for how long. */
    data class Phase(val step: Step, val ms: Long)

    /** The patterns, saved by [key]: box (4-4-4-4, the default), relax (4-7-8: in, hold, a long breath out) and calm (5 in, 5 out). */
    enum class Pattern(val key: String, val phases: List<Phase>) {
        BOX("box", listOf(Phase(Step.IN, 4_000), Phase(Step.HOLD_IN, 4_000), Phase(Step.OUT, 4_000), Phase(Step.HOLD_OUT, 4_000))),
        RELAX("relax", listOf(Phase(Step.IN, 4_000), Phase(Step.HOLD_IN, 7_000), Phase(Step.OUT, 8_000))),
        CALM("calm", listOf(Phase(Step.IN, 5_000), Phase(Step.OUT, 5_000)));

        val roundMs: Long get() = phases.sumOf { it.ms }

        companion object { fun of(raw: String?): Pattern = entries.firstOrNull { it.key == raw } ?: BOX }
    }

    /** The saved number of rounds, or the default when unset or not one of [ROUNDS]. */
    fun rounds(raw: String?): Int = raw?.toIntOrNull()?.takeIf { it in ROUNDS } ?: DEFAULT_ROUNDS

    /** How long a session of [rounds] rounds of [pattern] lasts. Box, four rounds, is the minute it always was (64 s). */
    fun sessionMs(pattern: Pattern, rounds: Int): Long = pattern.roundMs * rounds.coerceAtLeast(1)

    /** Which phase a session [t] ms in is at, counted from the start (0, 1, 2 … across rounds), so a change of phase can be felt. */
    fun phaseIndex(t: Long, pattern: Pattern): Int {
        val round = (t.coerceAtLeast(0L) / pattern.roundMs).toInt()
        var within = t.coerceAtLeast(0L) % pattern.roundMs
        pattern.phases.forEachIndexed { i, phase -> if (within < phase.ms) return round * pattern.phases.size + i; within -= phase.ms }
        return round * pattern.phases.size + pattern.phases.lastIndex
    }

    /** Where a session [t] ms in is: its step, and how open the circle is (0 small to 1 full), easing in and out. */
    fun at(t: Long, pattern: Pattern = Pattern.BOX): Pair<Step, Float> {
        var within = t.coerceAtLeast(0L) % pattern.roundMs
        val phase = pattern.phases.first { p -> (within < p.ms).also { if (!it) within -= p.ms } }
        val f = within.toFloat() / phase.ms
        val ease = (1 - kotlin.math.cos(Math.PI * f).toFloat()) / 2
        return phase.step to when (phase.step) { Step.IN -> ease; Step.HOLD_IN -> 1f; Step.OUT -> 1f - ease; Step.HOLD_OUT -> 0f }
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
    /** What the widget throws, saved by [key]: two dice (the default), one die, a twenty-sided die, a coin, or a yes-or-no answer.
     *  The throw is kept in the widget's `a` (and `b` for the second die), each 1 to [sides]. */
    enum class Kind(val key: String, val sides: Int, val count: Int) {
        PAIR("pair", 6, 2), ONE("one", 6, 1), D20("d20", 20, 1), COIN("coin", 2, 1), YES_NO("yesno", 2, 1);

        /** Drawn as a die with pips (the others as a figure or a word). */
        val pips: Boolean get() = sides == 6

        companion object { fun of(raw: String?): Kind = entries.firstOrNull { it.key == raw } ?: PAIR }
    }

    /** The word a coin or a yes-or-no throw shows, or none for dice. */
    enum class Word { HEADS, TAILS, YES, NO }

    fun word(kind: Kind, n: Int): Word? = when (kind) {
        Kind.COIN -> if (n == 1) Word.HEADS else Word.TAILS
        Kind.YES_NO -> if (n == 1) Word.YES else Word.NO
        else -> null
    }

    /** A fresh throw: [Kind.count] values, each 1 to [Kind.sides]. */
    fun roll(kind: Kind, random: kotlin.random.Random = kotlin.random.Random.Default): List<Int> = List(kind.count) { random.nextInt(1, kind.sides + 1) }

    /** A saved value for [kind]: the saved one when it is a face this kind has, otherwise [fallback] brought into range. */
    fun saved(kind: Kind, raw: String?, fallback: Int): Int = raw?.toIntOrNull()?.takeIf { it in 1..kind.sides } ?: fallback.coerceIn(1, kind.sides)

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
