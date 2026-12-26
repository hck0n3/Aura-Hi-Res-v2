package iad1tya.echo.music.ui

import iad1tya.echo.music.ui.newui.AuraShareApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-25: «Compartir Aura» shares Aura for Android, Windows, Mac and Linux with one link, the same as Aura for PC. */
class AuraShareAppTest {
    @Test
    fun `one link for every system, or the page with one of them picked`() {
        assertEquals("https://hck0n3.github.io/aura-pc-v2/", AuraShareApp.link(null))
        // The ids are the cards of site/index.html in aura-pc-v2.
        assertEquals(
            listOf("#android", "#tv", "#windows", "#mac", "#linux"),
            AuraShareApp.System.entries.map { AuraShareApp.link(it).removePrefix(AuraShareApp.PAGE) },
        )
    }

    @Test
    fun `a friend with a TV or an older phone is told the link is for them`() {
        assertTrue("Android TV y dispositivos anteriores" in AuraShareApp.message(AuraShareApp.System.Tv))
    }

    @Test
    fun `the message ends in the link and never names a version`() {
        for (only in listOf(null) + AuraShareApp.System.entries) {
            val message = AuraShareApp.message(only)
            assertTrue(message.endsWith("\n" + AuraShareApp.link(only)))
            assertFalse(Regex("""\d+\.\d+""").containsMatchIn(message))
        }
    }
}
