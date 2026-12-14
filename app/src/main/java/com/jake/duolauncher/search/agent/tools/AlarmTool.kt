package com.jake.duolauncher.search.agent.tools

import com.jake.duolauncher.search.agent.*

internal object AlarmTool : Tool(
    name = "alarm",
    summary = "Sets an alarm. when: a clock time or how long from now, in the person's words.",
    params = listOf(Param("when", Kind.Text, maxLength = 60)),
    effect = Effect.Local,
    examples = listOf("alarm for 7:15", "wake me up in 45 minutes", "set an alarm for half past six"),
) {
    private const val ASK = "What time should the alarm be for?"
    private const val AT = "_at"
    private const val EVENT = "_event"
    private const val LEAD = "_lead"

    /** A time worked out from the calendar ([bind]) is the time; otherwise the words are read as a clock time or "in 45 minutes". */
    private fun target(params: Params): SpokenTime.Alarm? = (params.values[AT] ?: params.text("when"))?.let { SpokenTime.alarm(it) }

    /** "30 minutes before my first meeting", when that is what the step says. */
    private fun event(params: Params): EventTime.Ref? = params.text("when")?.let { EventTime.parse(it) }

    /** The time must be one the person gave: a clock time, a length from now, or something in their calendar that they named. */
    override fun missing(params: Params, said: String): Missing? {
        event(params)?.let { return if (EventTime.said(said, it)) null else Missing(ASK, "when") }
        val target = target(params) ?: return Missing(ASK, "when")
        return if (SpokenTime.saidWhole(said, target) { SpokenTime.alarm(it) }) null else Missing(ASK, "when")
    }

    override fun mended(params: Params, said: String): Params {
        if (missing(params, said) == null) return params
        val time = SpokenTime.theOne(said) { SpokenTime.alarm(it) } ?: return params
        return Params(params.values + ("when" to time))
    }

    /** A time given by the calendar is looked up once, here, so what is shown and what is set are the same event. */
    override fun bind(params: Params, env: ToolEnv): Params {
        val ref = event(params) ?: return params
        // Looked up afresh each time: a time found for an earlier run of the same step is not kept if the event has gone.
        val asked = Params(params.values - setOf(AT, EVENT, LEAD))
        if (Capability.CalendarRead !in env.capabilities()) return asked
        val found = EventTime.resolve(ref, env.events(), env.now()) as? EventTime.Found.At ?: return asked
        return Params(asked.values + mapOf(AT to "%02d:%02d".format(found.alarm.hour, found.alarm.minute), EVENT to found.event.title,
            LEAD to Speak.duration(ref.minutes * 60)))
    }

    override fun problem(params: Params, env: ToolEnv): String? {
        val ref = event(params) ?: return null
        if (params.values[AT] != null) return null
        if (Capability.CalendarRead !in env.capabilities()) return "I can't see your calendar. Allow calendar access for Uno, or tell me the time."
        return (EventTime.resolve(ref, env.events(), env.now()) as? EventTime.Found.None)?.why
    }

    private fun because(params: Params): String = params.values[EVENT]?.let { ", ${params.values[LEAD]} before “$it”" }.orEmpty()

    override fun describe(params: Params, env: ToolEnv): String? = when (val t = target(params)) {
        is SpokenTime.Alarm.At -> "Set an alarm for ${Speak.time(t.hour, t.minute, env.clock24)}${because(params)}"
        is SpokenTime.Alarm.In -> "Set an alarm in ${Speak.duration(t.minutes * 60)}"
        null -> null
    }

    override suspend fun execute(params: Params, env: ToolEnv): ToolResult {
        // Unbound (a plan run without the loop's binding): settle it now, by the same rules.
        val bound = if (event(params) != null && params.values[AT] == null) bind(params, env) else params
        if (event(bound) != null && bound.values[AT] == null) return ToolResult(false, problem(bound, env) ?: "I couldn't find that in your calendar.")
        return when (val t = target(bound)) {
            // Named for what it is before, so the alarm says why it is ringing.
            is SpokenTime.Alarm.At -> Alarms.set(env, t.hour, t.minute, bound.values[EVENT], because(bound), asked = bound.text("when").orEmpty())
            is SpokenTime.Alarm.In -> {
                val now = env.now()
                val (hour, minute) = com.jake.duolauncher.search.ActionLogic.alarmAt(t.minutes, now.hour, now.minute)
                Alarms.set(env, hour, minute, null, " (in ${Speak.duration(t.minutes * 60)})")
            }
            null -> ToolResult(false, "I didn't catch what time the alarm is for.")
        }
    }
}

