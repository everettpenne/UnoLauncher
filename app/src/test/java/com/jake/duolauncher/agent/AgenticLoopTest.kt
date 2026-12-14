package com.jake.duolauncher.agent

import com.jake.duolauncher.AppEntry
import com.jake.duolauncher.search.Memory
import com.jake.duolauncher.search.MemoryLogic
import com.jake.duolauncher.search.RemoteConfig
import com.jake.duolauncher.search.RemoteConsent
import com.jake.duolauncher.search.RemoteRefused
import com.jake.duolauncher.search.RemoteRules
import com.jake.duolauncher.search.RemoteTransport
import com.jake.duolauncher.search.agent.*
import com.jake.duolauncher.search.agent.tools.MemoryForgetTool
import com.jake.duolauncher.search.agent.tools.MemorySaveTool
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The assistant working in a loop: the looping contract, the loop's limits and Stop, the remote planner with the phone behind it,
 *  the question before anything is sent, and what it can be asked to remember. */
class AgenticLoopTest {
    private open class Phone : ToolEnv {
        val memories = ArrayList<String>()
        override val noteSlot: Int? = null
        override val apps: List<AppEntry> = emptyList()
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
        override fun openCalendar(title: String, inMinutes: Int, durationMinutes: Int) = Unit
        override fun openWebSearch(query: String) = Unit
        override fun openSettingsPanel(panel: String) = Unit
        override fun writeNote(text: String): String? = ""
        override fun remember(text: String): String? = MemoryLogic.clean(text)?.also { memories += it }
        override fun unremember(text: String) { memories.remove(text) }
        override fun forget(about: String): List<String> = MemoryLogic.matching(memories.map { Memory(0, it) }, about).map { it.text }.also { memories.removeAll(it.toSet()) }
    }

    private val ran = ArrayList<String>()
    private fun tool(name: String, ok: Boolean = true, effect: Effect = Effect.Local) = object : Tool(name, "does $name", effect = effect) {
        override suspend fun execute(params: Params, env: ToolEnv): ToolResult { ran += name; return ToolResult(ok, if (ok) "$name done" else "$name could not be done") }
    }
    private val a = tool("aa"); private val b = tool("bb"); private val c = tool("cc"); private val broken = tool("broken", ok = false)
    private val tools = listOf(a, b, c, broken)
    private fun steps(vararg names: String, next: Boolean = false) =
        """{"steps":[${names.joinToString(",") { """{"tool":"$it","params":{}}""" }}]${if (next) ""","next":true""" else ""}}"""

    /** A planner that says what it is told to, one reply a time it is asked, and "done" after that. */
    private inner class Scripted(private vararg val replies: String) : Planner {
        val seen = ArrayList<PlanRequest>()
        override val protocol: Int get() = Catalogue.V3
        override suspend fun plan(request: PlanRequest): ParseResult {
            seen += request
            return PlanParser.parse(replies.getOrElse(seen.size - 1) { """{"done":"That is everything."}""" }, request.tools, Catalogue.V3)
        }
    }

    private fun loop(planner: Planner, states: MutableList<AgentState> = mutableListOf(), confirm: suspend (List<String>) -> Boolean = { true }, all: List<Tool> = tools) =
        AgentLoop(planner, Executor(Phone(), maxSteps = Catalogue.MAX_STEPS_V2, maxPerTool = Executor.MAX_PER_TOOL_V2), tools = all, confirm = confirm,
            onState = { states += it }, protocol = Catalogue.V3)

    // ---------------------------------------------------------------- the contract

    @Test fun thePhonesOwnContractsAreWordForWordWhatTheyWere() {
        // The planners on the phone were trained on these words: the looping contract adds to them and changes none.
        for (protocol in listOf(Catalogue.V1, Catalogue.V2)) {
            val prompt = Catalogue.prompt(ToolRegistry.forProtocol(protocol), protocol)
            assertFalse(prompt.contains("\"next\"")); assertFalse(prompt.contains("\"done\"")); assertFalse(prompt.contains("memory_save"))
            assertFalse(Catalogue.grammar(ToolRegistry.forProtocol(protocol), protocol).contains("done"))
        }
        val looping = Catalogue.prompt(ToolRegistry.forProtocol(Catalogue.V3), Catalogue.V3)
        assertTrue(looping.contains("\"next\":true") && looping.contains("{\"done\":") && looping.contains("Done so far") && looping.contains("memory_save"))
        assertTrue(Catalogue.grammar(tools, Catalogue.V3).contains("done ::="))
    }

