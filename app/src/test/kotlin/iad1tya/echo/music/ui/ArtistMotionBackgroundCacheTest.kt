package iad1tya.echo.music.ui

import iad1tya.echo.music.canvas.AppleMusicArtistBackgroundProvider
import iad1tya.echo.music.canvas.AppleMusicArtistBackgroundProvider.Verdict
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Owner 2026-12-03: «las portadas animadas de los artistas … no se animaban». The artist's motion background was cached for 24 h
 * even when Apple's answer never arrived: a lookup cancelled by leaving the page or skipping the song, or one that failed, left
 * that artist without a moving background until the process died.
 */
class ArtistMotionBackgroundCacheTest {
    private val url = "https://mvod.itunes.apple.com/itunes-assets/HLSMusic211/v4/12/77/24/12772417-9ec9-5dbe-ee9c-f6551dbb3686/P846534546_default.m3u8"

    @Test
    fun `a cancelled lookup is not remembered as no background`() = runBlocking {
        val key = "test|cancelled"
        try {
            AppleMusicArtistBackgroundProvider.remembered(key) { throw CancellationException("page left") }
            fail("the cancellation must reach the caller")
        } catch (e: CancellationException) {
            assertEquals("page left", e.message)
        }
        assertEquals(url, AppleMusicArtistBackgroundProvider.remembered(key) { Verdict(url) })
    }

    @Test
    fun `a lookup that got no answer from Apple is asked again`() = runBlocking {
        val key = "test|unanswered"
        assertNull(AppleMusicArtistBackgroundProvider.remembered(key) { null })
        assertEquals(url, AppleMusicArtistBackgroundProvider.remembered(key) { Verdict(url) })
    }

    @Test
    fun `Apple's answer is kept, found or not`() = runBlocking {
        assertNull(AppleMusicArtistBackgroundProvider.remembered("test|none") { Verdict(null) })
        assertNull(AppleMusicArtistBackgroundProvider.remembered("test|none") { fail("asked twice"); null })
        assertEquals(url, AppleMusicArtistBackgroundProvider.remembered("test|found") { Verdict(url) })
        assertEquals(url, AppleMusicArtistBackgroundProvider.remembered("test|found") { fail("asked twice"); null })
    }

    @Test
    fun `today's Apple artist motion artwork is read`() {
        // Apple Music's artist page of 2026-12-03 (Billie Eilish), its `videoArtwork.dictionary`, preview frame trimmed.
        val fixture = """{"motionArtistSquare1x1":{"previewFrame":{"bgColor":"0c1e2e","hasP3":false,"height":3840,"width":3840},"video":"$url"}}"""
        val parsed = AppleMusicArtistBackgroundProvider.extractEditorialVideoUrl(Json.parseToJsonElement(fixture).jsonObject)
        assertEquals(url, parsed)
        assertTrue(parsed!!.endsWith(".m3u8"))
    }
}
