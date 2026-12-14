package com.jake.duolauncher.search.agent.tools

import com.jake.duolauncher.search.agent.*

/** Remembers a lasting fact, on the phone, for later answers. It can be taken back, and every memory can be read and deleted in settings. */
internal object MemorySaveTool : Tool(
    name = "memory_save",
    summary = "Remembers a lasting fact about the person or this phone for later answers. Kept on this phone.",
    params = listOf(Param("text", Kind.Text, maxLength = 200)),
    effect = Effect.Local,
    examples = listOf("remember that my partner is called Ana", "remember I'm vegetarian", "keep in mind I park on level 3"),
) {
    override fun describe(params: Params, env: ToolEnv): String? = params.text("text")?.let { "Remember: $it" }

    override suspend fun execute(params: Params, env: ToolEnv): ToolResult {
        val text = params.text("text") ?: return ToolResult(false, "There was nothing to remember.")
        val kept = env.remember(text) ?: return ToolResult(false, "I couldn't remember that.")
        return ToolResult(true, "I'll remember: $kept", undo = { env.unremember(kept); ToolResult(true, "Forgotten") })
    }
}

/** Forgets what was remembered about something. */
internal object MemoryForgetTool : Tool(
    name = "memory_forget",
    summary = "Forgets the remembered facts that mention the given words.",
    params = listOf(Param("text", Kind.Text, maxLength = 200)),
    effect = Effect.Local,
    examples = listOf("forget that I'm vegetarian", "forget what I said about my partner"),
) {
    override fun describe(params: Params, env: ToolEnv): String? = params.text("text")?.let { "Forget what I remember about: $it" }

    override suspend fun execute(params: Params, env: ToolEnv): ToolResult {
        val about = params.text("text") ?: return ToolResult(false, "I didn't catch what to forget.")
        val gone = env.forget(about)
        if (gone.isEmpty()) return ToolResult(true, "I had nothing remembered about that")
        return ToolResult(true, "Forgotten: " + gone.joinToString("; "), undo = { gone.forEach { env.remember(it) }; ToolResult(true, "Remembered again") })
    }
}
