package iad1tya.echo.music.releaseradar

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.BrowseEndpoint
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.db.entities.ReleaseRadarItem
import iad1tya.echo.music.releaseradar.OwnPageReleases.Published
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry rows 2355 (every subscription's own page) and 2356 (a follow that lands). */
class OwnPageReleasesTest {
    private val today = LocalDate.of(2026, 12, 29)
    private val windowStart = today.minusDays(60)
    private val utc: ZoneId = ZoneOffset.UTC
    private val artist = ArtistEntity(id = "UCpage", name = "Mora", channelId = "UCbutton", followedByUserAt = LocalDateTime.of(2026, 1, 1, 0, 0))

    private fun album(id: String, title: String = id, year: Int? = 2026) =
        AlbumItem(browseId = id, playlistId = "OLAK5uy_$id", title = title, artists = null, year = year, thumbnail = "t")

    private fun section(vararg albums: AlbumItem, more: Boolean = false) =
        ArtistSection("Singles", albums.toList(), if (more) BrowseEndpoint(browseId = "MPAD") else null)

    private fun row(id: String, title: String, day: LocalDate, songs: Int = 1) =
        OwnPageReleases.row(artist, album(id, title), Published(day, songs))

    private fun feed(vararg days: String) = "<feed><published>2020-01-01T00:00:00+00:00</published>" +
        days.joinToString("") { "<entry>\n<title>x</title>\n<published>$it</published>\n</entry>" } + "</feed>"

    @Test
    fun `the day is the newest song's, in the phone's zone, never the playlist's`() {
        val feed = feed("2026-10-02T04:00:00+00:00", "2026-12-25T05:00:00+00:00")
        assertEquals(Published(LocalDate.of(2026, 12, 25), 2), OwnPageReleases.published(feed, utc))
        assertEquals(LocalDate.of(2026, 12, 24), OwnPageReleases.published(feed, ZoneId.of("America/Tegucigalpa"))!!.day)
        assertNull(OwnPageReleases.published(feed(), utc))
        assertNull(OwnPageReleases.published("", utc))
    }

    @Test
    fun `every subscription is read once, the one read longest ago first`() {
        val twin = artist.copy(id = "UCbutton")
        val local = ArtistEntity(id = "LAabc", name = "Local")
        val many = (1..200).map { ArtistEntity(id = "UC$it", name = "A$it", followedByUserAt = artist.followedByUserAt) }
        assertEquals("no artist is left out for being past a number", 201, OwnPageReleases.toRead(listOf(artist, twin, local) + many).size)
        val now = 10_000_000_000_000L
        val readAt = mapOf("UC1" to now - 5_000, "UC2" to now - 9_000, "UC3" to now - 100)
        assertEquals(listOf("UC4", "UC2", "UC1"), OwnPageReleases.due(many.take(4), readAt, emptyMap(), now, 1_000, 1_000, utc).map { it.id })
        val again = many[2].copy(followedByUserAt = LocalDateTime.of(2999, 1, 1, 0, 0))
        assertEquals("followed again since", listOf("UC3"), OwnPageReleases.due(listOf(again), readAt, emptyMap(), now, Long.MAX_VALUE, 1_000, utc).map { it.id })
        assertTrue(OwnPageReleases.due(many.take(1), readAt, emptyMap(), now, Long.MAX_VALUE, 1_000, utc).isEmpty())
        val tried = mapOf("UC4" to now - 100, "UC5" to now - 2_000)
        assertEquals(
            "one that never answers waits behind the others", listOf("UC6", "UC5"),
            OwnPageReleases.due(many.subList(3, 6), emptyMap(), tried, now, Long.MAX_VALUE, 1_000, utc).map { it.id },
        )
    }

    @Test
    fun `only the years of the window are asked, and a shelf cut short is read whole`() {
        val old = section(album("a", year = 2026), album("b", year = 2024), album("c", year = null), more = true)
        assertEquals(listOf(listOf("a")), OwnPageReleases.candidates(listOf(old), windowStart).map { s -> s.map { it.browseId } })
        assertEquals(1, OwnPageReleases.fullLists(listOf(old, section(album("d"))), windowStart).size)
        assertTrue(OwnPageReleases.fullLists(listOf(section(album("b", year = 2024), more = true)), windowStart).isEmpty())
    }

    @Test
    fun `the type is told by its songs`() {
        assertEquals(ReleaseRadarMatching.TYPE_SINGLE, OwnPageReleases.type("X", 1))
        assertEquals(ReleaseRadarMatching.TYPE_SINGLE, OwnPageReleases.type("X", 3))
        assertEquals(ReleaseRadarMatching.TYPE_EP, OwnPageReleases.type("X", 5))
        assertEquals(ReleaseRadarMatching.TYPE_ALBUM, OwnPageReleases.type("X", 15))
    }

    @Test
    fun `every release of an artist has its row, the newest of a title its key`() {
        val single = row("MPREsingle", "X", today.minusDays(30))
        val album = row("MPREalbum", "X", today.minusDays(2), songs = 12)
        val other = row("MPREother", "Y", today.minusDays(1))
        val write = OwnPageReleases.write(emptyList(), listOf(album, other, single))
        assertEquals(setOf("MPREsingle", "MPREalbum", "MPREother"), write.upserts.map { it.playId }.toSet())
        assertEquals(3, write.news.size)
        assertEquals("mora|x", write.upserts.single { it.playId == "MPREalbum" }.id)
        assertEquals("mora|x|MPREsingle", write.upserts.single { it.playId == "MPREsingle" }.id)

        val seenSingle = single.copy(seen = true)
        val later = OwnPageReleases.write(listOf(seenSingle), listOf(single, album))
        assertEquals(listOf("MPREalbum"), later.news.map { it.playId })
        assertTrue("the older one keeps its state", later.upserts.single { it.playId == "MPREsingle" }.seen)
        assertTrue("nothing to write the next time", OwnPageReleases.write(later.upserts, listOf(single, album)).upserts.isEmpty())
    }

    @Test
    fun `the clean edition of a release is not a second one`() {
        val write = OwnPageReleases.write(emptyList(), listOf(row("explicit", "X", today, 12), row("clean", "X", today, 12)))
        assertEquals(listOf("explicit"), write.upserts.map { it.playId })
        assertEquals(1, write.news.size)
    }

    @Test
    fun `titles in another script do not push each other out`() {
        val write = OwnPageReleases.write(emptyList(), listOf(row("A", "봄날", today), row("B", "사랑", today.minusDays(3))))
        assertEquals(2, write.upserts.map { it.id }.distinct().size)
    }

    @Test
    fun `a year-only row becomes the exact one and is not news`() {
        val yearOnly = ReleaseRadarItem(
            id = "mora|xdeluxe", artistId = "UCpage", title = "X (Deluxe)", artist = "Mora", type = ReleaseRadarMatching.TYPE_UNKNOWN,
            releaseDate = LocalDateTime.of(2026, 1, 1, 0, 0), source = ReleaseRadarRetention.SOURCE_YT, playId = "A", seen = true,
        )
        val write = OwnPageReleases.write(listOf(yearOnly), listOf(row("A", "X", today)))
        assertEquals(listOf("mora|xdeluxe"), write.deleteIds)
        assertTrue(write.upserts.single().seen)
        assertTrue(write.news.isEmpty())
        val sameId = OwnPageReleases.write(listOf(yearOnly.copy(id = "mora|x")), listOf(row("A", "X", today)))
        assertTrue("replaced in place, not deleted", sameId.deleteIds.isEmpty())
        assertEquals(OwnPageReleases.SOURCE, sameId.upserts.single().source)
    }

    @Test
    fun `a store does not list the same album again under its own title`() {
        val own = row("A", "X", today)
        val store = own.copy(id = "mora|xfeaty", title = "X (feat. Y)", source = "itunes")
        assertTrue(ReleaseRadarRetention.withoutDuplicateAlbums(listOf(own), listOf(store)).isEmpty())
        assertEquals(1, ReleaseRadarRetention.withoutDuplicateAlbums(listOf(own.copy(source = "spotify")), listOf(store)).size)
    }

    @Test
    fun `an album's day is asked once`() {
        val days = mapOf("new" to today.toEpochDay(), "old" to OwnPageReleases.storedDay(LocalDate.of(2019, 5, 1), windowStart))
        val kept = OwnPageReleases.readDays(OwnPageReleases.writeDays(days + ("gone" to LocalDate.of(2025, 3, 1).toEpochDay()), windowStart))
        assertEquals(days, kept)
        assertTrue(kept.getValue("old") < windowStart.toEpochDay())
    }

    private val main: File by lazy {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        File(root, "app/src/main/kotlin/com/music/echo")
    }

    private fun src(path: String) = File(main, path).readText()

    @Test
    fun `the pass, the tap and the screen read the pages`() {
        val worker = src("releaseradar/ReleaseRadarWorker.kt")
        val pass = worker.substringAfter("private suspend fun runLocked()").substringBefore("private suspend fun gatherSpotify(")
        assertTrue("before the snapshot the stores compare with", pass.indexOf("OwnPages.readAll(") in 0 until pass.indexOf("val known = database.releasesByDateDesc()"))
        val pages = src("releaseradar/OwnPages.kt")
        assertFalse("a number of artists or releases left out", pages.contains("artists.take("))
        assertTrue("guest mode never writes the owner's radar", Regex("if \\(GuestProfile\\.active").findAll(pages).count() == 2)
        assertTrue(src("App.kt").contains("releaseradar.OwnPages.install(this)"))
        assertTrue(src("viewmodels/NovedadesViewModel.kt").substringAfter("fun onScreenEntered()").substringBefore("fun refreshByUser()").contains("OwnPages.readNew(context)"))
        val toggle = src("utils/ArtistFollowToggle.kt")
        assertTrue(toggle.contains("if (toggled) OwnPages.onFollowed(artistId)"))
        assertTrue(toggle.contains("if (toggled && !localOnly) CoroutineScope(Dispatchers.IO).launch { checkFollowLanded(db, artistId) }"))
    }
}
