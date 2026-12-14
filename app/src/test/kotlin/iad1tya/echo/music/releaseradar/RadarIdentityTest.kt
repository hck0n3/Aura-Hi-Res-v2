package iad1tya.echo.music.releaseradar

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1266 — owner 2026-12-14: Novedades with the releases of Apple Music, Spotify and YouTube Music «sin repetir» and «sin
 * cosas que nada que ver con el artista». (1) A store artist found by the subscription's NAME adds nothing until the artist page's proof
 * (two titles in common with his YouTube Music channel) says it is him; the verdict is kept. (2) A name in another script keeps its own
 * key: all of them were the same empty key and only one such artist survived a pass. Latin names keep their old keys.
 */
class RadarIdentityTest {
    private val today = LocalDate.of(2026, 12, 14)

    /** The key before row 1266, for the names it must not change. */
    private fun oldNorm(s: String) = s.lowercase().replace(Regex("[^a-z0-9]"), "")

    @Test
    fun `a Latin name keeps the key stored rows and lookups were written with`() {
        for (name in listOf("Bad Bunny", "Beyoncé", "Sigur Rós", "Røyksopp", "Mø", "µ-Ziq", "Anuel AA", "2Chainz", "Bjørk Straße", "Ñengo Flow")) {
            assertEquals(name, oldNorm(name), ReleaseRadarMatching.artistKey(name))
            assertEquals(name, oldNorm(name) + "|" + oldNorm("Debí Tirar"), ReleaseRadarMatching.dedupeKey(name, "Debí Tirar"))
            assertEquals(name, ReleaseRadarRetention.matchTitle(name), ReleaseRadarRetention.matchArtist(name))
        }
        // A non-Latin TITLE keeps its old key (row 1215 relies on it); only the artist half changed.
        assertEquals("anuelaa|", ReleaseRadarMatching.dedupeKey("Anuel AA", "봄날"))
    }

    @Test
    fun `names in other scripts are each their own artist, not one empty key`() {
        val names = listOf("아이유", "방탄소년단", "米津玄師", "藤井 風", "عمرو دياب", "Земфира", "Μαρινέλλα")
        val keys = names.map(ReleaseRadarMatching::artistKey)
        assertTrue(keys.none { it.isEmpty() })
        assertEquals(names.size, keys.toSet().size)
        assertEquals(names.size, names.map(ReleaseRadarRetention::matchArtist).filter { it.isNotBlank() }.toSet().size)
        assertNotEquals(ReleaseRadarMatching.dedupeKey("아이유", "Love Wins All"), ReleaseRadarMatching.dedupeKey("방탄소년단", "Love Wins All"))

        val candidates = names.mapIndexed { i, name ->
            ReleaseCandidate("Single $i", name, today.minusDays(i.toLong()), "spotify", null, "MPREb_$i", followed = true)
        }
        assertEquals("one release per artist, every artist kept", names.size, ReleaseRadarMatching.onePerArtist(candidates).size)
        assertEquals(names.size, ReleaseRadarMatching.newestPerArtistRanked(candidates, { it.artist }, { it.date }, { it.followed }, 30).size)
    }

    @Test
    fun `a name in two scripts keeps its old key, so its stored rows and Spotify's spelling still match`() {
        for (name in listOf("林俊傑 JJ Lin", "G.E.M. 鄧紫棋", "Amr Diab | عمرو دياب")) {
            assertEquals(name, oldNorm(name), ReleaseRadarMatching.artistKey(name))
            assertEquals(name, ReleaseRadarRetention.matchTitle(name), ReleaseRadarRetention.matchArtist(name))
        }
        // resolveOnSpotify compares the subscription with Spotify's artist by matchArtist (normalizeForMatch).
        assertEquals(ReleaseRadarRetention.matchArtist("JJ Lin"), ReleaseRadarRetention.matchArtist("林俊傑 JJ Lin"))
        assertEquals(ReleaseRadarRetention.matchArtist("Amr Diab"), ReleaseRadarRetention.matchArtist("Amr Diab | عمرو دياب"))
        assertEquals("jjlin|" + oldNorm("Like You Do"), ReleaseRadarMatching.dedupeKey("林俊傑 JJ Lin", "Like You Do"))
        // Its YouTube Music album is found whether YouTube credits the Latin or the other name.
        val latin = AlbumItem(browseId = "MPREb_l", playlistId = "OLAK_l", title = "Like You Do", artists = listOf(Artist(name = "JJ Lin", id = "UCjj")), year = 2024, thumbnail = "")
        val han = latin.copy(browseId = "MPREb_h", id = "MPREb_h", artists = listOf(Artist(name = "林俊傑", id = "UCjj")))
        assertEquals(listOf(latin, han), ReleaseRadarRetention.strictMatches(listOf(latin, han), "Like You Do", "林俊傑 JJ Lin"))
    }

