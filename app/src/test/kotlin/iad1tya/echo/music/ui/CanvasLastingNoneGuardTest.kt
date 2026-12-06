package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row ROWND4A — owner 2026-12-06 («que se quede en caché a menos que algo cambie… para ahorrar datos»): «this album has no
 * animated cover» is kept a day on disk, but ONLY when every provider asked answered; anything else keeps row 523's 20 minutes.
 */
class CanvasLastingNoneGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun file(path: String) = File(root, path).readText()
    private fun main(path: String) = file("app/src/main/kotlin/com/music/echo/$path")

    @Test
    fun `the lasting none lives a day on disk, bounded, and a found cover removes it`() {
        val memo = main("ui/player/CanvasAlbumMemo.kt")
        assertTrue(memo.contains("private const val LASTING_FILE = \"canvas_album_none.json\""))
        assertTrue(memo.contains("private const val LASTING_NONE_TTL_MS = 24L * 60 * 60 * 1000"))
        assertTrue(memo.contains("if (now - savedAt in 0 until LASTING_NONE_TTL_MS) return Answer.None(lasting = true)"))
        assertTrue("the file never grows past the bound", memo.contains("while (lastingNones.size > MAX_ENTRIES) {"))
        assertTrue(memo.contains("if (lastingNones.remove(key) != null) persistNones(context)"))
        // Row 523 untouched: the found cover file and the 20-minute memory answer.
        assertTrue(memo.contains("private const val FILE = \"canvas_album_memo.json\""))
        assertTrue(memo.contains("private const val NONE_TTL_MS = 20L * 60 * 1000"))
        assertTrue(memo.contains("nones[key] = now + noneTtlMs"))
    }

    @Test
    fun `only a lookup every provider answered is kept, and Spotify switched on is never blocked`() {
        val t = main("ui/player/Thumbnail.kt")
        val start = t.indexOf("val failuresBefore = iad1tya.echo.music.canvas.AppleCanvasDiagnostics.failures")
        assertTrue(start in 1 until t.indexOf("var lookupAnswered = false"))
        assertTrue(t.contains("val memo = cheap.memo.takeUnless { it is CanvasAlbumMemo.Answer.None && it.lasting && enableSpotifyCanvas }"))
        assertTrue(t.contains("val lastingNone = validated == null && fetched == null && !enableSpotifyCanvas &&"))
        assertTrue(t.contains("iad1tya.echo.music.canvas.AppleCanvasDiagnostics.failures == failuresBefore && currentCoroutineContext().isActive"))
        assertTrue(t.contains("withContext(Dispatchers.IO) { CanvasAlbumMemo.remember(memoContext, memoKey, null, lasting = true) }"))
        // Still inside row 578/598's «the chain answered» gate.
        val gate = t.indexOf("if (memoKey != null && memo == null && lookupAnswered && !albumRetryTimedOut &&")
        assertTrue(gate in 1 until t.indexOf("val lastingNone = "))
    }

    @Test
    fun `a provider request that got no answer is counted`() {
        val apple = file("applecanvas/src/main/kotlin/com/music/echo/applecanvas/AppleMusicCanvasProvider.kt")
        assertEquals("two error statuses + two exceptions", 4, Regex("""AppleCanvasDiagnostics\.failed\(\)""").findAll(apple).count())
        val tidal = file("canvas/src/main/kotlin/com/music/echo/canvas/TidalCanvasProvider.kt")
        assertEquals("error status + exception", 2, Regex("""AppleCanvasDiagnostics\.failed\(\)""").findAll(tidal).count())
        assertTrue(file("canvas/src/main/kotlin/com/music/echo/canvas/AppleCanvasDiagnostics.kt").contains("failureCount.incrementAndGet()"))
    }
}
