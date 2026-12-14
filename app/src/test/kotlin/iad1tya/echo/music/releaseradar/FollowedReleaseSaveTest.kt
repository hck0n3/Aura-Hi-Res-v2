package iad1tya.echo.music.releaseradar

import iad1tya.echo.music.db.entities.ReleaseRadarItem
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1268 — owner 2026-12-14: a NEW option, OFF by default, «Guardar en mi Biblioteca los estrenos de los artistas que sigo».
 * Each radar pass saves the followed artists' new releases through «Guardar al estrenarse»'s own save; never twice, never removing.
 */
class FollowedReleaseSaveTest {
    private val today = LocalDate.of(2026, 12, 14)
    private val since = LocalDate.of(2026, 11, 10)

    private fun row(
        playId: String,
        day: LocalDate = today.minusDays(1),
        source: String = "spotify",
        artistId: String = "UCx",
        artist: String = "Artist",
        title: String = "Title $playId",
        type: String = ReleaseRadarMatching.TYPE_ALBUM,
    ) = ReleaseRadarItem(
        id = "artist|$playId", artistId = artistId, title = title, artist = artist, type = type,
        releaseDate = day.atStartOfDay(), source = source, playId = playId, fetchedAt = today.atStartOfDay(),
    )

    private fun due(
        rows: List<ReleaseRadarItem>,
        handled: Set<String> = emptySet(),
        disliked: Set<String> = emptySet(),
        followedOn: Map<String, LocalDate> = mapOf("UCx" to since.minusDays(30)),
        provenSince: java.time.LocalDateTime = since.atStartOfDay(),
    ) = FollowedReleaseSave.due(rows, since, followedOn, handled, provenSince, { it.playId in disliked }).map { it.playId }

    @Test
    fun `only exact-dated releases out since the option was turned on`() {
        val rows = listOf(
            row("MPREb_new"),
            row("MPREb_apple", source = "apple"),
            row("MPREb_onTheDay", day = since),
            row("MPREb_before", day = since.minusDays(1)),
            row("MPREb_yearOnly", source = ReleaseRadarRetention.SOURCE_YT),
            row(""),
        )
        assertEquals(listOf("MPREb_new", "MPREb_apple", "MPREb_onTheDay"), due(rows))
    }

    @Test
    fun `a release the radar finds weeks late is still saved`() {
        // Out 20 days before this pass, found only now (rotating share of many artists, a delayed weekly pass).
        assertEquals(listOf("MPREb_late"), due(listOf(row("MPREb_late", day = today.minusDays(20)))))
    }

    @Test
    fun `an artist followed later does not bring his earlier records`() {
        val followed = mapOf("UCnew" to today.minusDays(2))
        val rows = listOf(
            row("MPREb_backlog", day = today.minusDays(10), artistId = "UCnew"),
            row("MPREb_fresh", day = today.minusDays(1), artistId = "UCnew"),
            row("MPREb_other", day = today.minusDays(10), artistId = ""),
        )
        assertEquals(listOf("MPREb_fresh", "MPREb_other"), due(rows, followedOn = followed))
    }

    @Test
    fun `an artist unfollowed in Aura brings nothing more, a Spotify follow goes by the day it was turned on`() {
        val rows = listOf(
            row("MPREb_unfollowed", artistId = "UCgone"),
            row("MPREb_spotifyOnly", artistId = ""),
            row("MPREb_followed", artistId = "UCx"),
        )
        assertEquals(listOf("MPREb_spotifyOnly", "MPREb_followed"), due(rows))
    }

    @Test
    fun `never twice, never one taken out again, never a hidden one`() {
        val rows = listOf(row("MPREb_a"), row("MPREb_a"), row("MPREb_b"), row("MPREb_c"))
        assertEquals(listOf("MPREb_a"), due(rows, handled = setOf("MPREb_b"), disliked = setOf("MPREb_c")))
        assertEquals(setOf("MPREb_a"), FollowedReleaseSave.keep(setOf("MPREb_a", "MPREb_gone"), rows))
    }

