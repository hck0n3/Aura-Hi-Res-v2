package iad1tya.echo.music.releaseradar

import iad1tya.echo.music.db.entities.ReleaseRadarItem
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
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
    ) = ReleaseRadarItem(
        id = "artist|$playId", artistId = artistId, title = title, artist = artist, type = "Album",
        releaseDate = day.atStartOfDay(), source = source, playId = playId, fetchedAt = today.atStartOfDay(),
    )

    private fun due(
        rows: List<ReleaseRadarItem>,
        handled: Set<String> = emptySet(),
        disliked: Set<String> = emptySet(),
        followedOn: Map<String, LocalDate> = emptyMap(),
        library: Set<String> = emptySet(),
    ) = FollowedReleaseSave.due(rows, since, followedOn, handled, library, { it.playId in disliked }).map { it.playId }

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
    fun `never twice, never one taken out again, never a hidden one`() {
        val rows = listOf(row("MPREb_a"), row("MPREb_a"), row("MPREb_b"), row("MPREb_c"))
        assertEquals(listOf("MPREb_a"), due(rows, handled = setOf("MPREb_b"), disliked = setOf("MPREb_c")))
        assertEquals(setOf("MPREb_a"), FollowedReleaseSave.keep(setOf("MPREb_a", "MPREb_gone"), rows))
    }

    @Test
    fun `another copy of a release already in the library is not saved again`() {
        val library = FollowedReleaseSave.libraryKeys(
            listOf("Debí Tirar Más Fotos" to listOf("Bad Bunny", "Guest"), "봄날" to listOf("Bad Bunny")),
        )
        // A title with no key (another script) gives none: it would stand for every such title of the artist.
        assertTrue(library.none { it.endsWith("|") })
        val rows = listOf(
            row("MPREb_clean", artist = "Bad Bunny", title = "DeBÍ TiRAR MáS FOToS"),
            row("MPREb_other", artist = "Bad Bunny", title = "Nadie Sabe"),
            row("MPREb_ko", artist = "Bad Bunny", title = "Spring Day 봄날"),
            row("MPREb_ko2", artist = "Bad Bunny", title = "봄날"),
        )
        assertEquals(listOf("MPREb_other", "MPREb_ko", "MPREb_ko2"), due(rows, library = library))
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
        assertTrue("the «Guardar al estrenarse» save, without download-on-like", pass.contains("saveAlbumToLibrary(database, it.playId, download = false)"))
        assertTrue("counts only (rule 4)", pass.contains("\"RADAR_AUTOSAVE due=%d saved=%d\", due.size, saved.size)"))
        assertTrue(pass.contains("putStringSet(AUTO_SAVED_KEY, FollowedReleaseSave.keep(handled + saved, rows))"))
        assertTrue(pass.contains("FollowedReleaseSave.due(rows, since, followedOn, handled, library, disliked)"))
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
