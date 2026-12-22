package iad1tya.echo.music.cloud

import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.db.entities.SongEntity
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1980 (owner 2026-12-21: «el apartado de música en la nube quiero que sea como otro reproductor donde se pueda explorar
 * por álbumes, y carpetas y canciones, bien ordenado») — what Biblioteca ▸ «Nube» shows, from the library's rows and the index.
 */
class CloudBrowseTest {
    private val oneDrive = "aura-onedrive"
    private val dropbox = "aura-dropbox"

    private fun record(path: String, remote: String = oneDrive, albumArtist: String? = null) = CloudFileRecord(
        id = CloudSongIds.of(remote, path),
        remote = remote,
        path = path,
        size = 1L,
        modTimeMs = null,
        tags = albumArtist?.let { CloudTags(albumArtist = it) },
    )

    private fun song(
        path: String,
        title: String,
        artist: String? = null,
        album: String? = null,
        remote: String = oneDrive,
        liked: Boolean = false,
        downloaded: Boolean = false,
        playTime: Long = 0L,
    ) = Song(
        song = SongEntity(
            id = CloudSongIds.of(remote, path),
            title = title,
            albumId = album?.let { "LOCAL_ALBUM_$it" },
            albumName = album,
            liked = liked,
            isDownloaded = downloaded,
            totalPlayTime = playTime,
            isLocal = true,
        ),
        artists = listOfNotNull(artist).map { ArtistEntity(id = "LOCAL_ARTIST_$it", name = it, isLocal = true) },
    )

    private fun tree(vararg records: CloudFileRecord) = CloudFolderTree.of(records.toList(), records.map { it.id }.toSet())

    @Test
    fun `folders are the ones of the cloud, by name, with everything inside counted`() {
        val tree = tree(
            record("Música/Rock/2 - b.flac"),
            record("Música/Rock/10 - a.flac"),
            record("Música/Rock/Vivo/1.flac"),
            record("Música/Álbumes/x.mp3"),
            record("suelta.mp3", remote = dropbox),
        )
        assertEquals(listOf("Dropbox", "OneDrive"), tree.subfolders(CloudFolderTree.ROOT).map { it.name })
        assertEquals("an accent does not send a folder to the end", listOf("Álbumes", "Rock"), tree.subfolders("OneDrive/Música").map { it.name })
        val rock = tree.folder("OneDrive/Música/Rock")!!
        assertEquals(3, rock.songCount)
        assertEquals(1, rock.folderCount)
        assertEquals(
            "track 2 before track 10",
            listOf("Música/Rock/2 - b.flac", "Música/Rock/10 - a.flac").map { CloudSongIds.of(oneDrive, it) },
            tree.songsIn("OneDrive/Música/Rock"),
        )
        assertEquals("«Reproducir» plays the subfolders too", 3, tree.songsUnder("OneDrive/Música/Rock").size)
        assertEquals("every song once", 5, tree.songsUnder(CloudFolderTree.ROOT).toSet().size)
        assertEquals(5, tree.songsUnder(CloudFolderTree.ROOT).size)
        assertEquals(listOf(CloudSongIds.of(dropbox, "suelta.mp3")), tree.songsIn("Dropbox"))
    }

    @Test
    fun `a file the library does not have is in no folder`() {
        val kept = record("A/1.mp3")
        val tree = CloudFolderTree.of(listOf(kept, record("B/2.mp3")), setOf(kept.id))
        assertEquals(listOf("A"), tree.subfolders("OneDrive").map { it.name })
        assertTrue(CloudFolderTree.of(emptyList(), emptySet()).isEmpty)
        assertEquals(CloudFolderTree.ROOT, CloudFolderTree.of(emptyList(), emptySet()).start())
    }

