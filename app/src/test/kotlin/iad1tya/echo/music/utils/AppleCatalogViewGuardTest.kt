package iad1tya.echo.music.utils

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Registry row 1782 (owner 2026-12-21: «busca información de otro proveedor que esté igual de completo que Apple Music para
 * completar»): the wiring that reads a shelf past Apple's «See All» 20 whole from Apple's catalog — the behaviour itself is pinned by
 * AppleMusicArtistPageTest.
 */
class AppleCatalogViewGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    @Test
    fun `the app's discography asks Apple's catalog before the iTunes lookup`() {
        val page = File(root, "app/src/main/kotlin/com/music/echo/utils/AppleMusicArtistPage.kt").readText()
        assertTrue(page.contains("{ path -> iad1tya.echo.music.canvas.AppleMusicCatalog.get(path) }"))
        assertTrue(page.contains("/v1/catalog/\${sections.store}/artists/\$artistId/view/\${shelf.view}"))
        assertTrue("a short answer is no whole shelf", page.contains("if (whole.size <= shown.size) continue"))
        assertTrue("a cut view still takes the lookup", page.contains("if (ended) overflowing.remove(shelf)"))
        val catalog = File(root, "canvas/src/main/kotlin/com/music/echo/canvas/AppleMusicCatalog.kt").readText()
        assertTrue("a rejected token is dropped", catalog.contains("AppleMusicTokenProvider.invalidate()"))
    }
}
