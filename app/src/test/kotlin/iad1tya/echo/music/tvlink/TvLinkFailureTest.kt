package iad1tya.echo.music.tvlink

import iad1tya.echo.music.tvlink.TvLinkRelay.Failure
import iad1tya.echo.music.tvlink.TvLinkRelay.Receiver.State
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 2308: when the relay itself fails, neither screen blames the user's connection. */
class TvLinkFailureTest {
    @Test
    fun `a relay that answers with its own error is not a connection problem`() {
        for (status in listOf(429, 500, 502, 503, 530)) assertEquals("$status", Failure.SERVER, TvLinkRelay.failureOf(status))
        assertEquals(Failure.NO_LINK, TvLinkRelay.failureOf(404))
        assertEquals(Failure.ALREADY_USED, TvLinkRelay.failureOf(409))
        assertEquals(Failure.TOO_BIG, TvLinkRelay.failureOf(413))
        assertEquals("a proxy or a captive portal", Failure.NETWORK, TvLinkRelay.failureOf(403))
    }

    @Test
    fun `the TV tells a failing relay from a lost connection`() {
        assertEquals("opened and cut before confirming the code", State.ServerDown, TvLinkRelay.endedState(State.Connecting, opened = true, status = null))
        assertEquals("refused with a 500", State.ServerDown, TvLinkRelay.endedState(State.Connecting, opened = false, status = 500))
        assertEquals("no network", State.Disconnected, TvLinkRelay.endedState(State.Connecting, opened = false, status = null))
        assertEquals("it worked, then dropped", State.Disconnected, TvLinkRelay.endedState(State.Waiting(1L), opened = true, status = null))
        for (last in listOf(State.Expired, State.AlreadyUsed, State.Invalid)) assertEquals(last, TvLinkRelay.endedState(last, opened = true, status = null))
    }

    @Test
    fun `both screens show the server message and it does not ask to check the connection`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        val screen = File(root, "app/src/main/kotlin/com/music/echo/ui/screens/settings/TvLinkScreens.kt").readText()
        assertTrue(screen.contains("TvLinkRelay.Failure.SERVER -> R.string.tvlink_err_server"))
        assertTrue(screen.contains("TvLinkRelay.Receiver.State.ServerDown -> stringResource(R.string.tvlink_server_down)"))
        val spanish = File(root, "app/src/main/res/values-es/strings.xml").readLines()
        for (name in listOf("tvlink_err_server", "tvlink_server_down")) {
            val text = spanish.single { "name=\"$name\"" in it }
            assertTrue(text, "No es tu conexión" in text && "Revisa" !in text)
        }
    }

    @Test
    fun `row 2311 - the phone looks on the Wi-Fi only when the relay did not answer for the code`() {
        for (why in listOf(Failure.SERVER, Failure.NETWORK, Failure.NO_LINK)) assertTrue("$why", TvLinkRelay.nearbyWaitMs(why) != null)
        for (why in listOf(Failure.WRONG_CODE, Failure.ALREADY_USED, Failure.TOO_BIG)) assertEquals("$why", null, TvLinkRelay.nearbyWaitMs(why))
    }
}