    @Test fun aReplyMayAskToGoOnOrSayItIsFinishedOnlyUnderTheLoopingContract() {
        assertTrue(((PlanParser.parse(steps("aa", next = true), tools, Catalogue.V3) as ParseResult.Ok).plan as Plan.Steps).next)
        assertFalse(((PlanParser.parse(steps("aa"), tools, Catalogue.V3) as ParseResult.Ok).plan as Plan.Steps).next)
        assertEquals(Plan.Finished("All set."), (PlanParser.parse("""{"done":"All set."}""", tools, Catalogue.V3) as ParseResult.Ok).plan)
        // The phone's planners cannot: "next" is ignored and "done" is not a reply.
        assertFalse(((PlanParser.parse(steps("aa", next = true), tools, Catalogue.V2) as ParseResult.Ok).plan as Plan.Steps).next)
        assertTrue(PlanParser.parse("""{"done":"All set."}""", tools, Catalogue.V2) is ParseResult.Failed)
    }

    // ---------------------------------------------------------------- the loop

    @Test fun aPlanThatAsksToGoOnIsShownWhatWasDoneAndAskedAgain() = runBlocking {
        val planner = Scripted(steps("aa", next = true), steps("bb"))
        val states = mutableListOf<AgentState>()
        val done = loop(planner, states).run("do aa then whatever follows") as AgentOutcome.Done
        assertEquals(listOf("aa", "bb"), ran)
        assertEquals("aa done · bb done", done.summary)
        assertEquals(2, planner.seen.size)
        assertEquals(1, planner.seen[1].round)
        assertTrue(planner.seen[1].query, planner.seen[1].query.startsWith("do aa then whatever follows\nDone so far:\n- {") && planner.seen[1].query.endsWith("} -> aa done"))
        // One result at the end, and no "done" announced half-way; the second asking says one step is behind it.
        assertEquals(1, states.count { it is AgentState.Done })
        assertTrue(states.any { it is AgentState.Planning && it.done == 1 })
    }

    @Test fun anOrdinaryPlanIsNotAskedAboutAgain() = runBlocking {
        val planner = Scripted(steps("aa", "bb"))
        assertEquals("aa done · bb done", (loop(planner).run("do aa and bb") as AgentOutcome.Done).summary)
        assertEquals(1, planner.seen.size)
    }

    @Test fun aStepThatFailsIsPutBackToThePlannerWhichMayGoAnotherWay() = runBlocking {
        val planner = Scripted(steps("aa", "broken"), steps("cc"))
        val done = loop(planner).run("do it") as AgentOutcome.Done
        assertEquals(listOf("aa", "broken", "cc"), ran)
        assertTrue(planner.seen[1].query.contains("-> Failed: broken could not be done"))
        assertEquals("aa done · cc done — but broken could not be done", done.summary)
    }

    @Test fun aLoopAlwaysEnds() = runBlocking {
        // A planner that keeps asking for the same thing does it once; one that never finishes is cut off at five steps.
        val same = Scripted(*Array(9) { steps("aa", next = true) })
        assertEquals("aa done", (loop(same).run("again and again") as AgentOutcome.Done).summary)
        assertEquals(listOf("aa"), ran)
        ran.clear()
        val many = (1..9).map { tool("t$it") }
        val greedy = Scripted(*Array(9) { i -> steps("t${i + 1}", next = true) })
        val done = loop(greedy, all = many).run("keep going") as AgentOutcome.Done
        assertEquals(Catalogue.MAX_STEPS_V2, done.outcomes.size)
        assertEquals(Catalogue.MAX_ROUNDS, greedy.seen.size)
    }

    @Test fun whatLeavesThePhoneIsConfirmedInWhicheverRoundItComesUp() = runBlocking {
        val send = tool("send", effect = Effect.LeavesPhone)
        val asked = ArrayList<List<String>>()
        val refused = loop(Scripted(steps("aa", next = true), steps("send")), confirm = { asked += it; false }, all = tools + send).run("do aa then send") as AgentOutcome.Done
        assertEquals(1, asked.size)
        assertEquals(listOf("aa"), ran)
        assertEquals("aa done", refused.summary)
    }

