package iad1tya.echo.music.ui

import iad1tya.echo.music.ui.newui.auraSettingsSearchOpener
import iad1tya.echo.music.ui.newui.auraSettingsSearchOpeners
import iad1tya.echo.music.ui.newui.auraSettingsSearchPageNames
import iad1tya.echo.music.ui.newui.auraSettingsSearchPath
import iad1tya.echo.music.ui.screens.settings.SettingsSearchSubmenu
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1160. Owner 2026-12-13, literal: «Que todos los ajustes, submenú, todo lo que esté en Ajustes, todo esté
 * indexado.» [SettingsSearchCoverageTest] only sees rows written as `title = { Text(…) }`; this one covers what it missed:
 * every settings page and sub-page, the rows whose title is a plain argument (`title = stringResource(…)`, `title = "…"`),
 * and the choices of every picker/submenu, which must be index entries of the page that holds the picker.
 */
class SettingsSearchCompletenessGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun src(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    private val settingsDir by lazy { File(root, "app/src/main/kotlin/com/music/echo/ui/screens/settings") }

    private val indexFile by lazy { src("ui/screens/settings/SearchableSettings.kt") }

    /** The body of `getAllSearchableSettings()` (everything before the submenu list). */
    private val index by lazy { indexFile.substringBefore("fun getSearchableSettingSubmenus") }

    /** The body of `getSearchableSettingSubmenus()`. */
    private val submenus by lazy { indexFile.substringAfter("fun getSearchableSettingSubmenus") }

    private fun indexRoutes(): Set<String> =
        Regex("""Triple\([^\n]*,\s*"([^"]+)"\s*\)""").findAll(index).map { it.groupValues[1].substringBefore('?') }.toSet()

    /** An index entry whose title is [title] (`R.string.x` or a literal) and whose route is [route]. */
    private fun indexed(title: String, route: String): Boolean {
        val head = Regex("""R\.string\.(\w+)""").matchEntire(title)?.let { "stringResource(R.string.${it.groupValues[1]})" }
            ?: "\"$title\""
        return Regex("""Triple\(\s*${Regex.escape(head)}\s*,[^\n]*"${Regex.escape(route)}"\s*\)""").containsMatchIn(index)
    }

    // ── Every page ────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `every settings page and sub-page is reachable from the search`() {
        val nav = src("ui/screens/NavigationBuilder.kt")
        val ajustes = src("ui/newui/AuraSettingsScreen.kt")
        val routes = nav.split("composable(").drop(1)
            .filter { it.contains("AuraSettingsPaneFrame(") }
            .map { decl ->
                val m = Regex("""^\s*(?:route\s*=\s*)?(?:"([^"]+)"|(LIQUID_GLASS_ROUTE))""").find(decl)
                    ?: error("could not read the route of: ${decl.take(80)}")
                m.groupValues[1].ifEmpty { "settings/appearance/liquidglass" }.substringBefore('?')
            }
        assertTrue("the route scan found nothing — NavigationBuilder changed shape", routes.size > 30)
        val inIndex = indexRoutes()
        val missing = routes.filter { it !in inIndex && "\"$it\"" !in ajustes && it !in NOT_A_SEARCH_PAGE }
        assertTrue(
            "Settings pages with no entry in SearchableSettings.kt (add the page's rows, or its title, or justify it in " +
                "NOT_A_SEARCH_PAGE): $missing",
            missing.isEmpty(),
        )
    }

    // ── Rows whose title is a plain argument ────────────────────────────────────────────────────

    @Test
    fun `rows whose title is a plain argument are indexed`() {
        val ids = Regex("""R\.string\.(\w+)""").findAll(index).map { it.groupValues[1] }.toSet()
        val literals = Regex("""Triple\("([^"]+)"""").findAll(index).map { it.groupValues[1] }.toSet()
        val byRes = Regex("""\btitle\s*=\s*stringResource\(R\.string\.(\w+)\)""")
        val byLiteral = Regex("""\btitle\s*=\s*"([^"$]+)"""")
        val missing = mutableListOf<String>()
        settingsDir.walkTopDown().filter { it.extension == "kt" && it.name != "SearchableSettings.kt" }.forEach { f ->
            val text = f.readText()
            byRes.findAll(text).map { it.groupValues[1] }.distinct()
                .filter { it !in ids && it !in NOT_A_PLAIN_ROW }.forEach { missing += "${f.name}: R.string.$it" }
            byLiteral.findAll(text).map { it.groupValues[1] }.distinct()
                .filter { it !in literals && it !in NOT_A_PLAIN_ROW }.forEach { missing += "${f.name}: \"$it\"" }
        }
        assertTrue("Settings rows missing from SearchableSettings.kt (add them or justify in NOT_A_PLAIN_ROW): $missing", missing.isEmpty())
    }

    // ── Submenus ────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `every submenu choice and its opener are index entries of the page that holds them`() {
        val blocks = submenus.split("SettingsSearchSubmenu(").drop(1)
        assertTrue("submenu scan found nothing", blocks.size >= 20)
        val missing = mutableListOf<String>()
        blocks.forEach { block ->
            val tokens = Regex("""stringResource\(R\.string\.(\w+)\)|"([^"]*)"""").findAll(block)
                .map { m -> m.groupValues[1].takeIf { it.isNotEmpty() }?.let { "R.string.$it" } ?: m.groupValues[2] }
                .toList()
            val (opener, route) = tokens[0] to tokens[1]
            if (!indexed(opener, route)) missing += "opener $opener ($route)"
            tokens.drop(2).filter { !indexed(it, route) }.forEach { missing += "$it ($route, in $opener)" }
        }
        assertTrue("Submenu entries missing from getAllSearchableSettings() with the same route: $missing", missing.isEmpty())
    }

    @Test
    fun `every colour of the palette is indexed under Tema`() {
        val theme = src("ui/screens/settings/ThemeScreen.kt")
        val palette = theme.substringAfter("val PaletteColors = listOf(").substringBefore("\n)\n")
        val names = Regex("""ThemePalette\(R\.string\.(\w+)""").findAll(palette).map { it.groupValues[1] }.toList()
        assertTrue("palette scan found nothing", names.size > 30)
        assertTrue(submenus.contains("PaletteColors.map { stringResource(it.nameRes) }"))
        val missing = names.filter { !indexed("R.string.$it", "settings/appearance/theme") }
        assertTrue("Palette colours missing from the index: $missing", missing.isEmpty())
    }

    @Test
    fun `the literal choices are the words the screens show`() {
        val player = src("ui/screens/settings/PlayerSettings.kt")
        listOf(
            "Lineal", "Suave (igual potencia)", "Suave larga (curva S)", "Exponencial (rápida)",
            "Cruce natural (una baja mientras la otra sube)", "V (sale, luego entra)", "Logarítmica (muere de verdad)",
            "Respiro profundo (pausa marcada)", "Ultra suave (ganancia constante)", "Estilo de transición",
        ).forEach { assertTrue("crossfade curve «$it» is not in PlayerSettings.kt", player.contains("\"$it\"")) }
        val ai = src("ui/screens/settings/AiSettings.kt")
        listOf("OpenRouter", "Groq", "OpenAI", "Perplexity", "Gemini", "XAi", "Mistral", "Nvidia", "DeepL", "Custom")
            .forEach { assertTrue("AI provider «$it» is not a provider of AiSettings.kt", ai.contains("\"$it\" to ")) }
        val backup = src("ui/screens/settings/BackupAndRestore.kt")
        listOf(
            "Importar desde Spotify", "Migrar playlists (Tidal, Deezer, archivo)", "Importar desde archivo local",
            "Importar lista 'm3u'", "Importar lista 'csv'", "Importar lista de Aura Hi-Res Player",
            "Importar migración selectiva (Aura)",
        ).forEach { assertTrue("import row «$it» is not in BackupAndRestore.kt", backup.contains("\"$it\"")) }
        val eq = src("ui/screens/equalizer/axion/AxionEqScreen.kt")
        assertTrue(eq.contains("\"EQ por dispositivo\"") && eq.contains("\"Aplicar automáticamente\""))
    }

    // ── Pins of the entries added by row 1160 ──────────────────────────────────────────────────

    @Test
    fun `row 1160 entries stay indexed`() {
        listOf(
            """Triple(stringResource(R.string.device_sync_auto), "Sincronizar dispositivos", "settings/device_sync")""",
            """Triple(stringResource(R.string.device_sync_library), "Sincronizar dispositivos", "settings/device_sync")""",
            """Triple(stringResource(R.string.liquid_glass_per_component), "Liquid Glass", "settings/appearance/liquidglass")""",
            """Triple(stringResource(R.string.open_links_service_title, service.displayName), "Contenido", "settings/content")""",
            """Triple(stringResource(R.string.terms_about_entry), stringResource(R.string.about), "settings/about")""",
            """Triple(stringResource(R.string.hidden_items_title), stringResource(R.string.hidden_items_title), "settings/content/hidden")""",
            """Triple(stringResource(R.string.sub_cleanup_title), stringResource(R.string.sub_cleanup_title), "settings/accounts/subscription_cleanup")""",
            """Triple(stringResource(R.string.tvlink_send_title), stringResource(R.string.tvlink_send_title), "settings/accounts/tv_link_send")""",
            """Triple(stringResource(R.string.service_uptime), stringResource(R.string.service_uptime), "uptime")""",
            """Triple("Importar", "Copias de seguridad", "settings/backup_restore")""",
            """Triple(stringResource(R.string.migrate_source_deezer), stringResource(R.string.migrate_playlist), "migration")""",
            """Triple("Lineal", "Estilo de transición", "settings/player")""",
        ).forEach { assertTrue("index entry dropped: $it", index.contains(it)) }
        assertTrue("every open-link service row", index.contains("*OpenLinkServices.Service.entries.map { service ->"))
    }

    @Test
    fun `the search shows the path and lists a picker's choices`() {
        val s = src("ui/newui/AuraSettingsScreen.kt")
        assertTrue(s.contains("val openers = auraSettingsSearchOpeners(getSearchableSettingSubmenus())"))
        assertTrue(s.contains("description = auraSettingsSearchPath(route, parentTitle, opener, indexLabels, pageNames)"))
        assertTrue("a search for the opener lists its choices", s.contains("openerOf(it)?.let { opener -> settingsSearchFold(opener).contains(searchLower) } == true"))
    }

    // ── The path under a result (pure) ──────────────────────────────────────────────────────────

    private val labels = mapOf(
        "settings/sound" to "Sonido y ecualización",
        "settings/player" to "Reproductor",
        "settings/appearance" to "Apariencia",
        "settings/accounts" to "Cuentas",
    )

    @Test
    fun `a page opened from another page goes under it`() {
        assertEquals(
            "Ajustes ▸ Sonido y ecualización ▸ Ecualizador",
            auraSettingsSearchPath("settings/equalizer", "Ecualizador", null, labels, mapOf("settings/equalizer" to "Ecualizador")),
        )
        assertEquals(
            "Ajustes ▸ Apariencia ▸ Tema ▸ Paleta de colores",
            auraSettingsSearchPath(
                "settings/appearance/theme", "Paleta de colores", "Paleta de colores", labels,
                mapOf("settings/appearance/theme" to "Tema"),
            ),
        )
    }

    @Test
    fun `a choice ends on the row that opens its picker`() {
        assertEquals(
            "Ajustes ▸ Reproductor ▸ Estilo de transición",
            auraSettingsSearchPath("settings/player", "Estilo de transición", "Estilo de transición", labels, mapOf("settings/player" to "Reproductor")),
        )
    }

    @Test
    fun `a crumb is never repeated and the query of a route is ignored`() {
        assertEquals("Ajustes ▸ Cuentas", auraSettingsSearchPath("settings/accounts", "Cuentas", null, labels, emptyMap()))
        assertEquals(
            "Ajustes ▸ Almacenamiento",
            auraSettingsSearchPath("settings/storage?autoOpenExportPicker=false", "Almacenamiento", null, mapOf("settings/storage" to "Almacenamiento"), emptyMap()),
        )
    }

    @Test
    fun `a page is named by the section most of its entries carry`() {
        val names = auraSettingsSearchPageNames(
            listOf(
                Triple("A", "Tema", "settings/appearance/theme"),
                Triple("B", "Paleta de colores", "settings/appearance/theme"),
                Triple("C", "Tema", "settings/appearance/theme"),
                Triple("D", "Uno", "x"),
                Triple("E", "Dos", "x"),
            ),
        )
        assertEquals("Tema", names["settings/appearance/theme"])
        assertEquals("a tie goes to the first", "Uno", names["x"])
    }

    @Test
    fun `the same words in two pickers of one page go to the picker the section names`() {
        val openers = auraSettingsSearchOpeners(
            listOf(
                SettingsSearchSubmenu("Estilo de botones", "settings/appearance", listOf("Predeterminado", "Primario")),
                SettingsSearchSubmenu("Estilo de la barra", "settings/appearance", listOf("Predeterminado", "Ondulado")),
            ),
        )
        assertEquals("Estilo de la barra", auraSettingsSearchOpener(openers, "Predeterminado", "Estilo de la barra", "settings/appearance"))
        assertEquals("Estilo de botones", auraSettingsSearchOpener(openers, "Predeterminado", "Apariencia", "settings/appearance"))
        assertEquals("Estilo de la barra", auraSettingsSearchOpener(openers, "Ondulado", "Apariencia", "settings/appearance"))
        assertNull("a row of the page itself", auraSettingsSearchOpener(openers, "Tamaño de la cuadrícula", "Apariencia", "settings/appearance"))
        assertNull("same words on another page", auraSettingsSearchOpener(openers, "Predeterminado", "Reproductor", "settings/player"))
    }

    private companion object {
        /** Pages framed as settings pages that the search does not need its own entry for, with the reason. */
        val NOT_A_SEARCH_PAGE = mapOf(
            "settings" to "the Ajustes index itself, where the search lives",
            "update" to "the updater screen; «Actualización» (settings/update) is indexed and opens it",
            "account" to "the library list «Tus playlists de YouTube», not a page of settings",
            "listen_together_from_topbar" to "the two-pane twin of settings/integrations/listen_together, which is indexed",
            "migration/tidal" to "opened by the «Tidal» source row of migration, which is indexed",
            "migration/apple" to "opened by the «Apple Music» source row of migration, which is indexed",
            "migration/amazon" to "opened by the «Amazon Music» source row of migration, which is indexed",
        ).keys

        /** Plain-argument titles that are not a setting of their own, with the reason. */
        val NOT_A_PLAIN_ROW = mapOf(
            "liquid_glass_appearance" to "the «Apariencia» heading inside Liquid Glass; it would echo the Apariencia page",
            "account" to "the Last.fm account heading; its rows are indexed",
            "options" to "the Last.fm «Opciones» heading; its rows are indexed",
            "storage" to "the Almacenamiento heading; the Ajustes index row is that title",
            "taste_local_title" to "«Resumen», the heading of the taste summary shown only once there is data",
            "aura_services_notice" to "a notice shown only in some states, not a setting",
            "device_sync_devices" to "«Tus dispositivos», a list shown only once devices are paired",
            "Import Data" to "an English heading of the import sub-screen; «Importar» opens it and its rows are indexed",
            "Rendimiento" to "the block heading of the Rendimiento page, the same words as the Ajustes index row",
            "Ecualizador" to "the block heading on Sonido; its row (R.string.echo_equalizer) is indexed",
        ).keys
    }
}
