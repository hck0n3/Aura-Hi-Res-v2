package iad1tya.echo.music.releaseradar

import iad1tya.echo.music.db.entities.ReleaseRadarItem
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1268 — owner 2026-12-14: a NEW option, OFF by default, «Guardar en mi Biblioteca los estrenos de los artistas que sigo».
 * Each radar pass saves the followed artists' new releases through «Guardar al estrenarse»'s own save; never twice, never removing.
 */
class FollowedReleaseSaveTest {
    private val today = LocalDate.of(2026, 12, 14)
    private val since = LocalDateTime.of(2026, 12, 10, 12, 0)

    private fun row(
        playId: String,
        day: LocalDate = today.minusDays(1),
        fetched: LocalDateTime = since.plusHours(1),
        source: String = "spotify",
    ) = ReleaseRadarItem(
        id = "artist|$playId", artistId = "UCx", title = "t", artist = "a", type = "Album",
        releaseDate = day.atStartOfDay(), source = source, playId = playId, fetchedAt = fetched,
    )

    private fun due(rows: List<ReleaseRadarItem>, handled: Set<String> = emptySet(), disliked: Set<String> = emptySet()) =
        FollowedReleaseSave.due(rows, since, today, handled, { it.playId in disliked }).map { it.playId }

    @Test
    fun `only the new exact-dated releases stored since the option was turned on`() {
        val rows = listOf(
            row("MPREb_new"),
            row("MPREb_apple", source = "apple"),
            row("MPREb_before", fetched = since.minusMinutes(1)),
            row("MPREb_yearOnly", source = ReleaseRadarRetention.SOURCE_YT),
            row("MPREb_old", day = today.minusDays(ReleaseRadarRetention.LOOKUP_RETRY_DAYS + 1)),
            row("MPREb_edge", day = today.minusDays(ReleaseRadarRetention.LOOKUP_RETRY_DAYS)),
            row(""),
        )
        assertEquals(listOf("MPREb_new", "MPREb_apple", "MPREb_edge"), due(rows))
    }

    @Test
    fun `never twice, never one taken out again, never a hidden one`() {
        val rows = listOf(row("MPREb_a"), row("MPREb_a"), row("MPREb_b"), row("MPREb_c"))
        assertEquals(listOf("MPREb_a"), due(rows, handled = setOf("MPREb_b"), disliked = setOf("MPREb_c")))
        assertEquals(setOf("MPREb_a"), FollowedReleaseSave.keep(setOf("MPREb_a", "MPREb_gone"), rows))
    }

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `the option is off by default, findable, and saves through the presave path inside the pass`() {
        val worker = main("releaseradar/ReleaseRadarWorker.kt")
        val pass = worker.substringAfter("private suspend fun saveFollowedReleases(").substringBefore("\n    }\n")
        assertTrue(pass.contains("?: 0L\n        if (sinceMs <= 0L) return"))
        assertTrue("data saver waits for Wi-Fi (row 994)", pass.contains("DataSaverEnabledKey] == true && RadarPlaylist.metered(context)) return"))
        assertTrue("the «Guardar al estrenarse» save", pass.contains("saveAlbumToLibrary(database, it.playId)"))
        assertTrue("counts only (rule 4)", pass.contains("\"RADAR_AUTOSAVE due=%d saved=%d\", due.size, saved.size)"))
        assertTrue(pass.contains("putStringSet(AUTO_SAVED_KEY, FollowedReleaseSave.keep(handled + saved, rows))"))
        val run = worker.substringAfter("// Row 969: the presaved releases that are out now go to the library.")
        assertTrue("inside the radar pass, after the presave", run.substringBefore("// Row 968: the worker retries").contains(
            "saveFollowedReleases(database, today) { DislikeMatch.isDisliked(disliked, it, dislikedNames) }"))
        // An album already in the library is left as it is (never toggled off).
        assertTrue(worker.contains("if (album.album.bookmarkedAt == null) {\n            iad1tya.echo.music.ui.newui.auraToggleAlbumSaved("))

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