    @Test
    fun `it opens past the folders that only hold another, and climbs when one is gone`() {
        val tree = tree(record("Música/Rock/1.mp3"), record("Música/Pop/1.mp3"))
        assertEquals("OneDrive/Música", tree.start())
        assertEquals("OneDrive/Música", tree.nearest("OneDrive/Música/Jazz/1990"))
        assertEquals(CloudFolderTree.ROOT, tree.nearest("Dropbox/Otra"))
        assertEquals("OneDrive/Música/Pop", tree.nearest("OneDrive/Música/Pop"))
        assertEquals(listOf("OneDrive", "OneDrive/Música", "OneDrive/Música/Pop"), CloudFolderTree.trail("OneDrive/Música/Pop"))
        assertEquals(emptyList<String>(), CloudFolderTree.trail(CloudFolderTree.ROOT))
        assertNull(tree.folder("OneDrive/Nada"))
    }

    @Test
    fun `albums take the artist their files say, or the one most songs are by`() {
        val songs = listOf(
            song("a/1.mp3", "uno", "Ana", "Dúos"), song("a/2.mp3", "dos", "Luis", "Dúos"), song("a/3.mp3", "tres", "Luis", "Dúos"),
            song("b/1.mp3", "cuatro", "Eva", "Varios"), song("c.mp3", "suelta", "Eva"),
        )
        val browse = CloudBrowse(songs, listOf(record("a/1.mp3"), record("b/1.mp3", albumArtist = "Various Artists")), emptyList())
        assertEquals(listOf("Dúos" to "Luis", "Varios" to "Various Artists"), browse.albums.map { it.title to it.artist })
        assertEquals(listOf(3, 1), browse.albums.map { it.songCount })
        assertEquals(listOf("Ana" to 1, "Eva" to 2, "Luis" to 2), browse.artists.map { it.name to it.songCount })
        assertEquals("a song with no album is no album", 1, browse.artists.single { it.name == "Eva" }.albumCount)
    }

    @Test
    fun `every order works both ways and what is missing goes last`() {
        val songs = listOf(song("1", "Pista 10", "Zoe"), song("2", "pista 2", "ána"), song("3", "Árbol", null))
        val added = mapOf(songs[0].id to 1L, songs[1].id to 2L)
        fun titles(sort: CloudSongSort, descending: Boolean) = CloudBrowse.sortSongs(songs, sort, descending, added).map { it.song.title }
        assertEquals(listOf("Árbol", "pista 2", "Pista 10"), titles(CloudSongSort.NAME, false))
        assertEquals(listOf("Pista 10", "pista 2", "Árbol"), titles(CloudSongSort.NAME, true))
        assertEquals(listOf("pista 2", "Pista 10", "Árbol"), titles(CloudSongSort.ARTIST, false))
        assertEquals(listOf("Pista 10", "pista 2", "Árbol"), titles(CloudSongSort.ARTIST, true))
        assertEquals(listOf("pista 2", "Pista 10", "Árbol"), titles(CloudSongSort.ADDED, true))
        for (sort in CloudSongSort.entries) for (d in listOf(true, false)) assertEquals("$sort loses nothing", 3, titles(sort, d).toSet().size)
    }

    @Test
    fun `filters and shelves keep only what they say`() {
        val songs = listOf(
            song("1", "a", liked = true), song("2", "b", downloaded = true), song("3", "c", playTime = 10L), song("4", "d", playTime = 90L),
        )
        fun titles(filter: CloudSongFilter) = CloudBrowse.filterSongs(songs, filter).map { it.song.title }
        assertEquals(listOf("a", "b", "c", "d"), titles(CloudSongFilter.ALL))
        assertEquals(listOf("a"), titles(CloudSongFilter.LIKED))
        assertEquals(listOf("b"), titles(CloudSongFilter.DOWNLOADED))
        assertEquals("a format nobody read is never called lossless", emptyList<String>(), titles(CloudSongFilter.LOSSLESS))

        val browse = CloudBrowse(songs, emptyList(), listOf(songs[2].id, "dQw4w9WgXcQ", songs[0].id))
        assertEquals("heard last first, the cloud's only", listOf("c", "a"), browse.recent.map { it.song.title })
        assertEquals(listOf("d", "c"), browse.mostPlayed.map { it.song.title })
        assertEquals(listOf("a"), browse.liked.map { it.song.title })
        assertEquals(listOf("b"), browse.downloaded.map { it.song.title })
    }

