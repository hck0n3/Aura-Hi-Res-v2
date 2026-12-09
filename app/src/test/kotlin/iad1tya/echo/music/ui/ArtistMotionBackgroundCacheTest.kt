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
    fun `a short verdict is kept only its own time`() = runBlocking {
        val key = "test|short"
        val t0 = 1_000_000L
        assertNull(AppleMusicArtistBackgroundProvider.remembered(key, t0) { Verdict(null, 3L * 60 * 1000) })
        assertNull(AppleMusicArtistBackgroundProvider.remembered(key, t0 + 2L * 60 * 1000) { fail("asked again within 3 min"); null })
        assertEquals(url, AppleMusicArtistBackgroundProvider.remembered(key, t0 + 4L * 60 * 1000) { Verdict(url) })
    }

    @Test
    fun `the cache never holds more than 500 artists and drops the expired ones first`() = runBlocking {
        // Entries that expire at t = 1 ms: no other test's entry is ever evicted because of these.
        repeat(600) { i -> AppleMusicArtistBackgroundProvider.remembered("test|cap|$i", now = 0L) { Verdict(url, 1L) } }
        assertTrue(AppleMusicArtistBackgroundProvider.rememberedCount <= 500)
        AppleMusicArtistBackgroundProvider.remembered("test|cap|after", now = 10L) { Verdict(url, 1L) }
        AppleMusicArtistBackgroundProvider.remembered("test|cap|after2", now = 10L) { Verdict(url, 1L) }
        assertTrue(AppleMusicArtistBackgroundProvider.rememberedCount < 500)
    }

    @Test
    fun `a full cache never evicts the entry it has just saved, even a short one`() = runBlocking {
        repeat(500) { i -> AppleMusicArtistBackgroundProvider.remembered("test|old|$i", now = 100L) { Verdict(url) } }
        assertNull(AppleMusicArtistBackgroundProvider.remembered("test|fresh", now = 200L) { Verdict(null, 3L * 60 * 1000) })
        assertTrue(AppleMusicArtistBackgroundProvider.rememberedCount <= 500)
        assertNull(AppleMusicArtistBackgroundProvider.remembered("test|fresh", now = 300L) { fail("the fresh entry was evicted"); null })
    }

    @Test
    fun `the provider keeps a lookup without answer for a few minutes and a rejected search for an hour`() {
        val root = generateSequence(java.io.File("").absoluteFile) { it.parentFile }
            .first { java.io.File(it, "settings.gradle.kts").isFile }
        val s = java.io.File(root, "canvas/src/main/kotlin/com/music/echo/canvas/AppleMusicArtistBackgroundProvider.kt").readText()
        assertTrue(s.contains("verdict ?: Verdict(null, NO_ANSWER_TTL_MS)"))
        // The token is fetched ONCE, before the 10 s cap: a slow cold extraction must be able to finish.
        // Row 1054 (review) adds a second lookup, the verified one for Inicio's featured artist: the same rule holds for each —
        // its token exactly once, before its own cap — and only these two lookups ask for one.
        assertEquals(2, Regex(Regex.escape("AppleMusicTokenProvider.getToken()")).findAll(s).count())
        for (lookup in listOf("suspend fun getByArtistName(", "suspend fun getVerifiedByArtist(")) {
            val body = s.substringAfter(lookup).substringBefore("\n    }\n")
            val token = body.indexOf("AppleMusicTokenProvider.getToken()")
            assertTrue(lookup, token > 0 && body.indexOf("AppleMusicTokenProvider.getToken()", token + 1) < 0)
            assertTrue(lookup, token < body.indexOf("withTimeoutOrNull(LOOKUP_TIMEOUT_MS)"))
        }
        assertTrue(s.contains("searchAndFetchArtistMotion(artistName, storefront, token).also { finished = true }"))
        assertTrue(s.contains("if (!finished) AppleCanvasDiagnostics.log(\"APPLE_ARTIST timeout\")"))
        assertTrue(s.contains("return@runCatching Verdict(null, SEARCH_REJECTED_TTL_MS)"))
        // The exact-name artists answering «none» is Apple's answer, even when a looser candidate did not answer — but only
        // when EVERY exact-name candidate answered (two homonyms: one failing is no answer).
        assertTrue(s.contains("if (fetched == null) exactAllAnswered = false"))
        assertTrue(s.contains("if (answered || (exactSeen && exactAllAnswered)) Verdict(null) else null"))
        // The player's fallback lets a skipped song's cancellation through instead of carrying on with a cancelled lookup.
        val t = java.io.File(root, "app/src/main/kotlin/com/music/echo/ui/player/Thumbnail.kt").readText()
        val call = t.indexOf("AppleMusicArtistBackgroundProvider.getByArtistName(a, storefront)")
        assertTrue(call > 0)
        assertTrue(t.indexOf("}.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()", call) in call until call + 200)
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
