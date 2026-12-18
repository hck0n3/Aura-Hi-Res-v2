package iad1tya.echo.music.viewmodels

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1673 (owner 2026-12-18, «Canciones en repetición»): the month shelf of Inicio is «En repetición» — the songs
 * ranked by [iad1tya.echo.music.reco.OnRepeat], computed once per Inicio load from one bounded read of the local history, with
 * the other shelves' filters, played in its order when tapped; one shelf, not a second copy of the old one.
 */
class OnRepeatWiringTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
    private fun src(path: String) = File(root, "app/src/main/$path").readText()

    @Test
    fun `Inicio loads the shelf from one bounded read, ranked by OnRepeat, with the other shelves' filters`() {
        val vm = src("kotlin/com/music/echo/viewmodels/HomeViewModel.kt")
        assertTrue(vm.contains("val monthTop = MutableStateFlow<List<Song>>(emptyList())"))
        assertFalse("no live query of the old ranking", vm.contains("database.mostPlayedSongs(from, limit = 30)"))
        val local = vm.substringAfter("private suspend fun loadLocalDataPhase()").substringBefore("\n    }\n")
        assertTrue(local.contains("loadOnRepeat(monthPlays())"))
        val read = vm.substringAfter("private suspend fun monthPlays()").substringBefore("\n    }\n")
        assertTrue("the last DAYS only", read.contains("java.time.LocalDateTime.now().minusDays(iad1tya.echo.music.reco.OnRepeat.DAYS)"))
        assertTrue(read.contains("database.statsPlaysInRange("))
        val load = vm.substringAfter("private suspend fun loadOnRepeat(").substringBefore("\n    }\n")
        assertTrue("a failed read keeps the shelf", load.contains("if (plays == null) return"))
        assertTrue(load.contains("iad1tya.echo.music.reco.OnRepeat.candidates(plays)"))
        assertTrue("bounded by id", load.contains("database.getSongsByIds(ids)"))
        assertTrue(load.contains("iad1tya.echo.music.reco.OnRepeat.rank(plays, info, now)"))
        assertTrue("«No me gusta» / «No recomendar» and hidden videos",
            load.contains(".filterVideoSongs(context.dataStore.get(HideVideoSongsKey, false)).withoutDisliked()"))
        assertTrue(load.contains(".take(iad1tya.echo.music.reco.OnRepeat.SIZE)"))
        for (gone in listOf("Timber", "AppLogger", "YouTube.", "println")) assertFalse(gone, (read + load).contains(gone))
        // A new «No me gusta» takes the song out at once; no history, no shelf.
        assertTrue(vm.contains("monthTop.value = monthTop.value.filterNot { it.dislikedIn(d) }"))
        val cold = vm.substringAfter("private fun clearTasteShelvesForColdHome()").substringBefore("\n    }\n")
        assertTrue(cold.contains("monthTop.value = emptyList()"))
        // Fresh review: live again — a new listen, a cleared history or «ocultar vídeos» recompute it, also after a same-day
        // snapshot restore (the «Top» quick-access tile takes its cover from it, rows 1123/1236).
        assertTrue(vm.contains("        watchOnRepeat()\n"))
        val watch = vm.substringAfter("private fun watchOnRepeat()").substringBefore("\n    }\n")
        assertTrue(watch.contains("database.eventCount().distinctUntilChanged(),"))
        assertTrue(watch.contains("context.dataStore.data.map { it[HideVideoSongsKey] ?: false }.distinctUntilChanged(),"))
        assertTrue(watch.contains(".debounce(ON_REPEAT_REFRESH_DEBOUNCE_MS)"))
        assertTrue(watch.contains(".collect { loadOnRepeat(monthPlays()) }"))
    }

    @Test
    fun `the shelf is titled En repeticion on the phone and the TV, shows the whole list and plays it in its order`() {
        val home = src("kotlin/com/music/echo/ui/newui/AuraHomeScreen.kt")
        assertTrue(home.contains("private const val AURA_MONTH_TOP_SHOWN = iad1tya.echo.music.reco.OnRepeat.SIZE"))
        val shelf = home.substringAfter("HomeSection.MonthTop -> {").substringBefore("HomeSection.")
        assertTrue(shelf.contains("val monthTitle = stringResource(R.string.home_on_repeat)"))
        assertTrue(shelf.contains("items = shown.map { it.toMediaItem() },"))
        assertTrue(shelf.contains("startIndex = shown.indexOfFirst { it.id == song.id }.coerceAtLeast(0),"))
        assertTrue(src("kotlin/com/music/echo/ui/tv/TvHomeScreen.kt").contains("val monthTitle = stringResource(R.string.home_on_repeat)"))
        assertEquals(1, Regex("name=\"home_on_repeat\">En repetición<").findAll(src("res/values-es/echo_strings.xml")).count())
        assertEquals(1, Regex("name=\"home_on_repeat\">On repeat<").findAll(src("res/values/echo_strings.xml")).count())
        val pure = src("kotlin/com/music/echo/reco/OnRepeat.kt")
        assertFalse("pure", pure.contains("import android") || pure.contains("MusicDatabase"))
    }
}
