package com.jake.duolauncher.agent

import com.jake.duolauncher.AppEntry
import com.jake.duolauncher.search.Chat
import com.jake.duolauncher.search.ChatLog
import com.jake.duolauncher.search.ChatTurn
import com.jake.duolauncher.search.RemoteConfig
import com.jake.duolauncher.search.RemoteTransport
import com.jake.duolauncher.search.agent.*
import com.jake.duolauncher.search.agent.tools.AlarmCancelTool
import com.jake.duolauncher.search.agent.tools.AlarmTool
import com.jake.duolauncher.search.agent.tools.CalendarTool
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test
import java.time.LocalDateTime

/** The assistant as one conversation: the pure rules (markup, history, claims) and the loop with a scripted model behind it. */
class ConverseTest {
    private val now: LocalDateTime = LocalDateTime.of(2026, 12, 14, 22, 0)

    private open class Phone(private val at: LocalDateTime) : ToolEnv {
        var alarmAnswer = AlarmSet.SET
        val alarms = ArrayList<String>()
        val dismissed = ArrayList<String>()
        var next: LocalDateTime? = null
        var dismissWorks = true
        var eventId: Long? = null
        val events = ArrayList<String>()
        val deleted = ArrayList<Long>()
        var calendarOpened = false
        /** Set by a step that "opened" something that never came up. */
        var failNextOpen = false
        override val noteSlot: Int? = null
        override val apps: List<AppEntry> = emptyList()
        override val clock24: Boolean get() = false
        override fun now(): LocalDateTime = at
        override fun focusOn() = false
        override fun toggleFocus() = Unit
        override fun startTimer(seconds: Long) = Unit
        override fun cancelTimer() = Unit
        override fun toggleStopwatch() = true
        override fun toggleTorch() = true
        override fun openAlarm(hour: Int?, minute: Int?, inMinutes: Int?) = Unit
        override fun openApp(entry: AppEntry) = true
        override fun openDialer(number: String) = Unit
        override fun openMessages(number: String) = Unit
        override fun openUrl(url: String) = Unit
        override fun openCalendar(title: String, inMinutes: Int, durationMinutes: Int) { calendarOpened = true }
        override fun openWebSearch(query: String) = Unit
        override fun openSettingsPanel(panel: String) = Unit
        override fun writeNote(text: String): String? = ""
        override suspend fun setAlarm(hour: Int, minute: Int, label: String?): AlarmSet { alarms += "%d:%02d".format(hour, minute); return alarmAnswer }
        override fun dismissAlarm(hour: Int, minute: Int): Boolean {
            if (!dismissWorks) return false
            dismissed += "%d:%02d".format(hour, minute); next = null; return true
        }
        override fun dismissNextAlarm(): Boolean { if (!dismissWorks) return false; dismissed += "next"; next = null; return true }
        override fun nextAlarm(): LocalDateTime? = next
        override fun addEvent(title: String, start: LocalDateTime, minutes: Int): Long? = eventId?.also { events += "$title $start $minutes" }
        override fun deleteEvent(id: Long): Boolean { deleted += id; return true }
        override fun openFailed(): Boolean = failNextOpen.also { failNextOpen = false }
    }

    private val ran = ArrayList<String>()
    private fun tool(name: String, ok: Boolean = true) = object : Tool(name, "does $name", effect = Effect.Local) {
        override suspend fun execute(params: Params, env: ToolEnv): ToolResult { ran += name; return ToolResult(ok, if (ok) "$name done" else "$name could not be done") }
    }
    private val a = tool("aa"); private val b = tool("bb"); private val broken = tool("broken", ok = false)
    private fun steps(vararg names: String) = """{"steps":[${names.joinToString(",") { """{"tool":"$it","params":{}}""" }}]}"""

    /** A model that replies with what it is given, one reply a time it is asked, and records what it was sent each time. */
    private class Scripted(vararg replies: TalkReply) : Talker {
        private val left = ArrayDeque(replies.toList())
        val sent = ArrayList<List<Msg>>()
        override suspend fun reply(messages: List<Msg>, onWords: (String) -> Unit): TalkReply {
            sent += messages.toList()
            return left.removeFirstOrNull() ?: TalkReply.Silent("nothing scripted")
        }
    }

