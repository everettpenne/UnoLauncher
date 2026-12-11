package com.jake.duolauncher

import com.jake.duolauncher.search.HttpRemoteTransport
import com.jake.duolauncher.search.RemoteConfig
import com.jake.duolauncher.search.RemotePiece
import com.jake.duolauncher.search.RemoteRules
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Times the app's own connection against a real server, when asked to:
 * `UNO_REMOTE_LIVE=1 UNO_REMOTE_URL=https://…/v1 UNO_REMOTE_MODEL=… UNO_REMOTE_KEY=… ./gradlew :app:testDebugUnitTest --tests '*RemoteLiveTest*'`.
 * Skipped otherwise. It prints how long the first word took and the answer; never the address or the key.
 */
class RemoteLiveTest {
    @Test fun timeToFirstWord() = runBlocking {
        assumeTrue("set UNO_REMOTE_LIVE=1 to contact a real server", System.getenv("UNO_REMOTE_LIVE") == "1")
        val endpoint = RemoteRules.endpoint(System.getenv("UNO_REMOTE_URL").orEmpty()) ?: error("UNO_REMOTE_URL is not an https address")
        val config = RemoteConfig(endpoint, System.getenv("UNO_REMOTE_MODEL").orEmpty(), System.getenv("UNO_REMOTE_KEY").orEmpty())
        val facts = "Phone context (from this phone, now):\n- Today: Thursday 10 December 2026, 10:40 PM\n- Next alarm: 6:30 AM tomorrow\n" +
            "Earlier in this conversation (oldest first):\n- They said: what is the tallest mountain on earth\n  You answered: Mount Everest."
        for ((question, context) in listOf("What is the capital of Peru?" to "", "how tall is it" to facts, "when is my next alarm" to facts)) {
            val t0 = System.currentTimeMillis()
            var first = -1L
            val answer = StringBuilder()
            var lines = 0
            HttpRemoteTransport.shared.lines(config, RemoteRules.body(config.model, question, context)).collect { line ->
                lines++
                (RemoteRules.piece(line) as? RemotePiece.Text)?.let { if (first < 0) first = System.currentTimeMillis() - t0; answer.append(it.text) }
            }
            println("LIVE | $question | first word ${first} ms | total ${System.currentTimeMillis() - t0} ms | $lines lines | $answer")
        }
    }
}