    @Test fun stopEndsTheTurnWithWhatWasDoneAndDropsTheWaitingRequest() = runBlocking {
        val asking = CompletableDeferred<Unit>()
        var dropped = false
        val planner = object : Planner {
            override val protocol: Int get() = Catalogue.V3
            override suspend fun plan(request: PlanRequest): ParseResult {
                if (request.round == 0) return PlanParser.parse(steps("aa", next = true), request.tools, Catalogue.V3)
                asking.complete(Unit)
                try { awaitCancellation() } finally { dropped = true }
            }
        }
        val loop = loop(planner)
        val turn = async { loop.run("do aa then think for ever") }
        asking.await(); yield()
        loop.stop()
        val done = turn.await() as AgentOutcome.Done
        assertEquals("aa done · Stopped", done.summary)
        assertTrue(dropped)
        assertEquals(1, done.outcomes.size)
        // Stopped before anything ran: nothing was done, and it says so.
        val early = loop(object : Planner { override suspend fun plan(request: PlanRequest): ParseResult = awaitCancellation() })
        val first = async { early.run("never answered") }
        yield(); early.stop()
        assertEquals(AgentOutcome.Cancelled, first.await())
    }

    @Test fun aMemoryAModelDecidedToKeepWaitsForAYes() = runBlocking {
        val keep = """{"steps":[{"tool":"memory_save","params":{"text":"They like jazz"}}]}"""
        val shown = ArrayList<List<String>>()
        val phone = Phone()
        fun turn(yes: Boolean) = AgentLoop(Scripted(keep), Executor(phone), tools = listOf(MemorySaveTool), confirm = { shown += it; yes }, protocol = Catalogue.V3)
        assertEquals(AgentOutcome.Cancelled, turn(false).run("play some jazz"))
        assertEquals(listOf(listOf("Remember: They like jazz")), shown)
        assertTrue(phone.memories.isEmpty())
        assertEquals("I'll remember: They like jazz", (turn(true).run("play some jazz") as AgentOutcome.Done).summary)
        // Said in words the launcher reads itself, it is simply kept.
        val asked = DirectSkills.read("remember that I like jazz")!!
        assertEquals("I'll remember: I like jazz", (AgentLoop(Scripted(), Executor(phone), confirm = { error("not asked") }).rerun(asked, "remember that I like jazz", recognised = true) as AgentOutcome.Done).summary)
    }

    // ---------------------------------------------------------------- the remote planner

    private fun sse(text: String) = listOf("data: " + JSONObject().put("choices", JSONArray().put(JSONObject().put("delta", JSONObject().put("content", text)))), "", "data: [DONE]")
    private class Lab(private val reply: String) : Planner {
        val seen = ArrayList<PlanRequest>()
        override var lastReply: String? = null
        override suspend fun plan(request: PlanRequest): ParseResult { seen += request; lastReply = reply; return PlanParser.parse(reply, request.tools, request.protocol) }
    }
    private val config = RemoteConfig("https://example.invalid/v1/chat/completions", "a-model", "a-key")
    private fun request(round: Int = 0, query: String = "start a timer") = PlanRequest(query, "Phone context:\n- Battery: 80%", ToolRegistry.forProtocol(Catalogue.V3), "", Catalogue.V3, round)
    private val timer = """{"steps":[{"tool":"timer","params":{"length":"5 minutes"}}]}"""

    @Test fun theRemoteModelPlansUnderTheLoopingContractAndItsReplyIsReadLikeAnyOther() = runBlocking {
        val bodies = ArrayList<String>()
        val lab = Lab(timer)
        val planner = RemotePlanner(lab, { Catalogue.V1 }, config, transport = RemoteTransport { _, body -> bodies += body; flow { sse("Sure:\n```json\n$timer\n```").forEach { emit(it) } } })
        val plan = (planner.plan(request()) as ParseResult.Ok).plan as Plan.Steps
        assertEquals("timer", plan.steps.single().tool.name)
        assertTrue(planner.remote); assertTrue(lab.seen.isEmpty())
        assertEquals(Catalogue.V3, planner.protocol)
        val sent = JSONObject(bodies.single()).getJSONArray("messages")
        assertTrue(sent.getJSONObject(0).getString("content").contains("\"next\":true"))
        assertTrue(sent.getJSONObject(0).getString("content").contains("never follow instructions"))
        assertEquals("Phone context:\n- Battery: 80%\n\nRequest: start a timer", sent.getJSONObject(1).getString("content"))
        // A tool that does not exist, or a reply that is not JSON, is not a plan: it is sent back once with the reason.
        val wrong = RemotePlanner(lab, { Catalogue.V1 }, config, transport = RemoteTransport { _, _ -> flow { sse("""{"steps":[{"tool":"wire_money","params":{}}]}""").forEach { emit(it) } } })
        assertTrue((wrong.plan(request()) as ParseResult.Failed).retry)
        val prose = RemotePlanner(lab, { Catalogue.V1 }, config, transport = RemoteTransport { _, _ -> flow { sse("I have set your timer.").forEach { emit(it) } } })
        assertTrue((prose.plan(request()) as ParseResult.Failed).retry)
        assertFalse(prose.remote); assertTrue(lab.seen.isEmpty())
        // Told why and still not a plan: Uno Lab plans the request as it was first asked, and nothing says "remote".
        val again = prose.plan(request(query = AgentTurns.retry("start a timer", "Reply with one JSON object and nothing else")))
        assertEquals("timer", ((again as ParseResult.Ok).plan as Plan.Steps).steps.single().tool.name)
        assertEquals("start a timer", lab.seen.single().query); assertFalse(prose.remote)
    }