    @Test
    fun `a release titled in another script makes no row - all of an artist's would share one key`() {
        // Second review of row 1266: the stored key's title half is empty for such a title (row 1215 pins it), so «피 땀 눈물» would
        // overwrite «봄날». Until that key changes, such a title is not searched (as before row 1266).
        val own = AlbumItem(browseId = "MPREb_s", playlistId = "OLAK_s", title = "봄날", artists = listOf(Artist(name = "방탄소년단", id = "UCbts")), year = 2017, thumbnail = "")
        assertTrue(ReleaseRadarRetention.strictMatches(listOf(own), "봄날", "방탄소년단").isEmpty())
        assertEquals(ReleaseRadarMatching.dedupeKey("방탄소년단", "피 땀 눈물"), ReleaseRadarMatching.dedupeKey("방탄소년단", "봄날"))
    }

    @Test
    fun `rows stored before the proof by a store artist known not to be him leave, nothing else`() {
        val before = today.atStartOfDay()
        fun row(id: String, source: String, channel: String = "UCa", fetched: java.time.LocalDateTime = before.minusDays(3)) =
            iad1tya.echo.music.db.entities.ReleaseRadarItem(
                id = id, artistId = channel, title = id, artist = "A", type = "Album", releaseDate = before.minusDays(5),
                source = source, playId = "MPREb_$id", fetchedAt = fetched,
            )
        val verdicts = mapOf(
            RadarIdentity.key(RadarIdentity.SPOTIFY, "sp1", "UCa") to RadarIdentity.Verdict(false, 1),
            RadarIdentity.key(RadarIdentity.APPLE, "ap1", "UCa") to RadarIdentity.Verdict(false, 1),
            RadarIdentity.key(RadarIdentity.APPLE, "ap2", "UCa") to RadarIdentity.Verdict(true, 1),
            RadarIdentity.key(RadarIdentity.SPOTIFY, "sp9", "UCb") to RadarIdentity.Verdict(true, 1),
        )
        val rows = listOf(
            row("spotifyNamesake", "spotify"),
            row("appleWithAProvenOne", "apple"),
            row("itunesWithAProvenOne", "itunes"),
            row("youtube", "yt"),
            row("afterTheProof", "spotify", fetched = before.plusHours(1)),
            row("unknownChannel", "spotify", channel = "UCc"),
            row("provenChannel", "spotify", channel = "UCb"),
            row("savedInLibrary", "spotify"),
            row("presaved", "spotify"),
        )
        val gone = RadarIdentity.unprovenRows(rows, verdicts, before, setOf("MPREb_savedInLibrary", "presaved"))
        assertEquals(listOf("spotifyNamesake"), gone.map { it.id })

        // Second review: set aside, not lost — stored whole.
        val odd = gone.single().copy(title = "Tab\there, a\\slash\nand a line", artworkUri = null, seen = true)
        assertEquals(listOf(odd), RadarIdentity.unpark(RadarIdentity.park(listOf(odd))))
        val art = gone.single().copy(artworkUri = "https://x/y")
        assertEquals(listOf(art), RadarIdentity.unpark(RadarIdentity.park(listOf(art))))
        assertTrue(RadarIdentity.unpark(setOf("broken", "a\tb")).isEmpty())
        // An entry of the third review (a 12th column, its store artists) is still read; that column is no longer used.
        val third = RadarIdentity.park(listOf(odd)).single() + "\tsp1,sp2"
        assertEquals(listOf(odd), RadarIdentity.unpark(setOf(third)))
        // Fourth review: no verdict brings a row back (nothing says which store artist brought it). It comes back only written anew —
        // then its entry goes; expired, it goes too; otherwise it stays aside (and keeps row 1268's mark).
        val other = odd.copy(id = "other", playId = "MPREb_other")
        val expired = odd.copy(id = "expired", releaseDate = before.minusDays(200), fetchedAt = before.minusDays(200))
        val parked = RadarIdentity.unpark(RadarIdentity.park(listOf(odd, other, expired)))
        assertEquals(listOf("other"), RadarIdentity.stillAside(parked, setOf(odd.id), today).map { it.id })
        assertEquals(setOf(odd.id, "other"), RadarIdentity.stillAside(parked, emptySet(), today).mapTo(HashSet()) { it.id })
        // And its release is searched again by the next pass: its lookup is forgotten, the others are kept.
        val lookups = setOf("${today.toEpochDay()}:${odd.id}", "${today.toEpochDay() - 3}:keep|me")
        assertEquals(setOf("${today.toEpochDay() - 3}:keep|me"), ReleaseRadarRetention.forgetLookups(lookups, setOf(odd.id), today))
        assertFalse(ReleaseRadarRetention.forgetLookups(lookups, setOf(odd.id), today).any { it.endsWith(odd.id) })
        // Fifth review: searched again, it is written only while it is still the artist's newest release — a pass keeps one per artist.
        val parkedRelease = ReleaseCandidate("Old", "A", before.toLocalDate().minusDays(5), "spotify", null, "MPREb_old", followed = true)
        val newer = parkedRelease.copy(title = "New", date = before.toLocalDate().minusDays(1), playId = "MPREb_new")
        assertEquals(listOf("MPREb_new"), ReleaseRadarMatching.onePerArtist(listOf(parkedRelease, newer)).map { it.playId })
        assertEquals(listOf("MPREb_old"), ReleaseRadarMatching.onePerArtist(listOf(parkedRelease)).map { it.playId })
        assertTrue("the record of why", File(root, "app/src/main/kotlin/com/music/echo/releaseradar/ReleaseRadarWorker.kt").readText()
            .contains("only\n     * while it is still that artist's newest release (a pass writes one release per artist, rows 674 and 968)"))
    }

