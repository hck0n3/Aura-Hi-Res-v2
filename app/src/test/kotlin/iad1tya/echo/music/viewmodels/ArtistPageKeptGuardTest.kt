package iad1tya.echo.music.viewmodels

import iad1tya.echo.music.utils.ArtistPageCache
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row ROWND3B (owner 2026-12-06): «que se quede en caché a menos que algo cambie». The artist page kept on the phone stands without
 * asking YouTube again while younger than a day ([ArtistCompletedData.CHECK_EVERY_MS], the same check as the page's other kept parts),
 * or always on mobile data with Data Saver on; «Reintentar» and a hide setting changed on the page still ask YouTube.
 */
class ArtistPageKeptGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `a day old page is asked again, unless on mobile data with Data Saver on`() {
        val day = ArtistCompletedData.CHECK_EVERY_MS
        val now = 10 * day
        assertTrue(ArtistPageCache.keptIsEnough(now - day + 1, now, day, saverOnMobile = false))
        assertFalse(ArtistPageCache.keptIsEnough(now - day, now, day, saverOnMobile = false))
        assertFalse("a clock gone back is not fresh", ArtistPageCache.keptIsEnough(now + 1, now, day, saverOnMobile = false))
        assertTrue(ArtistPageCache.keptIsEnough(now - 5 * day, now, day, saverOnMobile = true))
    }

    @Test
    fun `the view model skips only the live page fetch and keeps the save time of a kept page`() {
        val vm = main("viewmodels/ArtistViewModel.kt")
        assertTrue(vm.contains("fetchArtistsFromYTM(hideExplicit, hideVideoSongs, hideYoutubeShorts, forceLive = enteredOnce)"))
        val retry = vm.substringAfter("    fun fetchArtistsFromYTM() {").substringBefore("    fun fetchArtistsFromYTM(")
        assertTrue("«Reintentar» always asks YouTube", retry.contains("forceLive = true,"))
        val fetch = vm.substringAfter("forceLive: Boolean = false,").substringBefore("private fun isNativeOrOfficialVideosSection(")
        assertTrue(fetch.contains("val keptAt = if (forceLive || artistPage == null) null else ArtistPageCache.savedAt(context, artistId)"))
        assertTrue(fetch.contains("ArtistPageCache.keptIsEnough(at, System.currentTimeMillis(), ArtistCompletedData.CHECK_EVERY_MS, saverOnMobile)"))
        assertTrue(fetch.contains("iad1tya.echo.music.playback.NetworkStreamQuality.Network.MOBILE"))
        assertTrue(fetch.contains("(kept?.let { Result.success(it) } ?: YouTube.artist(effectiveArtistId))"))
        assertTrue(fetch.contains("if (kept == null) launch { ArtistPageCache.save(context, artistId, filteredPage) }"))
        assertTrue(fetch.contains("ArtistPageCache.save(context, artistId, updated, savedAtMs = keptAt.takeIf { kept != null })"))
        val cache = main("utils/ArtistPageCache.kt")
        assertTrue(cache.contains("savedAtMs?.let { file.setLastModified(it) }"))
        assertTrue(cache.contains("suspend fun savedAt(context: Context, artistId: String): Long? = withContext(Dispatchers.IO)"))
    }
}