    @Test
    fun `only a row stored once the identity proof existed`() {
        val proof = today.minusDays(3).atStartOfDay()
        val rows = listOf(row("MPREb_after"), row("MPREb_before").copy(fetchedAt = proof.minusMinutes(1)))
        assertEquals(listOf("MPREb_after"), due(rows, provenSince = proof))
    }

    private fun facts(songs: Int, year: Int? = today.year, artists: List<String> = listOf("Bad Bunny"), ids: List<String> = emptyList()) =
        FollowedReleaseSave.AlbumFacts(artists, ids, year, songs)

    @Test
    fun `another edition of the same release is the same, by YouTube's own song count and year`() {
        val row = row("MPREb_clean", artist = "Bad Bunny", title = "Nadie Sabe")
        // A long album of five songs (a store calls it an album, YouTube lists five): its explicit edition is the same release.
        assertTrue(FollowedReleaseSave.sameRelease(row, facts(5), facts(5)))
        assertTrue("an EP whose YouTube page lists seven songs, both sides", FollowedReleaseSave.sameRelease(row, facts(7), facts(7)))
        assertTrue("his channel is enough", FollowedReleaseSave.sameRelease(row.copy(artistId = "UCbb"), facts(12), facts(12, artists = listOf("BB"), ids = listOf("UCbb"))))
        // A single «X» or an EP «X» never stands for the album «X»; another year is another release; another artist never.
        assertFalse(FollowedReleaseSave.sameRelease(row, facts(12), facts(1)))
        assertFalse(FollowedReleaseSave.sameRelease(row, facts(12), facts(5)))
        assertFalse(FollowedReleaseSave.sameRelease(row, facts(12), facts(12, year = today.year - 1)))
        assertFalse(FollowedReleaseSave.sameRelease(row, facts(12), facts(12, artists = listOf("Rosalía"))))
        assertFalse("an unknown count is never the same", FollowedReleaseSave.sameRelease(row, facts(0), facts(0)))
        assertFalse(FollowedReleaseSave.sameRelease(row, facts(12), facts(12, year = null)))
        assertTrue("the row's page without a year: the release's own", FollowedReleaseSave.sameRelease(row, facts(12, year = null), facts(12, year = today.minusDays(1).year)))
    }

    @Test
    fun `only library albums of the row's title are compared, never its own album`() {
        val library = FollowedReleaseSave.libraryByTitle(
            listOf(
                FollowedReleaseSave.LibraryAlbum("MPREb_explicit", "NADIE SABE", facts(22)),
                FollowedReleaseSave.LibraryAlbum("MPREb_clean", "Nadie Sabe", facts(22)),
                // A Spotify import: no artist, no year, no song count (its page is read before deciding).
                FollowedReleaseSave.LibraryAlbum("MPREb_import", "Nadie Sabe", FollowedReleaseSave.AlbumFacts(emptyList(), emptyList(), null, 0)),
                FollowedReleaseSave.LibraryAlbum("MPREb_ko", "봄날", facts(1)),
            ),
        )
        assertTrue("a title with no key gives none (row 1215)", library.keys.none { it.isBlank() })
        val copies = FollowedReleaseSave.copiesOf(row("MPREb_clean", artist = "Bad Bunny", title = "Nadie Sabe"), library)
        assertEquals(listOf("MPREb_explicit", "MPREb_import"), copies.map { it.id })
        assertTrue(copies[0].facts.complete)
        assertFalse(copies[1].facts.complete)
        assertTrue(FollowedReleaseSave.copiesOf(row("MPREb_other", title = "Otro"), library).isEmpty())
    }

