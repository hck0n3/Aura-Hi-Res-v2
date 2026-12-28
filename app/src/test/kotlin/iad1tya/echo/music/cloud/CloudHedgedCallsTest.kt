package iad1tya.echo.music.cloud

import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 2334: a slow open is asked again beside itself. A real loopback server, whose [answers] say how long and what each request gets. */
class CloudHedgedCallsTest {
    private class Answer(val afterMs: Long, val code: Int, val body: String = "")

    private val server = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
    private val asked = AtomicInteger()
    private var answers = emptyList<Answer>()
    private val client = OkHttpClient.Builder().retryOnConnectionFailure(false).build()
    private val got = ArrayBlockingQueue<Any>(4)

    init {
        thread(isDaemon = true) {
            while (true) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    runCatching {
                        val lines = socket.getInputStream().bufferedReader()
                        while (lines.readLine().isNotEmpty()) Unit
                        val answer = answers[asked.getAndIncrement()]
                        Thread.sleep(answer.afterMs)
                        socket.getOutputStream().write(
                            "HTTP/1.1 ${answer.code} X\r\nContent-Length: ${answer.body.length}\r\nConnection: close\r\n\r\n${answer.body}".toByteArray(),
                        )
                    }
                    socket.close()
                }
            }
        }
    }

    @After
    fun close() = server.close()

    private fun open(vararg given: Answer): Call {
        answers = given.toList()
        val call = CloudHedgedCalls(client, slowMs = 300).newCall(Request.Builder().url("http://127.0.0.1:${server.localPort}/").build())
        call.enqueue(object : Callback {
            override fun onResponse(call: Call, response: Response) {
                got.add("${response.code} ${response.body.string()}")
            }

            override fun onFailure(call: Call, e: IOException) {
                got.add(e)
            }
        })
        return call
    }

    private fun next() = got.poll(5, TimeUnit.SECONDS)
    private fun nothingElse() = assertNull("one answer only", got.poll(700, TimeUnit.MILLISECONDS))

    @Test
    fun `a prompt answer is asked once`() {
        open(Answer(0, 200, "one"))
        assertEquals("200 one", next())
        nothingElse()
        assertEquals(1, asked.get())
    }

    @Test
    fun `a slow one is overtaken by the second`() {
        val began = System.nanoTime()
        open(Answer(4_000, 200, "one"), Answer(0, 200, "two"))
        assertEquals("200 two", next())
        assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - began) < 3_000)
        nothingElse()
    }

    @Test
    fun `the first still wins when it comes sooner`() {
        open(Answer(600, 200, "one"), Answer(3_000, 200, "two"))
        assertEquals("200 one", next())
        nothingElse()
    }

    @Test
    fun `a refusal waits for the other, and is given when it is the last`() {
        open(Answer(600, 500), Answer(700, 200, "two"))
        assertEquals("200 two", next())
        nothingElse()
        asked.set(0)
        open(Answer(0, 404))
        assertEquals("404 ", next())
        nothingElse()
        assertEquals("said at once", 1, asked.get())
    }

    @Test
    fun `cancelled, it says so once and asks nothing more`() {
        val call = open(Answer(4_000, 200, "one"), Answer(0, 200, "two"))
        Thread.sleep(100)
        call.cancel()
        assertTrue(call.isCanceled())
        assertTrue(next() is IOException)
        nothingElse()
        assertEquals(1, asked.get())
    }
}
