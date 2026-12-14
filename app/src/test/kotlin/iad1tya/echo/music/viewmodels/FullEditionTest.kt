package iad1tya.echo.music.viewmodels

import com.music.innertube.models.Album
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1262 (owner 2026-12-14, beta 19, third report: «Lauren Daigle» still opens her 8-clip TikTok bundle instead of her 23-song album;
 * «El problema no solo pasa con ese artista, así que quiero una solución general»). The general rule ([FullEdition]) that takes a full
 * edition without the artist's iTunes catalogue, the answer kept on the phone, and the pins that wire it to the album page.
 * Fixtures: the songs of EditionSearchBudgetTest (Apple 1830512736 / 1694346740, measured 2026-12-14); the ids are made up.
 */
class FullEditionTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").exists() }

    private fun source(path: String) = File(root, path).readText()

    private val channel = "UCdaigleChannel0000000000"
    private val daigle = Artist("Lauren Daigle", channel)

    private fun album(id: String, title: String = "Lauren Daigle", year: Int? = 2023, artists: List<Artist> = listOf(daigle)) =
        AlbumItem(browseId = id, playlistId = "OLAK5uy_$id", title = title, artists = artists, year = year, thumbnail = "")

    /** The bundle as YouTube Music lists it: «Lauren Daigle», 2023, 8 clips of 23–64 s. */
    private val bundle = album("MPREb_bundle")
    private val bundleSongs = listOf(
        30 to "Saint Ferdinand (feat. Jon Batiste & Natalie Hemby)", 23 to "New", 43 to "To Know Me", 63 to "Kaleidoscope Jesus",
        64 to "Valuable", 51 to "Don’t Believe Them", 26 to "Ego", 38 to "These Are The Days",
    )

    /** The 23 songs of the album (three interludes of ~55 s), OLAK5uy_najTWGIp_CsLnFzUd2rKBAN3MVU80SnCw on YouTube Music. */
    private val albumSongs = listOf(
        258 to "Thank God I Do", 257 to "Saint Ferdinand (feat. Jon Batiste & Natalie Hemby)", 176 to "New", 191 to "Waiting",
        211 to "To Know Me", 234 to "Kaleidoscope Jesus", 269 to "Valuable", 226 to "Don't Believe Them", 208 to "Ego",
        230 to "These Are The Days", 242 to "Salvation Mountain (feat. Gary Clark Jr.)", 289 to "Back To Me", 200 to "21 Days",
        249 to "Love Me Still", 57 to "Interlude #1", 213 to "Turbulent Skies", 154 to "Sometimes", 53 to "Interlude #2",
        188 to "Inherited", 221 to "He’s Never Gunna Change", 208 to "Be Okay", 54 to "Interlude #3", 220 to "You’re All I’ll Take With Me",
    )

    private val channels = setOf(channel)

    @Test
    fun `row 1262 - the 23-song album is the bundle's full edition without the iTunes floor`() {
        assertTrue(looksLikeClipBundle(bundleSongs.map { it.first }))
        assertFalse(looksLikeClipBundle(albumSongs.map { it.first }))
        val full = FullEdition.Read(album("MPREb_full"), albumSongs)
        // No floor: every song of the bundle is in the album (the curly and the straight apostrophe are the same title).
        assertTrue(FullEdition.accepts(bundle, bundleSongs, channels, full, floor = null))
        // With her floor (23) too.
        assertTrue(FullEdition.accepts(bundle, bundleSongs, channels, full, floor = 23))
        assertEquals("Valuable", FullEdition.longestTrack(bundleSongs))
    }

    @Test
    fun `row 1262 - a candidate without a year is taken, the old strict rule is unchanged`() {
        val noYear = album("MPREb_full", year = null)
        assertTrue(FullEdition.candidate(bundle, noYear))
        assertTrue(FullEdition.accepts(bundle, bundleSongs, channels, FullEdition.Read(noYear, albumSongs), floor = null))
        // DiscographyKeysTest's rule for the artist page stays: no year to compare, not the same release.
        assertFalse(AlbumEditions.sameRelease(bundle, noYear))
        assertTrue(AlbumEditions.sameRelease(bundle, noYear, yearOptional = true))
        // A year two apart is still another release.
        assertFalse(FullEdition.candidate(bundle, album("MPREb_2020", year = 2020)))
    }

    @Test
    fun `row 1262 - the instrumental look-alike, another channel and another record are rejected`() {
        val instrumental = FullEdition.Read(album("MPREb_instr", title = "Lauren Daigle (Instrumental)"), albumSongs)
        assertFalse(FullEdition.accepts(bundle, bundleSongs, channels, instrumental, floor = null))
        val karaoke = FullEdition.Read(album("MPREb_kar", title = "Lauren Daigle (Karaoke Version)"), albumSongs)
        assertFalse(FullEdition.accepts(bundle, bundleSongs, channels, karaoke, floor = null))
        val other = FullEdition.Read(album("MPREb_other", artists = listOf(Artist("Lauren Daigle", "UCanotherChannel000000000"))), albumSongs)
        assertFalse(FullEdition.accepts(bundle, bundleSongs, channels, other, floor = null))
        val noChannel = FullEdition.Read(album("MPREb_nochan", artists = listOf(Artist("Lauren Daigle", null))), albumSongs)
        assertFalse(FullEdition.accepts(bundle, bundleSongs, channels, noChannel, floor = null))
        val remixes = FullEdition.Read(album("MPREb_rmx", title = "Lauren Daigle (Remixes)"), albumSongs)
        assertFalse(FullEdition.accepts(bundle, bundleSongs, channels, remixes, floor = null))
        // A Christmas record of the same title and as many songs: none of the bundle's songs, even with the floor met.
        val carols = listOf("Silent Night", "O Holy Night", "Noel", "Winter Wonderland", "Light Of The World", "Have Yourself A Merry Little Christmas")
        val christmas = FullEdition.Read(album("MPREb_xmas", title = "Lauren Daigle (Christmas Edition)"), (0 until 23).map { 200 to carols[it % carols.size] + " $it" })
        assertFalse(FullEdition.accepts(bundle, bundleSongs, channels, christmas, floor = null))
        assertFalse(FullEdition.accepts(bundle, bundleSongs, channels, christmas, floor = 23))
        // The bundle itself is never its own edition.
        assertFalse(FullEdition.accepts(bundle, bundleSongs, channels, FullEdition.Read(bundle, albumSongs), floor = null))
    }

    @Test
    fun `row 1262 - another bundle, fewer songs, other songs or a cut upload are not the full edition`() {
        // Another bundle of clips: more songs, but no real song in the middle.
        val clips = FullEdition.Read(album("MPREb_clips"), (bundleSongs + bundleSongs).map { (s, t) -> s to t })
        assertFalse(FullEdition.accepts(bundle, bundleSongs, channels, clips, floor = null))
        // As many songs as the bundle.
        val eight = FullEdition.Read(album("MPREb_eight"), albumSongs.drop(1).take(8))
        assertFalse(FullEdition.accepts(bundle, bundleSongs, channels, eight, floor = null))
        // Ten real songs, but only some of the bundle's (no floor): under 80 % of its titles.
        val ten = FullEdition.Read(album("MPREb_ten"), albumSongs.takeLast(10))
        assertFalse(FullEdition.accepts(bundle, bundleSongs, channels, ten, floor = null))
        // With the floor (23): ten songs is a cut upload, under 60 %; fourteen is not.
        val withBundle = FullEdition.Read(album("MPREb_ten2"), albumSongs.take(10))
        assertTrue(FullEdition.accepts(bundle, bundleSongs, channels, withBundle, floor = null))
        assertFalse(FullEdition.accepts(bundle, bundleSongs, channels, withBundle, floor = 23))
        assertTrue(FullEdition.accepts(bundle, bundleSongs, channels, FullEdition.Read(album("MPREb_14"), albumSongs.take(14)), floor = 23))
    }

    @Test
    fun `row 1262 - a cut edition is looked at only against a known floor`() {
        assertTrue(FullEdition.truncated(8, 23))
        assertTrue(FullEdition.truncated(13, 23))
        assertFalse(FullEdition.truncated(14, 23))
        assertFalse(FullEdition.truncated(23, 23))
        assertFalse(FullEdition.truncated(3, null))
        assertFalse(FullEdition.truncated(3, 0))
    }

    private fun song(id: String, albumId: String, albumName: String = "Lauren Daigle", seconds: Int? = 258, artists: List<Artist> = listOf(daigle)) =
        SongItem(id = id, title = "Thank God I Do", artists = artists, album = Album(albumName, albumId), duration = seconds, thumbnail = "")

    @Test
    fun `row 1262 - a song search gives the album of a real song of the release, at most two`() {
        val items = listOf(
            song("v1", "MPREb_bundle", seconds = 64), // the bundle's own clip
            song("v2", "MPREb_instr", albumName = "Lauren Daigle (Instrumental)"),
            song("v3", "MPREb_short", seconds = 45),
            song("v4", "MPREb_other", artists = listOf(Artist("Lauren Daigle", "UCanotherChannel000000000"))),
            song("v5", "MPREb_rmx", albumName = "Lauren Daigle (Remixes)"),
            song("v6", "MPREb_live", albumName = "Lauren Daigle (Live)"),
            song("v7", "MPREb_full"),
            song("v8", "MPREb_full"),
            song("v9", "MPREb_named", artists = listOf(Artist("Lauren Daigle", null))),
            song("v10", "MPREb_third"),
            album("MPREb_album_item"),
        )
        assertEquals(listOf("MPREb_full", "MPREb_named"), FullEdition.songAlbums(bundle, items, channels))
        assertEquals(emptyList<String>(), FullEdition.songAlbums(bundle, emptyList(), channels))
    }

    @Test
    fun `row 1262 - the answer - found by the general rule, a definite none, or asked again`() {
        val full = album("MPREb_full", year = null)
        val instr = album("MPREb_instr", title = "Lauren Daigle (Instrumental)")
        val reads = mapOf(
            "MPREb_full" to FullEdition.Read(full.copy(year = 2023), albumSongs),
            "MPREb_instr" to FullEdition.Read(instr, albumSongs),
        )
        val noFloor = Result.failure<AlbumItem?>(IllegalStateException("no proven floor yet"))
        fun answer(proven: Result<AlbumItem?>, hits: List<AlbumItem>, unanswered: Boolean = false) = FullEdition.answer(
            proven, Result.success(hits.map { it to null }), bundle, bundleSongs, channels, null, unanswered, reads::get,
        )
        // Found without the floor: the album as its own page gives it (with its year).
        assertEquals(2023, answer(noFloor, listOf(instr, full)).getOrNull()?.year)
        assertEquals("MPREb_full", answer(noFloor, listOf(instr, full)).getOrNull()?.browseId)
        // Every hit judged and none is it: a definite «none» (kept a day).
        val none = answer(noFloor, listOf(instr))
        assertTrue(none.isSuccess)
        assertNull(none.getOrNull())
        assertTrue(answer(noFloor, emptyList()).isSuccess)
        // A hit not read, or a song search not answered: asked again.
        assertTrue(answer(noFloor, listOf(instr, album("MPREb_unread"))).isFailure)
        assertTrue(answer(noFloor, listOf(instr), unanswered = true).isFailure)
        // The search not answered: row 1222's failure (answerEdition gives the hits' own) stays.
        val notAnswered = IllegalStateException("search not answered")
        val failed = FullEdition.answer(
            Result.failure(notAnswered), Result.failure(notAnswered), bundle, bundleSongs, channels, null, false, reads::get,
        )
        assertEquals("search not answered", failed.exceptionOrNull()?.message)
        // What row 1222's floor proved wins — confirmed by its own page.
        assertEquals("MPREb_full", answer(Result.success(full), emptyList()).getOrNull()?.browseId)
    }

    @Test
    fun `row 1262 review H2 - row 1222's proven answer is opened only when its own page confirms it`() {
        val greatest = album("MPREb_gh", title = "Greatest Hits", year = 2010)
        val ghSongs = (1..14).map { 200 to "Hit $it" }
        val ghBundleSongs = (1..8).map { 40 to "Hit $it" }
        val ghBundle = album("MPREb_ghb", title = "Greatest Hits", year = 2010)
        val otherYear = album("MPREb_gh2020", title = "Greatest Hits", year = null)
        val otherArtist = album("MPREb_ghx", title = "Greatest Hits", year = null)
        val reads = mapOf(
            // Its page says 2020: another «Greatest Hits», whatever the floor proved (the card had no year).
            "MPREb_gh2020" to FullEdition.Read(otherYear.copy(year = 2020), ghSongs),
            // A namesake's self-titled record on the same shelf: another channel.
            "MPREb_ghx" to FullEdition.Read(otherArtist.copy(artists = listOf(Artist("Someone", "UCsomeoneElse000000000000"))), ghSongs),
            "MPREb_gh" to FullEdition.Read(greatest, ghSongs),
        )
        fun answer(proven: AlbumItem, hits: List<AlbumItem>) = FullEdition.answer(
            Result.success(proven), Result.success(hits.map { it to null }), ghBundle, ghBundleSongs, channels, 14, false, reads::get,
        )
        assertNull(answer(otherYear, listOf(otherYear)).getOrNull())
        assertNull(answer(otherArtist, listOf(otherArtist)).getOrNull())
        // Not read: asked again, never opened on the floor alone.
        val unread = answer(album("MPREb_unread", title = "Greatest Hits", year = 2010), emptyList())
        assertEquals("not judged", unread.exceptionOrNull()?.message)
        assertEquals("MPREb_gh", answer(greatest, listOf(otherYear, greatest)).getOrNull()?.browseId)
        // What the album page keeps is what the tiles keep (record's own rule).
        assertTrue(AlbumEditions.takes(ghBundle, greatest))
        assertTrue(AlbumEditions.takes(ghBundle, greatest.copy(browseId = "MPREb_noyear", year = null)))
        assertFalse(AlbumEditions.takes(ghBundle, greatest.copy(browseId = "MPREb_2020", year = 2020)))
        assertFalse(AlbumEditions.takes(ghBundle, ghBundle))
        assertTrue(FullEdition.confirms(ghBundle, ghBundleSongs, channels, reads.getValue("MPREb_gh")))
    }

    @Test
    fun `row 1262 review H7 - on a tie the explicit card, then the one with more songs`() {
        val clean = album("MPREb_clean")
        val explicit = album("MPREb_explicit").copy(explicit = true)
        val longer = album("MPREb_longer")
        val reads = mapOf(
            "MPREb_clean" to FullEdition.Read(clean, albumSongs),
            "MPREb_explicit" to FullEdition.Read(album("MPREb_explicit"), albumSongs), // YouTube.album sets no explicit mark
            "MPREb_longer" to FullEdition.Read(longer, albumSongs + (300 to "Bonus")),
        )
        fun answer(hits: List<AlbumItem>) = FullEdition.answer(
            Result.failure(IllegalStateException("no proven floor yet")), Result.success(hits.map { it to null }), bundle, bundleSongs,
            channels, null, false, reads::get,
        ).getOrNull()
        assertEquals("MPREb_explicit", answer(listOf(clean, explicit))?.browseId)
        assertTrue(answer(listOf(clean, explicit))!!.explicit)
        assertEquals("MPREb_longer", answer(listOf(clean, longer))?.browseId)
        // «Otras versiones» are read in this order: the exact title, then the explicit card.
        val deluxe = album("MPREb_deluxe", title = "Lauren Daigle (Deluxe)")
        val ordered = listOf(deluxe, clean, explicit).sortedWith(FullEdition.nearOrder(bundle))
        assertEquals(listOf("MPREb_explicit", "MPREb_clean", "MPREb_deluxe"), ordered.map { it.browseId })
    }

    @Test
    fun `row 1262 review H1 - a single or an EP is never a bundle nor a cut edition, and a cut one is typed as an album`() {
        assertTrue(FullEdition.singleOrEp("single"))
        assertTrue(FullEdition.singleOrEp("ep"))
        assertFalse(FullEdition.singleOrEp(null))
        // «Lover», the single (1 song, floor 18 from the album): typed «Sencillo» — never a cut «Lover».
        assertFalse(FullEdition.mayBeCut("Sencillo", 1))
        assertFalse(FullEdition.mayBeCut("Single", 5))
        assertFalse(FullEdition.mayBeCut("EP", 5))
        // Type unknown (the songs on the phone before YouTube answers): no.
        assertFalse(FullEdition.mayBeCut(null, 10))
        // An album of three songs: no; of four: yes (then the floor decides).
        assertFalse(FullEdition.mayBeCut("Álbum", 3))
        assertTrue(FullEdition.mayBeCut("Álbum", 4))
        assertTrue(FullEdition.mayBeCut("Album", 10) && FullEdition.truncated(10, 18))
        assertEquals(4, FullEdition.MIN_CUT_SONGS)
    }

    @Test
    fun `row 1262 - a none kept on the phone is asked again after a day, an edition found is kept`() {
        val day = FullEdition.RECHECK_MS
        assertEquals(24 * 60 * 60_000L, day)
        val at = 1_800_000_000_000L
        val none = FullEdition.encode("MPREb_bundle", null, at)
        assertNotNull(FullEdition.decode("MPREb_bundle", none, at + day - 60_000))
        assertNull(FullEdition.decode("MPREb_bundle", none, at + day - 60_000)!!.first)
        assertNull(FullEdition.decode("MPREb_bundle", none, at + day))
        assertNull(FullEdition.decode("MPREb_bundle", none, at + day + 1))
        // A clock set back: not trusted.
        assertNull(FullEdition.decode("MPREb_bundle", none, at - 1))
        val found = FullEdition.encode("MPREb_bundle", album("MPREb_full"), at)
        assertEquals("MPREb_full", FullEdition.decode("MPREb_bundle", found, at + 29 * day)?.first?.browseId)
        // Review (H6): an edition found is asked again after a month, never kept for ever.
        assertEquals(30 * day, FullEdition.FOUND_RECHECK_MS)
        assertNull(FullEdition.decode("MPREb_bundle", found, at + 30 * day))
        // Another album's file, or not ours: nothing.
        assertNull(FullEdition.decode("MPREb_other", found, at))
        assertNull(FullEdition.decode("MPREb_bundle", "{not json", at))
        assertTrue(FullEdition.fileName("MPREb_bundle").matches(Regex("[A-Za-z0-9._~-]{1,200}")))
    }

    @Test
    fun `row 1262 - a definite answer holds the album page's look for a day, not for the whole session`() {
        val id = "MPREb_recheck_${System.nanoTime()}"
        assertTrue(AlbumEditions.startLook(id, 1_000))
        AlbumEditions.endLook(id, answered = true, nowMs = 2_000)
        assertFalse(AlbumEditions.startLook(id, 2_000 + FullEdition.RECHECK_MS - 1))
        assertTrue(AlbumEditions.startLook(id, 2_000 + FullEdition.RECHECK_MS))
        AlbumEditions.endLook(id, answered = false, nowMs = 3_000, cutOff = true)
        // A «none» kept on the phone (noted at its time on this clock) holds it the same way.
        val kept = "MPREb_kept_${System.nanoTime()}"
        AlbumEditions.noteAnswered(kept, 10_000)
        assertFalse(AlbumEditions.startLook(kept, 10_000 + FullEdition.RECHECK_MS - 1))
        assertTrue(AlbumEditions.startLook(kept, 10_000 + FullEdition.RECHECK_MS))
    }

    @Test
    fun `row 1262 - the page opened in a bundle's place says so once`() {
        AlbumEditions.noteSwap("MPREb_bundle_swap", "MPREb_full_swap")
        assertEquals("MPREb_bundle_swap", AlbumEditions.takeSwap("MPREb_full_swap"))
        assertNull(AlbumEditions.takeSwap("MPREb_full_swap"))
        // Review (H6): an edition gone (NOT_FOUND) is forgotten: the bundle opens as itself again in this session.
        AlbumEditions.restore("MPREb_bundle_gone", album("MPREb_full_gone"))
        assertEquals("MPREb_full_gone", AlbumEditions.openId("MPREb_bundle_gone"))
        AlbumEditions.forget("MPREb_bundle_gone")
        assertEquals("MPREb_bundle_gone", AlbumEditions.openId("MPREb_bundle_gone"))
        // Review (H3): each source has its own reads.
        val id = "MPREb_budget_${System.nanoTime()}"
        FullEdition.budget(id, "otherVersions").set(2)
        assertEquals(0, FullEdition.budget(id).get())
        assertEquals(0, FullEdition.budget(id, "song").get())
        assertEquals(2, FullEdition.budget(id, "otherVersions").get())
    }

    @Test
    fun `row 1262 - the look's log line carries ids and numbers only`() {
        val look = FullEdition.Look("MPREb_bundle", clip = true, songs = 8, floor = null, startedMs = 1_000)
        look.sources["MPREb_full"] = "song"
        val line = FullEdition.lookLine(look, hits = 3, candidates = 2, answer = Result.success(album("MPREb_full")), nowMs = 4_500, within = true)
        assertEquals(
            "EDITION look album=MPREb_bundle clip=true songs=8 floor=- hits=3 candidates=2 source=song answer=found:MPREb_full " +
                "elapsedMs=3500 within=true",
            line,
        )
        assertFalse(line.contains("Lauren") || line.contains("Daigle"))
        val none = FullEdition.lookLine(look, 0, 0, Result.success(null), 2_000, false)
        assertTrue(none.contains("source=- answer=none"))
        val fail = FullEdition.lookLine(look, 0, 0, Result.failure(IllegalStateException("song search not answered")), 2_000, false)
        assertTrue(fail.contains("answer=fail:song_search"))
        assertTrue(FullEdition.lookLine(look, 0, 0, null, 2_000, false).contains("answer=fail:cut"))
        assertEquals("EDITION skip album=MPREb_bundle reason=kept_none", FullEdition.skipLine("MPREb_bundle", "kept_none"))
    }

    @Test
    fun `row 1262 - FullEdition logs no title or name`() {
        val text = source("app/src/main/kotlin/com/music/echo/viewmodels/FullEdition.kt")
        val calls = Regex("Timber(\\.tag\\([^)]*\\))?\\.(i|w|e|wtf)\\(([^\\n]*)").findAll(text).map { it.groupValues[3] }.toList()
        assertTrue(calls.isNotEmpty())
        for (call in calls) {
            for (banned in listOf(".title", "artistName", ".name", "track", "query")) assertFalse(call, call.contains(banned))
        }
    }

    @Test
    fun `row 1262 - the album page wires the general look, the late notice and the kept answer`() {
        val vm = source("app/src/main/kotlin/com/music/echo/viewmodels/AlbumViewModel.kt")
        // A cut edition is looked at too; the bundle gate of row 1039 stays.
        assertTrue(vm.contains("ArtistItemsViewModel.truncatedEdition(current, songs.size, artist?.name.orEmpty(), channel)"))
        assertTrue(vm.contains("if (asIs || !looksLikeClipBundle(songs.map { it.first })) return false"))
        // The bundle's own «Otras versiones» first, and one budget of reads for the session.
        assertTrue(vm.contains("current, artist.name, artistId, FullEdition.budget(albumId), BETTER_EDITION_READS,"))
        assertTrue(vm.contains("versions = kotlinx.coroutines.withTimeoutOrNull(VERSIONS_WAIT_MS) { versionsAnswer.first { it != null } }.orEmpty(),"))
        assertTrue(vm.contains("versionsAnswer.value = it.otherVersions"))
        assertTrue(vm.contains("if (versionsAnswer.value == null) versionsAnswer.value = emptyList()"))
        // The general rule after row 1222's, on the same hits.
        val proven = vm.indexOf("val answer = ArtistItemsViewModel.answerEdition(hits.await(), quality, floor())")
        val general = vm.indexOf("FullEdition.answer(")
        assertTrue(proven in 0 until general)
        // A late answer is offered, never swapped.
        assertTrue(
            vm.contains(
                "if (lookingForBetterEdition.value) betterEdition.value = found\n                    else lateEdition.value = found to (",
            ),
        )
        // The answer kept on the phone, and read before the page's own.
        assertTrue(vm.contains("FullEdition.write("))
        val restore = vm.indexOf("FullEdition.restore(")
        assertTrue(restore in 0 until vm.indexOf("AlbumEditions.all.value[albumId]?.takeUnless { asIs }?.let {"))
        assertTrue(vm.contains("val openedInsteadOf = MutableStateFlow(if (asIs) null else AlbumEditions.takeSwap(albumId))"))
        // An edition kept on the phone that YouTube no longer has: the bundle opens as itself from the next launch.
        val gone = vm.substringAfter("_notFound.value = true").substringBefore("val albumToDelete = album?.album")
        assertTrue(gone.contains("openedInsteadOf.value?.let { bundleId ->"))
        assertTrue(gone.contains("CompletedDataStore.shared(context.noBackupFilesDir), bundleId, null,"))
        // One line per look, in its finally (cut off included).
        val finally = vm.indexOf("} finally {\n                shown?.cancel()")
        assertTrue(finally in 0 until vm.indexOf("Timber.i(\"%s\", FullEdition.lookLine("))

        val items = source("app/src/main/kotlin/com/music/echo/viewmodels/ArtistItemsViewModel.kt")
        assertTrue(items.contains("val near = FullEdition.nearHits("))
        assertTrue(items.contains("if (near.found) {\n                searched.cancel()\n                return@coroutineScope Result.success(near.hits)"))
        // Review (H3, H4): the album search at the same time as the near reads, without the account, not sent with no read left.
        assertTrue(items.contains("val searched = async<List<AlbumItem>?> {"))
        assertTrue(items.contains("if (reads.get() >= maxReads && !editionHitsCache.containsKey(album.browseId)) return@async emptyList()"))
        assertTrue(items.contains("YouTube.search(editionQuery(artistName, album), YouTube.SearchFilter.FILTER_ALBUM, anonymous = true)"))
        assertTrue(items.contains("better.update { if (browseId in it) it - browseId else it }"))
        assertTrue(items.contains("editionCandidates(album, page.items, artistName, artistId, yearOptional = true)"))
        assertTrue(vm.contains("private const val BETTER_EDITION_READS = 3"))

        val full = source("app/src/main/kotlin/com/music/echo/viewmodels/FullEdition.kt")
        // Review (H3): «Otras versiones» in order, one by one, with their own reads; a song's album with its own; one song search,
        // kept for the session, without the account (H4), not sent with no read left.
        assertTrue(full.contains("for (hit in versions.filter { candidate(bundle, it) }.distinctBy { it.browseId }.sortedWith(nearOrder(bundle))) {"))
        assertTrue(full.contains("read(hit.browseId, versionReads, VERSION_READS) ?: continue"))
        assertTrue(full.contains("const val VERSION_READS = 2"))
        assertTrue(full.contains("const val SONG_READS = 1"))
        assertTrue(full.contains("}.map { it.album!!.id }.distinct().take(2)"))
        assertTrue(full.contains("if (cached == null && songReads.get() >= SONG_READS) return@coroutineScope Near(hits, false)"))
        assertTrue(full.contains("YouTube.search(\"\$artistName \$track\", YouTube.SearchFilter.FILTER_SONG, anonymous = true)"))
        assertTrue(full.contains("return getOrPut(\"\$albumId|\$source\")") || full.contains("budgets.getOrPut(\"\$albumId|\$source\")"))
        // Review (H1, H2, H6) on the album page.
        assertTrue(vm.contains("if (FullEdition.singleOrEp(ReleaseRadarMatching.youTubeHeaderType(typeText) ?: youTubeType.value)) {"))
        assertTrue(vm.contains("val truncated = !asIs && channel != null && FullEdition.mayBeCut(typeText, songs.size) &&"))
        assertTrue(vm.contains("                        retry = lookedFromPhone,\n                        typeText = it.typeText,\n"))
        assertTrue(vm.contains("val found = answer.getOrNull()?.takeIf { AlbumEditions.takes(current, it) && !FullEdition.singleOrEp(youTubeType.value) }"))
        assertTrue(vm.indexOf("val found = answer.getOrNull()?.takeIf") < vm.indexOf("FullEdition.write(\n"))
        assertTrue(gone.contains("AlbumEditions.forget(bundleId)"))

        assertTrue(source("app/src/main/kotlin/com/music/echo/ui/newui/NavigateOnce.kt").contains("AlbumEditions.noteSwap(currentAlbumId, albumId)"))
        val screen = source("app/src/main/kotlin/com/music/echo/ui/newui/AuraAlbumScreen.kt")
        assertTrue(screen.contains("navController.navigateOnce(\"album/\$other?asIs=true\")"))
        assertTrue(screen.contains("navController.navigateOnce(\"album/\${late.first.browseId}\")"))
        assertTrue(screen.contains("R.string.album_full_edition_available, late.second"))
        for (res in listOf("values", "values-es")) {
            val strings = source("app/src/main/res/$res/strings.xml")
            for (name in listOf("album_full_edition_opened", "album_full_edition_see_other", "album_full_edition_available", "album_full_edition_open")) {
                assertTrue("$res $name", strings.contains("name=\"$name\""))
            }
        }
        assertTrue(source("app/src/main/res/values-es/strings.xml").contains("Hay una edición completa (%1\$d canciones)"))
        assertTrue(source("app/src/main/kotlin/com/music/echo/viewmodels/ArtistViewModel.kt").contains("\"EDITION probe candidates=%d"))
        // «Otras versiones» in any language (YouTube.kt read «versions» only).
        val youTube = source("innertube/src/main/kotlin/com/music/innertube/YouTube.kt")
        assertTrue(youTube.contains("otherVersions = AlbumPage.otherVersions("))
    }
}
