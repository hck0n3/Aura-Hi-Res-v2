package iad1tya.echo.music.utils

import com.music.innertube.accountOrGuest
import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.ResponseException
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.serialization.JsonConvertException
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Aura row 2300: a search is answered also when YouTube no longer takes the account's session. */
class SearchWithoutSessionTest {
    /** Answers [asAccount] to a request with the account and [asGuest] to one without; returns what [block] gave and who asked. */
    private fun <T> asked(asAccount: Int, asGuest: Int, block: suspend (suspend (Boolean) -> String) -> T): Pair<Result<T>, List<Boolean>> {
        val logins = mutableListOf<Boolean>()
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { exchange ->
            val login = exchange.requestURI.path == "/account"
            val body = (if (login) "account" else "guest").toByteArray()
            exchange.sendResponseHeaders(if (login) asAccount else asGuest, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        val client = HttpClient(OkHttp) { expectSuccess = true }
        try {
            val result = runCatching {
                runBlocking {
                    block { login ->
                        logins += login
                        client.get("http://127.0.0.1:${server.address.port}/${if (login) "account" else "guest"}").bodyAsText()
                    }
                }
            }
            return result to logins
        } finally {
            client.close()
            server.stop(0)
        }
    }

    @Test
    fun `a refused session is answered without the account`() {
        for (status in listOf(400, 401, 403, 500)) {
            val (answer, logins) = asked(status, 200) { accountOrGuest(withAccount = true, it) }
            assertEquals("guest", answer.getOrThrow())
            assertEquals(listOf(true, false), logins)
        }
    }

    @Test
    fun `a session that works is asked once, and no account is never named`() {
        val (withAccount, once) = asked(200, 200) { accountOrGuest(withAccount = true, it) }
        assertEquals("account", withAccount.getOrThrow())
        assertEquals(listOf(true), once)
        val (guest, never) = asked(401, 200) { accountOrGuest(withAccount = false, it) }
        assertEquals("guest", guest.getOrThrow())
        assertEquals(listOf(false), never)
    }

    @Test
    fun `an answer to the account that cannot be read is asked for as a guest`() {
        for (unread in listOf(JsonConvertException("another shape"), SerializationException("not JSON"))) {
            val logins = mutableListOf<Boolean>()
            val answer = runBlocking {
                accountOrGuest(withAccount = true) { login ->
                    logins += login
                    if (login) throw unread else "guest"
                }
            }
            assertEquals("guest", answer)
            assertEquals(listOf(true, false), logins)
        }
        // A fault of the app's own is not hidden behind a second request.
        val own = runCatching { runBlocking { accountOrGuest<String>(withAccount = true) { error("bug") } } }
        assertTrue(own.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun `refused both ways, or offline, is an error`() {
        val (refused, logins) = asked(401, 403) { accountOrGuest(withAccount = true, it) }
        assertTrue(refused.exceptionOrNull() is ResponseException)
        assertEquals(listOf(true, false), logins)
        var tries = 0
        val offline = runCatching {
            runBlocking { accountOrGuest<String>(withAccount = true) { tries++; throw IOException("offline") } }
        }
        assertTrue(offline.exceptionOrNull() is IOException)
        assertEquals(1, tries)
    }

    @Test
    fun `every search goes through it, and names the account only with its cookie`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        val source = File(root, "innertube/src/main/kotlin/com/music/innertube/InnerTube.kt").readText()
        val search = source.substringAfter("suspend fun search(").substringBefore("suspend fun player(")
        assertTrue(search.contains("val login = !noLogin && cookie != null"))
        assertTrue(search.contains("ytClient(client, setLogin = login)"))
        assertTrue(search.contains("if (login) dataSyncId else null"))
        val youTube = File(root, "innertube/src/main/kotlin/com/music/innertube/YouTube.kt").readText()
        assertTrue(youTube.contains("accountOrGuest(withAccount = !anonymous && cookie != null) { login ->"))
        // The only way in, reading included (row 2306): an answer that cannot be read is asked for again as a guest.
        assertEquals(1, Regex("innerTube\\.search\\(").findAll(youTube).count())
        assertTrue(youTube.contains("innerTube.search(WEB_REMIX, query, params, continuation, noLogin = !login).body<SearchResponse>()"))
        assertTrue(youTube.contains("if (continuation == null && it.contents == null) throw SerializationException("))
    }
}
