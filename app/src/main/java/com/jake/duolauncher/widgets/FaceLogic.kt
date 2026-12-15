package com.jake.duolauncher.widgets

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt

/**
 * The pure rules behind the personal faces (the word clock, the flip and fidget clocks, the week strip, the sticker note, the analog
 * dials and the tracker's shared keys), kept apart from the drawing so a JVM test can check every one of them.
 */

/**
 * The time in words, as a word clock on a kitchen wall says it: "ten past nine", "quarter to four", "half past two", "nine o'clock",
 * rounded to the nearest five minutes. English only, on purpose: the grammar of telling the time (which hour "half" belongs to, where
 * the number goes) differs from language to language, so this is not a sentence a translator could fill in. The face offers it only
 * where the phone is in English ([offered]). The hour is the twelve-hour one whatever the phone's 24-hour setting, as people say it.
 */
internal object WordClock {
    private val hours = listOf("twelve", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven")
    private val past = mapOf(5 to "five past", 10 to "ten past", 15 to "quarter past", 20 to "twenty past", 25 to "twenty-five past", 30 to "half past")
    private val to = mapOf(35 to "twenty-five to", 40 to "twenty to", 45 to "quarter to", 50 to "ten to", 55 to "five to")

    /** Whether the word clock is offered for [language] (an ISO 639 code, as `Locale.language` gives it). */
    fun offered(language: String): Boolean = language == "en"

    /** [at] rounded to the nearest five minutes: 9:57:30 and later is ten o'clock. Seconds count, so 9:52:29 is still ten to. */
    fun rounded(at: LocalTime): LocalTime {
        val seconds = at.toSecondOfDay()
        val five = 300
        val r = ((seconds + five / 2) / five) * five
        return LocalTime.ofSecondOfDay((r % 86_400).toLong())
    }

    /** The words for [at], lower case. At the turn of the day and of noon it says "midnight" and "noon", not "twelve o'clock". */
    fun phrase(at: LocalTime): String {
        val t = rounded(at)
        val m = t.minute
        val hour24 = if (m > 30) (t.hour + 1) % 24 else t.hour
        val hour = hours[hour24 % 12]
        return when {
            m == 0 && hour24 == 0 -> "midnight"
            m == 0 && hour24 == 12 -> "noon"
            m == 0 -> "$hour o'clock"
            m <= 30 -> "${past.getValue(m)} $hour"
            else -> "${to.getValue(m)} $hour"
        }
    }
}

/**
 * Splitting words into a few lines of even length, so a phrase set big ("quarter / past nine") fills its box as a block rather than one
 * long line and a short widow. [width] is how wide a line is (characters in a test, measured pixels in a face).
 */
internal object BalancedLines {
    /** The words of [text], in order: any run of spaces or line breaks is one gap. */
    fun words(text: String): List<String> = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

    /**
     * [words] in at most [lines] lines whose widest is as narrow as it can be (a minimum over every way to break them, which for the
     * few dozen words a widget holds is quick). Fewer lines come back when there are fewer words. Never an empty line.
     */
    fun balance(words: List<String>, lines: Int, width: (String) -> Float = { it.length.toFloat() }): List<String> {
        if (words.isEmpty()) return emptyList()
        val n = words.size
        val k = lines.coerceIn(1, n)
        // cost[i][j]: the width of words i until j on one line.
        val line = Array(n) { i -> FloatArray(n + 1) }
        for (i in 0 until n) for (j in i + 1..n) line[i][j] = width(words.subList(i, j).joinToString(" "))
        // best[l][j]: the narrowest widest line setting the first j words in l lines; from[l][j] where the last line starts.
        val inf = Float.MAX_VALUE
        val best = Array(k + 1) { FloatArray(n + 1) { inf } }
        val from = Array(k + 1) { IntArray(n + 1) }
        best[0][0] = 0f
        for (l in 1..k) for (j in l..n) for (i in l - 1 until j) {
            if (best[l - 1][i] == inf) continue
            val w = maxOf(best[l - 1][i], line[i][j])
            // Ties go to the earlier break, which keeps the longer line on top, as a headline is set.
            if (w < best[l][j] - 1e-4f) { best[l][j] = w; from[l][j] = i }
        }
        // Fewer lines may already be as narrow: use the fewest that reach the best width.
        val target = (1..k).minOf { best[it][n] }
        val used = (1..k).first { best[it][n] <= target + 1e-4f }
        val out = ArrayList<String>(used)
        var j = n
        for (l in used downTo 1) { val i = from[l][j]; out.add(0, words.subList(i, j).joinToString(" ")); j = i }
        return out
    }
}

/** The Big Type clock's own rules on top of the shared fidget ones in [Fidget]: how it lays out and what each layout needs. */
internal object FlipClock {
    /** The hour and minute cards: "9:41" is 09 and 41 (as [LockClock.stacked]); each card shows its own pair, so only a card whose pair
     *  changed flips. */
    fun cards(time: String): Pair<String, String> = LockClock.stacked(time)

