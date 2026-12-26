package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every row a user can READ on a settings screen must be reachable from the settings search.
 *
 * Owner order (2026-10-31): "que la búsqueda de ajustes tenga todo indexado". A title or description
 * passed to `title = { Text(stringResource(R.string.x)) }` / `description = { … }` in a settings screen
 * has to appear in `SearchableSettings.kt`, or be listed in [NOT_A_ROW] with the reason (screen titles are
 * the top-level index rows, dialogs and logout confirmations are not settings).
 */
class SettingsSearchCoverageTest {
    private val dir =
        File(
            generateSequence(File("").absoluteFile) { it.parentFile }
                .firstOrNull { File(it, "settings.gradle.kts").isFile }
                ?: error("could not locate the repository root from ${File("").absolutePath}"),
            "app/src/main/kotlin/com/music/echo/ui/screens/settings",
        )

    private val row =
        Regex("""(?:title|description)\s*=\s*\{\s*Text\(\s*(?:text\s*=\s*)?stringResource\(R\.string\.(\w+)\)""")

    @Test
    fun everySettingsRowIsIndexed() {
        val index = File(dir, "SearchableSettings.kt").readText()
        val indexed = Regex("""R\.string\.(\w+)""").findAll(index).map { it.groupValues[1] }.toSet()
        val missing = mutableListOf<String>()
        dir.walkTopDown().filter { it.extension == "kt" && it.name != "SearchableSettings.kt" }.forEach { f ->
            row.findAll(f.readText()).map { it.groupValues[1] }.distinct().forEach { name ->
                if (name !in indexed && name !in NOT_A_ROW) missing += "${f.name}: $name"
            }
        }
        assertTrue("Settings rows missing from SearchableSettings.kt (add them or justify in NOT_A_ROW): $missing", missing.isEmpty())
    }

    /** Owner 2026-12-02 («todo indexado, hasta lo que está en un submenú»): rows whose title is written as literal text count too. */
    @Test
    fun everyLiteralSettingsRowIsIndexed() {
        val index = File(dir, "SearchableSettings.kt").readText()
        val indexed = Regex("""Triple\("([^"]+)"""").findAll(index).map { it.groupValues[1] }.toSet()
        val literal = Regex("""title\s*=\s*\{\s*Text\(\s*(?:text\s*=\s*)?"([^"$]+)"""")
        val missing = mutableListOf<String>()
        dir.walkTopDown().filter { it.extension == "kt" && it.name != "SearchableSettings.kt" }.forEach { f ->
            literal.findAll(f.readText()).map { it.groupValues[1] }.distinct().forEach { title ->
                if (title !in indexed && title !in NOT_A_LITERAL_ROW) missing += "${f.name}: $title"
            }
        }
        assertTrue("Literal settings rows missing from SearchableSettings.kt: $missing", missing.isEmpty())
    }

    private companion object {
        // Screen titles: the Ajustes index rows already are these.
        val NOT_A_LITERAL_ROW = setOf(
            "Rendimiento", "Cuentas",
            // Registry row 2293: the confirmation asked after «Restaurar» when only an older, shared copy exists. The
            // restore row itself is indexed, and this question cannot be opened from a search.
            "Copia guardada con tu licencia",
        )

        // Screen titles (top-level index rows already echo them), dialog titles and confirmations.
        val NOT_A_ROW = setOf(
            "about", "account", "more_content", "yt_sync", "logout_dialog_title", "ai_lyrics_translation",
            "appearance", "content", "logs", "privacy", "storage", "login",
            "update_settings_title",
            // Registry row 864: a notice under «Activar proxy» shown only while Android 17 blocks a LAN proxy; the
            // proxy rows themselves are indexed, and a search hit for a line that is usually hidden would lead nowhere.
            "proxy_local_network_needed",
            // Registry row 890: the top bar of «Nube (OneDrive y Dropbox)»; the Ajustes index row with the same title
            // is what search finds, and its rows are indexed under it.
            "cloud_title",
            // Phase 0 (2026-12-17, textos honestos): the «applies next launch» note under «Activar proxy»; the proxy
            // rows are indexed, and a search hit for a generic note would lead nowhere.
            "applies_next_launch",
        )
    }
}