    private val unused = object : Planner { override suspend fun plan(request: PlanRequest): ParseResult = error("a conversation is not planned") }

    private fun loop(phone: Phone = Phone(now), tools: List<Tool> = listOf(a, b, broken), states: MutableList<AgentState> = mutableListOf()) =
        AgentLoop(unused, Executor(phone, maxSteps = Catalogue.MAX_STEPS_V2, maxPerTool = Executor.MAX_PER_TOOL_V2), tools = tools,
            onState = { states += it }, protocol = Catalogue.V3)

    private fun only(json: String?): Pair<String, JSONObject> {
        val step = JSONObject(json!!).getJSONArray("steps").also { assertEquals(1, it.length()) }.getJSONObject(0)
        return step.getString("tool") to step.getJSONObject("params")
    }

    // ---------------------------------------------------------------- the model's own markup

    @Test fun functionMarkupIsReadIntoSteps() {
        val (tool, params) = only(ConverseRules.nativeCalls("<tool_call><function=alarm><parameter=when>7am</parameter></function></tool_call>"))
        assertEquals("alarm", tool); assertEquals("7am", params.getString("when"))
    }

    @Test fun jsonInsideToolCallIsReadIntoSteps() {
        val (tool, params) = only(ConverseRules.nativeCalls("""<tool_call>{"name":"timer","arguments":{"length":"5 minutes"}}</tool_call>"""))
        assertEquals("timer", tool); assertEquals("5 minutes", params.getString("length"))
    }

    @Test fun aWrappedCallIsTheToolInsideIt() {
        val (tool, params) = only(ConverseRules.nativeCalls(
            """<tool_call><function=call_tool><parameter=tool>message</parameter><parameter=params>{"to":"Sam","text":"on my way"}</parameter></function></tool_call>"""))
        assertEquals("message", tool); assertEquals("Sam", params.getString("to")); assertEquals("on my way", params.getString("text"))
    }

    @Test fun wordsBeforeTheMarkupAreLeftOut() {
        val (tool, params) = only(ConverseRules.nativeCalls("Sure, setting that now.\n<tool_call><function=alarm><parameter=when>6:30</parameter></function></tool_call>"))
        assertEquals("alarm", tool); assertEquals("6:30", params.getString("when"))
    }

    @Test fun noMarkupIsNull() {
        assertNull(ConverseRules.nativeCalls("Paris is the capital of France."))
        assertNull(ConverseRules.nativeCalls("""{"steps":[{"tool":"alarm","params":{"when":"7am"}}]}"""))
        assertNull(ConverseRules.nativeCalls("<tool_call>not json</tool_call>"))
    }

    // ---------------------------------------------------------------- telling words from JSON as it arrives

    @Test fun startsJsonTellsWordsFromStepsAsSoonAsItCan() {
        assertEquals(false, ConverseRules.startsJson("Sure"))
        assertEquals(false, ConverseRules.startsJson("<b>bold words</b>"))
        assertEquals(true, ConverseRules.startsJson("  {\"st"))
        assertEquals(true, ConverseRules.startsJson("```json"))
        assertEquals(true, ConverseRules.startsJson("<tool_call><function"))
        assertEquals(true, ConverseRules.startsJson("<function=alarm>"))
        assertNull(ConverseRules.startsJson(""))
        assertNull(ConverseRules.startsJson("   "))
        assertNull(ConverseRules.startsJson("``"))
        assertNull(ConverseRules.startsJson("<tool"))
    }

    @Test fun aClaimIsToldFromAnOfferOrAnAnswer() {
        for (claim in listOf("I've set your alarm for 7.", "I have just turned the torch on", "Your alarm has been set for 7:00.",
            "The timer is now running.", "Done! It's on.", "All set for tomorrow.", "I'll go ahead and set that for you."))
            assertTrue(claim, ConverseRules.claimsAction(claim))
        for (words in listOf("What time do you want it for?", "Paris is the capital of France.", "I can set an alarm if you like.",
            "I don't know that one.", "You could try the weather app."))
            assertFalse(words, ConverseRules.claimsAction(words))
    }