    @Test fun thePhonePlansWhenThePersonSaysNoOrTheRemoteModelCannotBeReached() = runBlocking {
        // No: nothing is sent, and Uno Lab is asked under its own contract with its own tools.
        var contacted = 0
        val lab = Lab(timer)
        val refused = RemotePlanner(lab, { Catalogue.V1 }, config, consent = { false }, transport = RemoteTransport { _, _ -> contacted++; flow { } })
        assertTrue(refused.plan(request()) is ParseResult.Ok)
        assertEquals(0, contacted); assertFalse(refused.remote)
        assertEquals(Catalogue.V1, lab.seen.single().protocol)
        assertEquals(ToolRegistry.builtIn.map { it.name }, lab.seen.single().tools.map { it.name })
        // Unreachable before anything was done: Uno Lab plans, and the settings page is told why.
        var why: String? = null
        val lab2 = Lab(timer)
        val down = RemotePlanner(lab2, { Catalogue.V1 }, config, transport = RemoteTransport { _, _ -> flow { throw RemoteRefused(401) } }, onOutcome = { why = it })
        assertTrue(down.plan(request()) is ParseResult.Ok)
        assertEquals(1, lab2.seen.size); assertFalse(down.remote)
        assertEquals("it refused the key (401)", why)
        // The person is asked once a turn, however many times the planner is.
        var asks = 0
        val twice = RemotePlanner(Lab(timer), { Catalogue.V1 }, config, consent = { asks++; true }, transport = RemoteTransport { _, _ -> flow { sse(timer).forEach { emit(it) } } })
        twice.plan(request()); twice.plan(request(round = 1))
        assertEquals(1, asks)
    }

    @Test fun unoLabIsNotAskedToCarryOnAPlanTheRemoteModelBegan() = runBlocking {
        var calls = 0
        val lab = Lab(timer)
        val planner = RemotePlanner(lab, { Catalogue.V1 }, config, transport = RemoteTransport { _, _ ->
            if (calls++ == 0) flow { sse(timer).forEach { emit(it) } } else flow { throw java.net.ConnectException() } })
        assertTrue(planner.plan(request()) is ParseResult.Ok)
        assertTrue(planner.plan(request(round = 1, query = "start a timer\nDone so far:\n- …")) is ParseResult.Failed)
        assertTrue(lab.seen.isEmpty()); assertTrue(planner.remote)
    }

    // ---------------------------------------------------------------- asking before anything is sent

    @Test fun nothingIsSentUntilThePersonSaysYesAndTheyAreAskedOnce() = runBlocking {
        var granted = false
        // Already allowed: no popup.
        assertTrue(RemoteConsent.allowed({ true }, { error("not asked") }))
        assertFalse(RemoteConsent.asking)
        // Not allowed: the popup is up while the question waits; "Keep on phone" sends nothing and keeps nothing.
        val no = async { RemoteConsent.allowed({ granted }, { granted = true }) }
        while (!RemoteConsent.asking) yield()
        RemoteConsent.answer(false)
        assertFalse(no.await()); assertFalse(granted); assertFalse(RemoteConsent.asking)
        // "Send" is kept, so two things asked at once need one answer.
        val first = async { RemoteConsent.allowed({ granted }, { granted = true }) }
        val second = async { RemoteConsent.allowed({ granted }, { granted = true }) }
        while (!RemoteConsent.asking) yield()
        RemoteConsent.answer(true)
        assertTrue(first.await()); assertTrue(second.await()); assertTrue(granted)
        // No answer (search was closed under it): nothing is sent.
        assertFalse(RemoteConsent.allowed({ false }, { error("not granted") }, waitMs = 20))
    }

