package com.jake.duolauncher

import com.jake.duolauncher.search.HttpRemoteTransport
import com.jake.duolauncher.search.RemoteConfig
import com.jake.duolauncher.search.RemoteRefused
import com.jake.duolauncher.search.RemoteRules
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** The real connection, against a server of the test's own on this machine: what is sent, a long reply read whole, a refusal, a
 *  server that says nothing, and a dropped connection when the reader goes away. */
class RemoteTransportTest {
    /** One request as the test's server read it, and where to write the reply. */
    private class Exchange(val method: String, val headers: Map<String, String>, val body: String, val out: java.io.OutputStream) {
        fun status(code: Int) { out.write("HTTP/1.1 $code X\r\nConnection: close\r\nContent-Length: 0\r\n\r\n".toByteArray()); out.flush() }
        fun open() { out.write("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n".toByteArray()); out.flush() }
        fun stream(lines: List<String>) { open(); for (line in lines) { out.write((line + "\n").toByteArray()); out.flush() } }
    }

    private var server: java.net.ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()

    @After fun stop() { runCatching { server?.close() }; pool.shutdownNow() }

    /** A plain HTTP/1.1 server on this machine, just enough of one: it reads a request and hands it to [handler]. */
    private fun serve(handler: (Exchange) -> Unit): RemoteConfig {
        runCatching { server?.close() }
        val s = java.net.ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1"))
        server = s
        pool.execute {
            while (!s.isClosed) {
                val socket = runCatching { s.accept() }.getOrNull() ?: break
                pool.execute {
                    runCatching {
                        socket.use { sock ->
                            val input = sock.getInputStream()
                            fun line(): String { val sb = StringBuilder(); while (true) { val c = input.read(); if (c < 0 || c == '\n'.code) break; if (c != '\r'.code) sb.append(c.toChar()) }; return sb.toString() }
                            val method = line().substringBefore(' ')
                            val headers = HashMap<String, String>()
                            while (true) { val h = line(); if (h.isEmpty()) break; headers[h.substringBefore(':').trim().lowercase()] = h.substringAfter(':').trim() }
                            val length = headers["content-length"]?.toIntOrNull() ?: 0
                            val body = ByteArray(length).also { var n = 0; while (n < length) { val r = input.read(it, n, length - n); if (r < 0) break; n += r } }
                            handler(Exchange(method, headers, body.decodeToString(), sock.getOutputStream()))
                        }
                    }
                }
            }
        }
        return RemoteConfig("http://127.0.0.1:${s.localPort}/v1/chat/completions", "a-model", "test-key")
    }

    private val transport = HttpRemoteTransport(allowPlainForTests = true)

    @Test fun itSendsTheKeyAndTheBodyAndReadsTheReplyLineByLine() = runBlocking {
        var auth: String? = null; var sent: String? = null; var method: String? = null; var type: String? = null
        val config = serve { x ->
            auth = x.headers["authorization"]; method = x.method; type = x.headers["content-type"]
            sent = x.body
            x.stream(listOf("""data: {"choices":[{"delta":{"content":"Li"}}]}""", "", """data: {"choices":[{"delta":{"content":"ma"}}]}""", "", "data: [DONE]", ""))
        }
        val body = RemoteRules.body("a-model", "capital of Peru?", "")
        val lines = transport.lines(config, body).toList()
        assertEquals("POST", method); assertEquals("Bearer test-key", auth); assertEquals("application/json", type); assertEquals(body, sent)
        assertEquals(listOf("Li", "ma"), lines.map { RemoteRules.piece(it) }.filterIsInstance<com.jake.duolauncher.search.RemotePiece.Text>().map { it.text })
    }

    @Test fun aLongReplyIsReadWholeHoweverSlowlyItIsTaken() = runBlocking {
        // More lines than any small buffer holds, arriving at once, with a reader that dawdles: nothing may be dropped from the end.
        val count = 1200
        val config = serve { x -> x.stream((0 until count).map { """data: {"choices":[{"delta":{"content":"w$it "}}]}""" } + "data: [DONE]") }
        val got = ArrayList<String>()
        transport.lines(config, "{}").collect { line -> if (got.size % 100 == 0) delay(15); got += line }
        assertEquals(count + 1, got.size)
        assertEquals("data: [DONE]", got.last())
        assertTrue(got[count - 1].contains("w${count - 1} "))
    }

    @Test fun aRefusalCarriesItsStatus() = runBlocking {
        for (code in listOf(401, 404, 503)) {
            val config = serve { x -> x.status(code) }
            val failure = runCatching { transport.lines(config, "{}").toList() }.exceptionOrNull()
            assertTrue("$code: $failure", failure is RemoteRefused && failure.code == code)
        }
        assertEquals("it refused the key (401)", RemoteRules.problem(RemoteRefused(401)))
        assertTrue(RemoteRules.problem(RemoteRefused(404)).contains("no model of that name"))
    }

    @Test fun nothingListeningIsAFailureNotAHang() = runBlocking {
        val config = serve { }
        val dead = config.copy(endpoint = config.endpoint)
        server?.close(); server = null
        val failure = withTimeoutOrNull(10_000) { runCatching { transport.lines(dead, "{}").toList() }.exceptionOrNull() }
        assertTrue("$failure", failure is java.io.IOException)
        assertTrue(RemoteRules.problem(failure).contains("could not be reached") || RemoteRules.problem(failure).contains("failed"))
    }

    @Test fun whenTheReaderGoesAwayTheConnectionIsDropped() = runBlocking {
        // A server that sends one line and then holds the connection open, as one busy with another request does.
        val gone = CountDownLatch(1)
        val config = serve { x ->
            x.open()
            val out = x.out
            out.write("data: {\"choices\":[{\"delta\":{\"role\":\"assistant\"}}]}\n".toByteArray()); out.flush()
            // Keeps writing until the other end is gone: the write fails once the client has dropped the connection.
            try { repeat(400) { Thread.sleep(25); out.write(": waiting\n".toByteArray()); out.flush() } } catch (e: java.io.IOException) { gone.countDown() }
        }
        assertTrue(transport.lines(config, "{}").first().startsWith("data:"))
        assertTrue("the server still had a client after the reader left", gone.await(8, TimeUnit.SECONDS))
    }

    @Test fun anAddressThatIsNotHttpsIsNeverContacted() = runBlocking {
        var hit = false
        val config = serve { hit = true }
        // The app's own transport, which no test setting loosens.
        val failure = runCatching { HttpRemoteTransport.shared.lines(config, "{}").toList() }.exceptionOrNull()
        assertTrue(failure is java.io.IOException)
        assertTrue(!hit)
        assertNull(RemoteRules.endpoint(config.endpoint))
        // And nothing that names the key or the address is in what a log would print.
        assertEquals("RemoteConfig(model=a-model)", config.toString())
    }
}
