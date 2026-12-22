package iad1tya.echo.music.lyrics

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Google refuses (400) an address over ~16,000 characters: a long Korean, Japanese or Russian lyric travels in the body. */
class GoogleKeylessLongLyricTest {
    private val requests = mutableListOf<Request>()
    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        requests += chain.request()
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body("""[["uno\ndos","ko"]]""".toResponseBody("application/json".toMediaType())).build()
    }.build()

    @Test
    fun `a short lyric keeps the usual request`() {
        val answer = GoogleKeylessTranslate.batch("오늘 밤\n너를 기다려", "es", client)
        assertEquals(listOf("uno", "dos"), answer?.segments)
        assertEquals("GET", requests.single().method)
        assertEquals("오늘 밤\n너를 기다려", requests.single().url.queryParameter("q"))
    }

    @Test
    fun `a long lyric in another alphabet goes in the body, whole and at the first try`() {
        val lyric = List(300) { "오늘 밤 너를 기다려" }.joinToString("\n")
        val answer = GoogleKeylessTranslate.batch(lyric, "es", client)
        assertEquals("ko", answer?.detectedLanguage)
        val request = requests.single()
        assertEquals("POST", request.method)
        assertNull(request.url.queryParameter("q"))
        assertEquals("es", request.url.queryParameter("tl"))
        assertTrue(request.url.toString().length < 200)
        val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
        assertEquals(lyric, java.net.URLDecoder.decode(body.removePrefix("q="), "UTF-8"))
    }
}