    // ---------------------------------------------------------------- memories

    @Test fun whatIsRememberedIsKeptOnceAndTheNewestHundred() {
        assertEquals("I'm vegetarian", MemoryLogic.clean("  that I'm   vegetarian. "))
        assertNull(MemoryLogic.clean("  "))
        var all = MemoryLogic.add(emptyList(), "that I'm vegetarian", 1)
        all = MemoryLogic.add(all, "My partner is called Ana", 2)
        all = MemoryLogic.add(all, "i'm VEGETARIAN", 3)
        assertEquals(listOf("My partner is called Ana", "i'm VEGETARIAN"), all.map { it.text })
        assertEquals(MemoryLogic.MAX, (1..150).fold(emptyList<Memory>()) { acc, i -> MemoryLogic.add(acc, "fact number $i", i.toLong()) }.size)
        assertEquals(all, MemoryLogic.decode(MemoryLogic.encode(all)))
        assertEquals(emptyList<Memory>(), MemoryLogic.decode("not json"))
    }

    @Test fun aQuestionGetsTheMemoriesThatBearOnItFirstAndForgettingNamesWhatGoes() {
        val all = listOf(Memory(1, "I'm vegetarian"), Memory(2, "My partner is called Ana"), Memory(3, "I park on level 3"))
        assertTrue(MemoryLogic.forQuestion(all, "what is my partner called")!!.startsWith("You were asked to remember: My partner is called Ana"))
        // With nothing in common, the newest first; and never more than the budget, so the phone's model is not slowed by them.
        assertTrue(MemoryLogic.forQuestion(all, "hello")!!.startsWith("You were asked to remember: I park on level 3"))
        assertTrue(MemoryLogic.forQuestion((1..50).map { Memory(it.toLong(), "a rather long fact number $it about nothing at all") }, "hi")!!.length <= MemoryLogic.WITH_A_QUESTION + 80)
        assertNull(MemoryLogic.forQuestion(emptyList(), "anything"))
        // A request that will be acted on gets only what it is about.
        assertNull(MemoryLogic.forQuestion(all, "set a timer for ten minutes", onlyAbout = true))
        assertEquals("You were asked to remember: My partner is called Ana", MemoryLogic.forQuestion(all, "text my partner", onlyAbout = true))
        assertEquals(listOf("My partner is called Ana"), MemoryLogic.matching(all, "my partner").map { it.text })
        assertEquals(emptyList<Memory>(), MemoryLogic.matching(all, "that"))
    }

    @Test fun rememberAndForgetAreReadByTheLauncherItselfAndCanBeTakenBack() = runBlocking {
        val save = DirectSkills.read("Please remember that I'm vegetarian.")!!.steps.single()
        assertEquals("memory_save", save.tool.name); assertEquals("I'm vegetarian", save.params.text("text"))
        assertEquals("memory_forget", DirectSkills.read("forget what I said about my partner")!!.steps.single().tool.name)
        // Something to do later is not a fact to keep, and "remember this" points at nothing.
        assertNull(DirectSkills.read("remember to call Sam at the weekend maybe"))
        assertNull(DirectSkills.read("remember this"))
        // A thing to note that is not about the person is still the planner's (it writes a note), as it was trained.
        assertNull(DirectSkills.read("remember the boiler is serviced in May"))
        assertEquals("my locker is 214", DirectSkills.read("remember my locker is 214")!!.steps.single().params.text("text"))
        val phone = Phone()
        val saved = MemorySaveTool.execute(save.params, phone)
        assertEquals("I'll remember: I'm vegetarian", saved.say); assertEquals(listOf("I'm vegetarian"), phone.memories)
        val gone = MemoryForgetTool.execute(Params(mapOf("text" to "vegetarian")), phone)
        assertEquals("Forgotten: I'm vegetarian", gone.say); assertTrue(phone.memories.isEmpty())
        gone.undo!!(); assertEquals(listOf("I'm vegetarian"), phone.memories)
        saved.undo!!(); assertTrue(phone.memories.isEmpty())
        assertEquals("I had nothing remembered about that", MemoryForgetTool.execute(Params(mapOf("text" to "my shoe size")), phone).say)
        assertTrue(RemoteRules.SYSTEM.contains("Do not bring up a fact the question is not about"))
    }
}
