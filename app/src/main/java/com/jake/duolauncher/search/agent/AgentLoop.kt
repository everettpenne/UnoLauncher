package com.jake.duolauncher.search.agent

import com.jake.duolauncher.search.RemoteRules

import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/** What the planner is given: the question, the facts Uno gathered, the tools, and anything grounding resolved. */
internal data class PlanRequest(
    val query: String,
    val context: String,
    val tools: List<Tool>,
    val grounding: String = "",
    /** Which contract the planner is asked under ([Catalogue.V1] or [Catalogue.V2]): the prompt, the grammar and the parser follow it. */
    val protocol: Int = Catalogue.V1,
    /** Which time this turn the planner is being asked: 0 for the request itself, more once steps have been run (protocol 3). */
    val round: Int = 0,
)

/** Turns a question into a plan. The real one asks Uno Lab; the tests use a fake. */
internal interface Planner {
    suspend fun plan(request: PlanRequest): ParseResult
    /** What the model wrote for the last [plan], word for word and before it was read, for the assistant log; null when nothing came. */
    val lastReply: String? get() = null
    /** The contract this planner works under, when it is its own and not the phone's ([AgentSessionHolder.protocol]). */
    val protocol: Int? get() = null
    /** Whether a reply this turn was written off the phone, by the person's remote model: the result then says so. */
    val remote: Boolean get() = false
}

/**
 * The words a request is sent back to the planner with, when a turn takes more than one question. They are part of what the planner is
 * trained on, so they are written in one place and the training set is built from the same functions. Each goes after the request,
 * inside the same turn, so Uno Lab needs to know nothing about them.
 */
internal object AgentTurns {
    /** The reply broke a rule: the reason, and "Reply again". (The first planners were trained on exactly this line.) */
    fun retry(query: String, why: String): String = "$query\n(Your last reply could not be used: $why. Reply again.)"

    /** What looking found, a line a source, or that it found nothing. */
    fun found(query: String, sources: List<LookSource>, found: String): String =
        "$query\nFound:\n" + found.ifBlank { sources.joinToString("\n") { com.jake.duolauncher.search.context.ContextText.found(it.id, null) } }

    /** The step that was tried, as the planner would write it, and why it failed. */
    fun failed(query: String, step: Step, why: String): String =
        "$query\nTried: " + stepJson(step) + "\nFailed: " + why.replace('\n', ' ').take(200)

    /** What has been done this turn, a line a step: the step as the planner would write it, and what it said or why it failed. */
    fun progress(query: String, done: List<Executor.Outcome>): String = "$query\nDone so far:\n" + done.joinToString("\n") {
        "- " + stepJson(it.step) + " -> " + (if (it.result.ok) "" else "Failed: ") + it.result.say.replace('\n', ' ').take(200)
    }

    fun stepJson(step: Step): String = org.json.JSONObject().put("tool", step.tool.name)
        .put("params", org.json.JSONObject(step.params.values.filterKeys { !it.startsWith("_") })).toString()
}

/** Where the loop is, for the island and the panel to show. */
internal sealed interface AgentState {
    data object Idle : AgentState
    /** [done]: how many steps have already run this turn, when the planner is being asked what is next. */
    data class Planning(val query: String, val done: Int = 0) : AgentState
    /** [unsure]: nothing in it leaves the phone; it is asked about because it is not the kind of thing the request named. */
    data class Confirming(val steps: List<String>, val unsure: Boolean = false) : AgentState
    data class Acting(val step: Step) : AgentState

    /** The end of a turn: what was done, in a sentence. [said]: nothing was done and the sentence is an answer in the model's own
     *  words (a conversation's reply), so it is drawn as an answer and not as a result. */
    data class Done(val summary: String, val canUndo: Boolean, val said: Boolean = false) : AgentState
    data class Asking(val question: String) : AgentState
    /** [search]: what a web search for the request would look for, when one could help (a refusal is not a dead end). */
    data class Failed(val why: String, val search: String? = null) : AgentState
}