    /** How far through its fold a flip is drawn at [progress] (0 to 1): the old top half falls to flat for the first half (0 to -90°),
     *  then the new bottom half falls from flat into place (90° to 0). Returns the top's and the bottom's rotation about the hinge. */
    fun fold(progress: Float): Pair<Float, Float> {
        val p = progress.coerceIn(0f, 1f)
        return if (p < .5f) (0f - 180f * p) to 90f else -90f to (180f * (1f - p))
    }
}

/**
 * The seven days a week strip shows: the week that holds [today], starting on [firstDay] (Monday in most of the world, Sunday in the
 * United States, as the phone's locale says).
 */
internal object WeekStrip {
    fun days(today: LocalDate, firstDay: DayOfWeek): List<LocalDate> {
        val start = today.with(TemporalAdjusters.previousOrSame(firstDay))
        return (0L until 7L).map { start.plusDays(it) }
    }

    /** Which of [days] is [today] (always one: the strip is today's week). */
    fun todayIndex(days: List<LocalDate>, today: LocalDate): Int = days.indexOf(today)
}

/** The Date widget's layouts: the day (weekday, a big day number, the month) or this week as a strip. Saved as [key]. */
internal enum class DateLayout(val key: String) { DAY("day"), WEEK("week");
    companion object { fun of(raw: String): DateLayout = entries.firstOrNull { it.key == raw } ?: DAY } }

/** The Note widget's sticker: the note as big words, a few degrees off true if the person likes. */
internal object NoteSticker {
    enum class Mode(val key: String) { NOTE("note"), STICKER("sticker");
        companion object { fun of(raw: String): Mode = entries.firstOrNull { it.key == raw } ?: NOTE } }

    /** The tilts offered, in degrees: a sticker slapped on straight or up to six degrees either way. */
    val TILTS = listOf(-6, -3, 0, 3, 6)

    /** The saved tilt, on a step of three within ±6; anything else is straight. */
    fun tilt(raw: String): Int = raw.toIntOrNull()?.takeIf { it in TILTS } ?: 0

    /** At most this many lines, so a long note is still big words and not a page; what is left over ends in an ellipsis. */
    const val MAX_LINES = 6
}

/** The Analog clock's dials. Each says where its marks go, so the drawing only paints them. */
internal object AnalogDial {
    enum class Kind(val key: String) { TICKS("ticks"), NUMERALS("numerals"), HOURS("hours"), MINIMAL("minimal"), DOTS("dots");
        companion object { fun of(raw: String): Kind = entries.firstOrNull { it.key == raw } ?: TICKS } }

    /** One mark at hour [hour] (0 is twelve o'clock): a tick ([length] of the radius, [major] at 12, 3, 6 and 9), a dot ([dot] radius as
     *  a fraction of the dial's), or a numeral ([numeral]). [accent] marks twelve o'clock where the dial picks it out. */
    data class Mark(val hour: Int, val major: Boolean, val length: Float = 0f, val dot: Float = 0f, val numeral: String? = null, val accent: Boolean = false) {
        /** The mark's angle in degrees, clockwise from twelve. */
        val degrees: Float get() = hour * 30f
    }

