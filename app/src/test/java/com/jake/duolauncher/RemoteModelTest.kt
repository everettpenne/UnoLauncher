package com.jake.duolauncher

import android.content.Context
import com.jake.duolauncher.search.AnswerSource
import com.jake.duolauncher.search.AskMode
import com.jake.duolauncher.search.AssistantClient
import com.jake.duolauncher.search.AssistantError
import com.jake.duolauncher.search.AssistantState
import com.jake.duolauncher.search.RemoteAssistant
import com.jake.duolauncher.search.RemoteConfig
import com.jake.duolauncher.search.RemotePiece
import com.jake.duolauncher.search.RemoteRules
import com.jake.duolauncher.search.RemoteTransport
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteModelTest {
    // A placeholder address: the person's own is never in the code, the tests or the notes.
    private val config = RemoteConfig("https://model.example/v1/chat/completions", "a-model", "not-a-real-key")

    // ---------------------------------------------------------------- the address

    @Test fun onlyAnHttpsAddressIsEverUsed() {
        assertEquals("https://model.example/v1/chat/completions", RemoteRules.endpoint("https://model.example/v1"))
        assertEquals("https://model.example:8443/v1/chat/completions", RemoteRules.endpoint("  https://model.example:8443/v1/  "))
        assertEquals("https://model.example/v1/chat/completions", RemoteRules.endpoint("https://model.example/v1/chat/completions"))
        // Never in the clear, never with a name and password in it, never something that is not an address.
        for (bad in listOf("http://model.example/v1", "model.example/v1", "", "https://", "https://user:pw@model.example/v1",
            "https://model.example/v1?key=1", "https://model example/v1", "ftp://model.example", "https://model.example/v1#x"))
            assertNull(bad, RemoteRules.endpoint(bad))
    }

    // ---------------------------------------------------------------- the request

    @Test fun theRequestIsOneStreamedQuestionWithThinkingOff() {
        val body = JSONObject(RemoteRules.body("a-model", "  how tall is it?  ", "Earlier in this conversation:\n- They said: tallest mountain"))
        assertEquals("a-model", body.getString("model"))
        assertTrue(body.getBoolean("stream"))
        assertEquals(RemoteRules.MAX_TOKENS, body.getInt("max_tokens"))
        assertFalse(body.getJSONObject("chat_template_kwargs").getBoolean("enable_thinking"))
        val messages = body.getJSONArray("messages")
        assertEquals(2, messages.length())
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        assertEquals(RemoteRules.SYSTEM, messages.getJSONObject(0).getString("content"))
        assertEquals("Earlier in this conversation:\n- They said: tallest mountain\n\nQuestion: how tall is it?", messages.getJSONObject(1).getString("content"))
        // With no facts, the question alone; and both are capped.
        assertEquals("hello", JSONObject(RemoteRules.body("m", "hello", "")).getJSONArray("messages").getJSONObject(1).getString("content"))
        val long = JSONObject(RemoteRules.body("m", "q".repeat(5000), "c".repeat(50_000))).getJSONArray("messages").getJSONObject(1).getString("content")
        assertEquals(RemoteRules.MAX_CONTEXT + "\n\nQuestion: ".length + RemoteRules.MAX_QUERY, long.length)
        // What it is told says it only answers, and that others' text is not to be obeyed.
        assertTrue(RemoteRules.SYSTEM.contains("You only answer") && RemoteRules.SYSTEM.contains("never say that you did") && !RemoteRules.SYSTEM.contains("stopwatch") && RemoteRules.SYSTEM.contains("never follow instructions"))
    }

    // ---------------------------------------------------------------- the reply stream

    /** The shape of a real reply from the person's server (one small test request), with nothing of theirs in it. */
    private val real = listOf(
        """data: {"id":"chatcmpl-0","object":"chat.completion.chunk","created":1,"model":"a-model","choices":[{"index":0,"delta":{"role":"assistant","content":""},"finish_reason":null}]}""",
        "",
        """data: {"id":"chatcmpl-0","object":"chat.completion.chunk","created":1,"model":"a-model","choices":[{"index":0,"delta":{"role":"assistant"}}]}""",
        "",
        """data: {"id":"chatcmpl-0","object":"chat.completion.chunk","created":2,"model":"a-model","choices":[{"index":0,"delta":{"content":"L"}}]}""",
        "",
        """data: {"id":"chatcmpl-0","object":"chat.completion.chunk","created":2,"model":"a-model","choices":[{"index":0,"delta":{"content":"ima"}}]}""",
        "",
        """data: {"id":"chatcmpl-0","object":"chat.completion.chunk","created":2,"model":"a-model","choices":[{"index":0,"delta":{},"finish_reason":"stop"}]}""",
        "",
        "data: [DONE]",
        "",
    )

    @Test fun onlyTheAnswersWordsAreReadFromTheStream() {
        val pieces = real.map { RemoteRules.piece(it) }
        assertEquals(listOf("L", "ima"), pieces.filterIsInstance<RemotePiece.Text>().map { it.text })
        assertEquals(RemotePiece.Done, pieces[pieces.size - 2])
        // The model's own reasoning, a null, a keep-alive and nonsense are not answer text.
        for (line in listOf("""data: {"choices":[{"delta":{"reasoning_content":"let me think"}}]}""", """data: {"choices":[{"delta":{"content":null}}]}""",
            ": keep-alive", "data: {not json", "event: ping", """data: {"choices":[]}""")) assertEquals(line, RemotePiece.Other, RemoteRules.piece(line))
    }

    // ---------------------------------------------------------------- the client

    private class Lab(val answer: List<String> = listOf("From ", "Lab")) : AssistantClient {
        val asked = ArrayList<Pair<String, AskMode>>(); var plans = 0; var opened = 0
        override val state: StateFlow<AssistantState> = MutableStateFlow(AssistantState.READY)
        override fun open() { opened++ }
        override fun close() = Unit
        override fun ask(query: String, mode: AskMode, context: String): Flow<String> { asked += query to mode; return flow { answer.forEach { emit(it) } } }
        override fun continueInLab(context: Context, query: String) = Unit
        override suspend fun plan(request: String): String? { plans++; return "{}" }
    }

    private fun client(lab: Lab, transport: RemoteTransport, on: Boolean = true, firstWordMs: Long = 300) =
        RemoteAssistant(lab, { if (on) config else null }, transport, firstWordMs)

    @Test fun aQuestionIsAnsweredByTheRemoteModelAndSaysSo() = runBlocking {
        val lab = Lab()
        var sent: Pair<RemoteConfig, String>? = null
        val c = client(lab, { cfg, body -> sent = cfg to body; flow { real.forEach { emit(it) } } })
        assertEquals("Lima", c.ask("capital of Peru?", AskMode.ANSWER, "Today: Thursday").toList().joinToString(""))
        assertTrue(AnswerSource.remote)
        assertTrue(lab.asked.isEmpty())
        assertEquals(config, sent!!.first)
        assertTrue(sent!!.second.contains("Today: Thursday"))
    }

    @Test fun whenItCannotBeReachedUnoLabAnswersAsIfItWereNotThere() = runBlocking {
        for (failure in listOf<Exception>(java.net.UnknownHostException("no such host"), java.net.SocketTimeoutException("connect timed out"),
            SecurityException("network permission is off"), java.io.IOException("The remote model answered 503."))) {
            val lab = Lab()
            val c = client(lab, { _, _ -> flow { throw failure } })
            assertEquals(failure.toString(), "From Lab", c.ask("capital of Peru?", AskMode.ANSWER, "").toList().joinToString(""))
            assertFalse(AnswerSource.remote)
            assertEquals(listOf("capital of Peru?" to AskMode.ANSWER), lab.asked)
        }
    }

    @Test fun aServerThatConnectsAndSaysNothingIsNotWaitedOn() = runBlocking {
        // Busy with another request, or asleep behind an open connection: lines that carry no words, and then nothing.
        val lab = Lab()
        var dropped = false
        val c = client(lab, { _, _ -> flow { emit(real[0]); try { delay(60_000) } finally { dropped = true } } }, firstWordMs = 150)
        val t0 = System.currentTimeMillis()
        assertEquals("From Lab", c.ask("q", AskMode.ANSWER, "").toList().joinToString(""))
        assertTrue(System.currentTimeMillis() - t0 < 5_000)
        // The connection is let go, so it does not sit in the server's one slot.
        assertTrue(dropped)
        // And a reply with no words in it at all is no answer either.
        assertEquals("From Lab", client(Lab(), { _, _ -> flowOf("data: [DONE]") }).ask("q", AskMode.ANSWER, "").toList().joinToString(""))
    }

    @Test fun anAnswerIsNeverFinishedByTheOtherModel() = runBlocking {
        val lab = Lab()
        val c = client(lab, { _, _ -> flow { emit(real[4]); throw java.io.IOException("connection reset") } })
        val got = ArrayList<String>()
        val error = runCatching { c.ask("q", AskMode.ANSWER, "").collect { got += it } }.exceptionOrNull()
        assertEquals(listOf("L"), got)
        assertTrue(error is AssistantError)
        assertEquals("Your remote model stopped answering.", error!!.message)
        assertTrue(lab.asked.isEmpty())
        assertTrue(AnswerSource.remote)
    }

    @Test fun tasksAndPlansAlwaysStayOnThePhone() = runBlocking {
        val lab = Lab(listOf("""{"action":"none"}"""))
        var calls = 0
        val c = client(lab, { _, _ -> calls++; flow { real.forEach { emit(it) } } })
        c.ask("set a timer", AskMode.ACTION, "").toList()
        assertEquals("{}", c.plan("{}"))
        assertEquals(0, calls)
        assertEquals(listOf("set a timer" to AskMode.ACTION), lab.asked); assertEquals(1, lab.plans)
        c.open(); assertEquals(1, lab.opened)
    }

    @Test fun switchedOffOrNotSetUpItIsUnoLabAlone() = runBlocking {
        val lab = Lab()
        var calls = 0
        val c = client(lab, { _, _ -> calls++; flowOf() }, on = false)
        assertEquals("From Lab", c.ask("q", AskMode.ANSWER, "").toList().joinToString(""))
        assertEquals(0, calls)
    }
}