/** A plan waiting on one value from the person: which step, and which of its parameters. */
internal data class Fix(val plan: Plan.Steps, val step: Int, val param: String)

/** How a turn ended. */
internal sealed interface AgentOutcome {
    data class Done(val summary: String, val outcomes: List<Executor.Outcome>, val canUndo: Boolean) : AgentOutcome
    /** [fix]: the plan is whole but for one value; the person's answer fills it and the turn carries on without planning again. */
    data class Asks(val question: String, val fix: Fix? = null) : AgentOutcome
    data class Refused(val reason: String) : AgentOutcome
    data object Cancelled : AgentOutcome
    data class Failed(val why: String) : AgentOutcome
    /** A conversation's reply in words, with nothing done: an answer, a remark, or a question back. */
    data class Said(val text: String) : AgentOutcome
    /** The conversation's model could not be asked before anything was done ([problem] says why): the turn is handed back, to be
     *  answered the way it would have been without that model. */
    data class Unreachable(val problem: String) : AgentOutcome
}

/**
 * One turn: ask the planner, confirm only if something leaves the phone, run it, and say what was done.
 *
 * Local actions run without a tap — their summary is the confirmation — so the only await in the happy path is the plan itself. The loop owns
 * the ordering and the reporting; it never executes anything a tool did not declare, and it never decides a side effect itself.
 */