    /** Whether the dial is read by its figures. */
    fun hasNumerals(kind: Kind): Boolean = kind == Kind.NUMERALS || kind == Kind.HOURS
    /** The figures' height and the radius they sit on, as fractions of the dial's. Twelve of them are set a little smaller and further out than four, so
     *  10, 11 and 12 clear each other and the hands have the middle. */
    fun numeralSize(kind: Kind): Float = if (kind == Kind.HOURS) .215f else .24f
    fun numeralRadius(kind: Kind): Float = if (kind == Kind.HOURS) .79f else .74f

    fun marks(kind: Kind): List<Mark> = when (kind) {
        Kind.TICKS -> (0 until 12).map { Mark(it, it % 3 == 0, length = if (it % 3 == 0) .13f else .07f, accent = it == 0) }
        // The four quarters as figures, the hours between as small ticks so the dial still reads as a dial.
        Kind.NUMERALS -> (0 until 12).map { if (it % 3 == 0) Mark(it, true, numeral = if (it == 0) "12" else (it).toString()) else Mark(it, false, length = .05f) }
        // Every hour as a figure, large, as a wall clock has them.
        Kind.HOURS -> (0 until 12).map { Mark(it, it % 3 == 0, numeral = if (it == 0) "12" else it.toString()) }
        Kind.MINIMAL -> emptyList()
        // Twelve dots, the hour dots at 12, 3, 6 and 9 larger and twelve's in the accent.
        Kind.DOTS -> (0 until 12).map { Mark(it, it % 3 == 0, dot = if (it % 3 == 0) .05f else .028f, accent = it == 0) }
    }
}

/**
 * The tracker family (Count, Daily Goal, Streak) shares one slot's WidgetData when a face is switched in place, so each face keeps its own
 * figures under its own keys, and the one thing they mean alike, the tracker's [NAME], is shared. Counter keeps `count` (its lifetime
 * total), Habit keeps `days`, and Water, which also used `count` (for today only), `date` and `goal`, now keeps [COUNT], [DATE] and [GOAL].
 */
internal object TrackerKeys {
    const val NAME = "name"
    const val COUNT = "w_count"
    const val DATE = "w_date"
    const val GOAL = "w_goal"
    private const val OLD_COUNT = "count"
    private const val OLD_DATE = "date"
    private const val OLD_GOAL = "goal"

    /** What the Water face shows: glasses saved on [date] (blank before the first) toward [goal] (blank: the default). */
    data class Water(val count: Int, val date: String, val goal: String)

    /** Whether [get] holds Water's data from before the keys moved: none of the new keys yet, and the old `date`, which only Water wrote
     *  among these faces (Counter's `count` has no date beside it). */
    fun hasOldWater(get: (String) -> String): Boolean =
        get(COUNT).isEmpty() && get(DATE).isEmpty() && get(GOAL).isEmpty() && get(OLD_DATE).isNotEmpty()

    /** Water's figures, from the new keys, or from the old ones while they have not been moved yet. */
    fun water(get: (String) -> String): Water =
        if (hasOldWater(get)) Water(get(OLD_COUNT).toIntOrNull() ?: 0, get(OLD_DATE), get(OLD_GOAL))
        else Water(get(COUNT).toIntOrNull() ?: 0, get(DATE), get(GOAL))

    /**
     * The writes that move old Water data to the new keys: each new key with its value (blank values are not written), then each old key
     * with null, to remove it, so a Counter switched in place later does not count the glasses as its total. Empty when there is nothing
     * to move.
     */
    fun migration(get: (String) -> String): List<Pair<String, String?>> {
        if (!hasOldWater(get)) return emptyList()
        val old = water(get)
        return buildList {
            add(COUNT to old.count.toString())
            add(DATE to old.date)
            if (old.goal.isNotEmpty()) add(GOAL to old.goal)
            add(OLD_COUNT to null); add(OLD_DATE to null); add(OLD_GOAL to null)
        }
    }

