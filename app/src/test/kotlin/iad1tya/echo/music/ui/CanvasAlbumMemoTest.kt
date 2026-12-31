package iad1tya.echo.music.ui

import iad1tya.echo.music.canvas.CanvasArtwork
import iad1tya.echo.music.ui.player.CanvasAlbumMemo
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 523 — owner 2026-10-29: the animated (or still) cover of an album is looked up ONCE and shared by every song of
 * it; animated covers are reused later; the album page's cover moves without pressing play.
 */
class CanvasAlbumMemoTest {
    @Test
    fun `two songs of the same album share one key, whatever the casing or the punctuation`() {
        val a = CanvasAlbumMemo.key("Marcos Witt", "Sigues Siendo Dios", "Poderoso")
        val b = CanvasAlbumMemo.key("marcos  witt!", "SIGUES siendo dios", "Dios De Pactos")
        assertNotNull(a)
        assertEquals(a, b)
        // no album: the song is the key, so a single is still looked up once
        assertEquals(CanvasAlbumMemo.key("Marcos Witt", null, "Poderoso"), CanvasAlbumMemo.key("marcos witt", "", "PODEROSO"))
        assertNull(CanvasAlbumMemo.key("", "Album", "Song"))
        assertNull(CanvasAlbumMemo.key("Artist", null, ""))
    }

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `the player asks the album memo before the providers and remembers only an answered lookup`() {
        val t = main("ui/player/Thumbnail.kt")
        val memo = t.indexOf("CanvasAlbumMemo.lookup(memoContext, it)")
        val chain = t.indexOf("var lookupAnswered = false")
        assertTrue(memo in 1 until chain)
        assertTrue("el reloj de espera no cuenta como respuesta", t.contains("memoKey != null && memo == null && lookupAnswered"))
        assertTrue(t.contains("(spotifyCanvas ?: linkedSetOf("))
        // Row 598's album retry: a retry cut by its own 14 s clock is no answer either.
        assertTrue(t.contains(").also { retryAnswered = true }"))
        assertTrue(t.contains("albumRetryTimedOut = viaAlbum == null && (!retryAnswered || retryStepTimedOut)"))
        assertTrue(t.contains("onTimeout = { retryStepTimedOut = true },"))
        assertTrue(t.contains("memoKey != null && memo == null && lookupAnswered && !albumRetryTimedOut &&"))
        // …and is kept only a few minutes, so the album's other songs do not repeat the 8 s + 14 s chain each time.
        assertTrue(t.contains("} else if (memoKey != null && memo == null && albumRetryTimedOut) {"))
        assertTrue(t.contains("CanvasAlbumMemo.remember(memoContext, memoKey, null, noneTtlMs = CanvasAlbumMemo.TIMED_OUT_TTL_MS)"))
        assertTrue(main("ui/player/CanvasAlbumMemo.kt").contains("nones[key] = now + noneTtlMs"))
        // resolveAlbumCanvas says when one of its own 8 s caps cut a step (it returns null either way).
        val resolve = main("ui/screens/CanvasAlbum.kt")
        assertTrue(resolve.contains("}.also { appleDone = true } }\n    if (!appleDone) onTimeout()"))
        assertTrue(resolve.contains("}.also { tidalDone = true } }\n        if (!tidalDone) onTimeout()"))
    }

    @Test
    fun `the album page's cover moves without pressing play, the player's still follows the music`() {
        val album = main("ui/newui/AuraAlbumScreen.kt")
        assertEquals(2, Regex("isPlaying = true,").findAll(album.substring(album.indexOf("CanvasArtworkPlayer("))).count().coerceAtMost(2))
        val thumb = main("ui/player/Thumbnail.kt")
        assertTrue(thumb.substring(thumb.indexOf("canvasArtwork?.takeIf(canvasOverCover)?.let { artwork ->")).contains("isPlaying = isPlaying"))
    }

    @Test
    fun `guests do not change the album key - the page and the player agree (row 562)`() {
        val page = CanvasAlbumMemo.key("Marcos Witt", "Sigues Siendo Dios", null)
        assertEquals(page, CanvasAlbumMemo.key("Marcos Witt, Jesús Adrián Romero", "Sigues Siendo Dios", "Poderoso"))
        assertEquals(page, CanvasAlbumMemo.key("Marcos Witt & Alguien", "Sigues Siendo Dios", "Otra"))
        assertEquals(page, CanvasAlbumMemo.key("Marcos Witt feat. Alguien", "Sigues Siendo Dios", "Otra"))
        assertEquals("Marcos Witt", CanvasAlbumMemo.firstArtist("Marcos Witt ft. X"))
        assertEquals("Marcos Witt", CanvasAlbumMemo.firstArtist("Marcos Witt"))
        // A different artist is still a different key.
        assertNotEquals(page, CanvasAlbumMemo.key("Otro Artista", "Sigues Siendo Dios", "Poderoso"))
    }
}
