package iad1tya.echo.music.cloud

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.ArtistItem
import iad1tya.echo.music.utils.RelatedRelevance
import iad1tya.echo.music.utils.RelatedRelevance.PageSong
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 1992 (owner 2026-12-22): the cloud's pages suggest about their own artists, and an artist's page joins streaming and cloud. */
class CloudStreamingLinkTest {
    private fun artist(id: String, name: String) = ArtistItem(id = id, title = name, thumbnail = null, shuffleEndpoint = null, radioEndpoint = null)
    private val cloudA = CloudSongIds.of("aura-onedrive", "a.mp3")
    private val cloudB = CloudSongIds.of("aura-onedrive", "b.mp3")

    @Test
    fun `an artist of the cloud opens the channel of its very name, never the first result`() {
        val found = listOf(artist("UCother", "Crowder Tribute"), artist("UCreal", "CRÓWDER"), artist("UCtwo", "Crowder"))
        assertEquals("UCreal", CloudStreamingLink.pickArtist("Crowder", found))
        assertNull(CloudStreamingLink.pickArtist("Chino Monte", found))
        assertNull("not a channel", CloudStreamingLink.pickArtist("Crowder", listOf(artist("MPLA1", "Crowder"))))
        assertNull(CloudStreamingLink.pickArtist(" ", found))
    }

