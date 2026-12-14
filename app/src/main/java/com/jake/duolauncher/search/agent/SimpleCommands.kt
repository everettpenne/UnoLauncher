package com.jake.duolauncher.search.agent

import com.jake.duolauncher.search.agent.tools.AlarmCancelTool
import com.jake.duolauncher.search.agent.tools.AlarmTool
import com.jake.duolauncher.search.agent.tools.AlarmsShowTool
import com.jake.duolauncher.search.agent.tools.BrightnessTool
import com.jake.duolauncher.search.agent.tools.CameraTool
import com.jake.duolauncher.search.agent.tools.DirectionsTool
import com.jake.duolauncher.search.agent.tools.EmailTool
import com.jake.duolauncher.search.agent.tools.FocusTool
import com.jake.duolauncher.search.agent.tools.MediaTool
import com.jake.duolauncher.search.agent.tools.NoteTool
import com.jake.duolauncher.search.agent.tools.OpenAppTool
import com.jake.duolauncher.search.agent.tools.RingerTool
import com.jake.duolauncher.search.agent.tools.StopwatchTool
import com.jake.duolauncher.search.agent.tools.TimerCancelTool
import com.jake.duolauncher.search.agent.tools.TimerTool
import com.jake.duolauncher.search.agent.tools.TorchTool
import com.jake.duolauncher.search.agent.tools.VolumeTool
import com.jake.duolauncher.search.agent.tools.WebSearchTool

/**
 * The plain commands every phone assistant has to get right, read by the launcher itself: "set an alarm for 7", "start a 10 minute
 * timer", "turn the torch on", "open Maps", "volume to 30 percent".
 *
 * Before this, each of them went to a model to be turned into a plan, and whether the alarm got set depended on which model was
 * there and how it felt about the wording. A sentence that is wholly one of these shapes is not a question for a model: it is read
 * here, in a few microseconds, the same way every time, and run through the same loop as any plan (so a value is checked, Undo works
 * and the turn is kept). Anything that is not wholly one of them (two things at once, a condition, a time the parser cannot read) is
 * left to the model, exactly as before. Pure, so every phrasing is unit-tested.
 */
internal object SimpleCommands {
    private val lead = Regex("""^(?:(?:please|pls|hey|ok|okay|hi|qwen|uno|then|so|and|now|alright|great|cool)[\s,]+)*(?:(?:can|could|would|will) you (?:please )?|i need you to |i want you to |i'd like you to |go ahead and )?(?:just )?""", RegexOption.IGNORE_CASE)
    private val tail = Regex("""(?:[\s,]+(?:please|pls|thanks|thank you|for me|now|right now|again|then))+$""", RegexOption.IGNORE_CASE)

    private fun plain(query: String): String =
        tail.replace(lead.replace(query.trim().trimEnd('.', '!', '?'), ""), "").replace(Regex("""\s+"""), " ").trim()

    private fun r(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)
    private fun step(tool: Tool, vararg values: Pair<String, String>) = Step(tool, Params(values.toMap()))

    // ---- alarms ---------------------------------------------------------------------------------------------------------------
    private val alarmSet = listOf(
        r("""^(?:set|create|make|add|put|schedule)(?: me)?(?: up)? (?:an? |the |my |another )?alarm (?:for |at |to go off at |to ring at )?(.+)$"""),
        r("""^wake me(?: up)? (?:at |by |around )?(.+)$"""),
        r("""^alarm (?:for |at )?(.+)$"""),
        r("""^(?:set|create|make|add) (?:an? |the )?(.+?) alarm$"""),
    )
    private val alarmShow = r("""^(?:show|open|see|list|view|check|display)(?: me)? (?:my |the |all (?:of )?(?:my |the )?)?alarms?(?: list)?$|^what alarms (?:do i have|are)(?: set)?$|^what(?:'s| is| are) my alarms?$""")
    private val alarmOff = r("""^(?:cancel|delete|remove|turn off|switch off|dismiss|clear|stop|disable) (?:my |the |that )?(?:next )?alarm$|^turn (?:my |the )?alarm off$""")
    private val alarmOffAt = r("""^(?:cancel|delete|remove|turn off|switch off|dismiss|clear|disable) (?:my |the )?(?:alarm (?:for|at) )?(.+?)(?: alarm)?$""")
    private val anotherDay = r("""\b(monday|tuesday|wednesday|thursday|friday|saturday|sunday|next week|every|daily|weekdays?|weekends?|each)\b""")
    /** Words after a time that say which half of the day or which of the next two days, and change nothing about how it is read. */
    private val dayWords = r("""\s+(?:tomorrow morning|tomorrow|this morning|in the morning|this evening|in the evening|tonight|today|this afternoon|in the afternoon)$""")