    @Test
    fun `a release set aside keeps its mark, so put back or taken out it is not saved again`() {
        val rows = listOf(row("MPREb_a"))
        assertEquals(setOf("MPREb_a", "MPREb_parked"), FollowedReleaseSave.keep(setOf("MPREb_a", "MPREb_parked", "MPREb_gone"), rows, setOf("MPREb_parked")))
        assertTrue(due(listOf(row("MPREb_parked")), handled = setOf("MPREb_parked")).isEmpty())
    }

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `the option is off by default, findable, and saves through the presave path inside the pass`() {
        val worker = main("releaseradar/ReleaseRadarWorker.kt")
        val pass = worker.substringAfter("private suspend fun saveFollowedReleasesLocked(").substringBefore("\n    }\n")
        assertTrue(pass.contains("?: 0L\n        if (sinceMs <= 0L) return"))
        assertTrue("data saver waits for Wi-Fi (row 994)", pass.contains("DataSaverEnabledKey] == true && RadarPlaylist.metered(context)) return"))
        assertTrue("the «Guardar al estrenarse» save, without download-on-like", pass.contains("saveAlbumToLibrary(database, row.playId, download = false)"))
        assertTrue("counts only (rule 4)", pass.contains("\"RADAR_AUTOSAVE due=%d saved=%d had=%d undecided=%d\", due.size, saved.size, setAside.size, undecided)"))
        assertTrue(pass.contains("FollowedReleaseSave.due(rows, since, followedOn, handled, provenSince, disliked)"))
        assertTrue("only rows stored once the proof existed", pass.contains("val provenSinceMs = prefs.getLong(IDENTITY_SINCE_KEY, 0L).takeIf { it > 0L } ?: return"))
        assertTrue("a set-aside row keeps its mark", pass.contains("FollowedReleaseSave.keep(handled + saved + setAside, rows, parked)"))
        assertTrue("YouTube's own page of both albums", pass.contains("FollowedReleaseSave.AlbumFacts(artists.map { it.name }, artists.mapNotNull { it.id }, page.album.year, page.songs.size)"))
        assertTrue("a copy the library does not describe is read", pass.contains("copy.facts.takeIf { it.complete } ?: facts(copy.id)"))
        assertTrue("only for a row with a copy of its title (rule 7)", pass.contains("if (copies.isEmpty()) false else facts(row.playId)"))
        assertTrue("an unanswered page decides nothing", pass.contains("copyFacts.any { it == null } -> null"))
        // Owner asked to SAVE, not to download: the no-download branch is the bookmark (and account save) alone.
        val save = worker.substringAfter("private suspend fun saveAlbumToLibrary(").substringBefore("\n    }\n")
        assertTrue(save.startsWith("database: MusicDatabase, albumId: String, download: Boolean = true): Boolean {"))
        assertTrue(save.contains("if (download) {\n                iad1tya.echo.music.ui.newui.auraToggleAlbumSaved("))
        assertTrue(save.contains("} else {\n                val entity = album.album\n                database.query { update(entity.toggleLike()) }"))
        // «Guardar al estrenarse» keeps its whole save (download-on-like included).
        assertTrue(worker.contains("runCatching { saveAlbumToLibrary(database, albumId) }.getOrDefault(false)"))
        // An album already in the library is left as it is (never toggled off).
        assertTrue(save.contains("if (album.album.bookmarkedAt == null) {"))
        val run = worker.substringAfter("// Row 969: the presaved releases that are out now go to the library.")
            .substringBefore("// Row 968: the worker retries")
        assertTrue("inside the radar pass, after the presave", run.contains("saveFollowedReleases(database, dislikedRelease)"))
        assertTrue("a watched pass does not wait for it", run.contains(
            "if (notify) {\n                saveFollowedReleases(database, dislikedRelease)\n            } else {\n                context.applicationScope.launch(Dispatchers.IO) { saveFollowedReleases(database, dislikedRelease) }"))
        assertTrue("one at a time", worker.contains("AUTO_SAVE_LOCK.withLock { saveFollowedReleasesLocked(database, disliked) }"))

        val settings = main("ui/screens/settings/ContentSettings.kt")
        assertTrue(settings.contains("iad1tya.echo.music.constants.SaveFollowedReleasesSinceKey,\n        defaultValue = 0L"))
        assertTrue(settings.contains("title = { Text(stringResource(R.string.save_followed_releases_title)) }"))
        val index = main("ui/screens/settings/SearchableSettings.kt")
        for (id in listOf("save_followed_releases_title", "save_followed_releases_desc")) {
            assertTrue(index.contains("Triple(stringResource(R.string.$id), \"Contenido\", \"settings/content\")"))
            for (lang in listOf("values", "values-es", "values-es-rUS")) {
                assertTrue("$lang/$id", File(root, "app/src/main/res/$lang/strings.xml").readText().contains("<string name=\"$id\">"))
            }
        }
    }
}
