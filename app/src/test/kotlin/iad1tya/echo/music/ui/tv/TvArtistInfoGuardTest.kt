package iad1tya.echo.music.ui.tv

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-03: «la información del artista quiero que la muestre tal cual la muestra Spotify». «Información» of the TV
 * player opens the artist panel (photo, name, counts, bio, follow, «Ir al artista»); the song's format sheet it opened before
 * stays one button away («Detalles de la canción»).
 */
class TvArtistInfoGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the counts line shows what YouTube Music gives`() {
        assertEquals("2,5 k suscriptores · 1,7 k oyentes", tvArtistCounts("2,5 k suscriptores", "1,7 k oyentes"))
        assertEquals("1,7 k oyentes", tvArtistCounts(" ", "1,7 k oyentes"))
        assertNull(tvArtistCounts(null, ""))
    }

    @Test
    fun `Información opens the artist panel and keeps the song's details`() {
        val player = main("ui/tv/TvNowPlaying.kt")
        assertTrue(player.contains("onClick = { ActionLog.tap(ActionId.TV_PLR_INFO); infoOpen = true },"))
        assertTrue(player.contains("onSongDetails = { bottomSheetPageState.show { ShowMediaInfo(meta.id) } },"))
        val info = main("ui/tv/TvArtistInfo.kt")
        // The artist page's own rules: the bio, the follow tap, the description switch.
        assertTrue(info.contains("artistAbout(page, webBio)"))
        assertTrue(info.contains("database.toggleArtistFollow("))
        assertTrue(info.contains("shownFollowed = shown,"))
        assertTrue(info.contains("rememberPreference(ShowArtistDescriptionKey, defaultValue = true)"))
        // Row 1043 review: the artist page's whole chain (with its evidence), not Wikipedia alone; its answer of this run first.
        assertTrue(info.contains("ArtistBioFallback.resolve("))
        assertTrue(info.contains("evidence = ArtistBioFallback.evidenceOf(artistPage),"))
        assertTrue(info.contains("ArtistViewModel.fallbackBioCache[artistId] ?: TvArtistInfoCache.bios[artistId]"))
        assertFalse(info.contains("ArtistBioFallback.fetch("))
        assertTrue(info.contains(".tvModalFocusGroup(initialFocus = firstFocus)"))
        assertTrue(info.contains("BackHandler(onBack = onClose)"))
        for (tap in listOf("TV_INFO_FOLLOW", "TV_INFO_GO_ARTIST", "TV_INFO_DETAILS", "TV_INFO_BIO")) {
            assertTrue(tap, info.contains("ActionLog.tap(ActionId.$tap)"))
        }
    }
}