    /**
     * The name to show from [stored]: none when it is blank or is one of the faces' own default titles ([defaults]), which the rename
     * dialogs used to save when Save was pressed unchanged; a "Counter" kept that way would otherwise show on the Daily Goal face.
     */
    fun shownName(stored: String, defaults: Collection<String>): String? =
        stored.trim().takeUnless { it.isEmpty() || defaults.any { d -> d.trim().equals(it, ignoreCase = false) } }

    /** A name as saved from a rename dialog: a blank one, or the face's own default name, is no name, so the sibling faces keep theirs. */
    fun nameToSave(draft: String, defaultName: String): String? = draft.trim().takeUnless { it.isEmpty() || it == defaultName.trim() }
}

/**
 * Fidget, after a Pixel's clock: a figure in a typeface with a weight axis swells (heavier and, in Google Sans Flex, narrower) and comes
 * back. The animated axes are quantised, so one swell builds about ten fonts, the same ten every time, and the typeface cache keeps them.
 */
internal object Fidget {
    const val WEIGHT_UP = 250f
    const val WEIGHT_STEP = 25f
    const val WIDTH_TARGET = 60f
    const val WIDTH_STEP = 5f
    /** The swell's progress is drawn in this many steps: 250 of weight in steps of 25. */
    const val STEPS = 10
    const val HALF_MS = 250
    const val STAGGER_MS = 75L
    const val MAX_RANK = 3

    /** Whether [face] can fidget: it has a weight to swell. */
    fun eligible(face: WidgetTypeface): Boolean = face.axes.any { it.tag == "wght" }

    /** [progress] (0 to 1) as the step it is drawn at. */
    fun step(progress: Float): Int = (progress.coerceIn(0f, 1f) * STEPS).roundToInt()

    /**
     * The axes of [face] at [step] of the swell, from the widget's own [stored] axes: the weight up by [WEIGHT_UP] (within the axis) and
     * Google Sans Flex's width toward [WIDTH_TARGET] (left alone when it is already that narrow). Each moves from its rest value in whole
     * steps, so step 0 is exactly the rest font and nothing else is ever built.
     */
    fun axesAt(face: WidgetTypeface, stored: Map<String, Float>, step: Int): Map<String, Float> {
        val rest = WidgetTypefaces.axisValues(face, stored)
        val t = step.coerceIn(0, STEPS) / STEPS.toFloat()
        if (t == 0f) return rest
        val out = LinkedHashMap(rest)
        face.axes.firstOrNull { it.tag == "wght" }?.let { axis ->
            val base = rest.getValue("wght")
            out["wght"] = (base + (WEIGHT_UP * t / WEIGHT_STEP).roundToInt() * WEIGHT_STEP).coerceIn(axis.min, axis.max)
        }
        if (face.key == "gsflex") face.axes.firstOrNull { it.tag == "wdth" }?.let { axis ->
            val base = rest.getValue("wdth")
            if (base > WIDTH_TARGET) out["wdth"] = (base + ((WIDTH_TARGET - base) * t / WIDTH_STEP).roundToInt() * WIDTH_STEP).coerceIn(axis.min, axis.max)
        }
        return out
    }

    /** How long a figure waits before it swells after a touch: 0, 75, 150 or 225 ms by how many figure-widths it is from the finger,
     *  so the swell spreads out from where it was touched. */
    fun delayMs(distance: Float, figureWidth: Float): Long {
        if (!distance.isFinite() || figureWidth <= 0f) return 0L
        return (distance / figureWidth).toInt().coerceIn(0, MAX_RANK) * STAGGER_MS
    }

    /** The wait for a swell that is not from a touch (a new minute): along the figures in reading order. */
    fun orderDelayMs(index: Int): Long = index.coerceIn(0, MAX_RANK) * STAGGER_MS
}