/**
 * Setting an alarm, for every tool that does: it is handed to the clock app, which keeps and rings it, and what is said afterwards is
 * what happened and nothing more. Set means the phone's next alarm shows it (or an earlier one stands in front of it); anything less
 * is said as what it is, so "set" is never said of an alarm the person still has to save.
 */
internal object Alarms {
    private val tomorrow = Regex("""\btomorrow\b""", RegexOption.IGNORE_CASE)

    /** [label]: what it is for, when it is a reminder. [why]: words that go after the time. [asked]: the time as the person put it. */
    suspend fun set(env: ToolEnv, hour: Int, minute: Int, label: String?, why: String = "", asked: String = ""): ToolResult {
        val now = env.now()
        val at = Speak.nextAt(hour, minute, now)
        val time = Speak.time(hour, minute, env.clock24)
        val day = if (at.toLocalDate() == now.toLocalDate()) "today" else "tomorrow"
        val named = label?.takeIf { it.isNotBlank() }?.let { "“$it” " }.orEmpty()
        // The clock app sets the next time the clock reads this, and has no way to be told a day: said, when that is not the day asked for.
        val sooner = if (day == "today" && tomorrow.containsMatchIn(asked)) ". The clock app rings at the next $time, which is today" else ""
        return when (env.setAlarm(hour, minute, label)) {
            AlarmSet.SET -> ToolResult(true, (if (label.isNullOrBlank()) "Alarm set for " else "Reminder ${named}set for ") + "$time $day$why$sooner", undo = {
                if (env.dismissAlarm(hour, minute)) ToolResult(true, "Asked Clock to cancel the $time alarm") else ToolResult(false, "I couldn't cancel it. Open Clock to switch it off.")
            })
            AlarmSet.UNCONFIRMED -> ToolResult(true, "I asked Clock for an alarm ${named}at $time, but couldn't confirm it was set. Your alarms are open to check")
            AlarmSet.OPENED -> ToolResult(true, "Clock is open with ${named}$time filled in. It is not set until you tap Save there")
            AlarmSet.FAILED -> ToolResult(false, "The clock app wouldn't take an alarm for $time.")
        }
    }
}

/** Switching an alarm off: the clock app is asked to, by its time or as the next one there is, and nothing is opened unless it has to ask which. */
internal object AlarmCancelTool : Tool(
    name = "alarm_cancel",
    summary = "Switches off an alarm in the clock app without opening it. when: that alarm's clock time, or empty for the next alarm.",
    params = listOf(Param("when", Kind.Text, required = false, maxLength = 60)),
    effect = Effect.Local,
    examples = listOf("cancel my 7am alarm", "turn off my alarm", "delete the alarm you just set"),
) {
    private fun at(params: Params): SpokenTime.Alarm.At? = params.text("when")?.let { SpokenTime.alarm(it) } as? SpokenTime.Alarm.At

    override fun describe(params: Params, env: ToolEnv): String? =
        at(params)?.let { "Switch off the ${Speak.time(it.hour, it.minute, env.clock24)} alarm" } ?: "Switch off the next alarm"

    override suspend fun execute(params: Params, env: ToolEnv): ToolResult {
        val before = env.nextAlarm()
        val t = at(params)
        val which = t?.let { "the ${Speak.time(it.hour, it.minute, env.clock24)} alarm" } ?: "your next alarm"
        if (t == null && before == null) return ToolResult(true, "No alarm is set")
        val asked = if (t != null) env.dismissAlarm(t.hour, t.minute) else env.dismissNextAlarm()
        if (!asked) return ToolResult(false, "The clock app wouldn't switch that off. Open Clock to do it.")
        // The phone's next alarm moving on is the proof; when another alarm stood in front of this one there is nothing to read.
        repeat(14) { kotlinx.coroutines.delay(150); if (env.nextAlarm() != before) return ToolResult(true, "Switched off $which") }
        // An alarm that was not the next one: the phone's next alarm rightly stays as it was, and the clock app was asked.
        if (t != null && before != null && (before.hour != t.hour || before.minute != t.minute)) return ToolResult(true, "Asked Clock to switch off $which")
        return ToolResult(true, "I asked Clock to switch off $which, but couldn't confirm it. Clock may be asking which one")
    }
}
