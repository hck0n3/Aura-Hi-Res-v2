package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.PlaybackRescue.Facts
import iad1tya.echo.music.playback.PlaybackRescue.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-17 («botón de pánico»: «en caso de que el reproductor deje de sonar presione aquí»): what the rescue tells the
 * user after its repairs and its test song, one outcome per situation.
 */
class PlaybackRescueTest {
    @Test
    fun `the test song playing means fixed, whatever else was seen`() {
        assertEquals(Outcome.FIXED, PlaybackRescue.decide(Facts(testPassed = true)))
        assertEquals(
            Outcome.FIXED,
            PlaybackRescue.decide(Facts(testPassed = true, webViewBroken = true, signedIn = true, sessionRefused = true, updateAvailable = true)),
        )
    }

    @Test
    fun `the user's offline switch and a missing internet are named before anything else`() {
        assertEquals(Outcome.OFFLINE_MODE_ON, PlaybackRescue.decide(Facts(offlineModeOn = true, online = false, testPassed = true)))
        assertEquals(Outcome.NO_INTERNET, PlaybackRescue.decide(Facts(online = false, testPassed = true, updateAvailable = true)))
        assertTrue(PlaybackRescue.stopsAtConnection(Facts(offlineModeOn = true)))
        assertTrue(PlaybackRescue.stopsAtConnection(Facts(online = false)))
        assertFalse(PlaybackRescue.stopsAtConnection(Facts()))
    }

    @Test
    fun `a broken WebView asks for the one full restart`() {
        assertEquals(Outcome.WEBVIEW_NEEDS_RESTART, PlaybackRescue.decide(Facts(webViewBroken = true, signedIn = true, sessionRefused = true)))
    }

    @Test
    fun `a refused session is the user's step only when signed in`() {
        assertEquals(Outcome.SESSION_EXPIRED, PlaybackRescue.decide(Facts(signedIn = true, sessionRefused = true, updateAvailable = true)))
        assertEquals(Outcome.WAIT_FOR_FIX, PlaybackRescue.decide(Facts(signedIn = false, sessionRefused = true)))
    }

    @Test
    fun `a newer version is offered, and otherwise the creator's fix is awaited`() {
        assertEquals(Outcome.UPDATE_AVAILABLE, PlaybackRescue.decide(Facts(updateAvailable = true)))
        assertEquals(Outcome.WAIT_FOR_FIX, PlaybackRescue.decide(Facts()))
        assertEquals("every outcome is reachable", Outcome.entries.toSet(), setOf(
            Facts(testPassed = true), Facts(online = false), Facts(offlineModeOn = true), Facts(signedIn = true, sessionRefused = true),
            Facts(webViewBroken = true), Facts(updateAvailable = true), Facts(),
        ).map(PlaybackRescue::decide).toSet())
    }

    @Test
    fun `the proxy is only named when the rescue did not fix it`() {
        assertTrue(PlaybackRescue.showProxyHint(Outcome.WAIT_FOR_FIX, proxyOn = true))
        assertTrue(PlaybackRescue.showProxyHint(Outcome.NO_INTERNET, proxyOn = true))
        assertFalse(PlaybackRescue.showProxyHint(Outcome.FIXED, proxyOn = true))
        assertFalse(PlaybackRescue.showProxyHint(Outcome.OFFLINE_MODE_ON, proxyOn = true))
        assertFalse(PlaybackRescue.showProxyHint(Outcome.WAIT_FOR_FIX, proxyOn = false))
    }

    @Test
    fun `two minutes between runs`() {
        assertEquals(2 * 60_000L, PlaybackRescue.COOLDOWN_MS)
        assertEquals(0L, PlaybackRescue.cooldownLeftMs(null, 5_000L))
        assertEquals(PlaybackRescue.COOLDOWN_MS, PlaybackRescue.cooldownLeftMs(5_000L, 5_000L))
        assertEquals(1L, PlaybackRescue.cooldownLeftMs(5_000L, 5_000L + PlaybackRescue.COOLDOWN_MS - 1))
        assertEquals(0L, PlaybackRescue.cooldownLeftMs(5_000L, 5_000L + PlaybackRescue.COOLDOWN_MS))
        assertEquals("a clock that went back never locks the button", 0L, PlaybackRescue.cooldownLeftMs(5_000L, 1_000L))
    }

    @Test
    fun `the test asks for the last song that failed, else the loaded one, else the fallback`() {
        assertEquals("M0JFu58_G4I", PlaybackRescue.testSongId("M0JFu58_G4I", "npskyndTMVc", "fallback"))
        assertEquals("npskyndTMVc", PlaybackRescue.testSongId(null, "npskyndTMVc", "fallback"))
        assertEquals("a local file has no online link to test", "npskyndTMVc", PlaybackRescue.testSongId("LA:content://media/1", "npskyndTMVc", "fallback"))
        assertEquals("fallback", PlaybackRescue.testSongId(null, null, "fallback"))
        assertEquals("fallback", PlaybackRescue.testSongId("cloud:onedrive:abc", "", "fallback"))
    }

    @Test
    fun `the steps run in the order the screen lists them`() {
        assertEquals(
            listOf("CONNECTION", "LIVE_FIX", "DECODER", "SESSION", "LINKS", "TEST_SONG", "RELOAD", "UPDATE"),
            PlaybackRescue.Step.entries.map { it.name },
        )
    }
}