    /** A question about setting something is not a claim that it was set. Fails today: "should I set" reads as "I set". */
    @Test fun aQuestionAboutDoingSomethingIsNotAClaim() {
        assertFalse(ConverseRules.claimsAction("What time should I set it for?"))
    }

    // ---------------------------------------------------------------- the conversation as it is sent

    private fun outcome(tool: Tool, say: String, vararg params: Pair<String, String>) =
        Executor.Outcome(Step(tool, Params(params.toMap())), ToolResult(true, say), 1)

    @Test fun historyCarriesWhatEachTurnDid() {
        val t0 = 1_000_000L
        val did = ConverseRules.did(listOf(outcome(AlarmTool, "Alarm set for 7:00 AM tomorrow", "when" to "7am", "_at" to "07:00")))
        val chat = Chat(t0, listOf(
            ChatTurn(t0, "hi there", "Hello!", ChatTurn.Kind.ANSWER),
            ChatTurn(t0 + 1_000, "wake me at 7am", "Alarm set for 7:00 AM tomorrow", ChatTurn.Kind.DONE, did = did),
        ))
        val msgs = ConverseRules.history(chat, t0 + 60_000)
        assertEquals(listOf("user", "assistant", "user", "assistant", "user", "assistant"), msgs.map { it.role })
        assertEquals("hi there", msgs[0].text)
        assertEquals("wake me at 7am", msgs[2].text)
        // The step as the model would have written it, without the phone's own working values.
        val step = JSONObject(msgs[3].text).getJSONArray("steps").getJSONObject(0)
        assertEquals("alarm", step.getString("tool")); assertEquals("7am", step.getJSONObject("params").getString("when"))
        assertFalse(step.getJSONObject("params").has("_at"))
        assertEquals("Results:\n- alarm: Alarm set for 7:00 AM tomorrow", msgs[4].text)
        assertEquals("Alarm set for 7:00 AM tomorrow", msgs[5].text)
        assertEquals("hi there\nwake me at 7am", ConverseRules.saidSoFar(chat, t0 + 60_000))
        // A conversation that has gone quiet is not carried on.
        assertTrue(ConverseRules.history(chat, t0 + 1_000 + ChatLog.NEW_AFTER_MS).isEmpty())
        assertEquals("", ConverseRules.saidSoFar(chat, t0 + 1_000 + ChatLog.NEW_AFTER_MS))
        assertTrue(ConverseRules.history(null, t0).isEmpty())
        assertEquals("", ConverseRules.did(emptyList()))
    }

    @Test fun resultsSayWhatFailed() {
        val failed = Executor.Outcome(Step(broken, Params(emptyMap())), ToolResult(false, "broken could not\nbe done"), 1)
        assertEquals("Results:\n- aa: aa done\n- broken: FAILED: broken could not be done", ConverseRules.results(listOf(outcome(a, "aa done"), failed)))
    }

    @Test fun theSystemPromptOnlyListsToolsWhenThereAreSome() {
        val talk = ConverseRules.system(emptyList())
        assertTrue(talk.contains("Let Qwen do tasks")); assertFalse(talk.contains("\"steps\""))
        val act = ConverseRules.system(listOf(AlarmTool, AlarmCancelTool))
        assertTrue(act.contains("{\"steps\":[")); assertTrue(act.contains("alarm_cancel"))
    }

    @Test fun theMessageCarriesThePhoneFactsBeforeTheWords() {
        assertEquals("set an alarm", ConverseRules.user("set an alarm", "", ""))
        val u = ConverseRules.user("is it charging?", "Phone context (from this phone, now):\n- Battery: 80%", "")
        assertTrue(u, u.startsWith("Phone facts (read just now):\n- Battery: 80%"))
        assertTrue(u.endsWith("\n\nThe person says: is it charging?"))
    }

    @Test fun tidyTakesOffMarkdown() {
        assertEquals("It is not that.", ConverseRules.tidy("  It is **not** that.  "))
        assertEquals("Heading\nText", ConverseRules.tidy("## Heading\nText"))
    }

    // ---------------------------------------------------------------- the loop