    @Test
    fun `new is what came to the cloud last, not the file with the newest date`() {
        val songs = listOf(song("viejo.mp3", "viejo", album = "A"), song("subido.mp3", "subido hoy", album = "B"), song("medio.mp3", "medio", album = "C"))
        val records = listOf(
            record("viejo.mp3").copy(modTimeMs = 10L), record("subido.mp3").copy(modTimeMs = 1L, addedMs = 99L), record("medio.mp3").copy(modTimeMs = 20L),
        )
        val browse = CloudBrowse(songs, records, emptyList())
        assertEquals(listOf("subido hoy", "medio", "viejo"), browse.newSongs.map { it.song.title })
        assertEquals(listOf("B", "C", "A"), browse.newAlbums.map { it.title })
        val stored = CloudLibraryCodec.decode(CloudLibraryCodec.encode(CloudLibraryState(files = records)))
        assertEquals("kept on disk", listOf(null, 99L, null), stored.files.map { it.addedMs })
    }

    @Test
    fun `a file renamed or moved in the cloud is the same one, a copy or a doubt is not`() {
        fun old(path: String, size: Long, mod: Long?) = record(path).copy(size = size, modTimeMs = mod)
        val previous = listOf(old("a.mp3", 5L, 1L), old("b.mp3", 6L, 2L), old("c.mp3", 7L, 3L), old("d.mp3", 8L, null))
        fun id(path: String) = CloudSongIds.of(oneDrive, path)
        val now = mapOf(
            id("X/nuevo nombre.mp3") to (5L to 1L), // a.mp3, renamed and moved
            id("b.mp3") to (6L to 2L), id("copia de b.mp3") to (6L to 2L), // b.mp3 is still there
            id("c1.mp3") to (7L to 3L), id("c2.mp3") to (7L to 3L), // which one was c.mp3?
            id("e.mp3") to (8L to null), // no date, no proof
        )
        assertEquals(mapOf(id("X/nuevo nombre.mp3") to previous[0]), CloudIndexPolicy.movedFrom(previous, now))
    }

    @Test
    fun `a like or a play only changes the shelves`() {
        val songs = listOf(song("a/1.mp3", "uno", "Ana", "Dúos"), song("b.mp3", "dos", "Luis", "Olas"))
        val records = listOf(record("a/1.mp3"), record("b.mp3"))
        val first = CloudBrowse(songs, records, emptyList())
        val liked = CloudBrowse(listOf(songs[0].copy(song = songs[0].song.copy(liked = true)), songs[1]), records, emptyList(), previous = first)
        assertTrue(liked.albums === first.albums && liked.folders === first.folders && liked.artists === first.artists)
        assertEquals(listOf("uno"), liked.liked.map { it.song.title })
        assertTrue("the rows are the new ones", liked.byId.getValue(songs[0].id).song.liked)
        val renamed = CloudBrowse(listOf(songs[0].copy(song = songs[0].song.copy(title = "otro")), songs[1]), records, emptyList(), previous = liked)
        assertEquals(listOf("otro"), renamed.search("otro").songs.map { it.song.title })
        assertFalse(renamed.albums === first.albums)
    }

    @Test
    fun `the page keeps the scrollbar over the list, the marks on what is seen and the rest of the cloud after a song found`() {
        val tabs = main("ui/newui/AuraCloudPlayerTabs.kt")
        // Review of row 1980: as the list's sibling in the page's Column it got no height and closed the app on a long list.
        assertEquals("only inside WithScrollbar's Box", 1, Regex("""\bDraggableScrollbar\(""").findAll(tabs).count())
        assertTrue(main("ui/component/DraggableScrollBarOverlay.kt").contains("(viewportHeight - constThumbHeight).coerceAtLeast(0f)"))
        val screen = main("ui/newui/AuraCloudLibraryScreen.kt")
        assertTrue(screen.contains("viewModel.setSelection(marked.intersect(visible).takeIf { it.isNotEmpty() })"))
        assertTrue(screen.contains("if (searching) play(name, everySong, song, contextId)"))
    }

