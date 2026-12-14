package com.jake.duolauncher.search.agent

import com.jake.duolauncher.search.HttpRemoteTransport
import com.jake.duolauncher.search.RemoteConfig
import com.jake.duolauncher.search.RemotePiece
import com.jake.duolauncher.search.RemoteRules
import com.jake.duolauncher.search.RemoteTransport
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.produce
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The person's remote model as the planner, with Uno Lab behind it. It is asked under the looping contract ([Catalogue.V3]): it has
 * no grammar to hold it to the reply's shape, so it is told the shape in words and every reply is read by the same [PlanParser] as
 * the phone's planner, which lets nothing through that is not a listed tool with values in range. What it decides is still only a
 * plan: the launcher confirms what leaves the phone, runs the steps and says what was done.
 *
 * One of these is made for each turn. The person is asked before anything is sent ([consent]), once a turn at most. If they say no,
 * or the remote model cannot be reached before anything has been done, Uno Lab plans the turn as it would have with the remote model
 * off, under its own contract and tools. Once a step has run on a remote plan, Uno Lab is not asked to carry on someone else's plan:
 * the turn ends with what was done.
 */
internal class RemotePlanner(
    private val lab: Planner,
    private val labProtocol: () -> Int,
    private val config: RemoteConfig,
    /** The tools Uno Lab is offered under a contract: the ones that go with it which this phone can do right now. */
    private val labTools: (protocol: Int) -> List<Tool> = { ToolRegistry.forProtocol(it) },
    private val consent: suspend () -> Boolean = { true },
    private val transport: RemoteTransport = HttpRemoteTransport.shared,
    private val firstWordMs: Long = RemoteRules.FIRST_WORD_MS,
    private val wholeMs: Long = RemoteRules.PLAN_MS,
    /** Told whether the remote model planned (null) or why it did not, for the settings page. */
    private val onOutcome: (problem: String?) -> Unit = {},
) : Planner {
    override val protocol: Int get() = Catalogue.V3
    override var remote = false
        private set
    override var lastReply: String? = null
        private set
    private var decided = false
    private var onPhone = false
    /** The request as it first came, and how many replies to it could not be read, before anything was done on a remote plan. */
    private var first: PlanRequest? = null
    private var unreadable = 0

    override suspend fun plan(request: PlanRequest): ParseResult {
        lastReply = null
        if (!decided) { decided = true; if (!consent()) onPhone = true }
        if (onPhone) return viaLab(request)
        val text = fetch(request)
        if (text == null) {
            // Nothing has come from it this turn, so nothing has been done on its word: the phone plans instead.
            if (!remote && request.round == 0) { onPhone = true; return viaLab(request) }
            return ParseResult.Failed("Your remote model stopped answering.")
        }
        lastReply = text
        if (request.round == 0 && first == null) first = request
        val parsed = RemoteRules.jsonIn(text)?.let { json ->
            runCatching { PlanParser.parse(json, request.tools, Catalogue.V3) }.getOrElse { ParseResult.Failed("That was not valid JSON", retry = true) }
        } ?: ParseResult.Failed("Reply with one JSON object and nothing else", retry = true)
        // A model with no grammar may not keep to the shape. It is told why once (the loop sends the reason back); if its second
        // reply cannot be used either and nothing has been done yet, Uno Lab plans the request as first asked, as it would have.
        if (request.round == 0 && !remote && parsed is ParseResult.Failed && ++unreadable >= 2) {
            onPhone = true
            onOutcome("its replies were not plans the phone could use")
            return viaLab(first ?: request)
        }
        if (parsed is ParseResult.Ok) remote = true
        return parsed
    }

    /** Uno Lab, asked as it always is: under the contract its model was trained on, with the tools that go with it. */
    private suspend fun viaLab(request: PlanRequest): ParseResult {
        if (request.round > 0) return ParseResult.Failed("I stopped there.")
        val own = labProtocol()
        return lab.plan(request.copy(protocol = own, tools = labTools(own))).also { lastReply = lab.lastReply }
    }

    /** The whole reply, or null when it did not come: no first word in time, refused, unreachable, cut off, or empty. */
    private suspend fun fetch(request: PlanRequest): String? {
        var failure: Throwable? = null
        val text = StringBuilder()
        val body = RemoteRules.planBody(config.model, RemoteRules.planSystem(Catalogue.prompt(request.tools, Catalogue.V3)),
            request.query, request.context, request.grounding)
        val whole = withTimeoutOrNull(wholeMs) {
            try {
                coroutineScope {
                    val pieces = produce(capacity = Channel.UNLIMITED) {
                        transport.lines(config, body).map { RemoteRules.piece(it) }.takeWhile { it != RemotePiece.Done }
                            .collect { if (it is RemotePiece.Text) send(it.text) }
                    }
                    val first = withTimeoutOrNull(firstWordMs) { pieces.receiveCatching() }?.getOrNull()
                    if (first == null) { pieces.cancel(); false } else { text.append(first); for (piece in pieces) text.append(piece); true }
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { failure = e; false }
        }
        val got = text.toString().trim().takeIf { whole == true && it.isNotEmpty() }
        if (request.round == 0) onOutcome(if (got != null) null else RemoteRules.problem(failure, firstWordMs))
        return got
    }
}