    @Test fun wordsAreTheReply() = runBlocking {
        val states = mutableListOf<AgentState>()
        val talker = Scripted(TalkReply.Says("Paris is the capital of France."))
        val out = loop(states = states).converse(talker, emptyList(), "what's the capital of france?")
        assertEquals(AgentOutcome.Said("Paris is the capital of France."), out)
        assertTrue(ran.isEmpty())
        assertEquals(AgentState.Done("Paris is the capital of France.", false, said = true), states.last())
        // The instructions, then the person's words.
        assertEquals(listOf("system", "user"), talker.sent.single().map { it.role })
        assertEquals("what's the capital of france?", talker.sent.single().last().text)
    }

    @Test fun stepsAreRunAndTheirResultsAreTheAnswer() = runBlocking {
        val talker = Scripted(TalkReply.Acts(steps("aa", "bb")))
        val out = loop().converse(talker, listOf(Msg("user", "earlier"), Msg("assistant", "ok")), "do aa and bb") as AgentOutcome.Done
        assertEquals("aa done · bb done", out.summary)
        assertEquals(listOf("aa", "bb"), ran)
        // All worked and nothing more was asked for: no second reply is waited for.
        assertEquals(1, talker.sent.size)
        assertEquals(listOf("system", "user", "assistant", "user"), talker.sent.single().map { it.role })
    }

    @Test fun aFailedStepIsShownToTheModelAndItsWordsFollow() = runBlocking {
        val talker = Scripted(TalkReply.Acts(steps("broken")), TalkReply.Says("That didn't work. You can do it from Settings."))
        val out = loop().converse(talker, emptyList(), "do the broken thing") as AgentOutcome.Done
        assertEquals("broken could not be done — That didn't work. You can do it from Settings.", out.summary)
        assertEquals(2, talker.sent.size)
        val told = talker.sent[1].last()
        assertEquals("user", told.role)
        assertTrue(told.text, told.text.startsWith("Results:\n- broken: FAILED: broken could not be done"))
        assertEquals(steps("broken"), talker.sent[1][talker.sent[1].size - 2].text)
    }

    @Test fun aClaimWithNothingDoneIsChallengedOnce() = runBlocking {
        val shown = ArrayList<String>()
        val talker = Scripted(TalkReply.Says("I've set your alarm for 7."), TalkReply.Acts(steps("aa")))
        val out = loop().converse(talker, emptyList(), "do aa", onWords = { shown += it }) as AgentOutcome.Done
        assertEquals("aa done", out.summary)
        assertEquals(listOf("aa"), ran)
        assertEquals(2, talker.sent.size)
        assertTrue(talker.sent[1].last().text.contains("no steps were run in this turn"))
        assertEquals("I've set your alarm for 7.", talker.sent[1][talker.sent[1].size - 2].text)
        // What had been shown of the claim was taken back.
        assertEquals("", shown.last())
    }

    @Test fun aSecondClaimIsShownAsItIs() = runBlocking {
        val talker = Scripted(TalkReply.Says("I've set it."), TalkReply.Says("All set."))
        assertEquals(AgentOutcome.Said("All set."), loop().converse(talker, emptyList(), "thanks"))
        assertEquals(2, talker.sent.size)
    }

    @Test fun aTimeThePersonDidNotGiveIsPutRightFromTheirWords() = runBlocking {
        val phone = Phone(now)
        val talker = Scripted(TalkReply.Acts("""{"steps":[{"tool":"alarm","params":{"when":"7:00"}}]}"""))
        val out = loop(phone, tools = listOf(AlarmTool)).converse(talker, emptyList(), "set an alarm for 8am") as AgentOutcome.Done
        assertEquals(listOf("8:00"), phone.alarms)
        assertEquals("Alarm set for 8:00 AM tomorrow", out.summary)
    }

    /** Intended (AgentLoop.converse doc and comments): a value not in the person's words is challenged once; the same step again
     *  is then run. Fails today: converse calls proceed(mayAskAgain = false), so the Asks it gets back never has a fix and the
     *  guard at AgentLoop.kt:376 never fires; the turn ends in a question to the person instead. */
    @Test fun aValueNotInThePersonsWordsIsChallengedThenRunWhenTheModelInsists() = runBlocking {
        val phone = Phone(now)
        val step = """{"steps":[{"tool":"alarm","params":{"when":"7:00"}}]}"""
        val talker = Scripted(TalkReply.Acts(step), TalkReply.Acts(step))
        val out = loop(phone, tools = listOf(AlarmTool)).converse(talker, emptyList(), "wake me when the bakery opens")
        assertEquals(2, talker.sent.size)
        assertTrue(talker.sent[1].last().text, talker.sent[1].last().text.contains("was not found in it"))
        assertEquals("Alarm set for 7:00 AM tomorrow", (out as AgentOutcome.Done).summary)
        assertEquals(listOf("7:00"), phone.alarms)
    }

