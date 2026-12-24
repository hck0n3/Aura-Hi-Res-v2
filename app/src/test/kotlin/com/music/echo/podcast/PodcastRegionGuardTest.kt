package iad1tya.echo.music.podcast

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-24: «Que el apartado de podcast ofrezca los podcast según la ubicación para que el país no esté siempre en estados
 * unidos» (row 2220). The country came from `Locale.getDefault()`, which the forced app language leaves without one: always «us».
 */
class PodcastRegionGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    @Test
    fun `the country is the one picked by hand, else where the device is`() {
        val repo = main("podcast/PodcastRepository.kt")
        assertTrue(repo.contains("suspend fun region(): String = savedRegion() ?: DiscoveryRepository.contentCountry(context)"))
        val code = repo.lines().filterNot { it.trim().startsWith("*") }.joinToString("\n")
        assertFalse("the forced UI language has no country", code.contains("Locale.getDefault()"))
        assertTrue("blank forgets the pick", repo.contains("if (code.isBlank()) prefs.remove(PodcastRegionKey)"))
    }

    @Test
    fun `the search and the lookup ask the store of that country`() {
        val repo = main("podcast/PodcastRepository.kt")
        assertTrue(repo.contains("showsInCountry(url, region())"))
        assertTrue(repo.contains("ids.joinToString(\",\"), country)"))
        assertTrue(repo.contains("httpGet(\"\$url&country=\$country\")"))
    }

    @Test
    fun `the page shows no country until it is known and loads one region at a time`() {
        val vm = main("viewmodels/PodcastViewModel.kt")
        assertTrue(vm.contains("val region = MutableStateFlow(REGION_UNKNOWN)"))
        assertTrue(vm.contains("region.value = repository.region()"))
        val load = vm.substringAfter("private fun loadTrending(").substringBefore("private suspend fun loadCharts(")
        assertTrue(load.indexOf("trendingJob?.cancel()") in 0 until load.indexOf("trendingJob = viewModelScope.launch"))
        assertTrue(
            "the US charts only where Apple has no store, never over a country picked by hand",
            load.contains("if (noStore && pickedRegion.value.isBlank()"),
        )
        assertTrue("no answer is not «no store»", vm.contains("result == null || result.isNotEmpty()"))
        assertTrue(main("podcast/PodcastRepository.kt").contains("?: return@withContext null"))
    }

    @Test
    fun `the three region lists start with the location`() {
        assertEquals("" to "Según tu ubicación", PodcastRegionByLocation)
        val first = "(listOf(PodcastRegionByLocation, \"us\" to \"Estados Unidos\")"
        assertEquals("phone and previous design", 2, main("ui/screens/PodcastScreen.kt").split(first).size - 1)
        assertEquals("TV", 1, main("ui/tv/TvPodcastScreen.kt").split(first).size - 1)
    }
}
