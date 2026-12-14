package iad1tya.echo.music.viewmodels

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import iad1tya.echo.music.utils.ItunesAlbumHit
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1222 (owner 2026-12-14: Lauren Daigle's page shows the 8-clip «Lauren Daigle» instead of her 23-song album; «a saber cuántos
 * artistas más le pasa lo mismo»). Fixtures measured on 2026-12-14 against the public iTunes Search / Lookup API (no network here):
 * `term=Lauren+Daigle&entity=album&attribute=artistTerm&country=us` (artist 722177758) and `lookup?id=1830512736,1694346740&entity=song`.
 */
class EditionSearchBudgetTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").exists() }

    /** Her multi-track iTunes releases (title, track count), as the store lists them. */
    private val itunes = listOf(
        "Behold: The Complete Set (Bonus Video Version)" to 20, "Lauren Daigle" to 23, "Look Up Child (Deluxe Edition)" to 17,
        "Look Up Child" to 13, "How Can It Be" to 12, "Behold" to 10, "How Can It Be (Deluxe Edition)" to 17,
        "Lauren Daigle (Instrumental)" to 23, "Apple Music Nashville Sessions" to 8, "Sessions" to 8, "Behold: The Complete Set" to 15,
        "Behold (Instrumental)" to 14, "Lauren Daigle TikTok Bundle" to 8,
    )

    /** The 8 clips (seconds) of the TikTok bundle, Apple 1830512736 — YouTube Music lists it as «Lauren Daigle». */
    private val bundle = listOf(
        30 to "Saint Ferdinand (feat. Jon Batiste & Natalie Hemby)", 23 to "New", 43 to "To Know Me", 63 to "Kaleidoscope Jesus",
        64 to "Valuable", 51 to "Don’t Believe Them", 26 to "Ego", 38 to "These Are The Days",
    )

    /** The 23 songs of the album, Apple 1694346740 (OLAK5uy_najTWGIp_CsLnFzUd2rKBAN3MVU80SnCw on YouTube Music). */
    private val album = listOf(
        258 to "Thank God I Do", 257 to "Saint Ferdinand (feat. Jon Batiste & Natalie Hemby)", 176 to "New", 191 to "Waiting",
        211 to "To Know Me", 234 to "Kaleidoscope Jesus", 269 to "Valuable", 226 to "Don't Believe Them", 208 to "Ego",
        230 to "These Are The Days", 242 to "Salvation Mountain (feat. Gary Clark Jr.)", 289 to "Back To Me", 200 to "21 Days",
        249 to "Love Me Still", 57 to "Interlude #1", 213 to "Turbulent Skies", 154 to "Sometimes", 53 to "Interlude #2",
        188 to "Inherited", 221 to "He’s Never Gunna Change", 208 to "Be Okay", 54 to "Interlude #3", 220 to "You’re All I’ll Take With Me",
    )

    @Test
    fun `row 1222 - the page's own probes alone spend the four reads on Lauren Daigle's page`() {
        val floors = buildFloorTracks(itunes)
        // The bundle is its own iTunes title, so «Lauren Daigle» is floored by the album (23), and the bundle's tile is probed first.
        assertEquals(23, floors[plainKey(reconKey("Lauren Daigle"))])
        // Her shelved albums iTunes floors: every one is a probe of the page («wanted»), more than the page's four reads.
        val shelf = listOf("Lauren Daigle", "Behold: The Complete Set", "Look Up Child", "How Can It Be", "Behold", "Sessions")
        val floored = shelf.filter { floors[plainKey(reconKey(it))] != null }
        assertEquals(shelf, floored)
        assertTrue(floored.size >= 4)
        assertEquals(shelf.first(), floored.maxByOrNull { floors[plainKey(reconKey(it))] ?: 0 })
    }

    @Test
    fun `row 1222 - the bundle fails, the album passes, so a search that can read one hit finds it`() {
        val failing = ArtistItemsViewModel.qualityOf(bundle)
        assertFalse(failing.basicOk)
        assertTrue(looksLikeClipBundle(bundle.map { it.first }))
        val real = ArtistItemsViewModel.qualityOf(album)
        assertTrue(real.basicOk)
        assertFalse(looksLikeClipBundle(album.map { it.first }))
        // What betterEditionAnswer demands of a hit it could read: complete against the iTunes floor, at least as many songs.
        assertTrue(isComplete(real, buildFloorTracks(itunes)[plainKey(reconKey("Lauren Daigle"))]) && real.songCount >= failing.songCount)
        // The page's edition score shows the album over the bundle once both are known.
        assertTrue(editionRank(real) > editionRank(failing))
        assertTrue(editionRank(real) > editionRank(null))
    }

    @Test
    fun `row 1222 - row 1221's identity check keeps Lauren Daigle's own catalogue`() {
        val hits = itunes.map { (title, count) -> ItunesAlbumHit(title = title, trackCount = count, artistId = "722177758", artistName = "Lauren Daigle") }
        // What her page lists: the bundle's «Lauren Daigle» proves nothing (it is her name), the other albums do.
        val own = listOf("Lauren Daigle", "Look Up Child", "How Can It Be", "Behold", "Thank God I Do", "You Say")
        assertEquals(hits, provenCatalogue(hits, own, "Lauren Daigle"))
    }

    @Test
    fun `row 1222 - each better-edition search of the artist page reads with its own budget`() {
        val page = File(root, "app/src/main/kotlin/com/music/echo/viewmodels/ArtistViewModel.kt").readText()
        assertTrue(page.contains("val searchReads = java.util.concurrent.atomic.AtomicInteger(0)"))
        assertTrue(page.contains("ArtistItemsViewModel.betterEditionAnswer(album, quality, name, artistId, searchReads, BETTER_EDITION_READS)"))
        assertTrue(page.contains("private const val BETTER_EDITION_READS = 3"))
        // Fourth review: an album with no proven floor yet, or no answer, is asked again by the next run (the catalogue's or the proof's
        // arrival) — before, it stayed asked with nothing found for the whole visit; the catalogue is read even when a verdict is known.
        // Fifth review: the floor as it is when the album is released (not as the pass began), and asked again at once when one came
        // between the check and the release.
        assertTrue(page.contains("if (ArtistItemsViewModel.editionFloor(album, name, artistId) == null) {\n                    editionsAsked -= album.browseId\n" +
            "                    if (ArtistItemsViewModel.editionFloor(album, name, artistId) != null) {"))
        assertFalse(page.contains("if (floors[plainKey(reconKey(album.title))] == null) {\n                    editionsAsked -= album.browseId"))
        assertTrue(page.contains("if (answer.isFailure) editionsAsked -= album.browseId"))
        assertTrue(page.contains("if (name.isNotEmpty() && shelved.isNotEmpty() && !editionCatalogueAsked && ArtistHomonyms.knownCatalogue(name).isEmpty()) {"))
        assertTrue(page.contains("withContext(Dispatchers.Main.immediate) { probeEditions(probedSections ?: sections) }"))
        assertTrue(page.contains("        if (known.isEmpty() && candidates.isEmpty()) return\n"))
        // Before: the search read from what the probes left — nothing on a page with four floored albums.
        assertFalse(page.contains("betterEdition(album, quality, name, artistId, editionReads, MAX_EDITION_READS)"))
        // The probes keep their own cap; the searches keep theirs. Review: a candidate past the cap is not counted.
        assertTrue(page.contains("if (editionReads.incrementAndGet() > MAX_EDITION_READS) {\n                    editionReads.decrementAndGet()\n                    break"))
        assertFalse(page.contains(".filter { editionReads.incrementAndGet() <= MAX_EDITION_READS }"))
        assertTrue(page.contains("if (betterEditionsAsked.incrementAndGet() > MAX_BETTER_EDITION_SEARCHES) break"))
        // Review: the suspects first, an album the phone keeps judged with no read, the floors only from a proven catalogue, and only
        // an album of clips searched for.
        assertTrue(page.contains("editionProbeOrder(candidates.filter { it.browseId !in localIds }, repeatedIds, floors, keptCounts)"))
        assertTrue(page.contains("ArtistItemsViewModel.noteAlbumDurations(album.browseId, songs.map { it.song.duration to it.song.title })"))
        // Second review: the page's own proof is the shelves YouTube Music sent for his channel ([sentSections]), never those drawn.
        assertTrue(page.contains("buildFloorTracks(ArtistHomonyms.provenKnownCatalogue(artistId, name, pageProof(sentSections)).map { it.title to it.trackCount })"))
        assertFalse(page.contains("ArtistExtraSources.ownTitlesOf(artistPage?.sections"))
        assertTrue(page.contains("if (!quality.clipBundle || quality.songCount < 2 || album.browseId in AlbumEditions.all.value) continue"))
        val list = File(root, "app/src/main/kotlin/com/music/echo/viewmodels/ArtistItemsViewModel.kt").readText()
        assertTrue(list.contains("buildFloorTracks(ArtistHomonyms.provenKnownCatalogue(artistId, artistName).map { it.title to it.trackCount })"))
        assertTrue(list.contains("val hits = editionCandidates(album, page.items, artistName, artistId)"))
        assertTrue(list.contains("acceptsEdition(quality, failing, floor)"))
        assertTrue(list.contains("val album = pickEdition(matches, floorTracks[target], target, target in itunesAlbums) { albumQualityCache[it] }"))
        assertTrue(list.contains("val itunesAlbums: Set<String> = buildAlbumTitles(itunesPairs)"))
        // Third review: with no proven floor the album page records no other edition (nor spends a search on it). Fourth review: and
        // never a definite «none» — asked again (the album page's retries) once the catalogue or the proof arrives.
        assertTrue(list.contains("if (floor == null) return Result.failure(IllegalStateException(\"no proven floor yet\"))"))
        assertFalse(list.contains("Result.success(null)"))
        assertTrue(list.contains("floor != null && isComplete(quality, floor) && quality!!.songCount >= failing.songCount"))
        // Second review: nor is a single the last resort for an album; an album with unknown durations is read, not judged.
        assertTrue(list.contains("val lastResort = matches.firstOrNull { !singleForAlbum(it, target in itunesAlbums) }?.let { key to (it as YTItem) }"))
        assertTrue(list.contains("if (songs.size < 2 || songs.any { it.first <= 0 }) null else cacheAlbumVerdict(browseId, qualityOf(songs))"))
        val search = File(root, "innertube/src/main/kotlin/com/music/innertube/pages/SearchPage.kt").readText()
        assertTrue(search.contains("typeText = secondaryLine.getOrNull(0)?.firstOrNull()?.text,"))
        // The album page already had its own: the same three reads.
        val albumPage = File(root, "app/src/main/kotlin/com/music/echo/viewmodels/AlbumViewModel.kt").readText()
        assertTrue(albumPage.contains("private const val BETTER_EDITION_READS = 3"))
        // Fourth review: from any entry (search, library, player) the album page reads the catalogue and takes the proof from his page
        // (this session's, the phone's, or the one it reads itself) before it asks.
        // Fifth review: at the same time — the search and its reads, the two stores, the proof — within the page's wait.
        val look = albumPage.substringAfter("private fun lookForBetterEdition(").substringBefore("answered = answer.isSuccess")
        assertTrue(look.contains("val hits = async {\n                    ArtistItemsViewModel.readEditionHits("))
        assertTrue(look.contains("val proof = async {"))
        assertTrue(look.contains("val artistPage = artistPageCache[artistId] ?: ArtistPageCache.load(context, artistId)"))
        assertTrue(look.contains("shownArtistPage.first { it?.first == artistId }"))
        assertTrue(look.contains("ArtistItemsViewModel.noteEditionProof(artistId, artistPage)"))
        assertTrue(look.contains("ArtistItemsViewModel.readEditionCatalogue(artist.name) { floor() != null }\n" +
            "                if (floor() == null) proof.await() else proof.cancel()\n" +
            "                val answer = ArtistItemsViewModel.answerEdition(hits.await(), quality, floor())"))
        assertFalse(look.contains("catalogue.join()"))
        // The stores at the same time, the wait ending once the floor is there; the album page's retries search once.
        assertTrue(list.contains("async { runCatching { ArtistHomonyms.catalogue(artistName, store, paced = false) } }"))
        assertFalse(list.contains("ArtistHomonyms.stores().forEach { store -> runCatching { ArtistHomonyms.catalogue(artistName, store, paced = false) } }"))
        assertTrue(list.contains("val hits = editionHitsCache[album.browseId] ?: run {"))
        assertTrue(albumPage.contains("shownArtistPage.value = firstArtistId to artistPage"))
        assertTrue(list.contains("page.sections.filterNot { it.title.equals(\"Videos oficiales\", ignoreCase = true) },"))
    }

    private val laurenId = "UCLaurenDaigle"
    private fun tile(id: String, title: String, year: Int?, artist: String = "Lauren Daigle", artistId: String? = laurenId) =
        AlbumItem(browseId = id, playlistId = "OLAK$id", title = title, artists = listOf(Artist(artist, artistId)), year = year, thumbnail = "")

    /** YouTube Music's tiles: the bundle (Apple's «Lauren Daigle TikTok Bundle», titled «Lauren Daigle») and the album, both 2023. */
    private val bundleTile = tile("MPREb_bundle", "Lauren Daigle", 2023)
    private val albumTile = tile("MPREb_album", "Lauren Daigle", 2023)

    @Test
    fun `row 1222 - the bundle's search finds the album and its tile opens it, by the same rules as the app`() {
        assertEquals("Lauren Daigle Lauren Daigle", ArtistItemsViewModel.editionQuery("Lauren Daigle", bundleTile))
        // What such a search may bring ([NO VERIFICADO]: YouTube Music's own answer could not be read here) — every kind of hit the
        // filters exist for: the bundle itself, its instrumental, a remix and a sped-up record of the same title and year, another
        // artist's «Lauren Daigle», another year, another of her albums, her Christmas single.
        val hits = listOf(
            bundleTile,
            tile("MPREb_instr", "Lauren Daigle (Instrumental)", 2023),
            tile("MPREb_remix", "Lauren Daigle (Remixes)", 2023),
            tile("MPREb_sped", "Lauren Daigle (Sped Up)", 2023),
            tile("MPREb_tribute", "Lauren Daigle", 2023, artist = "Piano Tribute Players", artistId = "UCtribute"),
            // Row 1221 (fourth review): a namesake credited by the same name, with another channel.
            tile("MPREb_namesake", "Lauren Daigle", 2023, artistId = "UCanotherLauren"),
            tile("MPREb_old", "Lauren Daigle", 2019),
            tile("MPREb_luc", "Look Up Child", 2018),
            tile("MPREb_xmas", "Lauren Daigle with The Preservation Hall Jazz Band Christmas", 2026),
            albumTile,
        )
        assertEquals(listOf(albumTile), ArtistItemsViewModel.editionCandidates(bundleTile, hits, "Lauren Daigle", laurenId))
        val floor = buildFloorTracks(itunes)[plainKey(reconKey(bundleTile.title))]
        val failing = ArtistItemsViewModel.qualityOf(bundle)
        assertTrue(ArtistItemsViewModel.acceptsEdition(ArtistItemsViewModel.qualityOf(album), failing, floor))
        assertFalse("an unread hit is no edition", ArtistItemsViewModel.acceptsEdition(null, failing, floor))
        assertFalse("not the bundle again", ArtistItemsViewModel.acceptsEdition(failing, failing, floor))
        // Third review: no proven floor (the album opened without his page: no proof), no edition — a 10-of-23 upload would pass.
        assertFalse(ArtistItemsViewModel.acceptsEdition(ArtistItemsViewModel.qualityOf(album.take(10)), failing, null))
        assertFalse(ArtistItemsViewModel.acceptsEdition(ArtistItemsViewModel.qualityOf(album), failing, null))
        // Fifth review: the album page's answer on hits read beforehand — never «none» without a floor, never without judging them all.
        val read = Result.success(listOf(bundleTile to failing, albumTile to ArtistItemsViewModel.qualityOf(album)))
        assertEquals(albumTile, ArtistItemsViewModel.answerEdition(read, failing, floor).getOrNull())
        assertTrue("no floor: asked again", ArtistItemsViewModel.answerEdition(read, failing, null).isFailure)
        assertTrue("a hit not judged", ArtistItemsViewModel.answerEdition(Result.success(listOf(albumTile to null)), failing, floor).isFailure)
        assertTrue("no search answer", ArtistItemsViewModel.answerEdition(Result.failure(IllegalStateException()), failing, floor).isFailure)
        assertEquals(Result.success(null), ArtistItemsViewModel.answerEdition(Result.success(listOf(bundleTile to failing)), failing, floor))
        // Found, it is recorded: the tile on the artist page and the album page open the album.
        AlbumEditions.record(bundleTile, albumTile)
        assertEquals(albumTile.browseId, AlbumEditions.openId(bundleTile.browseId))
        val shelf = com.music.innertube.pages.ArtistSection(title = "Albums", items = listOf(bundleTile, tile("MPREb_luc", "Look Up Child", 2018)), moreEndpoint = null)
        val drawn = AlbumEditions.withBetterSections(listOf(shelf), AlbumEditions.all.value).single().items
        assertEquals(listOf("MPREb_album", "MPREb_luc"), drawn.map { it.id })
        // Review: a remix, a sped-up or slowed record of the same title and year is never that edition.
        val other = tile("MPREb_other", "Lauren Daigle", 2023)
        AlbumEditions.record(other, tile("MPREb_slowed", "Lauren Daigle (Slowed + Reverb)", 2023))
        assertEquals("MPREb_other", AlbumEditions.openId("MPREb_other"))
        assertFalse(AlbumEditions.sameRelease(bundleTile, tile("MPREb_remix", "Lauren Daigle (Remixes)", 2023)))
        assertTrue(AlbumEditions.sameRelease(tile("r1", "X (Remixes)", 2020), tile("r2", "X (Remix)", 2020)))
    }

    @Test
    fun `row 1222 - Ver todos takes the album, not a longer title or the bundle, and shows it in the bundle's place`() {
        val target = plainKey(reconKey("Lauren Daigle"))
        val floor = buildFloorTracks(itunes)[target]
        val xmas = tile("MPREb_xmas", "Lauren Daigle with The Preservation Hall Jazz Band Christmas", 2026)
        // Phase A probed the bundle (it fails); the album and the single are not known yet.
        val known = mapOf(bundleTile.browseId to ArtistItemsViewModel.qualityOf(bundle))
        val matches = listOf(xmas, bundleTile, albumTile)
        assertEquals(albumTile, pickEdition(matches, floor, target, true) { known[it] })
        // Before, the first hit not known to fail was taken: the single, which then failed the floor and left the bundle the best.
        assertEquals(xmas, matches.firstOrNull { known[it.browseId] == null })
        // An edition known to pass is taken first, wherever it stands.
        val passed = known + (albumTile.browseId to ArtistItemsViewModel.qualityOf(album))
        assertEquals(albumTile, pickEdition(listOf(bundleTile, xmas, albumTile), floor, target, true) { passed[it] })
        // Every hit known to fail: none (the community lists are looked at).
        assertEquals(null, pickEdition(listOf(bundleTile), floor, target, true) { known[it] })
        // The list shows one «Lauren Daigle» 2023: the album, in the bundle's place.
        val listed = iad1tya.echo.music.ui.screens.artist.ArtistDiscography.dedupeReleases(listOf(bundleTile, tile("MPREb_luc", "Look Up Child", 2018), albumTile)) {
            editionRank(passed[it.browseId])
        }
        assertEquals(listOf("MPREb_album", "MPREb_luc"), listed.map { it.id })
    }

    @Test
    fun `row 1222 - the artist page reads the suspects first and searches only for an album of clips`() {
        // Constructed: five albums iTunes floors; the phone keeps «Short» with 6 songs of a 12-song floor (a cut upload or a bundle).
        val floors = mapOf("big one" to 30, "big two" to 25, "big three" to 20, "big four" to 15, "short" to 12)
        val tiles = listOf("Big One", "Big Two", "Big Three", "Big Four", "Short").mapIndexed { i, t -> tile("MPREb_$i", t, 2020 + i) }
        val order = editionProbeOrder(tiles, emptySet(), floors, mapOf("MPREb_4" to 6))
        assertEquals("MPREb_4", order.first().browseId)
        assertEquals(listOf("MPREb_0", "MPREb_1", "MPREb_2"), order.drop(1).take(3).map { it.browseId })
        // A repeated title still goes first; a count that is not far below the floor is no suspect.
        assertEquals("MPREb_3", editionProbeOrder(tiles, setOf("MPREb_3"), floors, mapOf("MPREb_4" to 6)).first().browseId)
        assertEquals("MPREb_0", editionProbeOrder(tiles, emptySet(), floors, mapOf("MPREb_4" to 11)).first().browseId)
        // The bundle is an album of clips; a real album failing only for a short «Reprise» is not looked past.
        assertTrue(ArtistItemsViewModel.qualityOf(bundle).clipBundle)
        val reprise = album.take(12).map { it.first to it.second } + (45 to "Valuable (Reprise)")
        val withReprise = ArtistItemsViewModel.qualityOf(reprise)
        assertFalse(withReprise.basicOk)
        assertFalse(withReprise.clipBundle)
        assertFalse(ArtistItemsViewModel.qualityOf(album).clipBundle)
    }

    @Test
    fun `row 1222 second review - a same-titled single is never the album's edition`() {
        val target = plainKey(reconKey("Lauren Daigle"))
        val floor = buildFloorTracks(itunes)[target]
        // YouTube titles a single without «- Single»: it ties with the album as an exact title; the search line says what it is.
        val single = tile("MPREb_single", "Lauren Daigle", 2023).copy(typeText = "Single")
        val typedAlbum = albumTile.copy(typeText = "Album")
        val known = mapOf(bundleTile.browseId to ArtistItemsViewModel.qualityOf(bundle))
        assertTrue("iTunes lists «Lauren Daigle» as an album", target in buildAlbumTitles(itunes))
        assertEquals(typedAlbum, pickEdition(listOf(single, bundleTile, typedAlbum), floor, target, true) { known[it] })
        assertTrue(singleForAlbum(single, true))
        assertTrue(singleForAlbum(single.copy(typeText = "Sencillo"), true))
        // Only the single left: none (the community lists are looked at), never the single.
        assertEquals(null, pickEdition(listOf(single, bundleTile), floor, target, true) { known[it] })
        // Third review: by iTunes' naming, not a song count — an EP of 5 YouTube types «Single» may be its edition; an unknown type
        // excludes nothing.
        val ep = listOf("Look Up Child (Remixes) - EP" to 5)
        assertTrue(buildAlbumTitles(ep).isEmpty())
        assertFalse(singleForAlbum(single, false))
        assertEquals(single, pickEdition(listOf(single), 5, target, false) { null })
        assertFalse(singleForAlbum(single.copy(typeText = "シングル"), true))
        assertEquals(single, pickEdition(listOf(single), 1, target, false) { null })
        // Among exact titles known to pass, the one with more songs.
        val small = tile("MPREb_small", "Lauren Daigle", 2023)
        val passed = mapOf(small.browseId to AlbumQuality(23, true), albumTile.browseId to AlbumQuality(25, true))
        assertEquals(albumTile, pickEdition(listOf(small, albumTile), floor, target, true) { passed[it] })
    }

    @Test
    fun `row 1222 second review - an album the phone keeps without durations is read, not failed`() {
        // A song saved but never played keeps -1: no verdict, so «Ver todos» never replaces a good album for it.
        val unplayed = album.map { -1 to it.second }
        assertEquals(null, ArtistItemsViewModel.noteAlbumDurations("MPREb_unplayed_1222", unplayed))
        assertEquals(null, ArtistItemsViewModel.knownAlbumQuality("MPREb_unplayed_1222"))
        assertEquals(null, ArtistItemsViewModel.noteAlbumDurations("MPREb_half_1222", album.mapIndexed { i, s -> (if (i % 2 == 0) s.first else -1) to s.second }))
        assertEquals(null, ArtistItemsViewModel.noteAlbumDurations("MPREb_one_1222", album.take(1)))
        assertTrue(ArtistItemsViewModel.noteAlbumDurations("MPREb_whole_1222", album)?.basicOk == true)
        assertFalse(ArtistItemsViewModel.noteAlbumDurations("MPREb_clips_1222", bundle)?.basicOk ?: true)
    }
}