    @Test
    fun `row 2320 - an album of the cloud opens that very album, never the first result`() {
        fun album(id: String, title: String, by: String) = AlbumItem(browseId = id, playlistId = "p$id", title = title, artists = listOf(Artist(by, null)), thumbnail = "")
        val found = listOf(album("other", "Grandes Éxitos", "Otra Banda"), album("remix", "Grandes Éxitos (Remixes)", "Vico C"), album("real", "Grandes exitos", "Vico C"))
        fun pick(title: String, by: String, from: List<AlbumItem> = found) = CloudStreamingLink.pickAlbum(title, listOf(by), from)
        assertEquals("real", pick("Grandes Éxitos", "Vico C"))
        assertNull(pick("Aquel Que Había Muerto", "Vico C"))
        assertNull(pick(" ", "Vico C"))
        assertEquals("a store's tail", "single", pick("Coronando - Single", "Madiel Lara", listOf(album("single", "Coronando", "Madiel Lara"))))
        assertEquals("the exact name first", "plain", pick("X", "A Band", listOf(album("deluxe", "X (Deluxe Edition)", "A Band"), album("plain", "X", "A Band"))))
        assertNull("another record of it", pick("1989", "Taylor Swift", listOf(album("tv", "1989 (Taylor's Version)", "Taylor Swift"), album("live", "1989 (En vivo)", "Taylor Swift"))))
        assertNull("a name inside another", pick("Greatest Hits", "Prince Royce", listOf(album("prince", "Greatest Hits", "Prince"))))
        val open = File(generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile },
            "app/src/main/kotlin/com/music/echo/utils/LocalToOnlineNavigation.kt").readText()
        assertTrue("with none of that name, its own page", open.contains("CloudStreamingLink.albumId(cloudAlbum.title, artists) ?: cloudAlbum.id"))
    }

    @Test
    fun `a page of the cloud says which of its songs to look up and whom it is about`() {
        val crowder = Artist("Crowder", "LOCAL_ARTIST_1")
        val feid = Artist("Feid", "LOCAL_ARTIST_2")
        val page = RelatedRelevance.footerPage(
            listOf(PageSong(cloudA, listOf(feid)), PageSong(cloudB, listOf(crowder)), PageSong(cloudB + "2", listOf(crowder))),
        )
        assertTrue(page.cloud)
        assertTrue(page.seeds.isEmpty())
        assertEquals(listOf(cloudB, cloudA), page.ownFiles.map { it.id })
        assertEquals(listOf("Crowder", "Feid"), page.artistNames)
        assertTrue(page.anchors.matches(Artist("Crowder", "UCreal")))
        assertEquals(setOf("crowder"), page.anchors.lead)
        // One online song: the page is asked about as always, nothing is looked up.
        val mixed = RelatedRelevance.footerPage(listOf(PageSong(cloudA, listOf(feid)), PageSong("aaaaaaaaaa1", listOf(crowder))))
        assertFalse(mixed.cloud)
        assertEquals(listOf("aaaaaaaaaa1"), mixed.seeds)
        assertTrue(mixed.ownFiles.isEmpty() && mixed.artistNames.isEmpty())
        // A page of the phone's files stays as it was (row 1082); nobody known: nothing to look up.
        val phone = RelatedRelevance.footerPage(listOf(PageSong("content://media/1", listOf(crowder))))
        assertTrue(!phone.cloud && phone.ownFiles.isEmpty())
        assertTrue(RelatedRelevance.footerPage(listOf(PageSong(cloudA, listOf(Artist("Artista desconocido", "LOCAL_ARTIST_0"))))).ownFiles.isEmpty())
        assertTrue(RelatedRelevance.footerPage(emptyList()).ownFiles.isEmpty())
    }

    private fun song(id: String, title: String, seconds: Int = 200, lossless: Boolean = false) =
        BestSourcePolicy.Candidate(id, title, listOf("Crowder"), seconds, lossless)

    @Test
    fun `the artist's library lists each song once, the best copy`() {
        val liked = song("aaaaaaaaaa1", "Grave Robber")
        val same = song(cloudA, "Grave Robber", 201)
        val other = song(cloudB, "Good God Almighty")
        fun merge(own: List<BestSourcePolicy.Candidate>, cloud: List<BestSourcePolicy.Candidate>) = CloudArtistLibrary.merge(own, cloud, { false }) { it }.map { it.id }
        assertEquals("the cloud's copy stands for the liked one", listOf(cloudA, cloudB), merge(listOf(liked), listOf(same, other)))
        assertEquals("no cloud: as before, two versions included", listOf("x", "y"), merge(listOf(song("x", "A"), song("y", "A")), emptyList()))
        assertEquals("a liked song of the cloud is not twice", listOf(cloudB), merge(listOf(other), listOf(other)))
        val flac = song(cloudA + "f", "Grave Robber", lossless = true)
        assertEquals("the same file in two folders", listOf(cloudA + "f"), merge(emptyList(), listOf(same, flac)))
        assertEquals("a live version is another song", 2, merge(emptyList(), listOf(same, song(cloudB, "Grave Robber (Live)"))).size)
    }

    @Test
    fun `a liked song downloaded to the phone is not replaced by the cloud's copy`() {
        val liked = song("aaaaaaaaaa1", "Grave Robber")
        val same = song(cloudA, "Grave Robber", 201)
        assertEquals(listOf("aaaaaaaaaa1"), CloudArtistLibrary.merge(listOf(liked), listOf(same), { it.id == "aaaaaaaaaa1" }) { it }.map { it.id })
        val twice = listOf(same, song(cloudB, "Grave Robber", 201))
        assertEquals(listOf("aaaaaaaaaa1"), CloudArtistLibrary.merge(listOf(liked), twice, { it.id == "aaaaaaaaaa1" }) { it }.map { it.id })
    }

    @Test
    fun `untagged files do not take the place of a known artist`() {
        val nobody = Artist("Artista desconocido", "LOCAL_ARTIST_0")
        val page = RelatedRelevance.footerPage(listOf(PageSong(cloudA, listOf(nobody)), PageSong(cloudA + "2", listOf(nobody)), PageSong(cloudB, listOf(Artist("Crowder", "LOCAL_ARTIST_1")))))
        assertEquals(listOf(cloudB), page.ownFiles.map { it.id })
        assertEquals(setOf("crowder"), page.anchors.lead)
    }

    @Test
    fun `an album the streaming shelves show is not listed again as the cloud's`() {
        assertEquals(listOf("Mine"), CloudArtistLibrary.albumsNotShown(listOf("Milk & Honey", "Mine", "MINE"), listOf("MILK & HONEY")) { it })
    }

    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }.firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `pins - every way to the artist from the cloud, the marks and the foot`() {
        for (path in listOf("ui/menu/SongMenu.kt", "ui/newui/AuraPlayer.kt", "ui/newui/AuraPlayerMenu.kt")) {
            assertFalse(path, Regex("""resolveOnlineArtistBrowseId\(\w+\.name\)""").containsMatchIn(main(path)))
        }
        for (path in listOf("ui/menu/AlbumMenu.kt", "ui/menu/QueueMenu.kt", "ui/newui/AuraAlbumScreen.kt", "ui/newui/AuraCloudLibraryScreen.kt", "ui/newui/AuraLyricsScreen.kt", "ui/newui/AuraLiveSearch.kt", "ui/tv/TvNowPlaying.kt", "ui/tv/TvCollectionScreens.kt")) {
            assertTrue(path, main(path).contains("rememberOpenArtist(navController)"))
        }
        val footer = main("ui/newui/AuraSuggestedFooter.kt")
        assertTrue(footer.contains(".filter { !cloudPage || it.id in related }"))
        assertTrue("no request offline, with data saver or where the page has its own shelves", footer.contains("if (ownFiles.isEmpty() || !withOnline || offline || dataSaver) return@LaunchedEffect"))
        assertTrue(main("ui/newui/AuraHomeScreen.kt").contains("LocalAuraSourceBadges.current) AuraSourceBadge(cloud = false)"))
        assertTrue(footer.contains("LocalAuraSourceBadges provides cloudPage"))
        assertTrue(main("viewmodels/AlbumViewModel.kt").contains("?: withContext(Dispatchers.IO) { loadCloudShelves(album) }"))
        // A name, a title or a search never reaches the log (AGENTS.md rule 4).
        assertFalse(main("cloud/CloudStreamingLink.kt").contains("Timber"))
    }
}