    @Test
    fun `the search finds songs, albums, artists and folders, in any word order and without accents`() {
        val songs = listOf(song("Clásicos/1.mp3", "Canción del Mar", "José Pérez", "Olas"), song("2.mp3", "Otra", "Eva", "Tierra"))
        val browse = CloudBrowse(songs, listOf(record("Clásicos/1.mp3"), record("2.mp3")), emptyList())
        assertEquals(listOf("Canción del Mar"), browse.search("perez CANCION").songs.map { it.song.title })
        assertEquals("by its album", listOf("Canción del Mar"), browse.search("olas").songs.map { it.song.title })
        assertEquals(listOf("Olas"), browse.search("olas").albums.map { it.title })
        assertEquals(listOf("José Pérez"), browse.search("jose").artists.map { it.name })
        assertEquals(listOf("OneDrive/Clásicos"), browse.search("clasicos").folders.map { it.path })
        assertTrue(browse.search("no está").isEmpty)
        assertTrue("nothing typed finds nothing", browse.search("   ").isEmpty)
    }

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    @Test
    fun `the folders follow every index and opening a cloud album never asks YouTube for it`() {
        assertTrue(main("viewmodels/CloudLibraryViewModel.kt").contains("combine(songs.filterNotNull(), CloudLibraryStore.revision)"))
        val store = main("cloud/CloudLibraryStore.kt")
        assertTrue("each write of the index is told", store.contains("_revision") && store.contains("val revision: StateFlow<Int>"))
        // A device or cloud album's id means nothing to YouTube, and «not found» there deletes the album from the library.
        val load = main("viewmodels/AlbumViewModel.kt").substringAfter("fun load(")
        val guard = load.indexOf("if (album?.album?.isLocal == true) {")
        assertTrue(guard >= 0)
        // Row 1992: it only asks for the shelves of its artist, then leaves.
        assertTrue(load.substring(guard).substringBefore("\n            }\n").trimEnd().endsWith("return@launch"))
        assertTrue("before the request", guard < load.indexOf("YouTube.album("))
    }

    @Test
    fun `a cloud song without a cover shows Aura's, never a white square`() {
        val screen = main("ui/newui/AuraCloudLibraryScreen.kt")
        assertTrue(screen.contains("CompositionLocalProvider(LocalAuraBrandWhenMissing provides true) { AuraCloudLibraryScreen(navController) }"))
        assertTrue(main("ui/newui/AuraContent.kt").contains("brandWhenMissing: Boolean = LocalAuraBrandWhenMissing.current,"))
        val accent = main("ui/newui/AuraPalette.kt").substringAfter("class AuraAccent(").substringBefore("companion object")
        assertTrue("a white accent is taken down", accent.contains("if (it.luminance() > 0.75f) lerp(it, Color.Black, 0.72f) else it"))
        assertFalse("no variant paints the accent as it is", accent.contains("Brush.linearGradient(listOf(primary") || accent.contains("Brush.linearGradient(listOf(secondary"))
    }

    @Test
    fun `a page is drawn from the ViewModel's work, never sorted or searched on the main thread song by song`() {
        val tabs = main("ui/newui/AuraCloudPlayerTabs.kt") + main("ui/newui/AuraCloudLibraryScreen.kt")
        assertFalse(tabs.contains("sortSongs(") || tabs.contains("filterSongs(") || tabs.contains("sortAlbums(") || tabs.contains("sortArtists(") || tabs.contains(".search("))
        assertFalse("battery rule 7", tabs.contains("delay(") || tabs.contains("while (true)") || tabs.contains("withFrame"))
    }
}
