package iad1tya.echo.music.cloud

import iad1tya.echo.music.localmedia.LocalArtistSplitRules
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Owner 2026-12-21: «si estoy escuchando música desde la nube y no tiene portada, y Aura puede identificar el artista, que ponga la
 * portada del artista o álbum, en la mejor calidad, y todas las info que le falten a la canción a través de internet», «eso solo
 * para los que no tengan portadas de la nube», and «que pueda compartir por WhatsApp el archivo de mi nube».
 */
class CloudWebInfoAndShareTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    private val fp = CloudIndexPolicy.fingerprint(10, 5)
    private val looked = CloudFileRecord(
        "id", "r", "Music/Al/1.flac", 10, 5, CloudTags(title = "Song", artist = "Artist feat. Other", album = "Album"), fp, art = null, artFor = CloudIndexPolicy.artLookKey(10, 5),
    )

    private val albumSearch = """{"data":[
        {"id":"9","title":"Album (Deluxe)","cover_xl":"https://cdn/cover/deluxe/1000x1000.jpg","artist":{"name":"Artist"}},
        {"id":"7","title":"Album","cover_xl":"https://cdn/cover/abc/1000x1000.jpg","artist":{"name":"ARTÍST"}},
        {"id":"8","title":"Album","cover_xl":"https://cdn/cover/other/1000x1000.jpg","artist":{"name":"Somebody Else"}}]}"""

    @Test
    fun `only a song with no cover in the cloud, read and with an artist, asks the internet once per version`() {
        assertTrue(CloudIndexPolicy.needsWebLook(looked))
        assertFalse("the cloud has a cover", CloudIndexPolicy.needsWebLook(looked.copy(art = "k")))
        assertFalse("the cloud was not looked at yet", CloudIndexPolicy.needsWebLook(looked.copy(artFor = null)))
        assertFalse("no artist: never guessed", CloudIndexPolicy.needsWebLook(looked.copy(tags = CloudTags(title = "Song"))))
        assertFalse("asked already, a cover found", CloudIndexPolicy.needsWebLook(looked.copy(webFor = fp, web = CloudWebInfo(cover = "https://x/c.jpg"))))
        assertFalse("asked already with YouTube Music, nothing found", CloudIndexPolicy.needsWebLook(looked.copy(webFor = CloudIndexPolicy.webNoneKey(looked.size, looked.modTimeMs))))
        // Owner 2026-12-24 (YouTube Music): a song asked before it, with no cover found, is asked once more.
        assertTrue("asked before YouTube Music, no cover", CloudIndexPolicy.needsWebLook(looked.copy(webFor = fp)))
        val tried = looked.copy(webFor = CloudIndexPolicy.webDeezerKey(looked.size, looked.modTimeMs, 2))
        assertTrue("Deezer answered, YouTube Music still to ask: asked again", CloudIndexPolicy.needsWebLook(tried))
        assertTrue(CloudIndexPolicy.webDeezerOnly(tried))
        assertEquals(2, CloudIndexPolicy.webTries(tried))
        assertTrue(CloudIndexPolicy.webCurrent(tried))
        assertEquals("another version of the file starts over", 0, CloudIndexPolicy.webTries(tried.copy(size = 11)))
        assertTrue("the file changed", CloudIndexPolicy.needsWebLook(looked.copy(webFor = "old")))
        assertEquals(Int.MAX_VALUE, CloudIndexPolicy.webLookupLimit(userAsked = true))
        assertEquals(CloudIndexPolicy.MAX_WEB_LOOKUPS_PER_RUN, CloudIndexPolicy.webLookupLimit(userAsked = false))
    }

    @Test
    fun `the internet fills only what the file lacks, and the cloud's own cover wins`() {
        val rules = LocalArtistSplitRules.fromPreferences(null, null)
        val web = CloudWebInfo(cover = "https://cdn/cover/abc/1000x1000.jpg", album = "Web Album", year = 1999)
        val bare = looked.copy(tags = CloudTags(title = "Song", artist = "Artist"), web = web, webFor = fp)
        val t = CloudLibraryTracks.track(bare, rules, "Unknown")
        assertEquals("Web Album", t.albumName)
        assertEquals(1999, t.year)
        assertEquals(web.cover, t.thumbnailUrl)
        val tagged = CloudLibraryTracks.track(bare.copy(tags = CloudTags(title = "Song", artist = "Artist", album = "Mine", year = 2001)), rules, "Unknown")
        assertEquals("Mine", tagged.albumName)
        assertEquals(2001, tagged.year)
        assertEquals("file:///k.jpg", CloudLibraryTracks.track(bare.copy(art = "k"), rules, "Unknown") { "file:///$it.jpg" }.thumbnailUrl)
        val decoded = CloudLibraryCodec.decode(CloudLibraryCodec.encode(CloudLibraryState(files = listOf(bare)))).files.single()
        assertEquals(bare, decoded)
        assertEquals(1, CloudLibraryStats.of(CloudLibraryState(files = listOf(bare))).withCovers)
    }

    @Test
    fun `only sure matches - same artist and album or title, never another album's cover`() {
        assertEquals("Artist", CloudWebLookup.primaryArtist("Artist feat. Other"))
        assertEquals("Artist", CloudWebLookup.primaryArtist("Artist (feat. Other)"))
        // A band's own name is never cut: no «AC» for «AC/DC», no «Earth» for «Earth, Wind & Fire».
        for (band in listOf("AC/DC", "Earth, Wind & Fire", "Simon & Garfunkel", "Tyler, The Creator")) assertEquals(band, CloudWebLookup.primaryArtist(band))
        assertFalse(CloudWebLookup.sameArtist("Earth", "Earth, Wind & Fire"))
        assertTrue(CloudWebLookup.isVarious("Various Artists"))
        assertTrue(CloudWebLookup.sameArtist("ARTÍST", "Artist feat. Other"))
        assertFalse(CloudWebLookup.sameArtist("Artists", "Artist"))
        assertTrue(CloudWebLookup.sameTitle("Song (Remastered 2011)", "Song"))
        assertFalse(CloudWebLookup.sameTitle("Song 2", "Song"))
        assertTrue(CloudWebLookup.sameTitle("Album (Deluxe Edition)", "Album"))
        assertFalse("a live album is another album", CloudWebLookup.sameTitle("Album (Live)", "Album"))
        val album = CloudWebLookup.pickAlbum(CloudWebLookup.rows(albumSearch)!!, "Artist", "Album")!!
        assertEquals("the exact title first", "7", album.optString("id"))
        assertNull(CloudWebLookup.pickAlbum(CloudWebLookup.rows(albumSearch)!!, "Nobody", "Album"))
        // Deezer's placeholder (no image hash) is no cover.
        assertNull(CloudWebLookup.image("https://cdn/images/artist//1000x1000.jpg"))
        assertNull(CloudWebLookup.image("http://cdn/x.jpg"))
        // Two artists of that name: which one is meant is unknown.
        val twins = CloudWebLookup.rows("""{"data":[{"id":"1","name":"Artist","picture_xl":"https://p/1.jpg"},{"id":"2","name":"Artist","picture_xl":"https://p/2.jpg"}]}""")!!
        assertNull(CloudWebLookup.pickArtistPicture(twins, "Artist"))
        val duo = CloudWebLookup.rows("""{"data":[{"id":"1","name":"Simon & Garfunkel","picture_xl":"https://p/sg.jpg"},{"id":"2","name":"Simon","picture_xl":"https://p/s.jpg"}]}""")!!
        assertEquals("the full name first", "https://p/sg.jpg", CloudWebLookup.pickArtistPicture(duo, "Simon & Garfunkel"))
        assertNull("a quota answer is no result page", CloudWebLookup.rows("""{"error":{"code":4,"message":"Quota limit exceeded"}}"""))
        assertEquals(2004, CloudWebLookup.yearOf("""{"release_date":"2004-05-01"}"""))
        assertNull(CloudWebLookup.yearOf("""{"release_date":"0000-00-00"}"""))
    }

    @Test
    fun `an album's cover and year, else the artist's picture - a refusal stops, a failure is asked again`() = runBlocking {
        CloudWebLookup.quotaWaitMs = 1L
        val asked = ArrayList<String>()
        val answers = mapOf(
            "search/album" to albumSearch,
            "album/7" to """{"release_date":"2004-05-01"}""",
            "search/artist" to """{"data":[{"id":"1","name":"Artist","picture_xl":"https://p/a.jpg"}]}""",
        )
        val fetch: CloudWebFetch = { url, _ ->
            val key = url.substringAfter("api.deezer.com/")
            asked += key
            answers[key]?.let { 200 to it }
        }
        assertEquals(CloudWebInfo(cover = "https://cdn/cover/abc/1000x1000.jpg", year = 2004), CloudWebLookup.forAlbum(fetch, "Artist", "Album", needYear = true))
        assertEquals("no year asked when every song has one", listOf("search/album", "album/7", "search/album"),
            asked.also { CloudWebLookup.forAlbum(fetch, "Artist", "Album", needYear = false) })
        assertEquals("unknown album: the artist's picture", CloudWebInfo(cover = "https://p/a.jpg"), CloudWebLookup.forAlbum(fetch, "Artist", "Unknown LP", needYear = false))
        // Songs with no album tag: one album for every match = that album; several = the artist only.
        val one = """{"data":[{"title":"Song","artist":{"name":"Artist","picture_xl":"https://p/a.jpg"},"album":{"id":"7","title":"Album","cover_xl":"https://cdn/cover/abc/1000x1000.jpg"}}]}"""
        val two = """{"data":[{"title":"Song","artist":{"name":"Artist","picture_xl":"https://p/a.jpg"},"album":{"id":"7","title":"Album","cover_xl":"https://cdn/cover/abc/1000x1000.jpg"}},
            {"title":"Song","artist":{"name":"Artist","picture_xl":"https://p/a.jpg"},"album":{"id":"5","title":"Hits","cover_xl":"https://cdn/cover/hits/1000x1000.jpg"}}]}"""
        assertEquals(CloudWebInfo(cover = "https://cdn/cover/abc/1000x1000.jpg", album = "Album"), CloudWebLookup.forSong({ _, _ -> 200 to one }, "Artist", "Song", needYear = false))
        assertEquals(CloudWebInfo(cover = "https://p/a.jpg"), CloudWebLookup.forSong({ _, _ -> 200 to two }, "Artist", "Song", needYear = false))
        // Two Deezer artists of that name among the matches: no picture taken from them.
        val twins = two.replaceFirst("\"artist\":{\"name\":\"Artist\"", "\"artist\":{\"id\":\"1\",\"name\":\"Artist\"")
            .replaceFirst("\"artist\":{\"name\":\"Artist\"", "\"artist\":{\"id\":\"2\",\"name\":\"Artist\"")
        assertEquals(CloudWebInfo(), CloudWebLookup.forSong({ url, _ -> 200 to (if (url.endsWith("search/artist")) """{"data":[]}""" else twins) }, "Artist", "Song", needYear = false))
        assertNull("not answered: asked again next run", CloudWebLookup.forAlbum({ _, _ -> null }, "Artist", "Album", needYear = false))
        assertEquals("a compilation gets no artist picture", CloudWebInfo(), CloudWebLookup.forAlbum(fetch, "Various Artists", "Unknown LP", needYear = false))
        // A refusal is waited out and asked again: one refusal then an answer is an answer.
        var calls = 0
        val once: CloudWebFetch = { _, _ -> if (calls++ == 0) 429 to null else 200 to albumSearch }
        assertEquals("https://cdn/cover/abc/1000x1000.jpg", CloudWebLookup.forAlbum(once, "Artist", "Album", needYear = false)?.cover)
        for (refusal in listOf<Pair<Int, String?>>(429 to null, 403 to null, 200 to """{"error":{"code":4}}""")) {
            try {
                CloudWebLookup.forAlbum({ _, _ -> refusal }, "Artist", "Album", needYear = false)
                fail("a refusal must stop the pass: $refusal")
            } catch (e: CloudWebLookup.Limited) {
            }
        }
    }

    @Test
    fun `the index asks the internet after reading the tags, on Wi-Fi, and a song keeps it`() {
        val indexer = main("cloud/CloudLibraryIndexer.kt")
        val online = indexer.indexOf("if (!metered && !webStopped && !isMetered()) {\n            // Written every [STORE_EVERY_MS] too")
        assertTrue("after the tags are read", online > indexer.indexOf("readOne(record, serves.getValue(record.remote)"))
        assertTrue(online < indexer.indexOf("outcome = apply(seenAll, records, records, settled, mayDelete = trigger != Trigger.APP_START)"))
        assertTrue(indexer.contains("seenAll.filter { CloudIndexPolicy.needsWebLook(it, knownArtists) }"))
        assertTrue(indexer.contains("} catch (e: CloudWebLookup.Limited) {\n                stopped = true\n                break\n            }"))
        // No network or Deezer down: a few lookups with no answer end the pass; mobile data meanwhile too.
        assertTrue(indexer.contains("if (failedInARow >= MAX_FAILED_IN_A_ROW) {\n                stopped = true\n                break"))
        assertTrue(indexer.contains("if (done % CHECK_NETWORK_EVERY == 0 && done > 0 && !stillUnmetered()) break"))
        assertTrue("carried from run to run", indexer.contains("(previous ?: moved[id])?.web, (previous ?: moved[id])?.webFor,"))
    }

    @Test
    fun `a cloud song is shared as its file, never a link`() {
        // Row 893 holds: the link and YouTube-export entry points still refuse a cloud id.
        assertTrue(main("utils/LocalMediaIntents.kt").contains("if (songId.isBlank() || songId.isCloudMediaId()) return false"))
        assertTrue(main("ui/newui/AuraPlayer.kt").contains("iad1tya.echo.music.cloud.CloudShare.share(context, meta.id)"))
        assertTrue(main("ui/newui/AuraPlayerMenu.kt").contains("iad1tya.echo.music.cloud.CloudShare.share(context, mediaMetadata.id)"))
        assertTrue(main("ui/menu/SongMenu.kt").contains("iad1tya.echo.music.cloud.CloudShare.share(context, song.id)"))
        val share = main("cloud/CloudShare.kt")
        assertTrue("from the phone when whole there", share.contains("CloudPlayback.isComplete(downloads, songId) || CloudPlayback.isComplete(listen, songId)"))
        assertTrue(share.contains("CloudPlayback.cacheChain(downloads, listen).createDataSource()"))
        assertTrue("from the cloud, never through the listen cache", share.contains("CloudLoopbackDataSource.Factory(forPlayer = false).createDataSource()"))
        assertTrue(share.contains("putExtra(Intent.EXTRA_STREAM, uri)"))
        val paths = File(root, "app/src/main/res/xml/provider_paths.xml").readText()
        assertTrue(paths.contains("name=\"shared_audio\"\n        path=\"shared_audio/\""))
    }

    @Test
    fun `a song with no cover asks the internet as the import goes, not only once every file is read`() {
        // Owner 2026-12-23: «lo que está en la biblioteca de mi nube sale sin portada».
        val indexer = main("cloud/CloudLibraryIndexer.kt")
        val reads = indexer.substringAfter("readOne(record, serves.getValue(record.remote)").substringBefore("// Step 2b")
        assertTrue("each batch, on Wi-Fi, within the run's budget", reads.contains("if (!metered && !webStopped && webBudget > 0 && !isMetered()) {"))
        assertTrue("the songs played first, then this batch, then earlier runs' songs",
            reads.contains("seenAll.filter {\n                        CloudIndexPolicy.needsWebLook(it, known) && (it.id in played || (it.remote to it.folder) !in unreadFolders)\n                    }\n                        .sortedBy { if (it.id in played) 0 else if (it.id in fresh) 1 else 2 }"))
        assertTrue("one batch's worth at a time, Deezer only (YouTube Music is paced: step 2b)", reads.contains("minOf(webBudget, CloudIndexPolicy.TAG_BATCH), ytmLimit = 0,"))
        assertTrue("counted against the budget", reads.contains("webBudget -= asked.asked"))
        assertTrue("a refusal or no answer stops it for the run", reads.contains("webStopped = asked.stopped"))
        assertTrue("an album with files still to read waits for them", reads.contains("val unreadFolders = toRead.drop((batchIndex + 1) * CloudIndexPolicy.TAG_BATCH)"))
        assertTrue("its progress is shown", reads.contains("_progress.value = Progress(Step.ONLINE, songs = seenAll.size, read = done, toRead = total)"))
        val lookup = main("cloud/CloudWebLookup.kt")
        assertTrue("«X Feat Y» is looked up again under X", lookup.contains("if (pickAlbum(found, artist, album) == null && main != artist) found = search("))
        assertTrue(lookup.contains("if (matchingTracks(found, artist, title).isEmpty() && main != artist) found = search("))
        assertTrue("written with the batch (library rows too)", reads.contains("asked.updated.forEach { unwritten[it.id] = it }"))
        assertTrue("step 2b spends what is left", indexer.substringAfter("// Step 2b").contains("                webBudget,\n                ytmLimit = YTM_GROUPS_PER_RUN,\n                stillUnmetered"))
        assertTrue(indexer.contains("return Asked(updated, wanting.size - settled, asked = done, stopped = stopped)"))
    }

    private class FakeYtm(val songs: List<YtmSong>?, val artists: List<YtmArtist>?) : CloudYtmSearch {
        val asked = ArrayList<String>()

        override suspend fun songs(query: String): List<YtmSong>? = songs.also { asked += "song:$query" }

        override suspend fun artists(query: String): List<YtmArtist>? = artists.also { asked += "artist:$query" }
    }

    @Test
    fun `YouTube Music - the song's own cover first, then the artist's picture, sure matches only`() {
        // Owner 2026-12-24: «si las canciones de mi nube no tienen portada, que las busque en YouTube Music, ya sea de la canción o del artista».
        val big = "https://lh3.googleusercontent.com/abc=w1200-h1200-p-l90-rj"
        assertEquals(big, CloudWebLookup.bigYouTubeImage("https://lh3.googleusercontent.com/abc=w120-h120-l90-rj"))
        assertNull("https only", CloudWebLookup.bigYouTubeImage("http://lh3.googleusercontent.com/abc=w120-h120"))
        assertEquals(big, CloudWebLookup.bigYouTubeImage("https://lh3.googleusercontent.com/abc=s120"))
        assertNull("a video frame is no cover", CloudWebLookup.bigYouTubeImage("https://i.ytimg.com/vi/x/hqdefault.jpg"))
        val avatar = "https://yt3.ggpht.com/tok=s88-c-k-c0x00ffffff-no-rj"
        assertEquals("a ggpht avatar as it is", avatar, CloudWebLookup.bigYouTubeImage(avatar))
        val thumb = "https://lh3.googleusercontent.com/abc=w60-h60-l90-rj"
        runBlocking {
            val ytm = FakeYtm(
                listOf(
                    YtmSong("Otra canción", listOf("Baby Nory"), "Disco", thumb),
                    YtmSong("Deja la Maldad", listOf("Baby Nory", "Ale"), "Deja la Maldad", thumb),
                ),
                null,
            )
            val song = CloudWebLookup.songOnYouTubeMusic(ytm, "Baby Nory Feat Ale", "Deja la Maldad", album = null)
            assertEquals(big, song?.cover)
            assertNull("only the cover: the album stays Deezer's", song?.album)
            assertEquals("searched under the main artist", listOf("song:Deja la Maldad Baby Nory"), ytm.asked)
            assertNull("another artist's song is not it", CloudWebLookup.songOnYouTubeMusic(FakeYtm(listOf(YtmSong("Deja la Maldad", listOf("Otro"), null, thumb)), null), "Baby Nory", "Deja la Maldad", null))
            assertNull("an album song takes it only from that album", CloudWebLookup.songOnYouTubeMusic(ytm, "Baby Nory", "Deja la Maldad", album = "Otro disco"))
            assertNull("not answered", CloudWebLookup.songOnYouTubeMusic(FakeYtm(null, null), "Baby Nory", "Deja la Maldad", null))

            assertEquals(big, CloudWebLookup.artistOnYouTubeMusic(FakeYtm(null, listOf(YtmArtist("Baby Nory", thumb), YtmArtist("Baby", thumb))), "Baby Nory"))
            assertNull("two of that name: none", CloudWebLookup.artistOnYouTubeMusic(FakeYtm(null, listOf(YtmArtist("Baby Nory", thumb), YtmArtist("Baby Nory", thumb))), "Baby Nory"))
            assertNull("no compilation picture", CloudWebLookup.artistOnYouTubeMusic(FakeYtm(null, listOf(YtmArtist("Various Artists", thumb))), "Various Artists"))
        }
        val indexer = main("cloud/CloudLibraryIndexer.kt")
        assertTrue("the song on YouTube Music first", indexer.contains("val onYtm = if (asksYtm) CloudWebLookup.songOnYouTubeMusic(ytm, artist, title, album) else null"))
        assertTrue("Deezer still fills the album and the year", indexer.contains("else -> onYtm.copy(album = deezer?.album, year = deezer?.year)"))
        assertTrue("Deezer not answering keeps nothing as final", indexer.contains("deezerAsked && deezer == null -> null"))
        assertTrue("Deezer's answer shown, final once YouTube Music answered or after a few runs",
            indexer.contains("val final = (asksYtm && !ytmUnanswered) || tries >= CloudIndexPolicy.WEB_TRIES"))
        assertTrue("YouTube Music failing leaves Deezer alone for the run", indexer.contains("val asksYtm = withYtm && ytmFailedInARow < MAX_FAILED_IN_A_ROW"))
        assertTrue("a few YouTube Music groups per run", indexer.contains("ytmLimit = YTM_GROUPS_PER_RUN,"))
        assertTrue("within the app's shared budget (row 1702)", indexer.contains("AuraOwnState.budget.tryTake(reserve = YTM_RESERVE)"))
        assertTrue("a long run keeps what it was told", indexer.contains("storeSome = store,"))
        assertTrue("a swallowed cancellation is checked", indexer.contains("currentCoroutineContext().ensureActive()\n                    if (it == null) ytmUnanswered = true"))
        assertTrue("12 searches a minute (row 1702)", main("cloud/CloudWebLookup.kt").contains("private const val YTM_PACE_MS = 5_000L"))
        assertTrue("never with the user's account", indexer.contains("YouTube.SearchFilter.FILTER_SONG, anonymous = true") && indexer.contains("YouTube.SearchFilter.FILTER_ARTIST, anonymous = true"))
        assertTrue("the artist's picture from YouTube Music before Deezer's", main("cloud/CloudWebLookup.kt").contains("if (ytm != null) artistOnYouTubeMusic(ytm, artist)?.let { return CloudWebInfo(cover = it) }"))
    }
}