    private fun alarm(q: String): Step? {
        if (alarmShow.matches(q)) return step(AlarmsShowTool)
        if (alarmOff.matches(q)) return step(AlarmCancelTool, "when" to "")
        if (anotherDay.containsMatchIn(q)) return null
        for (shape in alarmSet) {
            val said = shape.matchEntire(q)?.groupValues?.get(1)?.trim() ?: continue
            // As the person said it where the parser reads that ("8 tonight" is 20:00), else without the words that only say which day.
            val time = listOf(said, dayWords.replace(said, "")).firstOrNull { SpokenTime.alarm(it) != null } ?: return null
            return step(AlarmTool, "when" to time)
        }
        if (q.contains("alarm", ignoreCase = true)) alarmOffAt.matchEntire(q)?.groupValues?.get(1)?.trim()?.let { at ->
            if (SpokenTime.alarm(at) is SpokenTime.Alarm.At) return step(AlarmCancelTool, "when" to at)
        }
        return null
    }

    // ---- timer and stopwatch ---------------------------------------------------------------------------------------------------
    private val timerSet = listOf(
        r("""^(?:set|start|create|make|run|begin|put on|give me)(?: me)? (?:an? |the |another )?(?:countdown )?timer (?:for |of )?(.+)$"""),
        r("""^(?:set|start|create|make|run|begin|put on|give me) (?:an? |another )?(.+?)[ -](?:countdown )?timer$"""),
        r("""^timer (?:for |of )?(.+)$"""),
        r("""^count ?down (?:from |for )?(.+)$"""),
        r("""^(.+?) timer$"""),
    )
    private val timerOff = r("""^(?:cancel|stop|end|clear|kill|delete|remove|turn off|dismiss) (?:the |my |that )?(?:countdown )?timer$""")
    private val swStart = r("""^(?:start|begin|run|resume|open) (?:the |a |my )?stop ?watch$|^stop ?watch$|^start timing$""")
    private val swStop = r("""^(?:stop|pause|end|halt) (?:the |my )?stop ?watch$|^stop timing$""")
    private val swReset = r("""^(?:reset|clear|restart|zero) (?:the |my )?stop ?watch$""")

    private fun clock(q: String): Step? {
        if (timerOff.matches(q)) return step(TimerCancelTool)
        if (swStart.matches(q)) return step(StopwatchTool, "action" to "start")
        if (swStop.matches(q)) return step(StopwatchTool, "action" to "stop")
        if (swReset.matches(q)) return step(StopwatchTool, "action" to "reset")
        for (shape in timerSet) {
            val length = shape.matchEntire(q)?.groupValues?.get(1)?.trim() ?: continue
            // A length the parser reads whole, and nothing else in it ("…and turn on the torch" is two things: the model's).
            // "An hour and a half" and "2 minutes and 30 seconds" are one length.
            val bare = length.replace(r("""\band (?:a half|a quarter|[\w-]+ (?:hours?|hrs?|minutes?|mins?|seconds?|secs?))\b"""), "")
            if (r("""\b(and|then|also)\b""").containsMatchIn(bare)) return null
            val seconds = SpokenTime.seconds(length) ?: continue
            if (seconds in 1..86_400) return step(TimerTool, "length" to length, "label" to "")
        }
        return null
    }

    // ---- torch, focus, sound, screen ---------------------------------------------------------------------------------------------
    private const val LIGHT = """(?:torch|flash ?light|light)"""
    private val torchA = r("""^(?:turn|switch|put) (?:the |my )?$LIGHT (on|off)$""")
    private val torchB = r("""^(?:turn|switch) (on|off) (?:the |my )?$LIGHT$""")
    private val torchC = r("""^$LIGHT (on|off)$""")
    private val focusA = r("""^(?:turn|switch) (?:the |my )?(?:focus|do not disturb|dnd)(?: mode)? (on|off)$""")
    private val focusB = r("""^(?:turn|switch) (on|off) (?:the |my )?(?:focus|do not disturb|dnd)(?: mode)?$""")
    private const val VOL = """(?:the |my )?(?:media |music )?(?:volume|sound)"""
    private val volTo = r("""^(?:set|turn|put|change|make) $VOL (?:up |down )?(?:to|at) (\d{1,3}) ?(?:%|percent)?$|^$VOL (?:to|at)? ?(\d{1,3}) ?(?:%|percent)?$""")
    private val volUp = r("""^(?:turn|put) $VOL up$|^turn up $VOL$|^$VOL up$|^(?:make it |a bit |a little )?louder$|^(?:raise|increase) $VOL$""")
    private val volDown = r("""^(?:turn|put) $VOL down$|^turn down $VOL$|^$VOL down$|^(?:make it |a bit |a little )?quieter$|^(?:lower|decrease|reduce) $VOL$""")
    private val volMute = r("""^mute(?: it| $VOL| the phone| my phone)?$|^(?:turn|switch) $VOL off$""")
    private val volMax = r("""^(?:max|full|maximum) volume$|^(?:set|turn|put) $VOL (?:to )?(?:max|full|maximum|all the way up)$""")
    private const val BRI = """(?:the |my )?(?:screen )?brightness"""
    private val briTo = r("""^(?:set|turn|put|change|make) $BRI (?:up |down )?(?:to|at) (\d{1,3}) ?(?:%|percent)?$|^$BRI (?:to|at)? ?(\d{1,3}) ?(?:%|percent)?$""")
    private val briUp = r("""^(?:turn|put) $BRI up$|^turn up $BRI$|^$BRI up$|^(?:make (?:it|the screen) )?brighter$|^(?:raise|increase) $BRI$""")
    private val briDown = r("""^(?:turn|put) $BRI down$|^turn down $BRI$|^$BRI down$|^(?:make (?:it|the screen) )?dimmer$|^dim the screen$|^(?:lower|decrease|reduce) $BRI$""")
    private val ringer = r("""^(?:put|set|switch|turn) (?:the |my )?phone (?:on|to|on to|into) (silent|vibrate|ring)(?: mode)?$|^(silent|vibrate) mode(?: on)?$|^silence (?:the |my )?phone$""")
    private val media = r("""^(play|pause|resume|skip)(?: (?:the |my )?(?:music|song|track|audio|playback|podcast|video|this song|this track))?$|^(next|previous|skip) (?:song|track)$|^(pause) it$""")

