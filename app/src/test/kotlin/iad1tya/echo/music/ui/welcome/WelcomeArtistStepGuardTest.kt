package iad1tya.echo.music.ui.welcome

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1685 (owner 2026-12-18, «Artistas en la bienvenida: al empezar se eligen también 3 o más artistas, no solo géneros»):
 * in the welcome the genres lead to the artist step, which shows artists of those genres, and the picks are follows that feed the
 * taste from the first minute. Opened from Ajustes, both pages behave as before.
 */
class WelcomeArtistStepGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    @Test
    fun `from the welcome the genres lead to the artist step, from Ajustes they go back`() {
        val genres = main("ui/screens/OnboardingGenresScreen.kt")
        assertTrue(genres.contains("navController.previousBackStackEntry?.destination?.route == iad1tya.echo.music.ui.screens.welcome.WELCOME_CONNECT_ROUTE"))
        assertTrue("the artist step takes the genres' place, right above the welcome",
            genres.contains("navController.navigate(\"onboarding_artists\") { popUpTo(\"onboarding_genres\") { inclusive = true } }"))
        val save = genres.substringAfter("fun persistAndContinue() {").substringBefore("\n    }\n")
        assertTrue("from Ajustes, as before", save.contains("} else {\n                goBack()"))
        assertTrue(save.indexOf("context.dataStore.edit { it[OnboardingGenresKey]") < save.indexOf("navController.navigate(\"onboarding_artists\")"))
    }

    @Test
    fun `the artist step shows artists of the picked genres with the existing search`() {
        val vm = main("viewmodels/OnboardingViewModel.kt")
        assertTrue(vm.contains("OnboardingGenres.artistSearchTerms("))
        assertTrue(vm.contains("context.dataStore.data.first()[OnboardingGenresKey]"))
        assertTrue(vm.contains("YouTube.search(term, YouTube.SearchFilter.FILTER_ARTIST)"))
        assertTrue(vm.contains("suggested.value = OnboardingGenres.interleave(lists, { it.id })"))
        val screen = main("ui/screens/OnboardingArtistsScreen.kt")
        assertTrue(screen.contains("val suggested by viewModel.suggested.collectAsState()"))
        assertTrue(screen.contains("ArtistGrid(viewModel, suggested, selected, Modifier.weight(1f).fillMaxWidth())"))
        assertTrue(screen.contains("else -> ArtistGrid(viewModel, results, selected, Modifier.fillMaxSize())"))
        assertTrue("at least 3 to save, as before", screen.contains("enabled = selected.size >= MIN_ARTISTS && !finishing,"))
        assertFalse("no logs of names", screen.contains("Timber"))
    }

    @Test
    fun `the picks are follows, and follows feed the taste and Inicio from the first minute`() {
        val vm = main("viewmodels/OnboardingViewModel.kt")
        assertTrue(vm.contains("followedByUserAt = now,"))
        assertTrue(main("playback/MusicService.kt").substringAfter("internal suspend fun tasteProfile()").contains("followedArtists = followed"))
        val home = main("viewmodels/HomeViewModel.kt")
        assertTrue(home.substringAfter("private suspend fun refreshTasteProfile()").contains("followedArtists = followed"))
        assertTrue("Inicio rebuilds when the follows change", home.contains("database.artistsBookmarkedByCreateDateAsc()\n                .map { artists -> artists.map { it.id }.toSet() }"))
        assertTrue("a cold Inicio seeds from the follows", home.contains("if (bookmarkedYt.isNotEmpty()) {"))
    }
}