    @Test fun aValueNotInThePersonsWordsIsNotActedOn() = runBlocking {
        val phone = Phone(now)
        val step = """{"steps":[{"tool":"alarm","params":{"when":"7:00"}}]}"""
        val out = loop(phone, tools = listOf(AlarmTool)).converse(Scripted(TalkReply.Acts(step), TalkReply.Acts(step)), emptyList(), "wake me when the bakery opens")
        // Whatever else happens, nothing is set on a time the person never gave without the model being made to stand by it.
        assertTrue(out !is AgentOutcome.Done || phone.alarms == listOf("7:00"))
        assertTrue(phone.alarms.size <= 1)
    }

    private fun sse(text: String) = listOf("data: " + JSONObject().put("choices", JSONArray().put(JSONObject().put("delta", JSONObject().put("content", text)))), "", "data: [DONE]")

    @Test fun theModelsOwnMarkupIsRunLikeJson() = runBlocking {
        val phone = Phone(now)
        val markup = "Sure.\n<tool_call><function=alarm><parameter=when>6:30am</parameter></function></tool_call>"
        val talker = RemoteTalker(RemoteConfig("https://example.invalid/v1/chat/completions", "a-model", "a-key"),
            transport = RemoteTransport { _, _ -> flow { sse(markup).forEach { emit(it) } } })
        val shown = ArrayList<String>()
        val out = loop(phone, tools = listOf(AlarmTool)).converse(talker, emptyList(), "wake me at 6:30am", onWords = { shown += it }) as AgentOutcome.Done
        assertEquals(listOf("6:30"), phone.alarms)
        assertEquals("Alarm set for 6:30 AM tomorrow", out.summary)
        assertFalse(shown.any { it.contains("<tool_call>") })
    }

    // ---------------------------------------------------------------- alarm, alarm_cancel and calendar results

    private fun alarm(phone: Phone, `when`: String) = runBlocking { AlarmTool.execute(Params(mapOf("when" to `when`)), phone) }

    @Test fun anAlarmSaysWhatReallyHappened() = runBlocking {
        val phone = Phone(now)
        val set = alarm(phone, "8am")
        assertTrue(set.ok); assertEquals("Alarm set for 8:00 AM tomorrow", set.say)
        assertEquals("Asked Clock to cancel the 8:00 AM alarm", set.undo!!.invoke().say)
        assertEquals(listOf("8:00"), phone.dismissed)

        phone.alarmAnswer = AlarmSet.OPENED
        val opened = alarm(phone, "8am")
        assertTrue(opened.ok); assertNull(opened.undo)
        assertEquals("Clock is open with 8:00 AM filled in. It is not set until you tap Save there", opened.say)

        phone.alarmAnswer = AlarmSet.UNCONFIRMED
        assertEquals("I asked Clock for an alarm at 8:00 AM, but couldn't confirm it was set. Your alarms are open to check", alarm(phone, "8am").say)

        phone.alarmAnswer = AlarmSet.FAILED
        val failed = alarm(phone, "8am")
        assertFalse(failed.ok); assertEquals("The clock app wouldn't take an alarm for 8:00 AM.", failed.say)

        // Later the same day is "today".
        phone.alarmAnswer = AlarmSet.SET
        assertEquals("Alarm set for 11:30 PM today", alarm(phone, "11:30pm").say)
    }

    @Test fun aPhoneThatCannotSetAlarmsOpensClockAsBefore() = runBlocking {
        var opened: String? = null
        val plain = object : Phone(now) {
            override fun openAlarm(hour: Int?, minute: Int?, inMinutes: Int?) { opened = "$hour:$minute" }
            override suspend fun setAlarm(hour: Int, minute: Int, label: String?): AlarmSet = AlarmSet.OPENED.also { openAlarm(hour, minute, null) }
        }
        assertEquals("Clock is open with 7:15 AM filled in. It is not set until you tap Save there", alarm(plain, "7:15").say)
        assertEquals("7:15", opened)
    }