    private fun firstGroup(m: MatchResult): String = m.groupValues.drop(1).first { it.isNotEmpty() }

    private fun switches(q: String): Step? {
        (torchA.matchEntire(q) ?: torchB.matchEntire(q) ?: torchC.matchEntire(q))?.let { return step(TorchTool, "on" to (it.groupValues[1].lowercase() == "on").toString()) }
        (focusA.matchEntire(q) ?: focusB.matchEntire(q))?.let { return step(FocusTool, "on" to (it.groupValues[1].lowercase() == "on").toString()) }
        volTo.matchEntire(q)?.let { m -> firstGroup(m).toIntOrNull()?.takeIf { it in 0..100 }?.let { return step(VolumeTool, "level" to "$it%") } }
        if (volUp.matches(q)) return step(VolumeTool, "level" to "up")
        if (volDown.matches(q)) return step(VolumeTool, "level" to "down")
        if (volMute.matches(q)) return step(VolumeTool, "level" to "mute")
        if (volMax.matches(q)) return step(VolumeTool, "level" to "max")
        briTo.matchEntire(q)?.let { m -> firstGroup(m).toIntOrNull()?.takeIf { it in 0..100 }?.let { return step(BrightnessTool, "level" to "$it%") } }
        if (briUp.matches(q)) return step(BrightnessTool, "level" to "up")
        if (briDown.matches(q)) return step(BrightnessTool, "level" to "down")
        ringer.matchEntire(q)?.let { m -> return step(RingerTool, "mode" to (m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.lowercase() ?: "silent")) }
        media.matchEntire(q)?.let { m ->
            val action = when (firstGroup(m).lowercase()) { "resume", "play" -> "play"; "skip", "next" -> "next"; "previous" -> "previous"; else -> "pause" }
            return step(MediaTool, "action" to action)
        }
        return null
    }

    // ---- apps and notes ------------------------------------------------------------------------------------------------------------
    private val open = r("""^(?:open|launch|start|go to|show me|bring up|pull up)(?: up)? (?:the |my )?(.{2,40}?)(?: app| application)?$""")
    /** Names that are not an app to open but something a tool of its own does, or that need the model to work out. */
    private val notAnApp = r("""\b(alarms?|timer|stopwatch|settings?|calendar at|website|page|link|file|note|camera to|it|that|this|them|something|anything)\b|https?:|www\.|\.\w{2,4}$""")
    private val note = r("""^(?:make|take|write|save|add|create|jot)(?: me)?(?: down)? (?:a |the )?note(?: down)?(?: that| saying| to self| to say| of)?[:,]? (.{2,400})$|^note(?: to self)?[:,]? (.{2,400})$|^(?:write|jot) (?:this |that )?down[:,]? (.{2,400})$""")

    private fun things(q: String, original: String): Step? {
        note.matchEntire(q)?.let { m ->
            // A note keeps the person's own capitals and punctuation: it is cut from what they typed, not from the lowered form.
            val text = firstGroup(m).trim()
            val at = original.indexOf(text, ignoreCase = true)
            return step(NoteTool, "text" to (if (at >= 0) original.substring(at, at + text.length) else text).trim())
        }
        open.matchEntire(q)?.groupValues?.get(1)?.trim()?.let { name ->
            if (!notAnApp.containsMatchIn(name) && !r("""\b(and|then)\b""").containsMatchIn(name)) return step(OpenAppTool, "app" to name)
        }
        return null
    }

