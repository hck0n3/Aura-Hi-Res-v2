package iad1tya.echo.music.viewmodels

import com.music.innertube.models.Artist
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 975 (owner 2026-12-06, X1): «al final de la playlist de Spotify en Aura y de las de Apple Music, dentro del artista,
 * no hay nada abajo de ellas que haga que se comporten como las otras playlist». A list brought from another platform ends with the foot
 * the other list pages have, from its own platform: the artist's other lists of that platform and his related artists' there, and the
 * artists of its songs; read only once reached and while on screen.
 */
class ExternalListFooterGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String {
        val f = File(root, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path se movió: actualiza este test", f.isFile)
        return f.readText()
    }

    private fun tile(key: ArtistLists.Key, title: String) = ArtistLists.tile(key, title, null, null)

    private fun song(id: String, vararg artists: Artist) =
        SongItem(id = id, title = id, artists = artists.toList(), thumbnail = "")

    @Test
    fun `975 - the foot offers the artist's other lists of the SAME platform, never the open one, each once`() {
        val open = ArtistLists.spotifyKey("open")!!
        val thisIsOfOpen = PlaylistItem(
            id = "spotify_this_is:open", title = "This Is", author = null, songCountText = null, thumbnail = null,
            playEndpoint = null, shuffleEndpoint = null, radioEndpoint = null,
        )
        val other = tile(ArtistLists.spotifyKey("other")!!, "Other")
        val apple = tile(ArtistLists.appleKey(ArtistLists.Kind.APPLE_PLAYLIST, "us", "pl.1")!!, "Essentials")
        val youtube = PlaylistItem(
            id = "PLyoutube", title = "YouTube", author = null, songCountText = null, thumbnail = null,
            playEndpoint = null, shuffleEndpoint = null, radioEndpoint = null,
        )
        val lists = listOf(thisIsOfOpen, other, apple, other, youtube)
        assertEquals(listOf(other), ExternalListFooter.ownListsOf(lists, open))
        // An Apple list (a playlist or a release) gets the Apple playlists.
        val release = ArtistLists.appleKey(ArtistLists.Kind.APPLE_RELEASE, "us", "123")!!
        assertEquals(listOf(apple), ExternalListFooter.ownListsOf(lists, release))
        assertTrue(ExternalListFooter.isSpotify(ArtistLists.Kind.SPOTIFY_RELEASE))
        assertFalse(ExternalListFooter.isSpotify(ArtistLists.Kind.APPLE_PLAYLIST))
    }

    @Test
    fun `975 - the featured artists are the songs' credited artists, most credited first, one per name, bounded`() {
        val a = Artist("A", "UCa")
        val songs = listOf(
            song("1", a, Artist("B", "UCb")),
            song("2", a),
            song("3", Artist("No id", null)),
            song("4", Artist("b ", "UCb2")),
            song("5", Artist("D", "UCd")),
        )
        assertEquals(listOf("UCa", "UCb", "UCd"), ExternalListFooter.featuredOf(songs, 10).map { it.id })
        assertEquals(listOf("A", "B"), ExternalListFooter.featuredOf(songs, 2).map { it.title })
        assertTrue(ExternalListFooter.featuredOf(emptyList(), 10).isEmpty())
    }

    @Test
    fun `975 - the phone and TV pages draw the foot once filled, hidden while searching, read when reached`() {
        val phone = main("ui/newui/AuraExternalListScreen.kt")
        // Row 1716: the foot shows from the songs found when the end is reached, then follows the whole list.
        val footer = phone.substringAfter("if (footer != null && !isSearching && footSongs != null) {")
            .substringBefore("item(key = \"aura_xl_tail\"")
        assertTrue(footer.contains("LaunchedEffect(footSongs) { footer.load(footSongs) }"))
        assertTrue(footer.contains("AuraRelatedShelf(") && footer.contains("onOpen = { auraExternalFooterOpen(navController, footer, it) },"))
        assertTrue(footer.contains("FeaturedArtistsSection("))
        // A list of the foot opens its list without playing: the artist's own in his context, another artist's as any other list.
        val open = phone.substringAfter("internal fun auraExternalFooterOpen(").substringBefore("\n}\n")
        assertTrue(open.contains("auraArtistOpenThisIs(navController, footer.ownerId, item)"))
        assertTrue(open.contains("auraOpenDiscoveryList(navController, key, item.title, item.thumbnail)"))
        val tv = main("ui/tv/TvArtistItemsScreen.kt")
        val tvFooter = tv.substringAfter("if (footer != null && !searching && itemsPage?.continuation == null) {")
        assertTrue(tvFooter.contains("LaunchedEffect(pageSongs) { footer.load(pageSongs) }"))
        assertTrue(tvFooter.contains("auraExternalFooterOpen(navController, footer, it)"))
        // The library lists' own section, now also fed by a plain list.
        val featured = main("ui/screens/playlist/AddMusicComponents.kt")
        assertTrue(featured.contains("FeaturedArtistsSection(artists = artists, navController = navController, modifier = modifier)"))
        val shelf = main("ui/newui/AuraRelatedShelf.kt")
        assertTrue(shelf.contains("if (onOpen?.invoke(item) != true) when (item) {"))
    }

    @Test
    fun `975 - the artist page hands its lists over, and the foot reads one request at a time only while shown`() {
        val artist = main("viewmodels/ArtistViewModel.kt")
        // Row 1717 (owner 2026-12-20): Spotify's «Se incluye en» lists (other people's lists) are no longer the artist's own.
        assertTrue(artist.contains("lists = listOfNotNull(thisIs) + extras?.playlists.orEmpty(),"))
        assertTrue(artist.contains(".distinctUntilChanged().collect { ExternalListFooter.registerArtist(artistId, it) }"))
        val items = main("viewmodels/ArtistItemsViewModel.kt")
        assertTrue(items.contains("footer?.shown?.value = shown"))
        val source = main("viewmodels/ExternalListFooter.kt")
        // Rule 7: every request waits for the list to be seen (Apple's through iTunes' own turn), and each answer is kept. Row 1066 (beta9 D):
        // the YouTube Music list author's page is a third request, and it waits too.
        assertEquals(3, Regex(Regex.escape("shown.first { it }")).findAll(source).count())
        assertTrue(source.substringAfter("private suspend fun loadCreatorLists()").substringBefore("YouTube.artist(creator)").contains("shown.first { it }"))
        assertTrue(source.contains("AppleMusicArtistPage.ItunesCaller(urgent = false, visible = shown)"))
        assertTrue(source.contains("for (related in artist.spotifyRelated.take(RELATED_ARTISTS))"))
        assertTrue(source.contains("for (name in artist.appleSimilar.take(RELATED_ARTISTS))"))
        assertTrue(source.contains("featuredOf(songs, FEATURED_ARTISTS)"))
        // The foot's lazy item reruns load() each time it scrolls back on screen: same songs, nothing redone (no photo flicker, no
        // cancelled header request sent again).
        assertTrue(source.contains("if (songs == loadedSongs) return"))
        // AGENTS rule 4: the foot logs nothing (titles and artist names are user data).
        assertFalse(source.contains("Timber.") || source.contains("AppLogger"))
    }
}
