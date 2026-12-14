package com.jake.duolauncher.search.agent

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * One agent turn, owned by the app rather than by the panel — the same shape as [com.jake.duolauncher.search.AssistantSession], so search can
 * close while a plan runs and the island keeps saying what is happening.
 *
 * It owns the confirmation handshake: a plan that leaves the phone parks in [AgentState.Confirming] until the UI calls [confirm]. Everything
 * else it decides (grounding, the loop, the summary) is already unit-tested elsewhere; this class is the wiring and is tested with fakes.
 */
internal class AgentSession(
    private val planner: () -> Planner,
    /** The environment for this turn: re-read per run, because the panel that supplies it can be rebuilt between turns. */
    private val env: () -> ToolEnv,
    /** The tools on offer; null for the list the planner's contract goes with ([ToolRegistry.forProtocol]). */
    private val tools: List<Tool>? = null,
    private val protocol: () -> Int = { AgentSessionHolder.protocol() },
    private val look: suspend (List<LookSource>, String) -> String = { sources, query -> AgentSessionHolder.look(sources, query) },
    /** Read for each turn, so a switch flipped in settings holds from the next question. */
    private val settings: () -> AgentSettings = { AgentSettings() },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    /** Called after every state change, so the island's card can follow the turn. */
    private val publish: () -> Unit = {},
    /** Whether search is on screen. A finished turn the person is looking at needs no line on the island, and does not expire under them. */
    private val searchOpen: () -> Boolean = { false },
    /** How long a finished turn's line stays on the island when search is closed, before the turn clears itself. */
    private val expiryMs: Long = EXPIRY_MS,
    private val clock: () -> Long = { System.currentTimeMillis() },
    /** Told each finished exchange (what was said, what came back, and which kind), for the chat history. */
    private val record: (said: String, reply: String, kind: com.jake.duolauncher.search.ChatTurn.Kind, atMs: Long) -> Unit = { _, _, _, _ -> },
    /** Told every turn as it ends, whole (what the planner was shown and wrote, the tools and what each did, how it ended), for the
     *  assistant log. Its id is the time given to [record] for the same turn. */
    private val log: (com.jake.duolauncher.search.LogEntry) -> Unit = {},
    /** Told when the Undo beside a result is used, with that turn's log id. */
    private val logUndone: (Long) -> Unit = {},
    /** An id for a turn that is ending (the log's own, so it clashes with no other entry). */
    private val newId: () -> Long = { System.currentTimeMillis() },
) {
    /** The log id of the turn whose result is showing, so it can be rated; null when there is none. */
    var logId by mutableStateOf<Long?>(null)
        private set

    var state by mutableStateOf<AgentState>(AgentState.Idle)
        private set

    /** The sentence the person sees when the turn ends: what was done, the question, or why not. */
    var summary by mutableStateOf<String?>(null)
        private set

    /** Whether the last turn left something that can be taken back. */
    var canUndo by mutableStateOf(false)
        private set

    /** The question this turn is for. The panel shows the turn only beside that question, so a result never sits under a new one. */
    var asked by mutableStateOf<String?>(null)
        private set

    /** An undo is running: the panel's Undo waits for it, so a second tap cannot fire a second undo. */
    var undoing by mutableStateOf(false)
        private set

    /** The turn is over (done, failed, or a question back to the person) and only waiting to be seen. */
    val settled: Boolean get() = state is AgentState.Done || state is AgentState.Failed || state is AgentState.Asking

    /** A question back to the person that their next words can answer: the request it came from, the question, and (when one value
     *  is all that was missing) where the answer goes. One per turn: a second question ends the turn. */
    class Awaiting(val request: String, val question: String, val fix: Fix?)
    var awaiting by mutableStateOf<Awaiting?>(null)
        private set

    /** A reply of this turn was written by the person's remote model, off the phone: its result says so. */
    var remote by mutableStateOf(false)
        private set
    /** Planning, acting or waiting for a yes: there is something for Stop to stop. */
    val working: Boolean get() = state is AgentState.Planning || state is AgentState.Acting || state is AgentState.Confirming
    private var loopNow: AgentLoop? = null
    /** Stop, pressed while a turn is under way: nothing more is planned or run, and the turn ends with what it had already done
     *  (which can still be undone). Nothing to do with a turn that is over. */
    fun stop() {
        if (!working) return
        loopNow?.stop()
        gate?.complete(false)
        gate = null
    }
    private var job: Job? = null
    private var expiry: Job? = null
    private var gate: CompletableDeferred<Boolean>? = null
    private var lastExecutor: Executor? = null

    /** Plans and runs [query]. A previous turn is abandoned. */
    fun run(query: String, facts: String = "", grounding: Grounding = Grounding(), planOnly: Boolean = false) {
        awaiting = null
        groundingNow = grounding
        turn(asked = query, request = query, mayAwait = true, route = "plan", facts = facts, planOnly = planOnly) { loop, block -> loop.run(query, facts, block(query), planOnly) }
    }

    /**
     * The person's [answer] to the question this turn asked. Where one value was missing it is filled in and the turn carries on at
     * once; otherwise the request is planned again with the question and the answer beside it. With nothing waiting, it is a new request.
     */
    fun answer(answer: String, facts: String = "", grounding: Grounding = Grounding(), planOnly: Boolean = false) {
        val waiting = awaiting ?: return run(answer, facts, grounding, planOnly)
        awaiting = null
        groundingNow = grounding
        val fix = waiting.fix
        turn(asked = answer, request = waiting.request, mayAwait = false, route = if (fix != null) "resume" else "plan", facts = facts, planOnly = planOnly,
            sent = "${waiting.request}\nYou asked: ${waiting.question}\nAnswer: ${answer.trim()}") { loop, block ->
            if (fix != null) loop.resume(fix, waiting.request, answer, block(waiting.request + " " + answer), planOnly)
            else {
                val asked = "${waiting.request}\nYou asked: ${waiting.question}\nAnswer: ${answer.trim()}"
                loop.run(asked, facts, block(waiting.request + " " + answer), planOnly)
            }
        }
    }

    /**
     * Runs a plan the launcher recognised by itself ([DirectSkills]): no planner is asked. It goes through the same loop as any plan,
     * so a missing value is asked for, Undo works, and the turn is kept and logged (route `direct`).
     */
    fun direct(query: String, plan: Plan.Steps, planOnly: Boolean = false) {
        awaiting = null
        groundingNow = Grounding()
        turn(asked = query, request = query, mayAwait = false, route = "direct", facts = "", planOnly = planOnly) { loop, _ -> loop.rerun(plan, query, "", planOnly, recognised = !DirectSkills.told(query)) }
    }

    /** A conversation's reply in words, as it is being written; "" when none is. Only the card that shows it reads it. */
    var streamed by mutableStateOf("")
        private set

    /** What the turn that just ended did on the phone, as the conversation keeps it ([ConverseRules.did]); "" when nothing. Read by
     *  what records the turn. */
    var didNow: String = ""
        private set

    /**
     * [query] as the next message of a conversation with [talker] (the person's remote model): it is sent with [history], and replies
     * in words or by using tools ([AgentLoop.converse]). [saidBefore]: the person's own earlier words in that conversation. When the
     * model cannot be reached before anything was done, nothing is kept of the turn and [onUnreachable] is told why, so the message
     * can be answered on the phone instead.
     */
    fun converse(query: String, talker: Talker, history: List<Msg>, saidBefore: String, facts: String = "", grounding: Grounding = Grounding(),
        /** "Let Qwen do tasks" is on: off, the conversation is offered no tools and only talks. */
        tasks: Boolean = true, onUnreachable: (String) -> Unit = {}) {
        awaiting = null
        groundingNow = grounding
        turn(asked = query, request = query, mayAwait = false, route = "converse", facts = facts, planOnly = false, conversing = true, tasks = tasks, onUnreachable = onUnreachable) { loop, block ->
            loop.converse(talker, history, query, facts, block(saidBefore + " " + query), saidBefore) { streamed = it }
        }
    }

    /** Whether [query] is "undo that" or "again" about the last task: the two follow-ups that need no model at all. */
    fun quickFollow(query: String): Boolean = previous()?.let { FollowUp.read(query, it.steps) }.let { it == FollowUp.Kind.Undo || it == FollowUp.Kind.Again }

    /** Whether [query] changes one value of the last task ("actually make it 45 minutes"). Like Undo and Again it needs no model:
     *  the old one is taken back and the new one set, the same every time. A model asked to do it sometimes did only the first half. */
    fun amends(query: String): Boolean = previous()?.let { FollowUp.read(query, it.steps) is FollowUp.Kind.Amend } == true

    /** Something else has been said and answered since the last task ([passed]): "it" and "that" are no longer about that task. */
    private var stale = false

    /** A turn that was not a task has gone by (a question answered, a greeting, a new conversation). Undo, Again and a changed value
     *  still reach the last task; words that merely lean on "it" do not, or "explain that" after an answer cancels a timer. */
    fun passed() { stale = true }

    private fun kindOf(query: String, prev: LastTurn): FollowUp.Kind =
        FollowUp.read(query, prev.steps).let { if (it == FollowUp.Kind.Refers && stale) FollowUp.Kind.None else it }

    private var groundingNow: Grounding = Grounding()

    private var last: LastTurn? = null

    /** The last task, while it can still be followed up ([FollowUp.WINDOW_MS]). It outlives its card: "undo that" works after search has
     *  been closed and opened again. */
    fun previous(): LastTurn? = last?.takeIf { clock() - it.atMs < FollowUp.WINDOW_MS }

    /** Whether [query] follows on from the last task, so the panel should hand it to [followUp] and not treat it as a new request. */
    fun follows(query: String): Boolean = previous()?.let { kindOf(query, it) != FollowUp.Kind.None } == true

    /**
     * Words about the last task: taking it back, doing it again, changing one of its values (none of which needs the planner), or
     * anything else that leans on it, which is planned with the last task beside it. False when [query] is not a follow-up.
     */
    fun followUp(query: String, facts: String = "", grounding: Grounding = Grounding(), planOnly: Boolean = false): Boolean {
        val prev = previous() ?: return false
        val kind = kindOf(query, prev)
        if (kind == FollowUp.Kind.None) return false
        awaiting = null
        groundingNow = grounding
        // What the task is remembered by is everything said for it, so it can be done again or changed again.
        val said = when (kind) {
            is FollowUp.Kind.Amend -> prev.request + "\n" + kind.said
            FollowUp.Kind.Refers -> query
            else -> prev.request
        }
        val route = when (kind) { FollowUp.Kind.Undo -> "undo"; FollowUp.Kind.Again -> "again"; is FollowUp.Kind.Amend -> "amend"; else -> "refers" }
        turn(asked = query, request = said, mayAwait = kind == FollowUp.Kind.Refers, route = route, facts = facts, planOnly = planOnly) { loop, block ->
            when (kind) {
                FollowUp.Kind.Undo -> {
                    val result = prev.executor.undoAll()
                    val outcome = if (result == null) AgentOutcome.Done("There is nothing left to undo.", emptyList(), false)
                        else if (result.ok) AgentOutcome.Done(result.say, emptyList(), prev.executor.canUndo) else AgentOutcome.Failed(result.say)
                    state = if (outcome is AgentOutcome.Done) AgentState.Done(outcome.summary, outcome.canUndo) else AgentState.Failed((outcome as AgentOutcome.Failed).why)
                    outcome
                }
                FollowUp.Kind.Again -> loop.rerun(Plan.Steps(prev.steps), prev.request, block(prev.request), planOnly)
                is FollowUp.Kind.Amend -> {
                    // A change replaces what was done: the 6:45 alarm goes when it becomes 7, or both would ring. What cannot be
                    // taken back (a draft opened in another app) is left, as it always was.
                    if (!planOnly && prev.executor.canUndo) prev.executor.undoAll()
                    loop.rerun(kind.plan, said, block(prev.request), planOnly)
                }
                else -> loop.run(query, facts, listOf(block(query), FollowUp.block(prev)).filter { it.isNotBlank() }.joinToString("\n"), planOnly)
            }
        }
        return true
    }

    /** [route], [facts], [planOnly] and [sent] (what the planner is asked, when it is not [request]) are for the assistant log. */
    private fun turn(asked: String, request: String, mayAwait: Boolean, route: String, facts: String, planOnly: Boolean, sent: String = request,
        /** A conversation's turn: every looping tool is on offer under the remote contract, and the words are the remote model's. */
        conversing: Boolean = false, tasks: Boolean = true, onUnreachable: (String) -> Unit = {},
        body: suspend (AgentLoop, (String) -> String) -> AgentOutcome) {
        job?.cancel()
        expiry?.cancel()
        gate?.complete(false)
        gate = null
        // A new question starts clean: the old turn's sentence and undo do not belong to it.
        summary = null
        canUndo = false
        logId = null
        streamed = ""
        didNow = ""
        this.asked = asked.trim()
        val settings = settings()
        val env = env()
        // Only what the phone can do right now is offered: a tool whose capability is missing is not in the catalogue at all.
        val plannerNow = planner()
        // A planner with a contract of its own (the remote model's) is asked under that one; the phone's follows the model it has.
        val protocol = if (conversing) Catalogue.V3 else plannerNow.protocol ?: protocol()
        remote = false
        // A conversation with tasks switched off is offered no tools at all: it talks, and says why it cannot act.
        val tools = if (conversing && !tasks) emptyList() else ToolRegistry.available(env.capabilities(), tools ?: ToolRegistry.forProtocol(protocol))
        val executor = if (protocol >= Catalogue.V2) Executor(env, settings, maxSteps = Catalogue.MAX_STEPS_V2, maxPerTool = Executor.MAX_PER_TOOL_V2) else Executor(env, settings)
        val loop = AgentLoop(
            planner = plannerNow,
            executor = executor,
            tools = tools,
            settings = settings,
            confirm = {
                // The loop has already published Confirming(steps); wait for the person.
                val waiting = CompletableDeferred<Boolean>()
                gate = waiting
                waiting.await()
            },
            onState = { remote = conversing || plannerNow.remote; state = it; log("state ${it::class.simpleName}: $it"); publish() },
            protocol = protocol,
            facts = look,
        )
        loopNow = loop
        val grounding = groundingNow
        job = scope.launch {
            val started = clock()
            var known = ""
            val outcome = body(loop) { words -> GroundingLogic.block(words, grounding.people, grounding.apps, grounding.replies).also { known = it } }
            if (outcome is AgentOutcome.Unreachable) {
                // Nothing was said or done: the turn is as if it had not begun, and the message is answered another way.
                log("unreachable: ${outcome.problem}")
                streamed = ""
                onUnreachable(outcome.problem)
                return@launch
            }
            summary = when (outcome) {
                is AgentOutcome.Done -> outcome.summary
                is AgentOutcome.Asks -> outcome.question
                is AgentOutcome.Refused -> outcome.reason
                is AgentOutcome.Failed -> outcome.why
                AgentOutcome.Cancelled -> "Nothing was done."
                is AgentOutcome.Said -> outcome.text
                is AgentOutcome.Unreachable -> ""
            }
            log("outcome $outcome")
            val kind = when (outcome) {
                is AgentOutcome.Done, AgentOutcome.Cancelled -> com.jake.duolauncher.search.ChatTurn.Kind.DONE
                is AgentOutcome.Asks -> com.jake.duolauncher.search.ChatTurn.Kind.ASKED
                is AgentOutcome.Refused -> com.jake.duolauncher.search.ChatTurn.Kind.REFUSED
                is AgentOutcome.Said -> com.jake.duolauncher.search.ChatTurn.Kind.ANSWER
                // A conversation keeps what could not be done too: the next message may be about it ("why not?", "try again").
                is AgentOutcome.Failed -> if (conversing) com.jake.duolauncher.search.ChatTurn.Kind.REFUSED else null
                is AgentOutcome.Unreachable -> null
            }
            val id = newId()
            // The whole turn, for the log: steps that ran with what each did, and steps that were planned and never run.
            val ran = (outcome as? AgentOutcome.Done)?.outcomes.orEmpty()
            remote = conversing || plannerNow.remote
            didNow = ConverseRules.did(ran)
            if (kind != null) record(asked, summary.orEmpty(), kind, id)
            val planned = loop.plan?.steps.orEmpty()
            val used = ran.map { com.jake.duolauncher.search.LoggedTool(it.step.tool.name, shown(it.step.params), it.result.ok, it.result.say, it.ms) } +
                planned.drop(ran.size).map { com.jake.duolauncher.search.LoggedTool(it.tool.name, shown(it.params), null) }
            // A turn a remote model planned is kept apart in the log: it says nothing about how the phone's own planner did. So is one
            // Uno Lab planned after the remote model could not: its catalogue below is the remote contract's, not what Uno Lab was shown.
            log(com.jake.duolauncher.search.LogEntry(id = id, route = if (route in setOf("direct", "undo", "again", "amend")) route else if (conversing || plannerNow.remote) route + "_remote" else if (plannerNow.protocol != null) route + "_fallback" else route, said = asked.trim(), request = if (conversing) loop.sent.drop(1).joinToString("\n") { "[${it.role}] ${it.text}" } else sent, context = facts, grounding = known,
                catalogue = Catalogue.hash(tools, protocol), raw = loop.replies.toList(), tools = used, reply = summary.orEmpty(),
                outcome = when (outcome) {
                    is AgentOutcome.Done -> if (planOnly && ran.isEmpty()) "planned" else "done"
                    is AgentOutcome.Asks -> "asked"
                    is AgentOutcome.Refused -> "refused"
                    is AgentOutcome.Failed -> "failed"
                    AgentOutcome.Cancelled -> "cancelled"
                    is AgentOutcome.Said -> "answered"
                    is AgentOutcome.Unreachable -> "unreachable"
                }, ms = clock() - started))
            logId = id
            if (outcome is AgentOutcome.Asks && mayAwait) awaiting = Awaiting(request, outcome.question, outcome.fix)
            canUndo = outcome is AgentOutcome.Done && outcome.canUndo
            lastExecutor = executor
            // What was done is remembered for the next words to be about. Taking it back leaves the task it undid as the last one.
            if (outcome is AgentOutcome.Done && outcome.outcomes.any { it.result.ok }) {
                stale = false
                last = LastTurn(request, outcome.outcomes.filter { it.result.ok }.map { it.step }, outcome.summary, clock(), executor)
            }
            publish()
            expireUnseen()
        }
    }

    /**
     * A finished turn nobody is looking at says so on the island for a few seconds and then ends: what it did is already visible in
     * its own right (the timer is on the island), and a line that never leaves is noise. One the person is looking at in search stays
     * until they move on ([seen], or a new question). A question back to the person waits for them.
     */
    private fun expireUnseen() {
        expiry?.cancel()
        if (state !is AgentState.Done && state !is AgentState.Failed) return
        expiry = scope.launch {
            kotlinx.coroutines.delay(expiryMs)
            if ((state is AgentState.Done || state is AgentState.Failed) && !searchOpen()) clear()
        }
    }

    /** Search showing the turn has closed, or the person has moved on to another question: a turn that is over is cleared. One still
     *  planning, acting or waiting for a yes is left alone. */
    fun seen() {
        // A question the person has not answered yet waits for them a while: closing search to look something up does not lose it.
        if (state is AgentState.Asking && awaiting != null) {
            expiry?.cancel()
            expiry = scope.launch { kotlinx.coroutines.delay(FollowUp.WINDOW_MS); if (state is AgentState.Asking) clear() }
            return
        }
        if (settled) clear()
    }

    /** The person typed a different question: this turn is not for it. A finished one goes; a running one is abandoned. */
    fun leftFor(query: String) {
        // A question waiting for its answer stays while the answer is typed.
        if (awaiting != null && state is AgentState.Asking) return
        if (asked != null && query.trim() != asked) clear()
    }

    /** Answers a [AgentState.Confirming] turn. Ignored when nothing is waiting. */
    fun confirm(accepted: Boolean) {
        gate?.complete(accepted)
        gate = null
    }

    /** Takes back the last turn's most recent undoable step. */
    suspend fun undo(): ToolResult? {
        if (undoing) return null
        val executor = lastExecutor ?: return null
        undoing = true
        val result = try { executor.undoAll() } finally { undoing = false }
        result ?: return null
        canUndo = executor.canUndo
        summary = result.say
        // The turn's state is what the panel and the island draw: it now says what the undo did (or that it could not).
        state = AgentState.Done(result.say, canUndo)
        log("undo ${result.ok}: ${result.say}")
        if (result.ok) logId?.let(logUndone)
        publish()
        expireUnseen()
        return result
    }

    /** Ends the turn's state without discarding what it did: the island keeps the summary. */
    fun clear() {
        job?.cancel()
        expiry?.cancel()
        gate?.complete(false)
        gate = null
        asked = null
        awaiting = null
        state = AgentState.Idle
        summary = null
        canUndo = false
        logId = null
        streamed = ""
        lastExecutor = null
        publish()
    }

    /**
     * Logs the turn for a device run, and only when asked for: the lines carry what was asked and what was done (a reply's words), which
     * do not belong in the phone's log by default. A test turns them on with `adb shell setprop log.tag.UnoAgent DEBUG`.
     * Silent where Android's log is not there (unit tests).
     */
    private fun log(message: String) {
        runCatching { if (android.util.Log.isLoggable(LOG_TAG, android.util.Log.DEBUG)) android.util.Log.d(LOG_TAG, message) }
    }

    /** A step's values as the log keeps them: what the plan gave, without the launcher's own working values (those begin with "_"). */
    private fun shown(params: Params): Map<String, String> = params.values.filter { (k, v) -> v.isNotBlank() && !k.startsWith("_") }

    companion object {
        private const val LOG_TAG = "UnoAgent"
        const val EXPIRY_MS = 6_000L
    }

    /** For tests: waits for the running turn to finish. */
    internal suspend fun awaitTurn() = job?.join()
}