    // ---- the web, a place, the camera, an email ------------------------------------------------------------------------------------
    // Each hands words to another app and sends nothing itself. The small model on the phone answered these with "I can't".
    private val web = r("""^(?:search (?:the web|the internet|online|google) for|do a web search for|web search(?: for)?|google for|look up online|look online for|search online for) (.{2,200})$|^look up (.{2,200}?) (?:online|on the web|on google)$""")
    private val route = r("""^(?:navigate|(?:get |give |show )?(?:me )?directions|get me|route|drive|take me) to (.{2,120})$|^how do i get to (.{2,120})$""")
    private val notAPlace = r("""\b(settings?|app|screen|page|menu|list|alarms?|timers?|notes?|calendar)\b""")
    private val camera = r("""^take (?:a |an |my )?(selfie|photo|picture|pic|video)$|^(selfie)$|^(?:record|shoot|film|take) (?:a |some )?(video)$""")
    private val email = r("""^(?:send (?:an? )?(?:email|e-mail) to|write (?:an? )?(?:email|e-mail) to|email|e-mail|mail) (\S+@\S+\.\w+)(?:(?: saying| that says| to say|:|,) (.{1,2000}))?$""")

    private fun handOff(q: String, original: String): Step? {
        // The person's own capitals are kept in what is handed on, as a note keeps them.
        fun own(text: String) = original.indexOf(text, ignoreCase = true).let { if (it >= 0) original.substring(it, it + text.length) else text }.trim()
        web.matchEntire(q)?.let { return step(WebSearchTool, "query" to own(firstGroup(it))) }
        route.matchEntire(q)?.let { m ->
            val place = firstGroup(m).trim()
            if (!notAPlace.containsMatchIn(place) && !r("""\b(and|then)\b""").containsMatchIn(place)) return step(DirectionsTool, "place" to own(place))
        }
        camera.matchEntire(q)?.let { m ->
            return step(CameraTool, "mode" to when (firstGroup(m).lowercase()) { "selfie" -> "selfie"; "video" -> "video"; else -> "photo" })
        }
        email.matchEntire(q)?.let { m ->
            val body = m.groupValues[2].trim()
            return if (body.isEmpty()) step(EmailTool, "to" to m.groupValues[1]) else step(EmailTool, "to" to m.groupValues[1], "body" to own(body))
        }
        return null
    }

    /** The one step [query] wholly asks for, or null when it is not one of these shapes. */
    private fun one(query: String): Step? {
        val q = plain(query)
        if (q.length !in 2..160 || q.contains('\n')) return null
        val original = query.trim().trimEnd('.', '!', '?')
        return alarm(q) ?: clock(q) ?: switches(q) ?: handOff(q, original) ?: things(q, original)
    }

    /** A sentence before the request that says why and asks for nothing: "I'm going to bed. Set an alarm for 6…". One that asks
     *  for something or sets a condition ("I'm going to need a taxi.", "I'm out if it rains.") is part of the request: the model's. */
    private val preamble = r("""^(?![^.!?]*\b(?:need|want|wish|would like|have to|must|should|help|can you|could you|please|if|when|unless)\b)(?:i'm|i am|i'll|i will|i've|i have|we're|we are|it's|it is|good ?night|bed ?time|time for bed|heading|going|off to)\b[^.!?]{0,60}[.!]\s+""")

    private val joins = Regex("""\s+(?:and then|and also|and|then)\s+|\s*[,;]\s*(?:(?:and then|and also|and|then)\s+)?""", RegexOption.IGNORE_CASE)

    /**
     * The one step [query] plainly asks for, or the two or three it asks for one after another ("set an alarm for 6:30 and start a
     * ten minute timer"), when every part is a plain command by itself. Anything else (a part that leans on another: "and call it
     * gym") is the model's.
     */
    fun read(query: String): Plan.Steps? {
        one(query)?.let { return Plan.Steps(listOf(it)) }
        // An email's or a search's own words may hold "and" or a comma: such a request is one command or it is the model's.
        val whole = preamble.replace(query.trim(), "").trim()
        if (whole != query.trim()) one(whole)?.let { return Plan.Steps(listOf(it)) }
        val parts = whole.trimEnd('.', '!', '?').split(joins).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size !in 2..3) return null
        val steps = parts.map { one(it) ?: return null }
        // Words handed to another app are one request by themselves: split at "and", half of them would go and half be read as a command.
        if (steps.any { it.tool === WebSearchTool || it.tool === EmailTool || it.tool === DirectionsTool }) return null
        // The same thing twice is not two commands read right ("torch on and off").
        if (steps.map { it.tool }.distinct().size != steps.size) return null
        return Plan.Steps(steps)
    }
}
