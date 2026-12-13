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
        assertTrue(main("ui/newui/AuraHomeScreen.kt").contains("rememberPreference(HomeTasteOnlyKey, true)"))
        assertTrue(main("ui/tv/TvHomeScreen.kt").contains("rememberPreference(HomeTasteOnlyKey, true)"))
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
        assertTrue(vm.contains("private suspend fun communityWanted(): Boolean = context.dataStore.data.first()[HomeTasteOnlyKey] == false"))
        assertTrue(vm.contains("if (!lean && communityWanted()) launch(Dispatchers.IO) { loadCommunityPlaylists() }"))
        // The only callers of the requests: the gated network phase and the switch to «Todo» (through the one-at-a-time wrapper).
        assertEquals(2, Regex("""loadCommunityPlaylists\(\)""").findAll(vm).count() - 1)
        assertEquals(1, Regex("""(?<!fun )getCommunityPlaylists\(\)""").findAll(vm).count())
        val switch = vm.substringAfter(".map { it[HomeTasteOnlyKey] ?: true }").substringBefore("\n        }\n")
        assertTrue(switch.contains(".distinctUntilChanged()\n                .drop(1)\n                .filter { !it }"))
        assertTrue(switch.contains("communityPlaylists.value.isNullOrEmpty() && hasPlayHistory.value"))
        assertTrue(switch.contains("runCatching { loadCommunityPlaylists() }"))
        assertTrue(vm.contains("if (!communityLoading.compareAndSet(false, true)) return"))
    }
}
