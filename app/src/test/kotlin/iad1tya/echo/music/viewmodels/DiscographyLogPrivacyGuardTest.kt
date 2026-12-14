package iad1tya.echo.music.viewmodels

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1223 (AGENTS.md rule 4): INFO, WARN and ERROR reach the shared app.log and LogRedaction does not strip names, so the
 * discography and artist files log counts and ids only — never the artist's name, an album title, the album names a community
 * playlist's tracks carry, or the requested release key (it is built from the release title).
 */
class DiscographyLogPrivacyGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private val files = listOf(
        "app/src/main/kotlin/com/music/echo/viewmodels/ArtistItemsViewModel.kt",
        "app/src/main/kotlin/com/music/echo/viewmodels/ArtistViewModel.kt",
        "app/src/main/kotlin/com/music/echo/viewmodels/AlbumViewModel.kt",
        "app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistExtraSources.kt",
        "app/src/main/kotlin/com/music/echo/utils/iTunesDiscography.kt",
        // Row 1262: the album page's full-edition look.
        "app/src/main/kotlin/com/music/echo/viewmodels/FullEdition.kt",
    )

    private fun read(path: String): String {
        val file = File(root, path)
        assertTrue("$path moved: update this test", file.isFile)
        return file.readText()
    }

    /** Every `Timber[.tag(..)].i/w/e/wtf(` call with its whole argument list (parentheses balanced, string contents skipped). */
    private fun persistedCalls(source: String): List<String> =
        Regex("""Timber(?:\.tag\([^)]*\))?\.(?:i|w|e|wtf)\(""").findAll(source).map { match ->
            var depth = 1
            var inString = false
            var i = match.range.last + 1
            while (i < source.length && depth > 0) {
                val c = source[i]
                when {
                    inString && c == '\\' -> i++
                    c == '"' -> inString = !inString
                    !inString && c == '(' -> depth++
                    !inString && c == ')' -> depth--
                }
                i++
            }
            source.substring(match.range.first, i)
        }.toList()

    @Test
    fun `no persisted log line of the discography files carries a name or a title`() {
        for (path in files) {
            for (call in persistedCalls(read(path))) {
                for (leak in listOf("artistName", "album.title", ".title", "nameById.values", "requestedKey")) {
                    assertFalse("rule 4: $leak in $path: $call", call.contains(leak))
                }
            }
        }
    }

    @Test
    fun `the discography lines are still there, with their counts and ids`() {
        val calls = persistedCalls(read(files[0])).joinToString("\n")
        for (line in listOf(
            "\"quality probe cap: probed %d of %d base albums; the remaining %d are trusted as present\"",
            "\"%d base album(s) probed as truncated → eligible for re-completion\", reSearchable",
            "\"%d base albums, %d already present, %d to look up\", baseAlbums.size",
            "\"playlist) → %d items cached as repairable\", items.size",
            "nameById.keys.take(5).joinToString(\", \")",
            "\"materialized album %s came back with no tracks → keeping the partial playlist\"",
            "\"materialized album %s is not the requested release → keeping the partial playlist\"",
            "\"materialized album %s has %d track(s), below the floor (%s) → keeping the partial playlist\"",
        )) {
            assertTrue("row 1223: missing $line", calls.contains(line))
        }
    }
}
