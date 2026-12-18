package iad1tya.echo.music.reco

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1680 — the time capsule is only worth anything if Inicio reads it with its load (one bounded read per shelf, once a
 * day, off the main thread), filters what the user rejected, and draws both shelves on the phone and the TV. Pinned in source.
 */
class TimeCapsuleWiringTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the view model reads it with the load, bounded, once a day, and filters it`() {
        val vm = main("viewmodels/HomeViewModel.kt")
        val local = vm.substringAfter("private suspend fun loadLocalDataPhase()").substringBefore("\n    }\n")
        assertTrue(local.contains("loadOnRepeat(monthPlays())\n        // Row 1680: the time capsule, two bounded reads once a day.\n        loadTimeCapsule()"))
        val load = vm.substringAfter("private suspend fun loadTimeCapsule()").substringBefore("\n    }\n")
        assertTrue(load.contains("capsuleCache?.takeIf { it.day == today }"))
        assertTrue(Regex(Regex.escape("limit = iad1tya.echo.music.reco.TimeCapsule.FETCH,")).findAll(load).count() == 2)
        assertTrue(load.contains("raw.oneYearAgo.filterVideoSongs(hide).withoutDisliked(), iad1tya.echo.music.reco.TimeCapsule.ONE_YEAR_MIN,"))
        assertTrue(load.contains("raw.lastYear.filterVideoSongs(hide).withoutDisliked(), iad1tya.echo.music.reco.TimeCapsule.YEAR_MIN,"))
        for (gone in listOf("Timber", "AppLogger", "YouTube.", "statsPlaysInRange")) assertFalse(gone, load.contains(gone))
        assertTrue(vm.contains("viewModelScope.launch(Dispatchers.IO) { loadTimeCapsule() }"))
        assertTrue(vm.contains("oneYearAgo.value = oneYearAgo.value.filterNot { it.dislikedIn(d) } // Row 1680"))
        assertTrue(vm.contains("oneYearAgo.value = emptyList() // Row 1680"))
        assertFalse("pure", main("reco/TimeCapsule.kt").contains("import android"))
    }

    @Test
    fun `both shelves are drawn on the phone and the TV, free in the daily rotation`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        assertTrue(home.contains("HomeSection.OneYearAgo -> oneYearAgoShown = shown.claim(oneYearAgo) { it.id }"))
        assertTrue(home.contains("HomeSection.LastYearFavorites -> lastYearShown = shown.claim(lastYearFavorites) { it.id }"))
        assertTrue(home.contains("item(key = \"aura_capsule_\${section.id}\", contentType = \"aura_capsule\") {"))
        assertTrue(home.contains("stringResource(R.string.home_year_favorites, year ?: 0)"))
        val tv = main("ui/tv/TvHomeScreen.kt")
        assertTrue(tv.contains("HomeSection.OneYearAgo -> feed.oneYearAgo?.let { songShelf(\"tv_one_year_ago\", oneYearAgoTitle, it, null) }"))
        assertTrue(tv.contains("HomeSection.LastYearFavorites -> feed.lastYearFavorites?.let { songShelf(\"tv_last_year\", lastYearTitle, it, null) }"))
        val rotation = main("ui/screens/HomeShelfRotation.kt")
        assertTrue(rotation.contains("HomeSection.OneYearAgo.id") && rotation.contains("HomeSection.LastYearFavorites.id"))
        for (file in listOf("values/echo_strings.xml", "values-es/echo_strings.xml")) {
            val xml = File(root, "app/src/main/res/$file").readText()
            assertTrue(file, xml.contains("name=\"home_one_year_ago\"") && xml.contains("name=\"home_year_favorites\">") && xml.contains("%1\$d</string>"))
        }
    }
}
