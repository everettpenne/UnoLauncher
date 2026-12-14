package com.jake.duolauncher.search.agent.tools

import com.jake.duolauncher.search.agent.*
import com.jake.duolauncher.search.context.ContextText

internal object StopwatchTool : Tool(
    name = "stopwatch",
    summary = "Starts, stops or resets the island's stopwatch.",
    params = listOf(Param("action", Kind.Enum, choices = listOf("start", "stop", "reset"))),
    effect = Effect.Local,
    examples = listOf("time my run", "stopwatch", "pause the stopwatch", "reset the stopwatch", "how long does this lap take"),
) {
    override fun describe(params: Params, env: ToolEnv): String? = params.text("action")?.let { "${it.replaceFirstChar(Char::uppercase)} the stopwatch" }

    override suspend fun execute(params: Params, env: ToolEnv): ToolResult = when (params.text("action") ?: "start") {
        "stop" ->
            // Stopped with time still on it: "turn it off" then means clear it, which cannot be taken back, so it is offered, not done.
            if (!env.stopwatchRunning() && env.stopwatchStarted())
                ToolResult(true, "Already stopped at ${ContextText.duration(env.stopwatchElapsedMs())}. Say \"reset the stopwatch\" to clear it")
            else if (!env.stopwatchRunning()) ToolResult(true, "The stopwatch isn't running")
            // What it stopped at is part of what was done: it is what "how long was that?" is answered from.
            else { env.toggleStopwatch(); ToolResult(true, "Stopwatch stopped at ${ContextText.duration(env.stopwatchElapsedMs())}", undo = { env.toggleStopwatch(); ToolResult(true, "Stopwatch running again") }) }
        "reset" ->
            if (!env.stopwatchStarted()) ToolResult(true, "The stopwatch is already at zero")
            else { env.resetStopwatch(); ToolResult(true, "Stopwatch reset") }
        else ->
            if (env.stopwatchRunning()) ToolResult(true, "The stopwatch is already running")
            else { env.toggleStopwatch(); ToolResult(true, "Stopwatch running", undo = { env.toggleStopwatch(); ToolResult(true, "Stopwatch stopped") }) }
    }
}