    @Test
    fun `a YouTube Music album of an artist named in another script is found by the strict search`() {
        val album = AlbumItem(
            browseId = "MPREb_iu", playlistId = "OLAK_iu", title = "Love wins all",
            artists = listOf(Artist(name = "아이유", id = "UCiu")), year = 2024, thumbnail = "",
        )
        val other = album.copy(browseId = "MPREb_bts", id = "MPREb_bts", artists = listOf(Artist(name = "방탄소년단", id = "UCbts")))
        assertEquals(listOf(album), ReleaseRadarRetention.strictMatches(listOf(other, album), "Love wins all", "아이유"))
        // Before row 1266 the artist folded to "" and nothing could match.
        assertTrue(ReleaseRadarRetention.matchArtist("아이유").isNotBlank())
    }

    @Test
    fun `the artist page's proof decides, and one title in common is a namesake's chance`() {
        val channel = listOf("Runaway", "Cure for Me", "Giving In to the Love", "Exist for Love")
        assertTrue(RadarIdentity.proves(listOf("Cure For Me - Single", "Exist for Love", "Something New"), channel, "AURORA"))
        assertFalse("one title is no proof", RadarIdentity.proves(listOf("Runaway", "Deep House Nights"), channel, "AURORA"))
        assertFalse("nothing to compare", RadarIdentity.proves(emptyList(), channel, "AURORA"))
        assertTrue(RadarIdentity.checkable("UCabc"))
        assertFalse("a local artist has no channel to prove it", RadarIdentity.checkable("LAabc"))
    }

    @Test
    fun `a verdict is kept - proven for good, not proven for a week - and stored only for subscribed channels`() {
        val proven = RadarIdentity.Verdict(true, today.minusDays(400).toEpochDay())
        val notProven = RadarIdentity.Verdict(false, today.minusDays(2).toEpochDay())
        assertEquals(true, RadarIdentity.known(proven, today))
        assertEquals(false, RadarIdentity.known(notProven, today))
        assertNull("asked again after a week", RadarIdentity.known(notProven.copy(epochDay = today.minusDays(RadarIdentity.RECHECK_DAYS).toEpochDay()), today))
        assertNull(RadarIdentity.known(null, today))

        val verdicts = mapOf(
            RadarIdentity.key(RadarIdentity.SPOTIFY, "4q3", "UCa") to proven,
            RadarIdentity.key(RadarIdentity.APPLE, "1442", "UCa") to notProven,
            RadarIdentity.key(RadarIdentity.APPLE, "99", "UCgone") to proven,
        )
        val stored = RadarIdentity.write(verdicts, setOf("UCa"))
        assertEquals(verdicts - RadarIdentity.key(RadarIdentity.APPLE, "99", "UCgone"), RadarIdentity.read(stored))
        assertTrue(RadarIdentity.read(setOf("broken", "a\tb\tc\t2\t1", "a\tb\tc\t1\tx", "\tb\tc\t1\t5")).isEmpty())
    }

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private val worker = File(root, "app/src/main/kotlin/com/music/echo/releaseradar/ReleaseRadarWorker.kt").readText()

    private fun body(start: String, end: String) = worker.substringAfter(start).substringBefore(end)

