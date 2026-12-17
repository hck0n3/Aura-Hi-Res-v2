package iad1tya.echo.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException

class StreamLoadErrorPolicyTest {
    private class HttpStatus(val code: Int, cause: Throwable? = null) : IOException("HTTP $code", cause)

    private val codeOf: (Throwable) -> Int? = { (it as? HttpStatus)?.code }

    @Test
    fun forbiddenAndGoneAreDeadUrls() {
        assertEquals(403, StreamLoadErrorPolicy.deadResponseCodeIn(HttpStatus(403), codeOf))
        assertEquals(410, StreamLoadErrorPolicy.deadResponseCodeIn(HttpStatus(410), codeOf))
    }

    @Test
    fun deadStatusIsFoundInsideWrappers() {
        val wrapped = IllegalStateException("source error", IOException("loader", HttpStatus(403)))
        assertEquals(403, StreamLoadErrorPolicy.deadResponseCodeIn(wrapped, codeOf))
    }

    @Test
    fun otherErrorsKeepDefaultRetries() {
        assertNull(StreamLoadErrorPolicy.deadResponseCodeIn(HttpStatus(416), codeOf))
        assertNull(StreamLoadErrorPolicy.deadResponseCodeIn(HttpStatus(503), codeOf))
        assertNull(StreamLoadErrorPolicy.deadResponseCodeIn(IOException("timeout"), codeOf))
    }

    @Test
    fun aDeadLinkIsRefreshedPerClientAndOnlyWhenItWasForgotten() {
        // Row 1612: a refreshed link refused again (ANDROID_VR, then IOS) is refreshed again, up to 3 times per load.
        val forgotten = mutableListOf<String>()
        val drop: (String) -> Boolean = { forgotten += it; true }
        assertEquals(true, StreamLoadErrorPolicy.refreshesDeadUrl(1, "abc", drop))
        assertEquals(true, StreamLoadErrorPolicy.refreshesDeadUrl(2, "abc", drop))
        assertEquals(true, StreamLoadErrorPolicy.refreshesDeadUrl(3, "abc", drop))
        assertEquals(listOf("abc", "abc", "abc"), forgotten)
        assertEquals(false, StreamLoadErrorPolicy.refreshesDeadUrl(4, "abc", drop))
        assertEquals(false, StreamLoadErrorPolicy.refreshesDeadUrl(1, null, drop))
        assertEquals(false, StreamLoadErrorPolicy.refreshesDeadUrl(1, "abc") { false })
        assertEquals(listOf("abc", "abc", "abc"), forgotten)
    }
}
