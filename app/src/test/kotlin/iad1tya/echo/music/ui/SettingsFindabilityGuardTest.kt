package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner's on-device test of 2026-11-24 (Galaxy Z Fold7, beta8), Ajustes findability.
 *
 * Row 857: the «Acerca de» section of Ajustes (it holds «Actualizaciones» and «Acerca de») did not unfold, because the trailing
 * «MÁS» groups were drawn with `expanded = false, onToggle = {}` — fine for the one-row groups that navigate straight away, a
 * dead tap for the only two-row one.
 */
class SettingsFindabilityGuardTest {
    private val main =
        File(
            generateSequence(File("").absoluteFile) { it.parentFile }
                .firstOrNull { File(it, "settings.gradle.kts").isFile }
                ?: error("could not locate the repository root from ${File("").absolutePath}"),
            "app/src/main/kotlin/com/music/echo",
        )

    private fun src(path: String) = File(main, path).readText()

    private val settings by lazy { src("ui/newui/AuraSettingsScreen.kt") }

    @Test
    fun `the MAS groups unfold with the same toggle as the seven above`() {
        assertFalse("a MÁS group with a no-op toggle never unfolds", settings.contains("expanded = false, onToggle = {}"))
        val toggle = "expandedGroup = if (expandedGroup == group.title) null else group.title"
        assertEquals("both lists of groups share the one-open-at-a-time toggle", 2, Regex(Regex.escape(toggle)).findAll(settings).count())
        val moreLoop = settings.substringAfter("AuraMenuGroupLabel(\"MÁS\")").substringBefore("} else {")
        assertTrue(moreLoop.contains("more.forEach { group ->"))
        assertTrue(moreLoop.contains("expanded = expandedGroup == group.title"))
        assertTrue(moreLoop.contains(toggle))
    }

    @Test
    fun `Acerca de is a two-row group, so it needs the toggle`() {
        val about = settings.substringAfter("title = aboutText,").substringBefore("// Only one group is open at a time")
        assertTrue(about.contains("title = \"Actualizaciones\""))
        assertTrue(about.contains("navController.navigate(\"settings/update\")"))
        assertTrue(about.contains("AuraSettingsEntry(aboutText) { navController.navigate(\"settings/about\") }"))
        // Single-row groups still navigate straight there; only a group with several rows calls onToggle.
        assertTrue(settings.contains("if (single) group.entries.first().onClick() else onToggle()"))
    }

    // Row 858: the sync status/schedule screen (settings/ytm_sync) was reachable only from an account-sheet row labelled
    // «Programar sincronización», and from no row of Ajustes ▸ Cuentas y sincronización.
    private val syncLabel = "Estado y programación de la sincronización"
    private val syncDesc = "Cada 3 días por defecto, o elige cuándo"

    @Test
    fun `the account sheet row says it is the sync status`() {
        val sheet = src("ui/screens/SettingDialoge.kt")
        assertFalse(sheet.contains("Text(\"Programar sincronización\")"))
        val row = sheet.substringAfter("title = { Text(\"$syncLabel\") },").substringBefore("Material3SettingsGroup(")
        assertTrue(row.contains("\"$syncDesc\""))
        assertTrue(row.contains("onNavigate(\"settings/ytm_sync\")"))
        assertFalse("decision A1 (row 815): no service name in visible text", syncLabel.contains("YouTube"))
    }

    @Test
    fun `Ajustes lists the sync status under Cuentas y sincronizacion, signed in or not`() {
        val accounts = settings.substringAfter("title = groupAccounts,").substringBefore("title = storageText,")
        val entry = "title = \"$syncLabel\",\n                            description = \"$syncDesc\",\n" +
            "                        ) { navController.navigate(\"settings/ytm_sync\") }"
        assertTrue("the entry, with the account sheet's label and description", accounts.contains(entry))
        val before = accounts.substringBefore(entry)
        assertFalse("not gated on the sign-in (the screen offers it)", before.substringAfterLast("add(AuraSettingsEntry(accountsText)").contains("if ("))
        val subRow = settings.substringAfter("private fun AuraSettingsSubRow(").substringBefore("if (description != null)")
        assertTrue("the long label wraps instead of being cut on a narrow screen", subRow.contains("maxLines = 2,"))
        // Ajustes search lists the index rows themselves, so the entry is findable by its own words.
        assertTrue(settings.contains("val topMatches = (groups + more).flatMap { group ->"))
    }

    @Test
    fun `the search index reaches the sync screen by the words on it, without echoing the Ajustes row`() {
        val index = src("ui/screens/settings/SearchableSettings.kt")
        val screen = src("ui/screens/settings/YtmSyncScreen.kt")
        listOf("Sincronizar desde tu cuenta de Google", "Sincronización automática").forEach { text ->
            assertTrue("$text is on the screen", screen.contains("\"$text\""))
            assertTrue("$text is indexed", index.contains("Triple(\"$text\", \"Sincronización con la cuenta\", \"settings/ytm_sync\"),"))
        }
        assertFalse("INDEX-ECHO RULE: an Ajustes row is not repeated in the index", index.contains("Triple(\"$syncLabel\""))
    }

    // Row 859: «no hay chip Suscribirme» in the full player. Owner 2026-12-01: «esa acción siempre la quiero visible en el
    // reproductor» — the chip left the artist actions and is always shown under the title, in every player shape.
    @Test
    fun `the player's Suscribirme chip is always visible, in every shape, with no sign-in or width gate`() {
        val player = src("ui/newui/AuraPlayer.kt")
        val controls = player.substringAfter("val controlsContent: @Composable (Boolean) -> Unit = { dense ->")
        assertTrue("one controls block for every device class", player.contains("ONE block for every device class."))
        assertTrue(controls.contains("val hasArtists = meta.artists.any { it.name.isNotBlank() }"))
        assertTrue("closed for each new song", controls.contains("var showArtistActions by remember(meta.id) { mutableStateOf(false) }"))
        assertTrue("the artist line opens it", controls.contains("ActionLog.tap(ActionId.PLR_ARTISTS)"))
        assertTrue(controls.contains("showArtistActions = !showArtistActions"))
        // Owner 2026-12-02: the chip sits in the title row, just before the like heart.
        val actions = controls.substringAfter("Owner 2026-12-01: «la acción de suscribirme siempre la quiero visible").substringBefore("val titleRowLiked = currentSong")
        assertTrue("before the heart", controls.indexOf("Owner 2026-12-01: «la acción de suscribirme") in 0 until controls.indexOf("val titleRowLiked = currentSong"))
        assertFalse("not behind the artist line", controls.substringAfter("visible = showArtistActions,").contains("val followable = meta.artists"))
        assertTrue(actions.contains("val followable = meta.artists.filter { it.name.isNotBlank() }.distinctBy { it.id to it.name }"))
        assertTrue("one artist: the chip itself", actions.contains("if (followable.size == 1) {"))
        assertTrue("several: the chip that opens the chooser", actions.contains("} else if (followable.isNotEmpty()) {"))
        listOf("isLoggedIn", "SAPISID", "InnerTubeCookie", "useWideShape", "isWideLayout", "dense").forEach { gate ->
            assertFalse("the chip is not gated on $gate", actions.contains(gate))
        }
    }
}
