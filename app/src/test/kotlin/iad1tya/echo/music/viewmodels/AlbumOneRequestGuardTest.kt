package iad1tya.echo.music.viewmodels

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1719 (owner 2026-12-20: «Cuando entro algún álbum siento que está tardando demasiado, verifica»; chose «Una sola petición»,
 * «Límite con red mala» and «Medir en el registro»). A new album waited for two YouTube requests in a row before any song showed.
 */
class AlbumOneRequestGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    private fun read(path: String) = File(root, path).also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `a new album takes its songs from the first answer and asks for the list only when that is not the album`() {
        val album = read("innertube/src/main/kotlin/com/music/innertube/YouTube.kt")
            .substringAfter("suspend fun album(").substringBefore("suspend fun albumSongs(")
        assertTrue(
            album.contains(
                "AlbumPage.firstAnswerSongs(response, albumItem) ?: run {\n                        onHeader?.invoke(albumItem)\n                        albumSongs(playlistId, albumItem).getOrThrow()\n                    }",
            ),
        )
        val page = read("innertube/src/main/kotlin/com/music/innertube/pages/AlbumPage.kt")
        assertTrue(page.contains("declared != null && rows > 0 && parsed == rows && withoutVideoType == 0 && !more && parsed >= declared"))
        assertTrue(page.contains("getDeclaredSongCount(getHeader(response)), more, guestsLost)"))
        // Review 2: a row that would take the album's artists although its title names a guest keeps the second request.
        assertTrue(page.contains("&& parsed >= declared && guestsLost == 0"))
        assertTrue(page.contains("val more = contents.getContinuation() != null || !shelf.continuations.isNullOrEmpty()"))
        // Its rows without a picture take the album's, not the video still.
        assertTrue(page.contains("val songs = rows.mapNotNull { getSong(it, album, albumArtFirst = true) }"))
        assertTrue(page.contains("?: renderer.thumbnailUrlOrFallback ?: album?.thumbnail ?: return null,"))
    }

    @Test
    fun `each album attempt has a total limit and every load leaves one timing line`() {
        val vm = read("app/src/main/kotlin/com/music/echo/viewmodels/AlbumViewModel.kt")
        assertTrue(vm.contains("private const val ALBUM_ATTEMPT_TIMEOUT_MS = 20_000L"))
        assertTrue(vm.contains("kotlinx.coroutines.withTimeoutOrNull(ALBUM_ATTEMPT_TIMEOUT_MS) {\n                    withContext(Dispatchers.IO) {"))
        assertTrue(vm.contains("} ?: Result.failure(java.util.concurrent.TimeoutException(\"album attempt timed out\"))"))
        // The loop and its retry are those of before (three attempts, a cancelled load stops).
        assertTrue(vm.contains("while (!loaded && attempt < 3 && isActive) {"))
        assertTrue(vm.contains("if (attempt < 3) kotlinx.coroutines.delay(700L * attempt)"))
        // Ids and numbers only (AGENTS.md rule 4).
        assertTrue(vm.contains("\"ALBUM_LOAD id=%s cached=%b header=%d songs=%d requests=%d look=%b attempts=%d ok=%b\","))
        val line = vm.substringAfter("\"ALBUM_LOAD id=").substringBefore("\n            )")
        assertFalse(line.contains("title"))
        assertFalse(line.contains("artist"))
    }
}