    @Test
    fun `every store found by name goes through the proof, the verdict is kept and nothing personal is logged`() {
        val check = body("private suspend fun sameArtist(", "private suspend fun saveIdentity(")
        assertTrue("one page a channel and pass", check.contains("channelTitles[artist.id] ?: YouTube.artist(artist.id).getOrNull()"))
        assertTrue(check.contains("ArtistExtraSources.ownTitlesOf(it.sections)"))
        assertTrue("a failed read is not kept", check.contains("?.also { identity[key] = RadarIdentity.Verdict(it, today.toEpochDay()) }"))
        assertTrue("nothing to compare decides nothing", check.contains("RadarIdentity.known(identity[key], today) ?: if (storeTitles.isEmpty()) null else run {"))
        assertTrue("a failed page is not read again this pass", check.contains(".orEmpty()\n                    .also {\n                        channelTitles[artist.id] = it"))
        assertTrue("the subscription's own name, not Spotify's spelling", worker.contains("match?.let { SpotifyArtist(id = it.id, name = name) }"))
        assertTrue("a cancelled pass keeps its verdicts", worker.contains(
            "catch (e: kotlin.coroutines.cancellation.CancellationException) {\n            // Review of row 1266: the verdicts this pass obtained are kept (WorkManager cancels passes often: battery saver).\n            withContext(kotlinx.coroutines.NonCancellable) { runCatching { saveIdentity(database) } }"))
        val prune = body("private suspend fun pruneUnproven(", "/** Row 1266: the verdicts kept")
        assertTrue(prune.contains("RadarIdentity.unprovenRows(rows, identity, before, kept)"))
        assertTrue("set aside before the rows go", prune.indexOf("putStringSet(PARKED_KEY, RadarIdentity.park(stillAside + gone))") in 0 until prune.indexOf("database.deleteReleasesByIds(gone.map { it.id })"))
        assertTrue("its release searched again", prune.indexOf("ReleaseRadarRetention.forgetLookups(prefs.getStringSet(LOOKED_UP_KEY, null).orEmpty(), goneIds, today)") in 0 until prune.indexOf("database.deleteReleasesByIds(gone.map { it.id })"))
        assertTrue("written anew: no longer aside", prune.contains("val stillAside = RadarIdentity.stillAside(parked, tableIds, today)"))
        assertFalse("no verdict brings a row back (fourth review)", prune.contains("insertNewReleases"))
        assertTrue("counts only", prune.contains("Timber.tag(TAG).i(\"RADAR_IDENTITY_PRUNE rows=%d back=%d\", gone.size, back)"))
        assertTrue("never fails the pass", prune.contains("} catch (e: kotlin.coroutines.cancellation.CancellationException) {\n            throw e\n        } catch (e: Exception) {"))
        assertTrue("never a saved album", prune.contains("database.albumsLikedByCreateDateAsc().first().mapTo(HashSet()) { it.album.id }"))
        assertTrue("never a presaved release", prune.contains("filter { it.presaved }"))
        assertTrue(worker.contains("private const val IDENTITY_SINCE_KEY = \"release_radar_identity_since\""))

        val spotify = body("private suspend fun gatherSpotify(", "private suspend fun resolveOnSpotify(")
        assertTrue(spotify.contains("val byName = auraOnSpotify.filter { it.id !in followedSpotifyIds }"))
        assertTrue(spotify.contains("?.let { sameArtist(RadarIdentity.SPOTIFY, artist.id, it, albums.map { album -> album.name }, today) } != true"))
        assertTrue("the feed: a followed id or a proven one, never the name alone", spotify.contains("val proven = artistId in followedSpotifyIds || byName[artistId]"))

        val itunes = body("private suspend fun gatherItunes(", "private data class AppleGather(")
        assertTrue(itunes.contains("sameArtist(RadarIdentity.APPLE, appleId, artist, own.map { it.title }, today) == true"))
        assertTrue(itunes.contains("if (hits.isNotEmpty()) noneInWindow += artist"))

        val apple = body("private suspend fun gatherApple(", "private suspend fun fetchFollowedSpotifyArtists(")
        assertTrue(apple.contains("val split = AppleReleases.split(releases, provenIds, today, windowStart)"))
        assertTrue("checked in parallel, bounded (rule 7)", apple.contains("identityPermits.withPermit {\n                            sameArtist(RadarIdentity.APPLE"))
        assertTrue("a namesake answered with nothing; one not provable did not answer",
            apple.contains("val answeredArtists = sameArtists.filterValues { it != null }.keys.mapNotNullTo(HashSet()) { byAppleId[it]?.id }"))

        val pass = body("private suspend fun runLocked(", "// ── Spotify path")
        assertTrue(pass.indexOf("saveIdentity(database)") in 0 until pass.indexOf("val upgrade = ReleaseRadarRetention.upgradeYtRows(known.values, items)"))
        assertTrue(pass.contains("\"RADAR_IDENTITY proven=%d notProven=%d unknown=%d pages=%d\""))
        assertTrue("the cutoff is read before any row is written", pass.indexOf("val identitySince = identitySince()") in 0 until pass.indexOf("val known = database.releasesByDateDesc()"))
        assertTrue(pass.contains("pruneUnproven(database, identitySince, today)"))
        assertTrue(worker.contains("private const val IDENTITY_KEY = \"release_radar_identity\""))
    }
}
