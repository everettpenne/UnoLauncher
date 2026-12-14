package com.jake.duolauncher.search.agent

/**
 * Runs a plan, in order, with a step cap so a wrong plan cannot run away: at most [MAX_STEPS] steps, and at most [MAX_PER_TOOL] of any one
 * tool. Collects what each step said and keeps the undo functions for the summary's Undo.
 */
internal class Executor(
    private val env: ToolEnv,
    private val settings: AgentSettings = AgentSettings(),
    private val clock: () -> Long = { System.currentTimeMillis() },
    /** How many steps a plan may have, and how many of one tool: three and two for the first planners, five and three from protocol 2. */
    private val maxSteps: Int = MAX_STEPS,
    private val maxPerTool: Int = MAX_PER_TOOL,
) {
    data class Outcome(val step: Step, val result: ToolResult, val ms: Long)

    private val undoStack = ArrayDeque<suspend () -> ToolResult>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()

    /** Runs [plan], calling [onStep] before each step so the UI can say what is happening. Stops at the first failure. */
    suspend fun run(plan: Plan.Steps, onStep: suspend (Step) -> Unit = {}): List<Outcome> {
        val outcomes = ArrayList<Outcome>(plan.steps.size)
        val perTool = HashMap<String, Int>()
        for (step in plan.steps.take(maxSteps)) {
            val seen = (perTool[step.tool.name] ?: 0) + 1
            if (seen > maxPerTool) {
                outcomes += Outcome(step, ToolResult(false, "I stopped: that plan used ${step.tool.name} too many times."), 0)
                break
            }
            perTool[step.tool.name] = seen
            onStep(step)
            val started = clock()
            env.openFailed()
            val result = runCatching { step.tool.execute(step.params, env) }
                .getOrElse { ToolResult(false, "That didn't work: ${it.message ?: "unknown error"}") }
                // A step that handed something to another app reports what it meant to do. If the app never opened, that is what is said.
                .let { if (it.ok && env.openFailed()) ToolResult(false, "No app on this phone would open that.") else it.also { _ -> env.openFailed() } }
            val ms = clock() - started
            outcomes += Outcome(step, result, ms)
            Trace.record(TraceEntry(started, step.tool.name, step.params.values, result.ok, result.say, ms))
            result.undo?.let { undoStack.addLast(it) }
            if (!result.ok) break
        }
        return outcomes
    }

    /** Undoes the most recent undoable step. Returns what it did, or null when there is nothing to undo. */
    suspend fun undoLast(): ToolResult? {
        val undo = undoStack.lastOrNull() ?: return null
        val result = runCatching { undo() }.getOrElse { ToolResult(false, "I couldn't undo that.") }
        // Only an undo that worked is used up: one that failed can be tried again.
        if (result.ok) undoStack.removeLast()
        return result
    }

    /** Takes back the whole of what was done, newest first: an alarm and a timer set together go together. It stops at the first step
     *  that will not come back, which stays to be tried again. Null when there is nothing to take back. */
    suspend fun undoAll(): ToolResult? {
        val each = ArrayList<ToolResult>()
        while (true) { val one = undoLast() ?: break; each += one; if (!one.ok || !canUndo) break }
        return if (each.isEmpty()) null else if (each.size == 1) each[0] else ToolResult(each.all { it.ok }, each.joinToString(" · ") { it.say })
    }

    /** What the plan would run, without running it: the dry run the tests and the "what would you do?" mode use. A tool's own
     *  wording where it has one; otherwise the tool and the values the plan gave it (not what [bind] settled, which is not the plan's). */
    fun describe(plan: Plan.Steps): List<String> = plan.steps.take(maxSteps).map { step ->
        step.tool.describe(step.params, env) ?: run {
            val params = step.params.values.filter { (k, v) -> v.isNotBlank() && !k.startsWith("_") }.entries.joinToString(", ") { "${it.key}=${it.value}" }
            step.tool.name + if (params.isEmpty()) "" else " ($params)"
        }
    }

    /** The plan with each step's target settled (Tool.bind), once: what is then described, confirmed and run is the same thing. */
    fun bind(plan: Plan.Steps): Plan.Steps = Plan.Steps(plan.steps.map { Step(it.tool, it.tool.bind(it.params, env)) })

    /** The first thing a step made up that only the person can supply (Tool.invented), as a question; or null. */
    fun invented(plan: Plan.Steps, said: String): String? = plan.steps.take(maxSteps).firstNotNullOfOrNull { it.tool.invented(it.params, said) }

    /** The first step missing something only the person can give (Tool.missing), with where it is in the plan; or null. */
    fun missing(plan: Plan.Steps, said: String): Pair<Int, Missing>? =
        plan.steps.take(maxSteps).withIndex().firstNotNullOfOrNull { (i, step) -> step.tool.missing(step.params, said)?.let { i to it } }

    /** Each step, or the step that is plainly what was meant in its place (Tool.instead). */
    fun instead(plan: Plan.Steps, request: String, said: String, tools: List<Tool>): Plan.Steps =
        Plan.Steps(plan.steps.map { it.tool.instead(it.params, request, said, env, tools) ?: it })

    /** The first reason a step cannot be done as asked (Tool.problem), or null. */
    fun problem(plan: Plan.Steps): String? = plan.steps.take(maxSteps).firstNotNullOfOrNull { it.tool.problem(it.params, env) }

    companion object {
        const val MAX_STEPS = 3
        const val MAX_PER_TOOL = 2
        const val MAX_PER_TOOL_V2 = 3
    }
}
