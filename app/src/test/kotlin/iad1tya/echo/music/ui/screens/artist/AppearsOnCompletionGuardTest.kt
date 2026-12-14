package iad1tya.echo.music.ui.screens.artist

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1239 (owner, beta 19: «La sección de cada artista "Aparece en" no la estás llenando como se debe… las comparo con el contenido de
 * Apple Music y las de Spotify y nada que ver. Quiero que las autocompletes de verdad sin poner repetidas»). Source pins of the wiring
 * the pure tests (ArtistExtraSourcesTest, SpotifyArtistInfoTest) cannot see.
 */
class AppearsOnCompletionGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun read(path: String): String {
        val file = File(root, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path moved: update this test", file.isFile)
        return file.readText()
    }

    @Test
    fun `Spotify's Aparece en is read page by page, not only the overview's first records`() {
        val info = read("spotify/SpotifyArtistInfo.kt")
        assertTrue(info.contains("val appearsOn = allAppearsOn(info.appearsOn) { offset -> Spotify.artistAppearsOn(id, APPEARS_ON_PAGE, offset).getOrNull() }"))
        // The old gate read the query only when the overview carried none (it carries the first records alone).
        assertFalse(info.contains("info.appearsOn.isNotEmpty() || Spotify.accessToken == null"))
        // Never a fresh token for it: only the one already in hand.
        assertTrue(info.contains("if (!withAppearsOn || info == null || Spotify.accessToken == null) {"))
        val spotify = read("spotify/Spotify.kt")
        assertTrue(spotify.contains("suspend fun artistAppearsOn(artistId: String, limit: Int = 50, offset: Int = 0): Result<JsonObject> ="))
        assertTrue(spotify.contains("put(\"offset\", offset)"))
        assertTrue(read("viewmodels/ArtistViewModel.kt").contains("SpotifyArtistInfo.fetch(context, name, withAppearsOn = true)"))
    }

    @Test
    fun `the stores' guests are capped by Apple's own lookup bound, not 15`() {
        val sources = read("ui/screens/artist/ArtistExtraSources.kt")
        assertTrue(sources.contains("const val MAX_SPOTIFY_APPEARS_ON = AppleMusicArtistPage.LOOKUP_CAP"))
        assertTrue(sources.contains("}.distinctBy { albumKey(it.title) + \"|\" + primary(it.subtitle) }.take(MAX_SPOTIFY_APPEARS_ON)"))
    }

    @Test
    fun `the artist page joins Spotify's Aparece en only from a proven profile and logs counts only`() {
        val page = read("viewmodels/ArtistViewModel.kt")
        assertTrue(page.contains("?.takeIf { ArtistExtraSources.provenSameArtist(ArtistExtraSources.catalogTitles(it), ownTitles, name) }"))
        assertTrue(page.contains("spotifyOwn?.appearsOn.orEmpty(),"))
        assertTrue(page.contains("apple = stores,"))
        assertTrue(page.contains("\"APPEARS_ON apple=%d spotify=%d merged=%d matched=%d\","))
        assertTrue(
            page.contains(
                "appleOwn.appearsOn.size, spotifyOwn?.appearsOn?.size ?: 0, stores.appearsOn.size, resolved.extras.appearsOn.size,",
            ),
        )
    }

    @Test
    fun `Ver todo of Aparece en shows the stores' guests and is never completed as his discography`() {
        val screen = read("ui/newui/AuraArtistScreen.kt")
        assertTrue(screen.contains("guestShelf -> sectionItems.filter { it.id in storeGuests }"))
        assertTrue(screen.contains("ArtistSectionBuffer.guestBrowseId = section.moreEndpoint?.browseId?.takeIf { guestShelf }"))
        assertTrue(read("ui/screens/artist/ArtistAlbumsGridScreen.kt").contains("var guestBrowseId: String? = null"))
        val items = read("viewmodels/ArtistItemsViewModel.kt")
        assertTrue(
            items.contains(
                "artistId != null && ArtistSectionBuffer.liveAlbumsArtistId == artistId && ArtistSectionBuffer.guestBrowseId == browseId",
            ),
        )
        assertTrue(items.contains("        val id = artistId ?: return\n        if (guestList) return\n"))
        assertTrue(items.contains("if (baseItems.any { it is AlbumItem } && !guestList) {\n                        // Key by artist AND browse:"))
    }
}
