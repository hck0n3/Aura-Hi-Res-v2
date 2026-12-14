package iad1tya.echo.music.ui.screens.welcome

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 871 (plan phase 2): after the licence the welcome is «Conecta tu música» → «Listo», with no artists or
 * genres step; those two stay reachable from Ajustes ▸ Contenido (hiding is losing, AGENTS rule 5). There is no Compose
 * runtime in the unit job, so the wiring is pinned as source text.
 */
class WelcomeConnectGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    @Test
    fun `the first run opens Conecta tu musica, never the artists step`() {
        val activity = main("MainActivity.kt")
        assertFalse(activity.contains("navController.navigate(\"onboarding_artists\")"))
        assertTrue(activity.contains("navController.navigate(iad1tya.echo.music.ui.screens.welcome.WELCOME_CONNECT_ROUTE)"))
        // The tour still comes last, on arrival at Inicio (row 209 e).
        assertTrue(activity.contains("pendingWelcomeTour = true\n                            navController.navigate(iad1tya.echo.music.ui.screens.welcome.WELCOME_CONNECT_ROUTE)"))
        val nav = main("ui/screens/NavigationBuilder.kt")
        assertTrue(nav.contains("composable(iad1tya.echo.music.ui.screens.welcome.WELCOME_CONNECT_ROUTE)"))
        assertTrue(nav.contains("composable(iad1tya.echo.music.ui.screens.welcome.WELCOME_DONE_ROUTE)"))
        // The onboarding_ prefix keeps the bottom bar away (row 494).
        assertTrue(WELCOME_CONNECT_ROUTE.startsWith("onboarding_"))
        assertTrue(WELCOME_DONE_ROUTE.startsWith("onboarding_"))
    }

    @Test
    fun `every option opens a screen that already exists, and none is a dead row`() {
        val connect = main("ui/screens/welcome/WelcomeConnectScreen.kt")
        val nav = main("ui/screens/NavigationBuilder.kt")
        val routes = Regex("""ActionLog\.tap\(ActionId\.WELCOME_CONNECT_\w+\); open\("([^"]+)"\)""").findAll(connect).map { it.groupValues[1] }.toList()
        assertEquals(
            listOf(
                "settings/ytm_sync?onboarding=true", "local_songs", "settings/spotify_import?onboarding=true", "migration", "settings/backup_restore",
                // Row 1143: «Tus gustos», the two pickers of Ajustes ▸ Contenido.
                "onboarding_artists", "onboarding_genres",
            ),
            routes,
        )
        assertTrue(nav.contains("route = \"settings/ytm_sync?onboarding={onboarding}\""))
        assertTrue(nav.contains("composable(\"local_songs\")"))
        assertTrue(nav.contains("route = \"settings/spotify_import?onboarding={onboarding}&link={link}\""))
        assertTrue(nav.contains("composable(\"migration\")"))
        assertTrue(nav.contains("composable(\"settings/backup_restore\")"))
        assertTrue(nav.contains("composable(\"onboarding_artists\")"))
        assertTrue(nav.contains("composable(\"onboarding_genres\")"))
        // The private cloud arrives with plan phase 5: no row until something is behind it.
        assertEquals("five rows, seven destinations, no cloud", 7, routes.size)
        assertFalse(connect.contains("R.drawable.cloud"))
        assertFalse(connect.contains("R.string.welcome_connect_cloud"))
        // Everything is optional: the bottom button goes on to «Listo» with or without a choice.
        assertTrue(connect.contains("ActionLog.tap(ActionId.WELCOME_CONNECT_NEXT); navController.navigate(WELCOME_DONE_ROUTE)"))
    }

    @Test
    fun `Tus gustos is one optional row in both looks, and its pickers come back to Conecta tu musica`() {
        // Row 1143 (owner 2026-12-13): the row 871 pickers, offered again but never pushed — the bottom button still goes on to
        // «Listo» without them, and opening one counts as used (open() sets usedAny: «Más tarde» turns «Continuar»).
        val connect = main("ui/screens/welcome/WelcomeConnectScreen.kt")
        assertTrue(connect.contains("val onArtists: () -> Unit = { ActionLog.tap(ActionId.WELCOME_CONNECT_ARTISTS); open(\"onboarding_artists\") }"))
        assertTrue(connect.contains("val onGenres: () -> Unit = { ActionLog.tap(ActionId.WELCOME_CONNECT_GENRES); open(\"onboarding_genres\") }"))
        assertTrue(connect.contains("fun open(route: String) {\n        usedAny = true\n        navController.navigate(route)"))
        assertEquals("the new look and the previous one", 2, Regex("""R\.string\.welcome_connect_tastes,""").findAll(connect).count())
        assertEquals(2, Regex("""extra = tasteButtons""").findAll(connect).count())
        val buttons = connect.substringAfter("val tasteButtons: @Composable () -> Unit = {").substringBefore("\n    }\n")
        assertTrue(buttons.contains("AuraOutlinedButton(onClick = onArtists)"))
        assertTrue(buttons.contains("AuraOutlinedButton(onClick = onGenres)"))
        // The same names the Ajustes ▸ Contenido rows wear, so the user finds them there later.
        assertTrue(buttons.contains("R.string.content_favorite_artists"))
        assertTrue(buttons.contains("R.string.content_favorite_genres"))
        // Opened from the welcome they are steps of it, never a pane of Ajustes (AuraSettingsPaneFrame's welcome test).
        val frame = main("ui/newui/AuraSettingsTwoPane.kt")
        assertTrue(frame.contains("return index > 0 && stack[index - 1].destination.route == WELCOME_CONNECT_ROUTE"))
    }

    @Test
    fun `the Google and Spotify screens opened from the welcome lead back to it`() {
        listOf("ui/screens/settings/YtmSyncScreen.kt", "ui/screens/SpotifyImportScreen.kt").forEach {
            val src = main(it)
            assertTrue(it, src.contains("navController.popBackStack(iad1tya.echo.music.ui.screens.welcome.WELCOME_CONNECT_ROUTE, inclusive = false)"))
            assertFalse(it, src.contains("popUpTo(\"onboarding_artists\")"))
            assertFalse(it, src.contains("navController.navigate(\"onboarding_youtube\")"))
        }
    }

    @Test
    fun `Listo ends the welcome for good`() {
        val done = main("ui/screens/welcome/WelcomeConnectScreen.kt").substringAfter("fun WelcomeDoneScreen(")
        assertTrue(done.contains("LaunchedEffect(Unit) { context.dataStore.edit { it[WelcomeDoneKey] = true } }"))
        assertTrue(done.contains("popUpTo(WELCOME_CONNECT_ROUTE) { inclusive = true }"))
    }

    @Test
    fun `favourite artists and genres stay reachable from Ajustes - Contenido and come back there`() {
        val content = main("ui/screens/settings/ContentSettings.kt")
        assertTrue(content.contains("onClick = { navController.navigate(\"onboarding_artists\") }"))
        assertTrue(content.contains("onClick = { navController.navigate(\"onboarding_genres\") }"))
        val index = main("ui/screens/settings/SearchableSettings.kt")
        assertTrue(index.contains("R.string.content_favorite_artists"))
        assertTrue(index.contains("R.string.content_favorite_genres"))
        val artists = main("ui/screens/OnboardingArtistsScreen.kt")
        val genres = main("ui/screens/OnboardingGenresScreen.kt")
        assertFalse(artists.contains("navController.navigate(\"onboarding_genres\")"))
        assertFalse(genres.contains("navController.navigate(\"onboarding_spotify\")"))
        assertTrue(artists.contains("navController.popBackStack()"))
        assertTrue(genres.contains("navController.popBackStack()"))
        // Opened as a settings editor, the genres screen starts from what is saved, so «Guardar» never wipes it.
        assertTrue(genres.contains("val saved = context.dataStore.data.first()[OnboardingGenresKey].orEmpty()"))
    }
}