internal class AgentLoop(
    private val planner: Planner,
    private val executor: Executor,
    private val tools: List<Tool> = ToolRegistry.builtIn,
    private val settings: AgentSettings = AgentSettings(),
    /** Asked only when a step leaves the phone; returns false and nothing runs. */
    private val confirm: suspend (steps: List<String>) -> Boolean = { true },
    private val onState: (AgentState) -> Unit = {},
    /** The contract the planner was trained on. Under [Catalogue.V2] it may ask to look something up first ([facts]) and is asked
     *  again when a plan's first step fails. */
    private val protocol: Int = Catalogue.V1,
    /** What the phone holds of the kinds asked for, as lines for the planner; "" when there is nothing. Read only when the planner asks. */
    private val facts: suspend (sources: List<LookSource>, query: String) -> String = { _, _ -> "" },
) {
    /** For the assistant log: every reply the planner wrote this turn (the one that was sent back as well as the one that was used),
     *  and the plan as it stood last (after it was mended, and bound once it was to be run). */
    val replies = ArrayList<String>()
    var plan: Plan.Steps? = null
        private set

    private val halt = kotlinx.coroutines.CompletableDeferred<Unit>()
    /** The person pressed Stop: nothing more is asked of the planner or run, and the turn ends with what was already done. */
    val stopped: Boolean get() = halt.isCompleted
    fun stop() { halt.complete(Unit) }
    /** A turn that may go on after its steps: their result is not the end of it, so it is not announced as one. */
    private var midTurn = false

    /** [planOnly]: stop once there is a plan and say what it would do; nothing is confirmed or run. */
    suspend fun run(query: String, context: String = "", grounding: String = "", planOnly: Boolean = false): AgentOutcome {
        onState(AgentState.Planning(query))
        var parsed = asked(query, context, grounding)
        // The planner wants a fact first (protocol 2): it is read, and the planner is asked once more with it. It may not look twice.
        var request = query
        ((parsed as? ParseResult.Ok)?.plan as? Plan.Look)?.let { look ->
            val found = runCatching { facts(look.sources, query) }.getOrDefault("").trim()
            request = AgentTurns.found(query, look.sources, found)
            parsed = asked(request, context, grounding)
            if ((parsed as? ParseResult.Ok)?.plan is Plan.Look) parsed = ParseResult.Failed("I couldn't find what I needed for that.")
        }
        return finish(parsed, request, context, grounding, planOnly, mayRecover = true)
    }

    /** One question to the planner, and once more with the reason when its reply broke a rule (a tool that does not exist, a value
     *  out of range). */
    private suspend fun asked(query: String, context: String, grounding: String, round: Int = 0): ParseResult {
        val first = ask(query, context, grounding, round)
        val failed = (first as? ParseResult.Failed)?.takeIf { it.retry } ?: return first
        return ask(AgentTurns.retry(query, failed.why), context, grounding, round)
    }

    private suspend fun finish(parsed: ParseResult, query: String, context: String, grounding: String, planOnly: Boolean, mayRecover: Boolean): AgentOutcome {
        if (stopped && parsed is ParseResult.Failed) { onState(AgentState.Done("Stopped. Nothing was done.", false)); return AgentOutcome.Cancelled }
        return when (val result = parsed) {
            is ParseResult.Failed -> failed(result.why)
            is ParseResult.Ok -> when (val plan = result.plan) {
                is Plan.Clarify -> { onState(AgentState.Asking(plan.question)); AgentOutcome.Asks(plan.question) }
                is Plan.Refuse -> {
                    onState(AgentState.Failed(plan.reason, search = SearchOffer.forRequest(query).takeIf { searchTool != null }))
                    AgentOutcome.Refused(plan.reason)
                }
                is Plan.OfferSearch -> offerSearch(plan.query, query, planOnly)
                is Plan.Look -> failed("I couldn't find what I needed for that.")
                is Plan.Finished -> plan.said.ifBlank { "Nothing was done." }.let { onState(AgentState.Done(it, false)); AgentOutcome.Done(it, emptyList(), false) }
                is Plan.Steps -> {
                    // A planner that works in a loop (protocol 3) is shown what its steps did whenever it asked to be, or one failed.
                    val loops = protocol >= Catalogue.V3 && mayRecover && !planOnly
                    midTurn = loops
                    val outcome = proceed(plan, query, grounding, planOnly)
                    if (loops) {
                        midTurn = false
                        return if (outcome is AgentOutcome.Done && outcome.outcomes.isNotEmpty()) carryOn(outcome, plan.next, query, context, grounding) else outcome
                    }
                    // A plan whose first step failed, with nothing done (protocol 2): the planner is told what was tried and why
                    // it failed, once, and may plan another way, ask, or refuse. Nothing is retried after a step has changed anything.
                    val broke = (outcome as? AgentOutcome.Done)?.outcomes?.takeIf { protocol >= Catalogue.V2 && mayRecover && !planOnly }
                        ?.singleOrNull()?.takeIf { !it.result.ok }
                    if (broke == null) outcome
                    else finish(asked(AgentTurns.failed(query, broke.step, broke.result.say), context, grounding), query, context, grounding, planOnly, mayRecover = false)
                        .let { second -> if (second is AgentOutcome.Failed) outcome else second }
                }
            }
        }
    }

    /**
     * The rest of a turn that goes round more than once (protocol 3). While the planner asked to see what its steps did ([Plan.Steps.next]),
     * or the last one failed, it is shown everything done so far and asked what is next: more steps, or that it is finished. It ends
     * when the planner says so, at [Catalogue.MAX_STEPS_V2] steps or [Catalogue.MAX_ROUNDS] askings, when the person stops it, or
     * when the planner cannot be asked; and always with what was really done, in the launcher's words and not the planner's.
     */
    private suspend fun carryOn(first: AgentOutcome.Done, wantsMore: Boolean, query: String, context: String, grounding: String): AgentOutcome {
        val all = ArrayList(first.outcomes)
        var more = wantsMore || !all.last().result.ok
        var rounds = 1
        var note: String? = null
        midTurn = true
        while (more && !stopped && all.size < Catalogue.MAX_STEPS_V2 && rounds < Catalogue.MAX_ROUNDS) {
            onState(AgentState.Planning(query, done = all.size))
            val progress = AgentTurns.progress(query, all)
            val plan = (asked(progress, context, grounding, round = rounds++) as? ParseResult.Ok)?.plan
            if (plan is Plan.Clarify) note = plan.question
            if (plan is Plan.Refuse) note = plan.reason
            if (plan !is Plan.Steps || stopped) break
            // Nothing already done is done twice, and no tool is used more often than a single plan may use it.
            val fresh = ArrayList<Step>()
            for (step in plan.steps) {
                if (all.size + fresh.size >= Catalogue.MAX_STEPS_V2) break
                if (all.any { it.result.ok && it.step.tool === step.tool && visible(it.step.params) == visible(step.params) }) continue
                if (all.count { it.step.tool === step.tool } + fresh.count { it.tool === step.tool } >= Executor.MAX_PER_TOOL_V2) continue
                fresh += step
            }
            if (fresh.isEmpty()) break
            val out = proceed(Plan.Steps(fresh), progress, grounding, planOnly = false, mayAskAgain = false, kinds = query, prior = all.map { it.step })
            if (out is AgentOutcome.Asks) note = out.question
            if (out !is AgentOutcome.Done || out.outcomes.isEmpty()) break
            all += out.outcomes
            more = plan.next || !out.outcomes.last().result.ok
        }
        midTurn = false
        val summary = summaryOf(all) + when { stopped -> " · Stopped"; note != null -> " — $note"; else -> "" }
        onState(AgentState.Done(summary, executor.canUndo))
        return AgentOutcome.Done(summary, all, executor.canUndo)
    }

    private fun visible(params: Params): Map<String, String> = params.values.filter { (k, v) -> v.isNotBlank() && !k.startsWith("_") }

    /** Carries on a turn that stopped to ask for one value ([Fix]): the person's [answer] fills it, and nothing is planned again. */
    suspend fun resume(fix: Fix, request: String, answer: String, grounding: String = "", planOnly: Boolean = false): AgentOutcome {
        val step = fix.plan.steps.getOrNull(fix.step) ?: return failed("I lost track of what I was doing.")
        val filled = when (val checked = step.tool.validate(step.params.values + (fix.param to answer.trim()))) {
            is Validation.Ok -> checked.value
            is Validation.Rejected -> return failed(checked.why)
        }
        val plan = Plan.Steps(fix.plan.steps.mapIndexed { i, s -> if (i == fix.step) Step(s.tool, filled) else s })
        return proceed(plan, "$request\nAnswer: ${answer.trim()}", grounding, planOnly, mayAskAgain = false)
    }

    /** Runs a plan that needs no planning: the last task again, or with a value the person changed. [said] is everything they have
     *  said for it, which the plan's values are still checked against. */
    /** [recognised]: the launcher read the request itself and the plan is exactly what it read ([DirectSkills]), so it is not
     *  checked again against what kind of thing the request named: that check is for a plan a model wrote. */
    suspend fun rerun(plan: Plan.Steps, said: String, grounding: String = "", planOnly: Boolean = false, recognised: Boolean = false): AgentOutcome =
        proceed(plan, said, grounding, planOnly, mayAskAgain = false, recognised = recognised)

    private val searchTool: Tool? get() = tools.firstOrNull { it.name == "web_search" }

    private suspend fun ask(query: String, context: String, grounding: String, round: Int = 0): ParseResult =
        runCatching {
            if (stopped) return ParseResult.Failed("Stopped.")
            // Stop does not wait for the planner: the request is dropped at once (a remote model answers one at a time).
            kotlinx.coroutines.coroutineScope {
                val call = async { planner.plan(PlanRequest(query, context, tools, grounding, protocol, round)) }
                val watch = launch { halt.await(); call.cancel() }
                try { call.await() } catch (e: kotlinx.coroutines.CancellationException) { if (stopped) ParseResult.Failed("Stopped.") else throw e }
                finally { watch.cancel() }
            }
        }
            .also { planner.lastReply?.let { reply -> replies += reply } }
            // A turn that was dropped for a new one is not a planner that could not be reached: it ends, and says nothing.
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
            .getOrElse { ParseResult.Failed("I couldn't reach the planner: ${it.message ?: "unknown error"}") }

    /** [kinds]: the person's own words, which say what kind of thing was asked for, when [query] carries more than those.
     *  [prior]: the steps already run this turn, which count toward the plan being that kind of thing. */
    /** [conversing]: the plan is a conversation's ([converse]), so it is not held to the kind of thing this one message named ("yes,
     *  do that" names none). [insisted]: the model was told a value was not in the person's words and gave the same one again, so it
     *  worked it out ("half an hour before that"): a step that stays on the phone is then run with it, and what it did is said.
     *  What leaves the phone is always held to the person's words. */
    private suspend fun proceed(planned: Plan.Steps, query: String, grounding: String, planOnly: Boolean, mayAskAgain: Boolean = true,
        recognised: Boolean = false, kinds: String = query, prior: List<Step> = emptyList(), conversing: Boolean = false, insisted: Boolean = false): AgentOutcome {
        val own = if (!insisted) "" else planned.steps.filter { it.tool.effect == Effect.Local }
            .joinToString("\n") { step -> step.params.values.filterKeys { !it.startsWith("_") }.values.joinToString("\n") }
        val said = query + "\n" + grounding + if (own.isEmpty()) "" else "\n" + own
        // Each step put right from the person's own words (Tool.mended), then swapped for the step that was plainly meant where a
        // tool says so (Tool.instead). The rules are the tools' own: the loop knows none of them.
        val plan = executor.instead(Plan.Steps(planned.steps.map { Step(it.tool, it.tool.mended(it.params, said)) }), query, said, tools)
        this.plan = plan
        // Nothing the person did not give (an address, a number, a time) is acted on: the plan becomes a question instead.
        executor.missing(plan, said)?.let { (index, missing) ->
            onState(AgentState.Asking(missing.question))
            return AgentOutcome.Asks(missing.question, missing.param?.takeIf { mayAskAgain || conversing }?.let { Fix(plan, index, it) })
        }
        if (planOnly) return planned(plan)
        // A memory a model decided to keep (the person did not say "remember that…" in words the launcher reads itself) is shown and
        // waits for a yes: what is remembered is said back in every later answer, so it is never written on a model's word alone.
        val keeps = !recognised && plan.steps.any { it.tool.name == "memory_save" }
        return runSteps(executor.bind(plan), unsure = keeps || (!recognised && !conversing && RequestKinds.mismatch(kinds, Plan.Steps(prior + plan.steps))))
    }

    /**
     * One turn of a conversation ([Talker]): the model is sent everything said so far and replies in words, or with steps. Steps are
     * checked, confirmed where they leave the phone, and run, like any plan; then, unless they all worked and the model asked for
     * nothing more, it is shown what really happened and asked again, up to [ConverseRules.MAX_ROUNDS] times. The turn ends with the
     * model's words when it only talked, and otherwise with what the tools reported (and the model's words after them when it had
     * something to add).
     *
     * [history]: the conversation before this message. [saidBefore]: the person's own earlier words in it, which a value may be taken
     * from. [onWords]: told a reply of words as it is written.
     */
    suspend fun converse(talker: Talker, history: List<Msg>, query: String, context: String = "", grounding: String = "", saidBefore: String = "",
        onWords: (String) -> Unit = {}): AgentOutcome {
        onState(AgentState.Planning(query))
        val messages = ArrayList<Msg>(history.size + 8)
        sent = messages
        messages += Msg("system", ConverseRules.system(tools))
        messages += history
        messages += Msg("user", ConverseRules.user(query, context, grounding))
        val said = (saidBefore + "\n" + query).trim()
        val all = ArrayList<Executor.Outcome>()
        var note: String? = null
        var unreadable = 0
        var looked = 0
        var rounds = 0
        // A reply of words that says something was done, when nothing was: the model has been told so once.
        var challenged = false
        // The steps a value of which was not in the person's words, once the model has been told so.
        var doubted: List<Pair<String, Map<String, String>>>? = null
        midTurn = true
        try {
            while (!stopped && rounds < ConverseRules.MAX_ROUNDS && all.size < Catalogue.MAX_STEPS_V2) {
                if (rounds > 0) onState(AgentState.Planning(query, done = all.size))
                val reply = heard(talker, messages, if (all.isEmpty()) onWords else { _ -> })
                rounds++
                when (reply) {
                    is TalkReply.Silent -> {
                        if (stopped) break
                        // Nothing has been done on its word yet: the turn is handed back whole, to be answered without it.
                        if (all.isEmpty() && rounds == 1) return AgentOutcome.Unreachable(reply.problem)
                        note = "your remote model stopped answering"
                        break
                    }
                    is TalkReply.Says -> {
                        replies += reply.text
                        // "Done, your alarm is now 7:00" with no step run would be a lie the person finds out about tomorrow morning.
                        // It is not shown: the model is told nothing happened, and does it (steps) or says something true.
                        if (all.isEmpty() && !challenged && tools.isNotEmpty() && ConverseRules.claimsAction(reply.text)) {
                            challenged = true
                            onWords("")
                            messages += Msg("assistant", reply.text)
                            messages += Msg("user", "That reply was not shown to them: no steps were run in this turn, so nothing was done just now. If something should be done, reply with the JSON steps and nothing else. If nothing needs doing, reply in plain words that do not say anything was just done.")
                            continue
                        }
                        if (all.isEmpty()) { onState(AgentState.Done(reply.text, false, said = true)); return AgentOutcome.Said(reply.text) }
                        note = reply.text
                        break
                    }
                    is TalkReply.Acts -> {
                        replies += reply.raw
                        val parsed = RemoteRules.jsonIn(reply.raw)?.let { json ->
                            runCatching { PlanParser.parse(json, tools, Catalogue.V3) }.getOrElse { ParseResult.Failed("That was not valid JSON", retry = true) }
                        } ?: ParseResult.Failed("That was not valid JSON", retry = true)
                        fun again(why: String) { messages += Msg("assistant", reply.raw); messages += Msg("user", why) }
                        when (parsed) {
                            is ParseResult.Failed -> {
                                if (++unreadable > 2) { note = "I couldn't work out how to do that"; break }
                                again("That reply could not be used: ${parsed.why}. Reply again: plain words for the person, or one JSON object in the shape you were given.")
                            }
                            is ParseResult.Ok -> when (val plan = parsed.plan) {
                                is Plan.Look -> {
                                    if (++looked > Catalogue.MAX_LOOKS) { again("You have already looked. Reply to the person now with what you have."); continue }
                                    val found = runCatching { facts(plan.sources, query) }.getOrDefault("").trim()
                                    again("Found:\n" + found.ifBlank { plan.sources.joinToString("\n") { com.jake.duolauncher.search.context.ContextText.found(it.id, null) } })
                                }
                                is Plan.Clarify -> return spoken(plan.question, all)
                                is Plan.Refuse -> return spoken(plan.reason, all)
                                is Plan.Finished -> { if (all.isEmpty()) return spoken(plan.said.ifBlank { "Nothing was done." }, all); break }
                                is Plan.OfferSearch -> { midTurn = false; return offerSearch(plan.query, query, planOnly = false) }
                                is Plan.Steps -> {
                                    // A change of time that came back as a cancel alone gets its other half (ConverseRules.correctedAlarm).
                                    val whole = plan.steps.singleOrNull()?.takeIf { it.tool === com.jake.duolauncher.search.agent.tools.AlarmCancelTool }?.let { cancel ->
                                        ConverseRules.correctedAlarm(query, cancel.params.text("when"))?.let { time ->
                                            plan.steps + Step(com.jake.duolauncher.search.agent.tools.AlarmTool, Params(mapOf("when" to time)))
                                        }
                                    } ?: plan.steps
                                    // Nothing already done this turn is done twice, and no tool more often than a single plan may use it.
                                    val fresh = whole.filter { step ->
                                        all.none { it.result.ok && it.step.tool === step.tool && visible(it.step.params) == visible(step.params) } &&
                                            all.count { it.step.tool === step.tool } < Executor.MAX_PER_TOOL_V2
                                    }.take(Catalogue.MAX_STEPS_V2 - all.size)
                                    if (fresh.isEmpty()) break
                                    val shape = fresh.map { it.tool.name to visible(it.params) }
                                    val out = proceed(Plan.Steps(fresh), said, grounding, planOnly = false, mayAskAgain = false, prior = all.map { it.step },
                                        conversing = true, insisted = doubted == shape)
                                    // A value that is not in anything the person said: the model is told once, before the person is asked.
                                    // It may have misread them (and now corrects it), or worked the value out (and now says so by repeating it).
                                    if (out is AgentOutcome.Asks && out.fix != null && doubted == null) {
                                        doubted = shape
                                        val step = out.fix.plan.steps.getOrNull(out.fix.step)
                                        again("That was not run. The ${out.fix.param} of ${step?.tool?.name} must come from what the person said in this conversation, and \"${step?.params?.text(out.fix.param).orEmpty()}\" was not found in it. " +
                                            "Read their messages again. If they gave it, send the steps again with the value as they said it. If you worked it out from what they said, send the same steps again. If they never gave it, ask them for it in plain words.")
                                        continue
                                    }
                                    when (out) {
                                        is AgentOutcome.Done -> {
                                            all += out.outcomes
                                            if (out.outcomes.isEmpty()) break
                                            // All done and nothing more asked for: the results are the answer, and no second reply is waited for.
                                            if (out.outcomes.all { it.result.ok } && !plan.next) break
                                            messages += Msg("assistant", reply.raw)
                                            messages += Msg("user", ConverseRules.results(out.outcomes) + "\n\nGo on: more steps if something is left or failed and can be done another way, otherwise plain words for the person (do not repeat what worked; say what failed).")
                                        }
                                        // A question back (a value only the person can give), or a no to "Send?": the turn ends there.
                                        // In a conversation the answer is simply the next message, so nothing is left waiting on it.
                                        is AgentOutcome.Asks -> { if (all.isEmpty()) return AgentOutcome.Asks(out.question, null); note = out.question; break }
                                        AgentOutcome.Cancelled -> { if (all.isEmpty()) return out; note = "the last step was not approved"; break }
                                        else -> { if (all.isEmpty()) return out; break }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } finally { midTurn = false }
        if (all.isEmpty()) {
            if (stopped) { onState(AgentState.Done("Stopped. Nothing was done.", false)); return AgentOutcome.Cancelled }
            return failed(note?.replaceFirstChar { it.uppercase() }?.let { "$it." } ?: "I couldn't work out how to do that.")
        }
        val summary = summaryOf(all) + when { stopped -> " · Stopped"; note != null -> " — $note"; else -> "" }
        onState(AgentState.Done(summary, executor.canUndo))
        return AgentOutcome.Done(summary, all, executor.canUndo)
    }

    /** What a conversation's model was sent this turn, without the instructions: for the assistant log. */
    var sent: List<Msg> = emptyList()
        private set

    /** Words in place of a plan, from a conversation's model: shown as its reply when nothing has been done this turn. */
    private fun spoken(text: String, done: List<Executor.Outcome>): AgentOutcome {
        if (done.isEmpty()) { onState(AgentState.Done(text, false, said = true)); return AgentOutcome.Said(text) }
        val summary = summaryOf(done) + " — " + text
        onState(AgentState.Done(summary, executor.canUndo))
        return AgentOutcome.Done(summary, done, executor.canUndo)
    }

    /** One reply from the conversation's model. Stop does not wait for it: the request is dropped at once. */
    private suspend fun heard(talker: Talker, messages: List<Msg>, onWords: (String) -> Unit): TalkReply =
        runCatching {
            if (stopped) return TalkReply.Silent("stopped")
            kotlinx.coroutines.coroutineScope {
                val call = async { talker.reply(messages, onWords) }
                val watch = launch { halt.await(); call.cancel() }
                try { call.await() } catch (e: kotlinx.coroutines.CancellationException) { if (stopped) TalkReply.Silent("stopped") else throw e }
                finally { watch.cancel() }
            }
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
            .getOrElse { TalkReply.Silent("the connection to it failed") }

    /** The planner thinks a web search would help. It is put to the person; nothing is searched on the planner's word. */
    private suspend fun offerSearch(offered: String, query: String, planOnly: Boolean): AgentOutcome {
        val web = searchTool ?: return failed("I can't search the web from here.")
        val words = SearchOffer.query(offered, query)
        if (planOnly) {
            val summary = "Would ask: Search the web for “$words”?"
            onState(AgentState.Done(summary, false))
            return AgentOutcome.Done(summary, emptyList(), false)
        }
        return runSteps(Plan.Steps(listOf(Step(web, Params(mapOf("query" to words))))), unsure = true)
    }

    /** Undoes the most recent undoable step of the last turn. */
    suspend fun undo(): ToolResult? = executor.undoLast()

    private fun planned(plan: Plan.Steps): AgentOutcome {
        val summary = "Would: " + executor.describe(plan).joinToString(" · ")
        onState(AgentState.Done(summary, false))
        return AgentOutcome.Done(summary, emptyList(), false)
    }

    /** [unsure]: the plan is not the kind of thing the request named, so it is shown and asked about even though nothing in it
     *  leaves the phone. */
    private suspend fun runSteps(plan: Plan.Steps, unsure: Boolean = false): AgentOutcome {
        this.plan = plan
        // A step that cannot be done as asked (nobody to reply to, two people it could mean) is a question, before anything runs
        // and before anyone is asked to approve it.
        executor.problem(plan)?.let { question -> onState(AgentState.Asking(question)); return AgentOutcome.Asks(question) }
        val describe = executor.describe(plan)
        val leaving = plan.steps.filter { ToolPolicy.needsConfirmation(it.tool, settings) }
        if (leaving.isNotEmpty() || unsure) {
            onState(AgentState.Confirming(describe, unsure = leaving.isEmpty()))
            val go = runCatching { confirm(describe) }.getOrDefault(false)
            if (!go) { onState(AgentState.Done("Nothing was done.", false)); return AgentOutcome.Cancelled }
        }
        val outcomes = executor.run(plan) { step -> onState(AgentState.Acting(step)) }
        val summary = summaryOf(outcomes)
        if (!midTurn) onState(AgentState.Done(summary, executor.canUndo))
        return AgentOutcome.Done(summary, outcomes, executor.canUndo)
    }

    private fun failed(why: String): AgentOutcome {
        onState(AgentState.Failed(why))
        return AgentOutcome.Failed(why)
    }

    companion object {
        /** The one sentence the person sees: what each step did, and the first failure if there was one. Pure, so it is unit-tested. */
        fun summaryOf(outcomes: List<Executor.Outcome>): String {
            if (outcomes.isEmpty()) return "Nothing was done."
            val done = outcomes.filter { it.result.ok }.map { it.result.say }
            val failed = outcomes.firstOrNull { !it.result.ok }
            return when {
                failed != null && done.isEmpty() -> failed.result.say
                failed != null -> done.joinToString(" · ") + " — but " + failed.result.say.replaceFirstChar { it.lowercase() }
                else -> done.joinToString(" · ")
            }
        }
    }
}
