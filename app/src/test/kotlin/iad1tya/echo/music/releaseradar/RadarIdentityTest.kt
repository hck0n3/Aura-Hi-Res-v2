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
        assertTrue(check.contains("RadarIdentity.known(identity[key], today) ?: run {"))
        assertTrue("one page a channel and pass", check.contains("channelTitles[artist.id] ?: YouTube.artist(artist.id).getOrNull()"))
        assertTrue(check.contains("ArtistExtraSources.ownTitlesOf(it.sections)"))
        assertTrue("a failed read is not kept", check.contains("?.also { identity[key] = RadarIdentity.Verdict(it, today.toEpochDay()) }"))

        val spotify = body("private suspend fun gatherSpotify(", "private suspend fun resolveOnSpotify(")
        assertTrue(spotify.contains("val byName = auraOnSpotify.filter { it.id !in followedSpotifyIds }"))
        assertTrue(spotify.contains("?.let { sameArtist(RadarIdentity.SPOTIFY, artist.id, it, albums.map { album -> album.name }, today) } != true"))
        assertTrue("the feed: a followed id or a proven one, never the name alone", spotify.contains("val proven = artistId in followedSpotifyIds || byName[artistId]"))

        val itunes = body("private suspend fun gatherItunes(", "private data class AppleGather(")
        assertTrue(itunes.contains("sameArtist(RadarIdentity.APPLE, appleId, artist, own.map { it.title }, today) == true"))
        assertTrue(itunes.contains("if (hits.isNotEmpty()) noneInWindow += artist"))

        val apple = body("private suspend fun gatherApple(", "private suspend fun fetchFollowedSpotifyArtists(")
        assertTrue(apple.contains("val split = AppleReleases.split(releases, provenIds, today, windowStart)"))
        assertTrue("a namesake answered with nothing; one not provable did not answer",
            apple.contains("val answeredArtists = sameArtists.filterValues { it != null }.keys.mapNotNullTo(HashSet()) { byAppleId[it]?.id }"))

        val pass = body("private suspend fun runLocked(", "// ── Spotify path")
        assertTrue(pass.indexOf("saveIdentity(database)") in 0 until pass.indexOf("val upgrade = ReleaseRadarRetention.upgradeYtRows(known.values, items)"))
        assertTrue(pass.contains("\"RADAR_IDENTITY proven=%d notProven=%d unknown=%d pages=%d\""))
        assertTrue(worker.contains("private const val IDENTITY_KEY = \"release_radar_identity\""))
    }
}