    @Test fun aStepWhoseAppNeverOpenedIsAFailure() = runBlocking {
        val phone = object : Phone(now) {
            override suspend fun setAlarm(hour: Int, minute: Int, label: String?): AlarmSet { failNextOpen = true; return AlarmSet.OPENED }
        }
        val out = Executor(phone).run(Plan.Steps(listOf(Step(AlarmTool, Params(mapOf("when" to "7:15"))))))
        assertFalse(out.single().result.ok)
        assertEquals("No app on this phone would open that.", out.single().result.say)
    }

    @Test fun alarmCancelSwitchesOffTheAlarmNamedOrTheNextOne() = runBlocking {
        val phone = Phone(now)
        phone.next = now.plusHours(9)
        val named = AlarmCancelTool.execute(Params(mapOf("when" to "7am")), phone)
        assertTrue(named.ok); assertEquals("Switched off the 7:00 AM alarm", named.say)
        assertEquals(listOf("7:00"), phone.dismissed)

        assertEquals("No alarm is set", AlarmCancelTool.execute(Params(mapOf("when" to "")), phone).say)

        phone.next = now.plusHours(9)
        assertEquals("Switched off your next alarm", AlarmCancelTool.execute(Params(mapOf("when" to "")), phone).say)

        phone.next = now.plusHours(9); phone.dismissWorks = false
        val refused = AlarmCancelTool.execute(Params(mapOf("when" to "7am")), phone)
        assertFalse(refused.ok); assertEquals("The clock app wouldn't switch that off. Open Clock to do it.", refused.say)

        assertEquals("Switch off the 7:00 AM alarm", AlarmCancelTool.describe(Params(mapOf("when" to "7am")), phone))
        assertEquals("Switch off the next alarm", AlarmCancelTool.describe(Params(mapOf("when" to "")), phone))
    }

    @Test fun anEventIsAddedOutrightWhereAllowedAndUndoTakesItBack() = runBlocking {
        val phone = Phone(now)
        phone.eventId = 42L
        val params = Params(mapOf("title" to "Dentist", "start" to "tomorrow at 3pm", "length" to ""))
        val added = CalendarTool.execute(params, phone)
        assertTrue(added.ok)
        assertTrue(added.say, added.say.startsWith("Added “Dentist” to your calendar, "))
        assertTrue(added.say, added.say.endsWith(" for ${Speak.duration(3600)}"))
        assertFalse(phone.calendarOpened)
        assertEquals(listOf("Dentist 2026-12-15T15:00 60"), phone.events)
        val undone = added.undo!!.invoke()
        assertTrue(undone.ok); assertEquals("Removed “Dentist” from your calendar", undone.say)
        assertEquals(listOf(42L), phone.deleted)

        // Not allowed: the calendar app is opened, filled in, as before.
        phone.eventId = null
        val opened = CalendarTool.execute(params, phone)
        assertTrue(opened.say, opened.say.startsWith("Calendar open with \"Dentist\""))
        assertTrue(phone.calendarOpened); assertNull(opened.undo)
    }

    @Test fun aCorrectionThatCameBackAsACancelAloneGetsItsNewTime() {
        assertEquals("5:45", ConverseRules.correctedAlarm("no wait, I meant 5:45", "5:30 am tomorrow"))
        assertEquals("7", ConverseRules.correctedAlarm("actually make it 7", "6:45 am"))
        // Only a cancel was asked for, or the only time said is the one being cancelled: nothing is added.
        assertNull(ConverseRules.correctedAlarm("cancel the 5:30 one", "5:30 am"))
        assertNull(ConverseRules.correctedAlarm("I don't want the 5:30 any more", "5:30"))
        assertNull(ConverseRules.correctedAlarm("never mind that", "5:30 am"))
    }

    @Test fun sayingItWillRememberWithoutSavingIsAClaim() {
        assertTrue(ConverseRules.claimsAction("Got it, I'll remember that your sister is Dana."))
        assertFalse(ConverseRules.claimsAction("Do you want me to remember that?"))
    }
}
