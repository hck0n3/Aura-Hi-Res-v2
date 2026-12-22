package iad1tya.echo.music.cloud

import iad1tya.echo.music.localmedia.LocalArtistSplitRules
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-21: «tengo 80 GB en nube y cuando le doy importar no quiero que la descargue, solo que me la importe; que la
 * reproduzca lo antes posible, tipo streaming, sin que se corte; y que todo el apartado de importación por nube sea estético
 * y pro al estilo de Aura». The pure parts run on the JVM; the Android side is pinned on the source text.
 */
class CloudImportWithoutDownloadTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    private fun entry(path: String, size: Long = 100, dir: Boolean = false) =
        CloudEntry(name = path.substringAfterLast('/'), path = path, size = size, mimeType = null, modTimeMs = 1_000L, isDir = dir)

    @Test
    fun `a tag read fetches only the bytes the parser asks for, never a whole song`() {
        val reader = main("cloud/CloudTagReader.kt")
        // The platform's URL source caches ahead of the parser; the bounded MediaDataSource does not.
        assertTrue(reader.contains("retriever.setDataSource(source)"))
        assertFalse("never the URL overload", reader.contains("setDataSource(url"))
        assertTrue(reader.contains(".header(\"Range\", \"bytes=\$start-\$end\")"))
        assertEquals(8L * 1024 * 1024, CloudTagReader.MAX_BYTES_PER_FILE)
        assertTrue("past the budget: read, no tags (never fetched again)", reader.contains("if (source.overBudget && !source.failed) Read(CloudTags(), null, source.fetched) else null"))
        // A failed request is an error, never the end of the file, and the file is tried again next time.
        assertTrue(reader.contains("if (source.failed) null else Read(tags, picture, source.fetched)"))
        assertTrue(reader.contains("throw IOException(\"cloud range empty\")"))
        // rclone's own read-ahead (16 MiB per opened file by default) is off for the serve.
        val call = RcRequests.serveStart("aura-onedrive", 1, "u", "p")
        assertEquals("0", call.body.getJSONObject("_config").getString("BufferSize"))
        // Still no log, nothing persisted by the reader (row 892).
        assertFalse(reader.contains("Timber"))
        assertFalse(reader.contains("writeText") || reader.contains("dataStore"))
    }

    @Test
    fun `an import the user asked for reads every title, the automatic one stays bounded`() {
        assertEquals(Int.MAX_VALUE, CloudIndexPolicy.tagReadLimit(userAsked = true))
        assertEquals(CloudIndexPolicy.MAX_TAG_READS_PER_RUN, CloudIndexPolicy.tagReadLimit(userAsked = false))
        val indexer = main("cloud/CloudLibraryIndexer.kt")
        assertTrue(indexer.contains("val limit = CloudIndexPolicy.tagReadLimit(userAsked = trigger != Trigger.APP_START || resuming)"))
        // The songs show before a single tag is read, and the gone files are handled only after the tags (row 882).
        val first = indexer.indexOf("apply(seenAll, records, stored, settled = emptySet(), mayDelete = false)")
        val reads = indexer.indexOf("CloudTagReader.read(")
        val last = indexer.indexOf("outcome = apply(seenAll, records, records, settled, mayDelete = trigger != Trigger.APP_START)")
        assertTrue(first in 1 until last)
        assertTrue(reads > 0)
        assertTrue("batches never delete", indexer.contains("apply(unwritten.values.toList(), records, unwrittenBase, settled = emptySet(), mayDelete = false)"))
        // A 80 GB library fits the walk's bounds.
        assertTrue(CloudIndexPolicy.MAX_FILES_PER_RUN >= 60_000)
        assertTrue(CloudIndexPolicy.MAX_FOLDERS_PER_RUN >= 10_000)
    }

    @Test
    fun `listing in parallel gives the same walk, and each folder's best cover image is kept`() {
        val tree = mapOf(
            "" to listOf(entry("A", dir = true), entry("B", dir = true), entry("top.mp3")),
            "A" to listOf(entry("A/1.flac"), entry("A/folder.jpg"), entry("A/Cover.JPG"), entry("A/Sub", dir = true)),
            "A/Sub" to listOf(entry("A/Sub/2.mp3"), entry("A/Sub/huge.jpg"), entry("A/Sub/cover.png", size = CloudIndexPolicy.MAX_FOLDER_ART_BYTES + 1)),
            "B" to listOf(entry("B/3.m4a"), entry("B/front.webp"), entry("B/notes.txt")),
        )
        val list: (String) -> List<CloudEntry> = { tree.getValue(it) }
        val sequential = CloudFolderWalk.walk(listOf(""), list)
        var waves = 0
        val parallel = CloudFolderWalk.walk(listOf(""), list, parallelism = 3, listWave = { dirs ->
            waves++
            dirs.map { kotlin.Result.success(list(it)) }
        })
        assertEquals(sequential.files.map { it.path }, parallel.files.map { it.path })
        assertEquals(sequential.completeFolders, parallel.completeFolders)
        assertEquals(4, parallel.foldersListed)
        assertTrue("fewer round trips", waves < 4)
        // Owner 2026-12-21: any picture of a folder counts after the usual names (A/Sub's «huge.jpg»; its too-big cover.png never).
        assertEquals(mapOf("A" to "A/Cover.JPG", "A/Sub" to "A/Sub/huge.jpg", "B" to "B/front.webp"), parallel.folderArt)
        // A failed listing in a wave still leaves its root incomplete.
        val broken = CloudFolderWalk.walk(listOf(""), list, parallelism = 4, listWave = { dirs ->
            dirs.map { if (it == "B") kotlin.Result.failure(IllegalStateException("x")) else kotlin.Result.success(list(it)) }
        })
        assertTrue(broken.completeFolders.isEmpty())
        assertEquals(1, broken.failedListings)
        assertEquals(0, CloudIndexPolicy.folderArtRank("cover.jpg"))
        assertNull(CloudIndexPolicy.folderArtRank("cover.txt"))
        assertTrue(CloudIndexPolicy.folderArtRank("Album Name.jpg")!! > CloudIndexPolicy.folderArtRank("Album Name - Cover.jpg")!!)
        assertTrue(CloudIndexPolicy.folderArtRank("Album Name - Cover.jpg")!! > CloudIndexPolicy.folderArtRank("albumartlarge.jpg")!!)
        for (front in listOf("Discovery.jpg", "Back in Black.jpg", "01.jpg", "Contracorriente.jpg", "Contraband.jpg", "Contracorriente - Front.jpg")) assertTrue(front, CloudIndexPolicy.folderArtRank(front) != null)
        for (notFront in listOf("back.jpg", "CD1.jpg", "Disc 2.png", "booklet-01.jpg", "inlay.jpg", "artist.jpg", "Album - back.jpg", "back cover.jpg",
            "Back 600dpi.jpg", "back_300dpi.jpg", "artist photo.jpg", "CD Art.jpg", "Disc Art.jpg", "contra.jpg", "Back Cover (Hi-Res).jpg", "Contratapa.jpg", "Contraportada.jpg")) {
            assertNull(notFront, CloudIndexPolicy.folderArtRank(notFront))
        }
    }

    @Test
    fun `covers are looked for once per file version and kept in the index`() {
        val r = CloudFileRecord("id", "aura-onedrive", "Music/Al/1.flac", 10, 5, CloudTags(title = "T"), CloudIndexPolicy.fingerprint(10, 5))
        assertTrue("an index made before covers looks once", CloudIndexPolicy.needsArtLook(r))
        val looked = r.copy(art = "k", artFor = CloudIndexPolicy.fingerprint(10, 5))
        assertFalse(CloudIndexPolicy.needsArtLook(looked))
        assertFalse("a cover found under the old rules is kept", CloudIndexPolicy.needsArtLook(looked))
        assertTrue("none found under the old rules: looked at once more (any picture of the folder)", CloudIndexPolicy.needsArtLook(looked.copy(art = null)))
        val lookedNow = looked.copy(art = null, artFor = CloudIndexPolicy.artLookKey(10, 5))
        assertFalse("no cover found counts as looked", CloudIndexPolicy.needsArtLook(lookedNow))
        assertTrue("the file changed", CloudIndexPolicy.needsArtLook(looked.copy(size = 11)))
        assertEquals("Music/Al", r.folder)
        val decoded = CloudLibraryCodec.decode(CloudLibraryCodec.encode(CloudLibraryState(files = listOf(looked))))
        assertEquals(listOf(looked), decoded.files)
        // The library rows carry the stored cover.
        val track = CloudLibraryTracks.track(looked, LocalArtistSplitRules.fromPreferences(null, null), "Unknown") { key -> "file:///art/$key.jpg" }
        assertEquals("file:///art/k.jpg", track.thumbnailUrl)
        assertEquals("file:///art/k.jpg", CloudLibraryTracks.albums(listOf(track.copy(albumId = "AL", albumName = "Al"))).single().thumbnailUrl)
        assertNull(CloudLibraryTracks.track(looked.copy(art = null), LocalArtistSplitRules.fromPreferences(null, null), "Unknown").thumbnailUrl)
        val indexer = main("cloud/CloudLibraryIndexer.kt")
        assertTrue(indexer.contains("thumbnailUrl = track.thumbnailUrl ?: old.thumbnailUrl,"))
        assertTrue(indexer.contains("thumbnailUrl = old.thumbnailUrl ?: album.thumbnailUrl,"))
        // A cover not fetched (the network) is looked for again; unused covers go only after a complete listing.
        assertTrue(indexer.contains("bytes == null -> looked = false"))
        assertTrue(indexer.contains("artFor = if (looked) CloudIndexPolicy.artLookKey(record.size, record.modTimeMs) else null,"))
        assertTrue(indexer.contains("if (complete) CloudArtStore.prune(context, records.mapNotNullTo(HashSet()) { it.art })"))
    }

    @Test
    fun `the cloud pages count the library from the index on disk`() {
        fun f(path: String, size: Long, album: String?, artist: String?, art: String? = null) =
            CloudFileRecord(CloudSongIds.of("r", path), "r", path, size, 1, CloudTags(album = album, artist = artist), "x", art, "x")
        val stats = CloudLibraryStats.of(
            CloudLibraryState(
                files = listOf(
                    f("a/1.flac", 30, "Album", "Queen", art = "k"),
                    f("a/2.flac", 40, "album ", "queen", art = "k"),
                    f("b/3.mp3", 5, "Other", "ABBA"),
                    f("c/4.mp3", 7, null, null),
                ),
                lastIndexAtMs = 9,
            ),
        )
        assertEquals(CloudLibraryStats(songs = 4, albums = 2, artists = 2, bytes = 82, withCovers = 2, indexed = true), stats)
        assertFalse(CloudLibraryStats.of(CloudLibraryState()).indexed)
    }
}
