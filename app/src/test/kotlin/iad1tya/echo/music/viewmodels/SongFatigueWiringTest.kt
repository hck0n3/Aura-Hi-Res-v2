package iad1tya.echo.music.viewmodels

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1674 (owner 2026-12-18, «Cansancio de canciones»): the songs resting now are read once per Inicio load and left out
 * of the suggestion shelves Inicio builds itself («Para ti», the morning / afternoon / night mix, the daily mixes, the genre
 * mix) — never of «En repetición»; and the smart queue already never adds them (its no-repeat window is wider).
 */
class SongFatigueWiringTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
    private fun src(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()
    private fun fn(text: String, head: String) = text.substringAfter(head).substringBefore("\n    }\n")

    @Test
    fun `the resting songs are read once per load, before the shelves, from one bounded read`() {
        val vm = src("viewmodels/HomeViewModel.kt")
        val local = fn(vm, "private suspend fun loadLocalDataPhase()")
        assertTrue(local.contains("refreshTasteProfile()\n        refreshTiredSongs()\n\n        getQuickPicks()"))
        assertTrue("the stale reload too", fn(vm, "private suspend fun reloadFeedShelves()").contains("refreshTiredSongs()"))
        val read = fn(vm, "private suspend fun refreshTiredSongs()")
        assertTrue(read.contains("now.minusDays(iad1tya.echo.music.reco.SongFatigue.WINDOW_DAYS)"))
        assertTrue(read.contains("database.statsPlaysInRange("))
        assertTrue("only the few candidates are read by id", read.contains("database.getSongsByIds(ids)"))
        assertTrue(read.contains("tiredIds = iad1tya.echo.music.reco.SongFatigue.tired(plays, durations, "))
        for (gone in listOf("Timber", "AppLogger", "YouTube.")) assertFalse(gone, read.contains(gone))
        val helper = fn(vm, "private fun <T> List<T>.rested(shelf: String, id: (T) -> String)")
        assertTrue(helper.contains("iad1tya.echo.music.reco.SongFatigue.rest(this, tired, id)"))
        assertTrue("a count only", helper.contains("Timber.tag(\"SongFatigue\").i(\"kept %s as it was: %d of %d resting\", shelf, resting, size)"))
    }

    @Test
    fun `the suggestion shelves rest the tired songs, En repeticion does not`() {
        val vm = src("viewmodels/HomeViewModel.kt")
        val quick = fn(vm, "private suspend fun getQuickPicks()")
        for (shelf in listOf("quickPicks", "quickPicksForgotten", "quickPicksSimilar", "quickPicksLastListen")) {
            assertTrue(shelf, quick.contains(".rested(\"$shelf\") { it.id }"))
        }
        assertTrue(fn(vm, "private suspend fun getDailyMixes()").contains(".rested(\"dailyMix\") { it.id }"))
        assertTrue(fn(vm, "private fun buildTimeOfDayMix(").contains(".distinctBy { it.id }\n            .rested(\"timeOfDay\") { it.id }"))
        assertTrue(fn(vm, "private suspend fun hourFavorites(hour: Int)").contains(".rested(\"timeOfDayHour\") { it.id }"))
        assertTrue(fn(vm, "private suspend fun getGenreMix()").contains(".rested(\"genreMix\") { it.id }"))
        assertFalse("«En repetición» is exactly what is repeated", fn(vm, "private suspend fun loadOnRepeat(").contains("rested"))
        assertEquals("nowhere else", 8, Regex("\\.rested\\(\"").findAll(vm).count())
    }

    @Test
    fun `the smart queue never adds a resting song already, its no-repeat window is wider than the week`() {
        val noRepeat = src("playback/NoRepeatKey.kt")
        val days = Regex("const val HISTORY_WINDOW_DAYS = (\\d+)L").find(noRepeat)!!.groupValues[1].toLong()
        assertTrue(days >= iad1tya.echo.music.reco.SongFatigue.WINDOW_DAYS)
        val service = src("playback/MusicService.kt")
        assertTrue(service.contains("val everPlayed = if (strictNoRepeat) everPlayedIds() else emptySet()"))
        assertTrue(service.contains("inSessionMemory(m.id) || m.id in recentSnapshot || m.id in playedHistory || m.id in everPlayed ||"))
        assertTrue(service.contains("return if (unheard.isNotEmpty() || strictNoRepeat) unheard else heardTail"))
        assertTrue(service.contains("val toAppend = gated.orderedByTaste(strictNoRepeat = true, queued = liveQueueSnapshot())"))
        assertTrue(service.contains("cachedEverPlayedIds?.contains(id) == true"))
        val engine = src("playback/RadioContinuationEngine.kt")
        assertTrue(engine.contains("                strictNoRepeat = true,\n                queued = liveQueueSnapshot(),"))
        assertFalse("what the user picks or queues is never rested", service.contains("SongFatigue"))
    }
}
