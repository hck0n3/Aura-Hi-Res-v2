package iad1tya.echo.music.ui.newui

import iad1tya.echo.music.constants.HomeHybridDefault
import iad1tya.echo.music.ui.screens.HomeSection
import iad1tya.echo.music.ui.screens.computeHomeSections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Registry row 1141 (owner 2026-12-13): «En el apartado de Inicio solo tiene que estar el gusto del usuario, a menos que tenga
 * activado gusto más tendencias». A user who never chose a mode gets «Solo mi gusto»: no country top, no week's releases (not even
 * asked for), no YouTube generic shelves, no community. «Gusto + tendencias» (HYBRID) only when the user turns it on.
 */
class AuraHomeTasteDefaultGuardTest {

    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `row 1141 - an unset mode is taste only and shows no trends`() {
        assertFalse("«Gusto + tendencias» is never on by default", HomeHybridDefault)
        val unset = AuraHomeMode.of(tasteOnly = true, hybrid = HomeHybridDefault)
        assertEquals(AuraHomeMode.TASTE, unset)
        assertFalse(unset.showsTrends)
        assertTrue(AuraHomeMode.HYBRID.showsTrends)
    }

    @Test
    fun `row 1141 - every reader of the mode uses the same defaults`() {
        val readers = mapOf(
            "ui/newui/AuraHomeScreen.kt" to "rememberPreference(HomeHybridKey, HomeHybridDefault)",
            "ui/tv/TvHomeScreen.kt" to "rememberPreference(HomeHybridKey, HomeHybridDefault)",
            "ui/screens/settings/ContentSettings.kt" to
                "iad1tya.echo.music.constants.HomeHybridKey,\n        defaultValue = iad1tya.echo.music.constants.HomeHybridDefault",
        )
        for ((path, read) in readers) {
            val src = main(path)
            assertTrue("$path reads HomeHybridKey with HomeHybridDefault", src.contains(read))
            assertFalse("$path must not default «Gusto + tendencias» on", src.contains("rememberPreference(HomeHybridKey, true)"))
        }
        // Owner 2026-12-18 (no switches): Inicio is always taste-based; the «Todo» key is gone and no one reads it.
        assertTrue(main("ui/newui/AuraHomeScreen.kt").contains("    val tasteOnlyHome = true\n"))
        assertTrue(main("ui/tv/TvHomeScreen.kt").contains("    val tasteOnlyHome = true\n"))
        assertTrue(main("ui/screens/settings/ContentSettings.kt").contains("val homeMode = iad1tya.echo.music.ui.newui.AuraHomeMode.of(true, homeHybrid)"))
        assertTrue("«Todo» is not offered", main("ui/screens/settings/ContentSettings.kt").contains("values = iad1tya.echo.music.ui.newui.AuraHomeMode.entries - iad1tya.echo.music.ui.newui.AuraHomeMode.ALL,"))
        assertFalse(main("constants/PreferenceKeys.kt").contains("val HomeTasteOnlyKey "))
        for (path in readers.keys + "viewmodels/HomeViewModel.kt") assertFalse(path, main(path).contains("HomeTasteOnlyKey"))
    }

    @Test
    fun `row 1141 - taste only keeps the generic shelves out and never asks for the trends`() {
        val sections = computeHomeSections(
            randomizeHomeOrder = false,
            randomSeed = 0L,
            tasteOnlyHome = AuraHomeMode.TASTE.tasteOnly,
            perfOn = false,
            hasKeepListening = true,
            hasNewFromArtists = true,
            hasMixes = true,
            hasDiscover = true,
            hasForgottenFavorites = true,
            hasMonthTop = true,
            hasPodcasts = false,
            hasAccountPlaylists = false,
            hasCommunity = true,
            homePageSectionIndexes = listOf(0, 1),
            hasMoodAndGenres = false,
        )
        assertFalse(HomeSection.FromTheCommunity in sections)
        assertTrue(sections.none { it is HomeSection.HomePageSection })

        val home = main("ui/newui/AuraHomeScreen.kt")
        assertTrue(home.contains("val discoveryTrendsOn = discoveryOn && homeMode.showsTrends"))
        assertTrue(home.contains("if (discoveryTrendsOn && homeReady) discoveryViewModel.loadHomeTrends()"))
        assertTrue(home.contains("discoveryCharts.takeIf { discoveryTrendsOn }"))
        assertTrue(home.contains("discoveryReleases.takeIf { discoveryTrendsOn }"))
    }

    @Test
    fun `row 1141 - De la comunidad is fetched only in Todo, and once when the user switches to it`() {
        val vm = main("viewmodels/HomeViewModel.kt")
        // Owner 2026-12-18: «Todo» is gone, so the community lists are never asked for.
        assertTrue(vm.contains("private suspend fun communityWanted(): Boolean = false"))
        assertTrue(vm.contains("if (!lean && communityWanted()) launch(Dispatchers.IO) { loadCommunityPlaylists() }"))
        // The only callers of the requests: the gated network phase and the switch to «Todo» (through the one-at-a-time wrapper).
        assertEquals(2, Regex("""loadCommunityPlaylists\(\)""").findAll(vm).count() - 1)
        assertEquals(1, Regex("""(?<!fun )getCommunityPlaylists\(\)""").findAll(vm).count())
        // Review: the Inicio that draws the shelf asks for it (after a switch to «Todo» or a same-day restore without it), after
        // any running load, and saves the snapshot again; the activity's own view model never asks.
        val shown = vm.substringAfter("fun setCommunityShelfShown(shown: Boolean) {").substringBefore("\n    }\n")
        assertTrue(shown.contains("loadRunning.first { !it }"))
        assertTrue(shown.contains("if (!communityPlaylists.value.isNullOrEmpty() || !hasPlayHistory.value) return@launch"))
        assertTrue(shown.contains("runCatching { loadCommunityPlaylists() }"))
        assertTrue(shown.contains("saveSnapshot()"))
        assertTrue(vm.contains("loadRunning.value = true\n        try {\n            loadFeed()\n        } finally {\n            loadRunning.value = false"))
        assertTrue(main("ui/newui/AuraHomeScreen.kt").contains("LaunchedEffect(tasteOnlyHome) { viewModel.setCommunityShelfShown(!tasteOnlyHome) }"))
        assertTrue(main("ui/tv/TvHomeScreen.kt").contains("LaunchedEffect(tasteOnlyHome) { viewModel.setCommunityShelfShown(!tasteOnlyHome) }"))
        assertTrue(!main("MainActivity.kt").contains("setCommunityShelfShown"))
        assertTrue(vm.contains("if (!communityLoading.compareAndSet(false, true)) return"))
    }
}
